package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
import io.github.mridang.codegen.rules.MultipleSuccessResponsesRule;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.operation.SharedOperationGenerator;
import com.google.common.base.Splitter;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.BarrelFileEmitter;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.GeneratorLanguage;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;

/**
 * Generates a TypeScript API client that uses the Fetch API for
 * HTTP transport. All identifiers follow camelCase conventions
 * for variables and parameters, PascalCase for model names, and
 * kebab-case for filenames. Output is formatted with Prettier
 * inside Docker to ensure consistent style across all generated
 * source files.
 */
@SuppressWarnings("unused")
public class BetterNodeCodegen extends AbstractBetterCodegen implements BarrelFileEmitter {

    /** A run of characters between two names. */
    private static final Pattern NOT_WORD_CHARACTERS = Pattern.compile("\\W+");

    /** The name of a class. */
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Z]\\w*");

    /** One name in the text of a type. */
    private static final Pattern WORD = Pattern.compile("\\w+");

    /** The type of bytes. */
    private static final Pattern BYTES_TYPE = Pattern.compile("\\bUint8Array\\b");

    /** The string type a type starts with. */
    private static final Pattern LEADING_STRING = Pattern.compile("^string");

    /** A whole number. */
    private static final Pattern WHOLE_NUMBER = Pattern.compile("-?\\d+");

    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema-error.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, "src", "errors", NamingConvention.KEBAB_CASE.apply(className) + ".ts")
                .toString();
    }

    @Override
    protected void decorateErrorSchemaContext(Map<String, Object> context) {
        context.put("superStatusArgument",
                NodeSupportBlocks.superStatusArgument(OptionalBlock.isSet(context.get("familyParents"))));
    }

    /**
     * Initializes the TypeScript language primitives and template paths, and keeps the model
     * property naming as written. The type mappings and reserved words are the data of
     * {@link NodeModelDescriptor}, which the shared codegen reads.
     */
    public BetterNodeCodegen() {
        outputFolder = "generated-code/typescript";
        embeddedTemplateDir = templateDir = "templates/node";

        modelTemplateFiles.put("models/model.mustache", ".ts");
        apiTemplateFiles.put("api/apis.mustache", ".ts");


        additionalProperties.put(CodegenConstants.MODEL_PROPERTY_NAMING, "original");
        additionalProperties.put("importFileExtension", ".js");

        setEnumUnknownDefaultCase(true);

        cliOptions.add(CliOption.newString("npmName",
                "Name of the npm package, which also starts the default User-Agent (default: openapi-typescript-client)."));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated npm package (default: 1.0.0).").defaultValue("1.0.0"));
    }

    /** Node's models are declared by {@link NodeModelDescriptor}. */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return NodeModelDescriptor.DESCRIPTOR;
    }

    @Override
    public String getName() {
        return "node-plus";
    }

    @Override
    public String getHelp() {
        return "Generates a minimal TypeScript client using the Fetch API.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.TYPESCRIPT;
    }

    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    @Override
    protected String getSpecDir() {
        return "spec";
    }

    @Override
    protected String getFormatterDockerImage() {
        return "node:24-slim@sha256:242549cd46785b480c832479a730f4f2a20865d61ea2e404fdb2a5c3d3b73ecf";
    }

    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            // node_modules holds thousands of small files, which are slow to write onto the
            // bind-mounted output directory; install into the container's own disk and link it.
            "mkdir -p /opt/np && cp package.json /opt/np/",
            "( [ ! -f package-lock.json ] || cp package-lock.json /opt/np/ )",
            "npm install --ignore-scripts --prefix /opt/np",
            "ln -s /opt/np/node_modules node_modules",
            "npx prettier --write .",
            "rm -rf node_modules"
        };
    }

    @Override
    protected String getSourceFolder() {
        return "src";
    }

    /**
     * Resolves user-supplied codegen options and registers all
     * supporting files for the TypeScript package structure.
     * Sets up the output layout including models, API classes,
     * exceptions, auth, serialization, and configuration modules.
     * Also registers test scaffolding files when test generation
     * is enabled.
     */
    @Override
    protected void planFiles() {
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reference.mustache", "", "REFERENCE.md");
            filePlan.add("clock.mustache", "src", "clock.ts");
            filePlan.add("api_client.mustache", "src", "api-client.ts");
            filePlan.add("abstract_api_client.mustache", "src", "abstract-api-client.ts");
            filePlan.add("response_headers.mustache", "src", "response-headers.ts");
            filePlan.add("default_api_client.mustache", "src", "default-api-client.ts");
            filePlan.add("web_api_client.mustache", "src", "default-api-client.web.ts");
            filePlan.add("api_response.mustache", "src", "api-http-response.ts");
            filePlan.add("api_stream_response.mustache", "src", "api-stream-response.ts");
            filePlan.add("body_source.mustache", "src", "body-source.ts");
            filePlan.add("bytes.mustache", "src", "bytes.ts");
            filePlan.add("byte_stream.mustache", "src", "byte-stream.ts");
            filePlan.add("secret_string.mustache", "src", "secret-string.ts");
            filePlan.add("paginator.mustache", "src", "paginator.ts");
            filePlan.add("link_header.mustache", "src", "link-header.ts");
            filePlan.add("errors/pagination-error.mustache", "src/errors", "pagination-exception.ts");
            filePlan.add("event_stream.mustache", "src", "event-stream.ts");
            filePlan.add("server_sent_event.mustache", "src", "server-sent-event.ts");
            filePlan.add("stream_options.mustache", "src", "stream-options.ts");
            filePlan.add("json_lines_stream.mustache", "src", "json-lines-stream.ts");
            filePlan.add("sse_stream.mustache", "src", "sse-stream.ts");
            filePlan.add("api_result.mustache", "src", "api-result.ts");
            filePlan.add("built_request.mustache", "src", "built-request.ts");
            filePlan.add("configuration.mustache", "src", "configuration.ts");
            filePlan.add("transport_options.mustache", "src", "transport-options.ts");
            filePlan.add("server_configuration.mustache", "src", "server-configuration.ts");
            filePlan.add("servers.mustache", "src", "servers.ts");
            filePlan.add("version.mustache", "src", "version.ts");
            filePlan.add("errors/api-exception.mustache", "src/errors", "api-exception.ts");
            filePlan.add("base_api.mustache", "src/api", "base-api.ts");
            filePlan.add("errors/index.mustache", "src/errors", "index.ts");
            filePlan.add("errors/root-error.mustache", "src/errors", errorPrefixKebab() + "-exception.ts");
            filePlan.add("errors/client-error.mustache", "src/errors", "client-exception.ts");
            filePlan.add("errors/server-error.mustache", "src/errors", "server-exception.ts");
            filePlan.add("errors/bad-request-error.mustache", "src/errors", "bad-request-exception.ts");
            filePlan.add("errors/unauthorized-error.mustache", "src/errors", "unauthorized-exception.ts");
            filePlan.add("errors/forbidden-error.mustache", "src/errors", "forbidden-exception.ts");
            filePlan.add("errors/not-found-error.mustache", "src/errors", "not-found-exception.ts");
            filePlan.add("errors/conflict-error.mustache", "src/errors", "conflict-exception.ts");
            filePlan.add("errors/payment-required-error.mustache", "src/errors", "payment-required-exception.ts");
            filePlan.add("errors/method-not-allowed-error.mustache", "src/errors", "method-not-allowed-exception.ts");
            filePlan.add("errors/request-timeout-error.mustache", "src/errors", "request-timeout-exception.ts");
            filePlan.add("errors/gone-error.mustache", "src/errors", "gone-exception.ts");
            filePlan.add("errors/payload-too-large-error.mustache", "src/errors", "payload-too-large-exception.ts");
            filePlan.add("errors/unsupported-media-type-error.mustache", "src/errors", "unsupported-media-type-exception.ts");
            filePlan.add("errors/locked-error.mustache", "src/errors", "locked-exception.ts");
            filePlan.add("errors/not-implemented-error.mustache", "src/errors", "not-implemented-exception.ts");
            filePlan.add("errors/bad-gateway-error.mustache", "src/errors", "bad-gateway-exception.ts");
            filePlan.add("errors/service-unavailable-error.mustache", "src/errors", "service-unavailable-exception.ts");
            filePlan.add("errors/gateway-timeout-error.mustache", "src/errors", "gateway-timeout-exception.ts");
            filePlan.add("errors/unprocessable-entity-error.mustache", "src/errors", "unprocessable-entity-exception.ts");
            filePlan.add("errors/too-many-requests-error.mustache", "src/errors", "too-many-requests-exception.ts");
            filePlan.add("errors/internal-server-error.mustache", "src/errors", "internal-server-error-exception.ts");
            filePlan.add("errors/network-error.mustache", "src/errors", "network-exception.ts");
            filePlan.add("errors/network-timeout-error.mustache", "src/errors", "network-timeout-exception.ts");
            filePlan.add("errors/stream-error.mustache", "src/errors", "stream-exception.ts");
            filePlan.add("errors/response-too-large-error.mustache", "src/errors", "response-too-large-exception.ts");
            filePlan.add("errors/serialization-error.mustache", "src/errors", "serialization-exception.ts");
            filePlan.add("errors/oauth2-server-error.mustache", "src/errors", "oauth2-server-exception.ts");
            filePlan.add("errors/oauth2-token-error.mustache", "src/errors", "oauth2-token-exception.ts");
            filePlan.add("brand.mustache", "src", "brand.ts");
            filePlan.add("deep_input.mustache", "src", "deep-input.ts");
            filePlan.add("decode_path.mustache", "src", "decode-path.ts");
            filePlan.add("object_serializer.mustache", "src", "object-serializer.ts");
            filePlan.add("value_serializer.mustache", "src", "value-serializer.ts");
            filePlan.add("header_selector.mustache", "src", "header-selector.ts");
            filePlan.add("trace_context_util.mustache", "src", "trace-context-util.ts");
            filePlan.add("call_hook.mustache", "src", "call-hook.ts");
            filePlan.add("operation_metadata.mustache", "src", "operation-metadata.ts");
            filePlan.add("constraint_validator.mustache", "src", "constraint-validator.ts");
            filePlan.add("opentelemetry_call_hook.mustache", "src", "opentelemetry-call-hook.ts");
            filePlan.add("logging_call_hook.mustache", "src", "logging-call-hook.ts");
            filePlan.add("tsconfig.mustache", "", "tsconfig.json");
            filePlan.add("typedoc.mustache", "", "typedoc.json");
            filePlan.add("models/index.mustache", "src/models", "index.ts");
            filePlan.add("api/index.mustache", "src/api", "index.ts");
            filePlan.add("index.mustache", "src", "index.ts");
            filePlan.add("package.mustache", "", "package.json");
            filePlan.add("prettierrc.mustache", "", ".prettierrc.json");
            filePlan.add("prettierignore.mustache", "", ".prettierignore");
            filePlan.add("eslint_config.mustache", "", "eslint.config.js");
            filePlan.add("authenticator.mustache", "src/auth", "authenticator.ts");
            filePlan.add("credentials.mustache", "src/auth", "credentials.ts");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add("gitattributes.mustache", "", ".gitattributes");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* Outside src/: tsconfig.examples.json compiles it against the built package,
             * which it imports by its own name, so it never ships in dist. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.ts");
            filePlan.add("tsconfig_examples.mustache", "", "tsconfig.examples.json");
        });
    }

    /** Base classes the barrel already exports, so a per-scheme class of the same name is skipped. */
    private static final Set<String> BASE_AUTHENTICATORS = Set.of(
            "BasicAuthenticator", "BearerAuthenticator", "ApiKeyAuthenticator", "DigestAuthenticator",
            "OAuth2ClientCredentialsAuthenticator", "OAuth2PasswordAuthenticator",
            "OAuth2AuthorizationCodeAuthenticator", "OAuth2ImplicitAuthenticator",
            "OAuth2DeviceAuthorizationAuthenticator", "OpenIdConnectAuthenticator");

    /** Per-scheme authenticators for the barrel: {className, path}. Filled during generation. */
    private final List<Map<String, String>> perSchemeAuthExports = new ArrayList<>();

    /** Per-scheme authenticators for the unit test: {className, baseClass}. */
    private final List<Map<String, String>> perSchemeAuthEntries = new ArrayList<>();

    /** Unique class names the per-scheme unit test imports from the entry point. */
    private final List<Map<String, String>> perSchemeAuthImports = new ArrayList<>();

    /** D168: the per-operation response headers types written so far, re-exported by the options barrel. */
    private final List<String> responseHeadersClassNames = new ArrayList<>();

    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        putFileHeader(additionalProperties);
        putFileHeader(objs);
        NodeTemplateBlocks.putProjectBlocks(additionalProperties, NodeModelDescriptor.DESCRIPTOR::stringLiteral);
        NodeTemplateBlocks.putProjectBlocks(objs, NodeModelDescriptor.DESCRIPTOR::stringLiteral);
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        final Map<String, Object> merged = new HashMap<>(additionalProperties);
        merged.putAll(data);
        final Set<String> given = new HashSet<>(merged.keySet());
        merged.put("contactPersonJson", jsonStringBody(contactPerson(merged)));
        new NodeSupportBlocks(docText(), NodeModelDescriptor.DESCRIPTOR::stringLiteral).apply(merged);
        new NodeDocumentBlocks(docText()).apply(merged);
        merged.forEach((key, value) -> {
            if (!given.contains(key)) {
                data.put(key, value);
                additionalProperties.put(key, value);
            }
        });
        return data;
    }

    /**
     * The contact of the document as an npm person string, {@code Name <email> (url)}, or empty text when
     * the document names no contact.
     */
    static String contactPerson(Map<String, Object> data) {
        final String name = Objects.toString(data.get("infoContactName"), "").strip();
        final String email = Objects.toString(data.get("infoContactEmail"), "").strip();
        final String url = Objects.toString(data.get("infoContactUrl"), "").strip();
        if (name.isEmpty()) {
            return "";
        }
        return name + (email.isEmpty() ? "" : " <" + email + ">") + (url.isEmpty() ? "" : " (" + url + ")");
    }

    @Override
    protected String manifestDescriptionText(String description) {
        return doubleQuotedBodyOf(description);
    }

    /** Puts the values of the file header on the data of a template, read from that data first. */
    private void putFileHeader(Map<String, Object> data) {
        final Map<String, Object> merged = new HashMap<>(additionalProperties);
        merged.putAll(data);
        NodeTemplateBlocks.putFileHeader(merged, docText());
        for (final String key : List.of("headerAppNames", "headerDescriptions", "headerVersions")) {
            data.put(key, merged.get(key));
        }
    }

    @Override
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        putFileHeader(context);
        return super.renderOptionsTemplate(templateName, context);
    }

    @Override
    protected String httpInfoMethod(CodegenOperation op) {
        return op.nickname == null ? op.operationId : op.nickname;
    }

    @Override
    public void processOpts() {
        super.processOpts();
        for (final String key : List.of("repositoryUrl", "homepageUrl", "authors", "issueTrackerUrl")) {
            final Object value = additionalProperties.get(key);
            if (value != null) {
                additionalProperties.put(key + "Json", jsonStringBody(value.toString()));
            }
        }
        additionalProperties.put("perSchemeAuthExports", perSchemeAuthExports);
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);
        additionalProperties.put("perSchemeAuthImports", perSchemeAuthImports);
        final String packageVersion =
                versionFromOptionOrSpec("packageVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageVersion", packageVersion);
        final String npmName = getPropertyOrDefault("npmName", "openapi-typescript-client");
        putUserAgentDefault(npmName, packageVersion);

        // Only set apiPackage default when the caller did not override it.
        if (this.apiPackage == null || this.apiPackage.isEmpty() || "openapitools".equals(this.apiPackage)) {
            this.apiPackage = "api";
        }

        final String clientClassName =
                Objects.requireNonNull(
                        (String) additionalProperties.get("clientClassName"));
        final String clientClassFile = codeNames().fileName(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        filePlan.add("client.mustache", "src", clientClassFile + ".ts");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            // The dev-dependency manifest: one line per dependency an emitted test
            // imports. Every client keep-lists its own package manifest, so this
            // generator-owned file is the only thing keeping the two in step.
            filePlan.add(
                            "dev_dependencies.mustache",
                            ".openapi-generator",
                            "DEV-DEPENDENCIES");
            // Type-checks the tests together with the sources, as the SDK's own
            // client does before it runs them.
            filePlan.add("tsconfig_jest.mustache", "", "tsconfig.jest.json");
        });
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            // Spec-independent pure-unit tests. These import only supporting
            // modules (ValueSerializer, HeaderSelector, Configuration,
            // TransportOptions, trace-context util, DefaultApiClient) and no
            // spec-derived models, Api classes, or scheme-gated authenticators,
            // so they are safe to emit into any real client. They run under the
            // client's own jest config and need no container harness — the
            // generator's jest.config / global-setup / global-teardown / setup
            // (which spin up the chasm/squid containers) stay golden-only.
            filePlan.add("test/fake-clock.mustache", "test", "fake-clock.ts");
            filePlan.add(
                            "test/value-serializer.test.mustache",
                            "test",
                            "value-serializer.test.ts");
            filePlan.add(
                            "test/header-selector.test.mustache",
                            "test",
                            "header-selector.test.ts");
            filePlan.add(
                            "test/configuration.test.mustache",
                            "test",
                            "configuration.test.ts");
            filePlan.add(
                            "test/transport-options.test.mustache",
                            "test",
                            "transport-options.test.ts");
            filePlan.add(
                            "test/trace-context-util.test.mustache",
                            "test",
                            "trace-context-util.test.ts");
            filePlan.add(
                            "test/call-hook.test.mustache",
                            "test",
                            "call-hook.test.ts");
            filePlan.add(
                            "test/opentelemetry-call-hook.test.mustache",
                            "test",
                            "opentelemetry-call-hook.test.ts");
            filePlan.add(
                            "test/default-api-client-unit.test.mustache",
                            "test",
                            "default-api-client-unit.test.ts");
            filePlan.add(
                            "test/web-api-client.test.mustache",
                            "test",
                            "web-api-client.test.ts");
            // U1: ServerConfiguration / ServerVariable are spec-independent
            // supporting modules emitted into every client, so their tests ship
            // alongside the other pure-unit tests above.
            filePlan.add(
                            "test/server-configuration.test.mustache",
                            "test",
                            "server-configuration.test.ts");
            filePlan.add(
                            "test/server-variable.test.mustache",
                            "test",
                            "server-variable.test.ts");
            // U2: ApiResult is a spec-independent supporting type emitted into
            // every client.
            filePlan.add(
                            "test/api-result.test.mustache",
                            "test",
                            "api-result.test.ts");
            filePlan.add(
                            "test/credentials.test.mustache",
                            "test",
                            "credentials.test.ts");
            // The parser, the line splitter and the two stream types over
            // canned bytes: the mirror test of event-stream.ts.
            filePlan.add(
                            "test/event-stream.test.mustache",
                            "test",
                            "event-stream.test.ts");
        });

        // Spec-coupled tests: they import spec-derived models/APIs, the
        // container transport harness, or scheme-gated authenticators that
        // exist only in the petstore golden, so they are emitted only for the
        // generator's own golden validation, never shipped into real clients.
        filePlan.when(FileCondition.TESTS, () -> {
            // Jest harness + chasm/squid container bootstrap — only the golden's
            // container transport tests use these; real clients ship their own
            // keep-listed jest config, so keep them golden-only.
            filePlan.add("test/jest.config.mjs", "", "jest.config.mjs");
            filePlan.add("test/global-setup.ts", "test", "global-setup.ts");
            filePlan.add("test/global-teardown.ts", "test", "global-teardown.ts");
            filePlan.add("test/setup.ts", "test", "setup.ts");
            filePlan.add(
                            "test/api/pet-api.test.mustache",
                            Path.of("test", "api").toString(),
                            "pet-api.test.ts");
            filePlan.add(
                            "test/api/store-api.test.mustache",
                            Path.of("test", "api").toString(),
                            "store-api.test.ts");
            filePlan.add(
                            "test/default-api-client.test.mustache",
                            "test",
                            "default-api-client.test.ts");
            filePlan.add("test/secret-string.test.mustache", "test", "secret-string.test.ts");
            filePlan.add(
                            "test/object-serializer.test.mustache",
                            "test",
                            "object-serializer.test.ts");
            filePlan.add(
                            "test/base-api.test.mustache",
                            "test",
                            "base-api.test.ts");
            filePlan.add(
                            "test/metadata.test.mustache",
                            "test",
                            "metadata.test.ts");
            filePlan.add(
                            "test/composed-schema.test.mustache",
                            "test",
                            "composed-schema.test.ts");
            filePlan.add(
                            "test/client.test.mustache",
                            "test",
                            "client.test.ts");
            filePlan.add(
                            "test/api-exception.test.mustache",
                            "test",
                            "api-exception.test.ts");
            filePlan.add("test/paginator.test.mustache", "test", "paginator.test.ts");
        });
    }

    /**
     * Types a {@code format: decimal} parameter, number- or string-shaped, and a plain {@code type: number}
     * parameter as decimal.js's {@code Decimal}, like the model fields, so the value is
     * exact and written in plain notation.
     */
    @Override
    public CodegenParameter fromParameter(
            io.swagger.v3.oas.models.parameters.Parameter parameter, Set<String> imports) {
        final CodegenParameter p = super.fromParameter(parameter, imports);
        // A plain type: number with no format is a Decimal like the same schema in a model (D83, D135).
        final boolean plainNumber = p.dataFormat == null && "number".equals(p.dataType) && !p.isEnum && !p.isContainer;
        if (plainNumber
                || ("decimal".equals(p.dataFormat)
                        && ("number".equals(p.dataType) || "string".equals(p.dataType)))) {
            p.dataType = "Decimal";
            p.baseType = "Decimal";
        }
        return p;
    }

    /**
     * Records the branded scalar types ({@code UUID}, {@code URI},
     * {@code Email}, {@code Decimal}) that an API class's positional
     * parameters use, as {@code brandImports}, so the API file imports them
     * from the brand module instead of referencing an undeclared name.
     */
    private static void collectBrandImports(Map<String, Object> operations, OperationsMap objs) {
        final Object opsObj = operations.get("operation");
        final Set<String> brands = new java.util.TreeSet<>();
        if (opsObj instanceof List<?>) {
            for (final Object o : (List<?>) opsObj) {
                final CodegenOperation op = (CodegenOperation) o;
                // A decimal response body (markDecimalReturn) names Decimal in the method.
                if (op.returnType != null && op.returnType.contains("Decimal")) {
                    brands.add("Decimal");
                }
                final List<CodegenParameter> positional = new ArrayList<>(op.allParams);
                if (op.pathParams != null) {
                    positional.addAll(op.pathParams);
                }
                for (final CodegenParameter p : positional) {
                    // A query, header, form or cookie parameter travels on the
                    // Options object, whose own file imports its type.
                    if (p.isQueryParam || p.isHeaderParam || p.isFormParam || p.isCookieParam) {
                        continue;
                    }
                    brands.addAll(brandsNamedBy(p));
                }
            }
        }
        objs.put("brandImports", new ArrayList<>(brands));
        objs.put("hasBrandImports", !brands.isEmpty());
        objs.put("hasTemporalImport", namesTemporal(opsObj));
    }

    /**
     * Whether a signature of the API file prints a {@code Temporal} type: a return type, or a parameter
     * that is not held by an Options object, whose own file imports it.
     */
    static boolean namesTemporal(@Nullable final Object operations) {
        if (!(operations instanceof List<?>)) {
            return false;
        }
        return ((List<?>) operations).stream()
                .map(CodegenOperation.class::cast)
                .flatMap(op -> Stream.concat(
                        Stream.of(op.returnType),
                        Stream.concat(op.allParams.stream(), op.pathParams.stream())
                                .filter(p -> !p.isQueryParam && !p.isHeaderParam && !p.isFormParam
                                        && !p.isCookieParam)
                                .map(p -> p.dataType)))
                .anyMatch(type -> type != null && type.contains("Temporal."));
    }

    /** A branded string is a string at run time, so it takes the empty-text guard a string takes. */
    static void decideNodeEmptyTextGuards(final CodegenOperation op) {
        decideEmptyTextGuards(op);
        Stream.of(op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams)
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .filter(p -> p.isString && STRING_BRANDS.contains(p.dataType))
                .forEach(p -> p.vendorExtensions.put("guardsEmpty", true));
    }

    private static final Set<String> STRING_BRANDS = Set.of("UUID", "URI", "Email");

    private static final Set<String> BRAND_TYPES = Set.of("UUID", "URI", "Email", "Decimal");

    /**
     * The branded scalars a parameter's type names. The type is read as a whole, so a list such as
     * {@code Array<UUID>} (an {@code emailId} or {@code domainId} filter) names {@code UUID}, and a
     * brand is imported for it; a bare check on the type alone missed the wrapped form.
     */
    static Set<String> brandsNamedBy(final CodegenParameter p) {
        final Set<String> named = new java.util.TreeSet<>();
        if (p.dataType != null) {
            for (final String word : Splitter.on(NOT_WORD_CHARACTERS).split(p.dataType)) {
                if (BRAND_TYPES.contains(word)) {
                    named.add(word);
                }
            }
        }
        return named;
    }

    /**
     * Registers the node-only Mustache lambda {@code tsString}, which renders its
     * raw content as an exact single-quoted string literal.
     */
    @Override
    protected com.google.common.collect.ImmutableMap.Builder<String, com.samskivert.mustache.Mustache.Lambda>
            addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put("tsString", (fragment, writer) -> writer.write(NodeModelDescriptor.DESCRIPTOR.stringLiteral(fragment.execute())));
    }

    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    @Override
    protected boolean filtersOptionsOnlyModelImports() {
        return true;
    }

    /**
     * Overrides the base class to add kebab-case filenames,
     * resolve inline enum parameter types, and clean up
     * TypeScript imports. Cannot be standardized because
     * TypeScript's import resolution and enum naming are unique.
     */
    @Override
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        objs = super.postProcessOperationsWithModels(objs, allModels);
        putFileHeader(objs);

        @SuppressWarnings("unchecked")
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final String classname = (String) operations.get("classname");
            if (classname != null) {
                operations.put("classFilename", codeNames().fileName(classname));
            }
            @SuppressWarnings("unchecked")
            final List<CodegenOperation> decimalOps =
                    (List<CodegenOperation>) operations.get("operation");
            if (decimalOps != null) {
                decimalOps.forEach(BetterNodeCodegen::markDecimalReturn);
                decimalOps.forEach(BetterNodeCodegen::decideNodeEmptyTextGuards);
                decimalOps.forEach(op -> {
                    if (op.returnProperty != null) {
                        markBigint(op.returnProperty);
                    }
                });
            }
            collectBrandImports(operations, objs);

            @SuppressWarnings("unchecked")
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                markWrappedSuccessResponses(ops, wrapperNames(allModels));
                printSuccessMemberDecoders(ops, sharedModels());
                boolean hasBinaryStream = false;
                boolean hasBinaryUpload = false;
                boolean hasPagedOperation = false;
                boolean hasSseStream = false;
                boolean hasJsonLinesStream = false;
                for (final CodegenOperation op : ops) {
                    hasBinaryStream |= printStreamReturn(op, decidedOperation(op).stream());
                    hasBinaryUpload |= DecidedBody.retypeStreamedUpload(op, "BodySource", null);
                    // A multipart file part is named in the request body union of a multi-type operation.
                    hasBinaryUpload |=
                            hasMultipartFileUpload(op) && offersRequestContentTypeSelector(op);
                    hasPagedOperation |= pagedBy(op) != null;
                    final Object marked = op.vendorExtensions.get("op");
                    if (marked instanceof Map) {
                        hasSseStream |=
                                Boolean.TRUE.equals(((Map<?, ?>) marked).get("streamsSse"));
                        hasJsonLinesStream |=
                                Boolean.TRUE.equals(((Map<?, ?>) marked).get("streamsJsonLines"));
                    }
                    populateRequestWrapper(op);
                }
                boolean hasDeepInputBody = false;
                for (final CodegenOperation op : ops) {
                    if (op.bodyParam != null
                            && !op.bodyParam.dataType.equals(deepInputType(op.bodyParam))) {
                        hasDeepInputBody = true;
                        break;
                    }
                }
                objs.put("hasBinaryStream", hasBinaryStream);
                objs.put("hasBinaryUpload", hasBinaryUpload);
                objs.put("hasPagedOperation", hasPagedOperation);
                objs.put("hasSseStream", hasSseStream);
                objs.put("hasJsonLinesStream", hasJsonLinesStream);
                objs.put("hasStreamOptions", hasSseStream || hasJsonLinesStream);
                objs.put("hasDeepInputBody", hasDeepInputBody);
            }
        }

        @SuppressWarnings("unchecked")
        final List<Map<String, String>> imports =
                (List<Map<String, String>>) objs.get("imports");
        if (imports != null) {
            imports.removeIf(
                    imp -> {
                        final String importName =
                                Optional.ofNullable(imp.get("classname"))
                                        .orElseGet(() -> imp.get("import"));
                        return importName == null
                                || languageSpecificPrimitives.contains(importName)
                                || typeMapping.containsValue(importName)
                                || importName.contains("_");
                    });
            for (final Map<String, String> imp : imports) {
                if (!imp.containsKey("className") && imp.containsKey("classname")) {
                    imp.put("className", imp.get("classname"));
                }
                if (!imp.containsKey("className") && imp.containsKey("import")) {
                    String className = imp.get("import");
                    if (className.contains(".")) {
                        className = className.substring(className.lastIndexOf('.') + 1);
                    }
                    imp.put("className", className);
                }
            }
            // The API file names a model only in a method signature (a return
            // type or a parameter type). A model the spec attaches to an error
            // response, or to an Options field only, is never named there, so
            // importing it would be an unused import.
            final Set<String> named = namedInSignatures(objs);
            imports.removeIf(imp -> !named.contains(imp.get("className")));
            addSuccessVariantImports(objs, imports);
            addPagedItemImports(objs, imports);
        }
        objs.put("usesValueSerializer", usesValueSerializer(objs));
        objs.put("usesObjectSerializer", usesObjectSerializer(objs));
        if (operations != null && operations.get("operation") instanceof List) {
            for (final Object op : (List<?>) operations.get("operation")) {
                writeCallText((CodegenOperation) op);
            }
        }
        new NodeOperationBlocks(docText(), NodeModelDescriptor.DESCRIPTOR::stringLiteral,
                NodeTemplateBlocks.string(additionalProperties.get("sseTerminator"))).file(objs);
        return objs;
    }

    @Override
    protected String streamTextType() {
        return "string";
    }

    /**
     * A streamed success response is returned as the stream type that carries it (D119), and the template is
     * told whether the item of an event or line is a model.
     *
     * @return whether the operation streams a binary response
     */
    @SuppressWarnings("unchecked")
    static boolean printStreamReturn(final CodegenOperation op, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return false;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return false;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            final String item = String.valueOf(d.get("streamItem"));
            d.put("streamIsModel", CLASS_NAME.matcher(item).matches() && !STREAM_ITEM_NON_MODELS.contains(item));
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
            op.returnType = op.returnBaseType + "<" + item + ">";
        }
        return stream.binary();
    }

    /** The list {@link #wrapperNames} was read from, compared by identity: upstream hands it over for every tag. */
    @Nullable private List<ModelMap> wrapperSource;

    private int wrapperSourceSize = -1;

    private Set<String> wrapperNames = Set.of();

    /** The names {@link #wrapperNamesOf} finds, read again only for another list or one that grew. */
    @SuppressWarnings("ReferenceEquality")
    private Set<String> wrapperNames(final List<ModelMap> allModels) {
        if (wrapperSource != allModels || wrapperSourceSize != allModels.size()) {
            wrapperNames = wrapperNamesOf(allModels);
            wrapperSource = allModels;
            wrapperSourceSize = allModels.size();
        }
        return wrapperNames;
    }

    /** The class names of the models that are written as a oneOf wrapper class. */
    private static Set<String> wrapperNamesOf(final List<ModelMap> allModels) {
        final Set<String> wrapperNames = new HashSet<>();
        for (final ModelMap modelMap : allModels) {
            final CodegenModel candidate = modelMap.getModel();
            final Object view = candidate == null ? null : candidate.vendorExtensions.get("decided");
            if (view instanceof io.github.mridang.codegen.generators.model.DecidedModel decidedModel
                    && decidedModel.exclusiveUnion()
                    && !decidedModel.aliasUnion()) {
                wrapperNames.add(modelMap.getModel().classname);
            }
        }
        return wrapperNames;
    }

    /**
     * A multi-2xx operation whose return type is a oneOf wrapper class builds each success row through
     * that wrapper, so the declared return type holds the wrapper and never a bare variant (TS2740).
     * Each row carries {@code wrapsReturn} and, when it wraps, {@code wrapClass}; the template reads them.
     */
    private static void markWrappedSuccessResponses(
            final List<CodegenOperation> ops, final Set<String> wrapperNames) {
        for (final CodegenOperation op : ops) {
            final Object marked = op.vendorExtensions.get("op");
            if (!(marked instanceof Map) || op.returnType == null) {
                continue;
            }
            final Object rows = ((Map<?, ?>) marked).get("successResponses");
            if (!(rows instanceof List)) {
                continue;
            }
            final boolean wraps = wrapperNames.contains(op.returnType);
            for (final Object row : (List<?>) rows) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> successRow = (Map<String, Object>) row;
                successRow.put("wrapsReturn", wraps);
                if (wraps) {
                    successRow.put("wrapClass", op.returnType);
                }
            }
        }
    }

    /**
     * Gives each row of a success union whose member is no model itself the expression that decodes it: a
     * list, a map, a scalar or a free-form value has no class to decode into, so it is read element by
     * element from its decided type.
     */
    static void printSuccessMemberDecoders(
            final List<CodegenOperation> ops, @Nullable final SharedModelGenerator.Result generated) {
        for (final CodegenOperation op : ops) {
            final Object marked = op.vendorExtensions.get("op");
            final Object rows = marked instanceof Map ? ((Map<?, ?>) marked).get("successResponses") : null;
            if (!(rows instanceof List) || generated == null) {
                continue;
            }
            for (final Object row : (List<?>) rows) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> successRow = (Map<String, Object>) row;
                final SuccessResponses.Member member = (SuccessResponses.Member) Objects.requireNonNull(successRow.get("member"));
                if (member.isModel()) {
                    successRow.put("decodeJson", "ObjectSerializer.deserialize(json, " + member.text() + ")!");
                    successRow.put("decodeValue", "ObjectSerializer.deserialize(value, " + member.text() + ")");
                    successRow.put("decodeWrappedValue", "ObjectSerializer.deserialize(value, " + member.text() + ")!");
                    continue;
                }
                final TypeNode node = member.node();
                successRow.put("decodeJson", memberDecoder(node, generated, member.text(), "json"));
                successRow.put("decodeValue", memberDecoder(node, generated, member.text(), "value"));
                successRow.put("decodeWrappedValue", memberDecoder(node, generated, member.text(), "value"));
            }
        }
    }

    private static String memberDecoder(
            @Nullable final TypeNode node,
            final SharedModelGenerator.Result generated,
            final String type,
            final String source) {
        if (node instanceof TypeNode.ListOf list) {
            final String array = "ObjectSerializer.deserializeArray(" + source + ", "
                    + elementDecoder(list.item(), generated) + ")";
            return type.startsWith("Set<") ? "new Set(" + array + ")" : array;
        }
        if (node instanceof TypeNode.MapOf mapOf && !mapOf.freeForm()) {
            return "ObjectSerializer.deserializeMap(" + source + ", "
                    + elementDecoder(mapOf.value(), generated) + ")";
        }
        if (node instanceof TypeNode.Scalar scalar && scalar.kind() == TypeNode.ScalarKind.BYTES) {
            return "ObjectSerializer.deserializeLeaf<Uint8Array>(" + source + ", 'byte')";
        }
        return source + " as " + type;
    }

    private static String elementDecoder(final TypeNode node, final SharedModelGenerator.Result generated) {
        if (node instanceof TypeNode.ListOf listOf) {
            return "(x: unknown) => ObjectSerializer.deserializeArray(x, "
                    + elementDecoder(listOf.item(), generated) + ")";
        }
        if (node instanceof TypeNode.MapOf mapOf) {
            return "(x: unknown) => ObjectSerializer.deserializeMap(x, "
                    + elementDecoder(mapOf.value(), generated) + ")";
        }
        final String text = generated.printOperationType(node, false).text();
        if (node instanceof TypeNode.Ref ref) {
            final DecidedModel model = generated.models().get(ref.target());
            return model != null && model.object() && !model.positional()
                    ? text
                    : "(x: unknown) => ObjectSerializer.deserialize(x, " + text + ")";
        }
        if (node instanceof TypeNode.Scalar scalar) {
            switch (scalar.kind()) {
                case STRING -> {
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<string>(x, 'string')";
                }
                case BOOL -> {
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<boolean>(x, 'boolean')";
                }
                case INT32 -> {
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'int32')";
                }
                case INT64 -> {
                    return scalar.origin() == TypeNode.Origin.UNFORMATTED_INTEGER
                            ? "(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'int64')"
                            : "(x: unknown) => ObjectSerializer.deserializeLeaf<bigint>(x, 'bigint')";
                }
                case FLOAT32, FLOAT64, NUMBER -> {
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'double')";
                }
                case DATE_TIME -> {
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<Date | null>(x, 'date')";
                }
                case BYTES -> {
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<Uint8Array>(x, 'byte')";
                }
                default -> {}
            }
        }
        return "(x: unknown) => x as " + text;
    }

    /**
     * A multipart operation with a file part takes that file as a {@code BodySource}, the type a
     * raw binary body takes, so the API file names {@code BodySource} in its request body union.
     *
     * @return whether the operation has a file part, typed as a {@code BodySource}
     */
    static boolean hasMultipartFileUpload(final CodegenOperation op) {
        if (!op.isMultipart || op.formParams == null) {
            return false;
        }
        return op.formParams.stream()
                .anyMatch(
                        p -> p.isFile
                                || p.isBinary
                                || (p.items != null && (p.items.isFile || p.items.isBinary)));
    }

    /** A paged operation returns a paginator of its items and cursor. */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        view.put("paginatorType", "Paginator<" + paged.itemType() + ", "
                + (paged.urlPaged() ? "never" : paged.cursorType()) + ">");
    }

    /**
     * The item model of a paged operation is named by its {@code Paginator} return type, which no
     * other signature of the operation needs to name, so it is imported here.
     */
    @SuppressWarnings("unchecked")
    private void addPagedItemImports(
            OperationsMap objs, List<Map<String, String>> imports) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        final List<CodegenOperation> ops =
                operations == null ? null : (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        final Set<String> present = new HashSet<>();
        for (final Map<String, String> imp : imports) {
            present.add(imp.get("className"));
        }
        for (final CodegenOperation op : ops) {
            final DecidedPagination paged = pagedBy(op);
            final String model = paged == null ? null : paged.itemModel();
            if (model != null && present.add(model)) {
                final Map<String, String> imp = new java.util.LinkedHashMap<>();
                imp.put("className", model);
                imp.put("classname", model);
                imports.add(imp);
            }
        }
    }

    /** Item types of a stream that are not generated model classes. */
    private static final Set<String> STREAM_ITEM_NON_MODELS =
            Set.of(
                    "Date", "Blob", "UUID", "URI", "Email", "Decimal", "Object", "Array",
                    "Record", "Map", "Set", "Uint8Array");

    /**
     * An operation with several 2xx schemas decodes the body into the variant
     * its status code names, so the API file needs each variant class as a
     * value; the signature names only the union alias.
     */
    @SuppressWarnings("unchecked")
    private static void addSuccessVariantImports(
            OperationsMap objs, List<Map<String, String>> imports) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        final List<CodegenOperation> ops =
                operations == null ? null : (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        final Set<String> present = new HashSet<>();
        for (final Map<String, String> imp : imports) {
            present.add(imp.get("className"));
        }
        for (final CodegenOperation op : ops) {
            final Object deco = op.vendorExtensions.get("op");
            if (!(deco instanceof Map)) {
                continue;
            }
            final Object variants = ((Map<String, Object>) deco).get("successVariants");
            if (!(variants instanceof List)) {
                continue;
            }
            for (final Object variant : (List<Object>) variants) {
                /* A member that is a list or a map is decoded into the models it names. */
                final Map<String, Object> member = (Map<String, Object>) variant;
                final List<Object> named = new ArrayList<>(
                        (Set<?>) Objects.requireNonNull(member.get("models")));
                if (Boolean.TRUE.equals(member.get("isModel"))) {
                    named.addFirst(member.get("returnType"));
                }
                for (final Object model : named) {
                    final String type = String.valueOf(model);
                    if (present.add(type)) {
                        final Map<String, String> imp = new java.util.LinkedHashMap<>();
                        imp.put("className", type);
                        imp.put("classname", type);
                        imports.add(imp);
                    }
                }
            }
        }
    }

    /**
     * Every identifier the API file's method signatures name: the words of
     * each operation's return type and of each request-wrapper field type.
     */
    @SuppressWarnings("unchecked")
    private static Set<String> namedInSignatures(OperationsMap objs) {
        final Set<String> named = new HashSet<>();
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null) {
            return named;
        }
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return named;
        }
        for (final CodegenOperation op : ops) {
            final List<String> types = new ArrayList<>();
            if (op.returnType != null) {
                types.add(op.returnType);
            }
            final Object deco = op.vendorExtensions.get("op");
            if (deco instanceof Map) {
                final Object fields = ((Map<String, Object>) deco).get("requestWrapperFields");
                if (fields instanceof List) {
                    for (final Object field : (List<Object>) fields) {
                        if (field instanceof Map && ((Map<String, Object>) field).get("type") != null) {
                            types.add(String.valueOf(((Map<String, Object>) field).get("type")));
                        }
                    }
                }
            }
            for (final String type : types) {
                final java.util.regex.Matcher m = WORD.matcher(type);
                while (m.find()) {
                    named.add(m.group());
                }
            }
        }
        return named;
    }

    /**
     * Whether any operation decodes a response or encodes a parameter through
     * ObjectSerializer: a response that is a list, a map, a model, an enum, bytes,
     * a decimal or a big integer, a response with several success statuses, a streamed
     * model, and every parameter sent as JSON content. A plain primitive response and
     * plain parameters never name ObjectSerializer, so the import is emitted only when
     * one of these is present.
     */
    @SuppressWarnings("unchecked")
    private static boolean usesObjectSerializer(OperationsMap objs) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null || operations.get("operation") == null) {
            return false;
        }
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            if (returnsSerialized(op) || Boolean.TRUE.equals(nodeOpFlag(op, "streamIsModel"))) {
                return true;
            }
            for (final List<CodegenParameter> params
                    : List.of(op.pathParams, op.queryParams, op.headerParams, op.cookieParams)) {
                for (final CodegenParameter p : params) {
                    if (p.getContent() != null && !p.getContent().isEmpty()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean returnsSerialized(CodegenOperation op) {
        if (op.returnType == null
                || Boolean.TRUE.equals(nodeOpFlag(op, "streamsBinary"))
                || Boolean.TRUE.equals(nodeOpFlag(op, "streamsSse"))
                || Boolean.TRUE.equals(nodeOpFlag(op, "streamsJsonLines"))) {
            return false;
        }
        if (Boolean.TRUE.equals(nodeOpFlag(op, "hasMultiple2xx"))
                || !op.returnTypeIsPrimitive
                || op.returnContainer != null) {
            return true;
        }
        final CodegenProperty leaf = op.returnProperty;
        return leaf != null
                && (leaf.isEnumRef
                        || leaf.isByteArray
                        || leaf.isBinary
                        || Boolean.TRUE.equals(leaf.vendorExtensions.get("isDecimalLeaf"))
                        || Boolean.TRUE.equals(leaf.vendorExtensions.get("isBigint")));
    }

    /** Puts the arguments of the request call that depend on the operation on it, as {@code nodeText}. */
    private void writeCallText(CodegenOperation op) {
        final Map<String, String> text = new HashMap<>();
        text.put("decoder", Boolean.TRUE.equals(nodeOpFlag(op, "hasMultiple2xx")) ? "" : responseDecoder(op) + ",");
        text.put("security", securityArgument(op));
        text.put("binaryBody", Boolean.toString(op.bodyParam != null && op.bodyParam.isBinary));
        text.put("responseKind", responseKind(op));
        writeSignatureText(op, text);
        writeRequestText(op, text);
        op.vendorExtensions.put("nodeText", text);
        for (final List<CodegenParameter> params : List.of(op.pathParams, op.queryParams, op.headerParams,
                op.cookieParams, op.formParams)) {
            params.forEach(parameter -> parameter.vendorExtensions.put("nodeText", requestValues(parameter)));
        }
    }

    /** The parameter list of the operation's methods, and the argument lists of the calls between them. */
    static void writeSignatureText(CodegenOperation op, Map<String, String> text) {
        final Object declared = nodeOpFlag(op, "requestWrapperFields");
        final Object pagination = nodeOpFlag(op, "pagination");
        final Object named = pagination instanceof Map ? ((Map<?, ?>) pagination).get("requestParamName") : null;
        final String cursorOption = named == null ? "" : named.toString();
        final List<String> signature = new ArrayList<>();
        final List<String> args = new ArrayList<>();
        final List<String> cursor = new ArrayList<>();
        final List<String> offset = new ArrayList<>();
        final List<String> pageNumber = new ArrayList<>();
        final List<String> page = new ArrayList<>();
        for (final Object entry : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> field = (Map<?, ?>) entry;
            final String name = String.valueOf(field.get("name"));
            signature.add(name + (Boolean.TRUE.equals(field.get("optional")) ? "?" : "") + ": " + field.get("type"));
            args.add(name);
            final boolean options = Boolean.TRUE.equals(field.get("isOptions"));
            final String spread = "{ ...options, " + cursorOption + ": ";
            cursor.add(options ? spread + "cursor }" : pageArgument(name, "cursor", cursorOption));
            offset.add(options ? spread + "offset }" : pageArgument(name, "offset", cursorOption));
            pageNumber.add(options ? spread + "pageNumber }" : pageArgument(name, "pageNumber", cursorOption));
            page.add("requestOptions".equals(name) ? "BaseApi.followPage(requestOptions, pageUrl)" : name);
        }
        text.put("signature", String.join(", ", signature));
        text.put("signatureLead", signature.stream().map(part -> part + ", ").collect(Collectors.joining()));
        text.put("args", String.join(", ", args));
        text.put("argsLead", args.stream().map(part -> part + ", ").collect(Collectors.joining()));
        text.put("argsCursor", String.join(", ", cursor));
        text.put("argsOffset", String.join(", ", offset));
        text.put("argsPageNumber", String.join(", ", pageNumber));
        text.put("argsPage", String.join(", ", page));
        text.put("result", op.returnType == null || op.returnType.isEmpty() ? "void" : op.returnType);
    }

    /**
     * One argument of a page request: the per-call options lose their {@code requestUrl} after the first
     * page, which is the one that asks for the value the caller gave; any other argument is repeated.
     */
    private static String pageArgument(String name, String value, String cursorOption) {
        return "requestOptions".equals(name)
                ? "BaseApi.pageOptions(requestOptions, " + value + " === (options?." + cursorOption + " ?? undefined))"
                : name;
    }

    /** The arguments of the request call that follow from the body and the declared error responses. */
    void writeRequestText(CodegenOperation op, Map<String, String> text) {
        final boolean form = op.getHasFormParams();
        final boolean selector = OptionalBlock.isSet(nodeOpFlag(op, "hasContentTypeSelector"));
        final Object consumes = nodeOpFlag(op, "effectiveConsumes");
        final String first = "'" + (consumes == null ? "" : consumes.toString()) + "'";
        text.put("contentType", selector ? "requestContentType ?? " + first : first);
        final CodegenParameter body = form ? null : op.bodyParam;
        text.put("bodyArgument", form ? (selector ? "requestBody" : "formBody")
                : body == null ? "null" : orderedBodyArgument(body));
        final Object members = nodeOpFlag(op, "successResponses");
        for (final Object entry : members instanceof List ? (List<?>) members : List.of()) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> member = (Map<String, Object>) entry;
            writeMemberText(member);
        }
    }

    /**
     * The body argument of the request call: the ordered multipart parts (D287) built from the body's positional table,
     * or the body parameter itself.
     */
    static String orderedBodyArgument(CodegenParameter body) {
        if (!PositionalParts.isOrdered(body)) {
            return body.paramName;
        }
        final List<String> prefix = new ArrayList<>();
        for (Map<String, Object> described : PositionalParts.prefixOf(body)) {
            prefix.add(partEncodingExpression(described));
        }
        final Map<String, Object> later = PositionalParts.itemOf(body);
        return "ValueSerializer.orderedParts(" + body.paramName + ", [" + String.join(", ", prefix) + "], "
                + (later == null ? "null" : partEncodingExpression(later)) + ")";
    }

    /** The object literal of one described part encoding, with its literals escaped. */
    private static String partEncodingExpression(Map<String, Object> described) {
        final Object contentType = described.get("contentType");
        final String type = contentType == null ? "null" : "'" + NodeModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "'";
        final List<String> pairs = new ArrayList<>();
        if (described.get("headers") instanceof List) {
            for (Object row : (List<?>) described.get("headers")) {
                final Map<?, ?> header = (Map<?, ?>) row;
                pairs.add("['" + NodeModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "', '"
                        + NodeModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "']");
            }
        }
        final String nested = described.get(PositionalParts.NESTED) == null ? ""
                : ", nested: " + nestedExpression(described.get(PositionalParts.NESTED));
        return "{ contentType: " + type + ", headers: [" + String.join(", ", pairs) + "]" + nested + " }";
    }

    /**
     * The TypeScript expression of a described nested encoding (OpenAPI 3.2, #69): its named properties, its leading
     * and later positions.
     *
     * @param nested the described nested encoding
     * @return the {@code ValueSerializer.nestedEncoding} call
     */
    public static String nestedExpression(final Object nested) {
        final Map<?, ?> described = (Map<?, ?>) nested;
        final List<String> named = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                named.add("'" + NodeModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "': "
                        + partEncodingExpression(asStringMap(entry.getValue())));
            }
        }
        final List<String> prefix = new ArrayList<>();
        if (described.get(PositionalParts.NESTED_PREFIX) instanceof List) {
            for (Object position : (List<?>) described.get(PositionalParts.NESTED_PREFIX)) {
                prefix.add(partEncodingExpression(asStringMap(position)));
            }
        }
        final Object item = described.get(PositionalParts.NESTED_ITEM);
        return "ValueSerializer.nestedEncoding({ " + String.join(", ", named) + " }, [" + String.join(", ", prefix)
                + "], " + (item == null ? "null" : partEncodingExpression(asStringMap(item))) + ")";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asStringMap(final Object value) {
        return value instanceof Map ? (Map<String, Object>) value : Map.of();
    }

    /** The condition and the two decoding expressions of one of several success responses. */
    static void writeMemberText(Map<String, Object> member) {
        member.put("nodeCondition", OptionalBlock.isSet(member.get("isRange"))
                ? "statusCode >= 200 && statusCode < 300" : "statusCode === " + member.get("statusCode"));
        final boolean wraps = OptionalBlock.isSet(member.get("wrapsReturn"));
        final String open = wraps ? "new " + member.get("wrapClass") + "(" : "";
        final String close = wraps ? ")" : "";
        member.put("nodeFromJson", open + orEmpty(member.get("decodeJson")) + close);
        member.put("nodeFromValue", open + orEmpty(member.get(wraps ? "decodeWrappedValue" : "decodeValue")) + close);
    }

    private static String orEmpty(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }



    /** How a parameter's value is written into each part of a request, by the name a template prints. */
    static Map<String, String> requestValues(CodegenParameter parameter) {
        final DecidedParameter decided = Objects.requireNonNull(
                (DecidedParameter) parameter.vendorExtensions.get("decided"), "the parameter is decided");
        final String local = "options." + parameter.paramName;
        final boolean content = decided.queryContent();
        final Map<String, String> text = new HashMap<>();
        if (parameter.isPathParam) {
            final String styled = styledValue(parameter, parameter.paramName, "path", "null") + " as string";
            text.put("path", content
                    ? "ValueSerializer.encodePathSegment(ObjectSerializer.serialize(" + parameter.paramName + "))"
                    : decided.pathAllowReserved() ? "ValueSerializer.allowReservedInPath(" + styled + ")" : styled);
        }
        if (parameter.isQueryParam) {
            final String joining = parameter.collectionFormat == null || parameter.collectionFormat.isEmpty()
                    ? "null" : "'" + parameter.collectionFormat + "'";
            text.put("query", "ValueSerializer.maybeAllowReserved(" + styledValue(parameter, local, "query", joining)
                    + ", " + decided.allowReserved() + ")");
        }
        if (parameter.isHeaderParam) {
            text.put("header", content ? "ObjectSerializer.serialize(" + local + ")"
                    : styledValue(parameter, local, "header", "null") + " as string");
        }
        if (parameter.isCookieParam) {
            text.put("cookiePairs", dateAware(parameter, local));
            text.put("cookie", content
                    ? "ValueSerializer.encodeCookieComponent(ObjectSerializer.serialize(" + local + "))"
                    : "`${ " + styledValue(parameter, local, "cookie", "null") + " }`");
        }
        if (parameter.isFormParam) {
            text.put("form", formValue(parameter, decided, local));
        }
        return text;
    }

    private static String formValue(CodegenParameter parameter, DecidedParameter decided, String local) {
        if (decided.formStyled()) {
            return "ValueSerializer.maybeAllowReserved(" + styledValue(parameter, local, "query", "null") + ", "
                    + decided.formAllowReserved() + ")";
        }
        String value = dateAware(parameter, local);
        if (decided.formAllowReserved()) {
            value = "ValueSerializer.maybeAllowReserved(ValueSerializer.serializeStyled('" + wireLiteral(parameter)
                    + "', " + value + ", 'form', '" + decided.schemaTag() + "', null, 'form', true), true)";
        }
        if (!decided.partEncoded()) {
            return value;
        }
        final Object contentType = decided.partContentType();
        final List<String> headers = new ArrayList<>();
        final Object declared = decided.partHeaders();
        for (final Object header : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> entry = (Map<?, ?>) header;
            headers.add("['" + entry.get("name") + "', '" + entry.get("value") + "']");
        }
        final DecidedParameter typeOption = decided.partTypeOption();
        final String type = typeOption != null ? partTypeExpression(parameter, decided, typeOption)
                : contentType == null || "".equals(contentType) ? "null" : "'" + contentType + "'";
        final String headerList = "[" + String.join(", ", headers) + "]";
        final List<DecidedParameter.PartHeaderOption> supplied = decided.partHeaderOptions();
        final String headerArg = supplied.isEmpty() ? headerList
                : partHeadersExpression(parameter, headerList, supplied);
        final Object nested = decided.partNested();
        final String nestedArg = nested == null ? "" : ", " + nestedExpression(nested);
        return "ValueSerializer.encodedPart(" + value + ", " + type + ", " + headerArg + nestedArg + ")";
    }

    /**
     * The content type of a part (D297): the type the caller picks among those its encoding lists, or the SDK's
     * default when none is picked.
     */
    private static String partTypeExpression(CodegenParameter parameter, DecidedParameter decided,
            DecidedParameter typeOption) {
        final StringBuilder allowed = new StringBuilder();
        for (final String type : decided.partChoices()) {
            allowed.append(allowed.length() == 0 ? "" : ", ").append('\'').append(type).append('\'');
        }
        return "ValueSerializer.partContentType('" + wireLiteral(parameter) + "', options."
                + typeOption.getterName() + ", [" + allowed + "])";
    }

    /** The headers of a part (D298): those the document fixes, then the value of each one the caller supplies. */
    private static String partHeadersExpression(CodegenParameter parameter, String fixed,
            List<DecidedParameter.PartHeaderOption> supplied) {
        final StringBuilder out = new StringBuilder("ValueSerializer.partHeaders('").append(wireLiteral(parameter))
                .append("', ").append(fixed);
        for (final DecidedParameter.PartHeaderOption header : supplied) {
            out.append(", ['").append(header.name()).append("', options.")
                    .append(header.option().getterName()).append(']');
        }
        return out.append(')').toString();
    }

    private static String styledValue(CodegenParameter parameter, String value, String location, String joining) {
        return "ValueSerializer.serializeStyled('" + wireLiteral(parameter) + "', " + dateAware(parameter, value)
                + ", '" + location + "', '" + DecidedParameter.schemaTagOf(parameter) + "', " + joining + ", '"
                + (parameter.style == null ? "" : parameter.style) + "', " + parameter.isExplode + ")";
    }

    /** A full date is cut to its date part before it is written, in the value or in its items. */
    private static String dateAware(CodegenParameter parameter, String value) {
        if (parameter.isDate) {
            return "ValueSerializer.stringifyDate(" + value + ")";
        }
        return parameter.items != null && parameter.items.isDate
                ? "ValueSerializer.stringifyDates(" + value + ")" : value;
    }

    private static String wireLiteral(CodegenParameter parameter) {
        final Object literal = parameter.vendorExtensions.get("wireLiteral");
        return literal == null ? "" : literal.toString();
    }

    /** The function that decodes the body of the single success response, or {@code null}. */
    static String responseDecoder(CodegenOperation op) {
        if (op.returnType == null || op.returnType.isEmpty()) {
            return "null";
        }
        final CodegenProperty property = op.returnProperty;
        final String items = property == null || property.items == null ? "" : elementArgument(property.items);
        final StringBuilder out = new StringBuilder();
        if (op.isArray && property != null) {
            final String array = "ObjectSerializer.deserializeArray(json, " + items + ")";
            out.append("(json: unknown) => ").append(property.getUniqueItems() ? "new Set(" + array + ")" : array);
        }
        if (op.isMap) {
            out.append("(json: unknown) => ObjectSerializer.deserializeMap(json, ").append(items).append(')');
        }
        if (op.isArray || op.isMap || property == null) {
            return out.toString();
        }
        final String asEnum = "(json: unknown) => ObjectSerializer.deserializeEnum<" + op.returnType + ">(json, "
                + op.returnType + " as unknown as Record<string, unknown>)";
        if (!op.returnTypeIsPrimitive) {
            return property.isEnumRef ? asEnum
                    : "(json: unknown) => ObjectSerializer.deserialize(json, " + op.returnBaseType + ")!";
        }
        if (property.isByteArray) {
            return property.isBinary ? "(json: unknown) => ObjectSerializer.toBinary(json)"
                    : "(json: unknown) => ObjectSerializer.decodeBase64(json as string)";
        }
        if (property.isEnumRef) {
            return asEnum;
        }
        final boolean decimal = flagged(property, "isDecimalLeaf");
        final boolean bigint = flagged(property, "isBigint");
        if (decimal) {
            out.append("(json: unknown) => ObjectSerializer.deserializeDecimal(json, ")
                    .append(flagged(property, "isStringDecimalLeaf")).append(")!");
        }
        if (bigint) {
            out.append("(json: unknown) => ObjectSerializer.deserializeLeaf<bigint>(json, 'bigint')");
        } else if (!decimal) {
            out.append("(json: unknown) => json as ").append(op.returnType);
        }
        return out.toString();
    }

    /**
     * The function that decodes one element of a list or map, however deeply nested. An enum or a date is
     * recognised before a model, so neither is mistaken for a model class.
     */
    static String elementArgument(CodegenProperty element) {
        return elementFunction(element);
    }

    private static String elementFunction(CodegenProperty element) {
        final String items = element.items == null ? "" : elementArgument(element.items);
        final StringBuilder out = new StringBuilder();
        if (element.isArray) {
            out.append("(x: unknown) => ObjectSerializer.deserializeArray(x, ").append(items).append(')');
        }
        if (element.isMap) {
            out.append("(x: unknown) => ObjectSerializer.deserializeMap(x, ").append(items).append(')');
        }
        if (element.isArray || element.isMap) {
            return out.toString();
        }
        final String nullable = element.isNullable ? ", true" : "";
        if (flagged(element, "isDecimalLeaf")) {
            return "(x: unknown) => ObjectSerializer.deserializeDecimal(x, " + flagged(element, "isStringDecimalLeaf")
                    + nullable + ")";
        }
        if (element.isEnum) {
            out.append("(x: unknown) => x as ").append(element.dataType);
        }
        if (element.isEnumRef) {
            out.append(String.format(Locale.ROOT,
                    "(x: unknown) => ObjectSerializer.deserializeEnum<%1$s>(x, %1$s as unknown as Record<string, unknown>)",
                    element.dataType));
        }
        if (element.isEnum || element.isEnumRef) {
            return out.toString();
        }
        if (element.isByteArray) {
            return leafArgument("Uint8Array", "byte", nullable);
        }
        if (element.isDateTime) {
            out.append(leafArgument("Date | null", "date", ""));
        }
        if (element.isDate) {
            out.append(leafArgument("string | null", "plainDate", ""));
        }
        if (element.isDateTime || element.isDate) {
            return out.toString();
        }
        if (!element.isPrimitiveType) {
            return element.complexType == null ? "" : element.complexType;
        }
        if (element.isInteger) {
            return leafArgument("number", "int32", nullable);
        }
        if (element.isLong) {
            return flagged(element, "isBigint") ? leafArgument("bigint", "bigint", nullable)
                    : leafArgument("number", "int64", nullable);
        }
        if (element.isBoolean) {
            return leafArgument("boolean", "boolean", nullable);
        }
        if (element.isDouble || element.isFloat) {
            return (element.isDouble ? leafArgument("number", "double", nullable) : "")
                    + (element.isFloat ? leafArgument("number", "double", nullable) : "");
        }
        if (element.isString) {
            return leafArgument("string", "string", nullable);
        }
        return "(x: unknown) => x as " + element.dataType;
    }

    private static String leafArgument(String type, String kind, String nullable) {
        return "(x: unknown) => ObjectSerializer.deserializeLeaf<" + type + ">(x, '" + kind + "'" + nullable + ")";
    }

    private static boolean flagged(CodegenProperty property, String key) {
        return Boolean.TRUE.equals(property.vendorExtensions.get(key));
    }

    /** The authentication an operation's request is sent with. */
    static String securityArgument(CodegenOperation op) {
        if (!Boolean.TRUE.equals(nodeOpFlag(op, "hasSecuritySchemes"))) {
            return Boolean.TRUE.equals(nodeOpFlag(op, "securityNone")) ? "NO_AUTH" : "undefined";
        }
        if (!Boolean.TRUE.equals(nodeOpFlag(op, "hasAllOfGroup"))) {
            return "this.resolveSchemeAuth([" + schemeIdList(nodeOpFlag(op, "securitySchemeOrder")) + "]"
                    + scopesArgument(nodeOpFlag(op, "scopedCalls")) + ")";
        }
        final List<String> alternatives = new ArrayList<>();
        final Object declared = nodeOpFlag(op, "securityAlternatives");
        for (final Object alternative : declared instanceof List ? (List<?>) declared : List.of()) {
            alternatives.add("[" + schemeIdList(((Map<?, ?>) alternative).get("schemeIds")) + "]");
        }
        return "this.resolveRequirementAuth([" + String.join(", ", alternatives) + "]"
                + scopesArgument(nodeOpFlag(op, "scopedCalls")) + ")";
    }

    /** The argument that hands the operation's OAuth scopes to the lookup, or nothing. */
    static String scopesArgument(@Nullable Object scopedCalls) {
        final List<String> schemes = new ArrayList<>();
        for (final Object call : scopedCalls instanceof List ? (List<?>) scopedCalls : List.of()) {
            for (final Object item : (List<?>) Objects.requireNonNull(((Map<?, ?>) call).get("schemes"))) {
                final Map<?, ?> scheme = (Map<?, ?>) item;
                final List<String> scopes = new ArrayList<>();
                for (final Object scope : (List<?>) Objects.requireNonNull(scheme.get("scopes"))) {
                    scopes.add('"' + String.valueOf(((Map<?, ?>) scope).get("literal")) + '"');
                }
                schemes.add('"' + String.valueOf(scheme.get("schemeLiteral")) + "\": ["
                        + String.join(", ", scopes) + "]");
            }
        }
        return schemes.isEmpty() ? "" : ", { " + String.join(", ", schemes) + " }";
    }

    private static String schemeIdList(@Nullable Object schemes) {
        final List<String> ids = new ArrayList<>();
        for (final Object scheme : schemes instanceof List ? (List<?>) schemes : List.of()) {
            ids.add("'" + ((Map<?, ?>) scheme).get("schemeId") + "'");
        }
        return String.join(", ", ids);
    }

    /** How the transport reads the body of the success response: as bytes, as text or as a model. */
    static String responseKind(CodegenOperation op) {
        if (op.returnType == null || op.returnType.isEmpty()) {
            return "undefined";
        }
        if (op.vendorExtensions.containsKey(MultipleSuccessResponsesRule.X_SUCCESS_RESPONSES)) {
            return "'union'";
        }
        final CodegenProperty property = op.returnProperty;
        if (property == null) {
            return "'model'";
        }
        if (property.isBinary || property.isFile) {
            return "'binary'";
        }
        if (property.isByteArray) {
            return "'byte'";
        }
        if (!property.isString || property.isEnumRef) {
            return "'model'";
        }
        return "'string'";
    }

    @Nullable
    private static Object nodeOpFlag(CodegenOperation op, String key) {
        final Object marked = op.vendorExtensions.get("op");
        return marked instanceof Map ? ((Map<?, ?>) marked).get(key) : null;
    }

    /**
     * Whether any operation serializes a parameter through ValueSerializer:
     * every path, header and cookie parameter does, and so does every query
     * parameter except one sent as JSON content, and so does a form field that
     * is a date, allows reserved characters, is styled (D165) or carries a part
     * encoding (D166).
     */
    @SuppressWarnings("unchecked")
    private static boolean usesValueSerializer(OperationsMap objs) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null || operations.get("operation") == null) {
            return false;
        }
        for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
            if (!op.pathParams.isEmpty() || !op.headerParams.isEmpty() || !op.cookieParams.isEmpty()) {
                return true;
            }
            for (final CodegenParameter p : op.queryParams) {
                if (p.getContent() == null || p.getContent().isEmpty()) {
                    return true;
                }
            }
            for (final CodegenParameter p : op.formParams) {
                if (p.isDate
                        || (p.items != null && p.items.isDate)
                        || Boolean.TRUE.equals(p.vendorExtensions.get("allowReserved"))
                        || Boolean.TRUE.equals(p.vendorExtensions.get("formStyled"))
                        || Boolean.TRUE.equals(p.vendorExtensions.get("partEncoded"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Computes the ordered list of an operation's parameters and stamps it onto
     * {@code op.vendorExtensions["op"]} for the api template.
     *
     * <p>Each operation method takes flat positional parameters in the structural
     * order of {@code signatureArgs} (path params, then body, then {@code server},
     * then the synthetic {@code options} object, then the per-call
     * {@code requestOptions}), e.g. {@code getExternalPetInfo(petId, server?)}. The api template renders that
     * parameter list — and the delegating call — from the field list below.
     *
     * <p>Populated key (under the {@code op} decorator namespace):
     * <ul>
     *   <li>{@code requestWrapperFields} — ordered list of maps, each with
     *       {@code name}, {@code type}, {@code optional} (boolean), and the
     *       Mustache-handled {@code -last}, used to render both the parameter
     *       list and the delegating call</li>
     * </ul>
     */
    @SuppressWarnings("unchecked")
    void populateRequestWrapper(CodegenOperation op) {
        if (op == null) {
            return;
        }
        final Object opDecoObj = op.vendorExtensions.get("op");
        if (!(opDecoObj instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) opDecoObj;

        final String pascal = decidedOperation(op).typeStem();
        final String optionsClassName = pascal + "Options";
        final String serverClassName = pascal + "Server";

        final List<Map<String, Object>> fields = new ArrayList<>();

        if (op.pathParams != null) {
            for (final CodegenParameter p : op.pathParams) {
                fields.add(wrapperField(p.paramName, nullableType(dateInputType(p, p.dataType), p.isNullable), false));
            }
        }
        if (op.bodyParam != null) {
            // Request bodies are routinely supplied as plain object literals; a
            // bare class type would force callers to instantiate every nested
            // model just to satisfy structural typing. DeepInput<T> accepts both
            // a plain (deeply-partial, method-free) literal and a real instance.
            fields.add(
                    wrapperField(
                            op.bodyParam.paramName,
                            nullableType(
                                    deepInputType(op.bodyParam), op.bodyParam.isNullable),
                            !op.bodyParam.required));
        }
        final boolean hasQuery = op.queryParams != null && !op.queryParams.isEmpty();
        final boolean hasHeader = op.headerParams != null && !op.headerParams.isEmpty();
        final boolean hasForm = op.formParams != null && !op.formParams.isEmpty();
        final boolean hasCookie = op.cookieParams != null && !op.cookieParams.isEmpty();
        /* Order: the path and required parameters first, then the optional
         * ones (requiredFirst, shared with every language), so a required
         * argument never follows an optional one. Security adds
         * no argument: an operation uses the credential of the scheme its spec
         * names, so there is no per-call authenticator to pass (F857). */
        final boolean optionsParamRequired = Boolean.TRUE.equals(d.get("optionsParamRequired"));
        final boolean hasOptions = hasQuery || hasHeader || hasForm || hasCookie;
        if (op.servers != null && !op.servers.isEmpty()) {
            fields.add(wrapperField("server", serverClassName, true));
        }
        if (hasOptions) {
            final Map<String, Object> optionsField =
                    wrapperField("options", optionsClassName, !optionsParamRequired);
            optionsField.put("isOptions", true);
            fields.add(optionsField);
        }
        final List<Map<String, Object>> ordered =
                SharedOperationGenerator.requiredFirst(fields, field -> Boolean.TRUE.equals(field.get("optional")));
        fields.clear();
        fields.addAll(ordered);

        // Optional request content-type selector. An operation that declares
        // MULTIPLE request content-types (e.g. setPetAvatar: image/jpeg,
        // image/png, application/json) otherwise collapses to the first
        // declared type (effectiveConsumes) with no way to reach the others.
        // Expose an OPTIONAL trailing `requestContentType` parameter, typed as a
        // union literal of the declared content-types, so the caller can pick
        // among them. When omitted it defaults to the first declared type, so
        // every existing positional call site keeps compiling unchanged.
        // The parameter only changes the outgoing Content-Type header; for
        // content-types whose body type differs from the operation's body
        // param (e.g. setPetAvatar's application/json envelope) the caller is
        // responsible for supplying a body the server accepts.
        final List<String> declaredConsumes = declaredConsumes(op);
        if (offersRequestContentTypeSelector(op)) {
            final StringBuilder union = new StringBuilder();
            final List<Map<String, Object>> consumeOptions = new ArrayList<>();
            for (int i = 0; i < declaredConsumes.size(); i++) {
                final String mediaType = declaredConsumes.get(i);
                if (i > 0) {
                    union.append(" | ");
                }
                union.append('\'').append(mediaType).append('\'');
                final Map<String, Object> co = new HashMap<>();
                co.put("mediaType", mediaType);
                co.put("mediaTypeDoc", blockCommentSafe(mediaType));
                consumeOptions.add(co);
            }
            /* A media range (D216) admits any concrete type within it, so the
             * selector is then a plain string. */
            final boolean anyRange = declaredConsumes.stream().anyMatch(AbstractBetterCodegen::isMediaRange);
            fields.add(wrapperField("requestContentType", anyRange ? "string" : union.toString(), true));
            d.put("hasContentTypeSelector", true);
            d.put("contentTypeOptions", consumeOptions);
        } else {
            d.put("hasContentTypeSelector", false);
        }

        /* The trailing per-call cancellation handle: always last. A stream
         * operation takes StreamOptions, which includes the per-call options. */
        if (Boolean.TRUE.equals(d.get("streamOnly"))) {
            fields.add(wrapperField("streamOptions", "StreamOptions", true));
        } else {
            fields.add(wrapperField("requestOptions", "RequestOptions", true));
        }

        d.put("requestWrapperFields", fields);
    }

    /**
     * Returns the operation's declared request content-types in declaration
     * order, de-duplicated. Reads {@code op.consumes} (a list of maps keyed by
     * {@code mediaType}), which mirrors the spec's {@code requestBody.content}
     * media-type keys. Returns an empty list when the operation declares no
     * request body content-types.
     */
    private static List<String> declaredConsumes(CodegenOperation op) {
        final List<String> out = new ArrayList<>();
        if (op.consumes == null) {
            return out;
        }
        for (final Map<String, String> consume : op.consumes) {
            if (consume == null) {
                continue;
            }
            final String mediaType = consume.get("mediaType");
            if (mediaType != null && !mediaType.isEmpty() && !out.contains(mediaType)) {
                out.add(mediaType);
            }
        }
        return out;
    }

    /**
     * Returns the input type of a parameter. A binary upload (a file or binary
     * parameter, or an array of them) is a {@code BodySource}, the type a raw binary
     * request body takes, so every file input is one type and is streamed, never read
     * whole into memory. Plain bytes are wrapped with {@code BodySource.of}.
     */
    static String uploadType(CodegenParameter p) {
        final boolean upload =
                p.isFile
                        || p.isBinary
                        || (p.items != null && (p.items.isFile || p.items.isBinary));
        if (upload && p.dataType != null) {
            return BYTES_TYPE.matcher(p.dataType).replaceAll("BodySource");
        }
        return dateInputType(p, p.dataType);
    }

    /**
     * The type of a parameter value a caller passes: a {@code format: date}
     * parameter (or an array of them) is a {@code YYYY-MM-DD} string and also
     * accepts a {@code Date}, whose UTC date is sent.
     */
    static String dateInputType(CodegenParameter p, String type) {
        if (p.isDate) {
            return "string".equals(type) ? "string | Date" : type;
        }
        if (p.isArray && p.items != null && p.items.isDate) {
            return type.replace("<string>", "<string | Date>");
        }
        return type;
    }

    private static String nullableType(String dataType, boolean isNullable) {
        return isNullable ? dataType + " | null" : dataType;
    }

    /**
     * Returns the request-input type for a body parameter: the declared type
     * wrapped in {@code DeepInput<...>} when it (or its array element) references
     * a generated model, so plain object literals are accepted. Primitive and
     * primitive-array bodies are returned unchanged — there is no class to relax.
     */
    private String deepInputType(CodegenParameter body) {
        if ("BodySource".equals(body.dataType)) {
            return body.dataType;
        }
        final boolean elementIsModel =
                body.items != null
                        && !body.items.isPrimitiveType
                        && body.items.complexType != null
                        && !body.items.isEnum
                        && !isEnumModel(body.items.complexType);
        final boolean isModel =
                !body.isPrimitiveType
                        && !body.isArray
                        && body.baseType != null
                        && !languageSpecificPrimitives.contains(body.baseType)
                        && !body.isEnum
                        && !isEnumModel(body.baseType);
        if (isModel || elementIsModel) {
            return "DeepInput<" + body.dataType + ">";
        }
        return body.dataType;
    }

    private static Map<String, Object> wrapperField(
            String name, String type, boolean optional) {
        final Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("type", type);
        m.put("optional", optional);
        return m;
    }

    /**
     * Registers the bearer and API-key authenticator tests, each only when the
     * spec's security schemes produce that authenticator. Registered here, not
     * in processOpts: the scheme flags are only set once the spec is parsed.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                            "test/bearer-authenticator.test.mustache",
                            "test",
                            "bearer-authenticator.test.ts");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                            "test/api-key-authenticator.test.mustache",
                            "test",
                            "api-key-authenticator.test.ts");
        });});
        filePlan.when(FileCondition.TESTS, () -> {filePlan.when(FileCondition.ANY_SCHEME, () -> {
            filePlan.add(
                            "test/scheme-authenticators.test.mustache",
                            "test",
                            "scheme-authenticators.test.ts");
        });});
    }

    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.BASIC, "test/basic-authenticator.test.mustache", "test", "basic-authenticator.test.ts");
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/oauth2-token-manager.test.mustache", "test", "oauth2-token-manager.test.ts");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/oauth2-auth-code-authenticator.test.mustache", "test", "oauth2-authorization-code-authenticator.test.ts");
            filePlan.add(FileCondition.IMPLICIT, "test/oauth2-implicit-authenticator.test.mustache", "test", "oauth2-implicit-authenticator.test.ts");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/oauth2-client-credentials-authenticator.test.mustache", "test", "oauth2-client-credentials-authenticator.test.ts");
            filePlan.add(FileCondition.PASSWORD, "test/oauth2-password-authenticator.test.mustache", "test", "oauth2-password-authenticator.test.ts");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/openid-connect-authenticator.test.mustache", "test", "openid-connect-authenticator.test.ts");
        });
    }

    private static Map<String, String> imp(String className, String path) {
        final Map<String, String> importMap = new HashMap<>();
        importMap.put("className", className);
        importMap.put("path", path);
        return importMap;
    }

    @Override
    protected String getAuthDir() {
        return "src/auth";
    }

    @Override
    protected String getOAuthDir() {
        return "src/auth/oauth";
    }

    @Override
    protected String toAuthFilename(String stem) {
        return stem.replace('_', '-') + ".ts";
    }

    /**
     * Renders a per-scheme authenticator TypeScript source file using
     * the scheme_authenticator.mustache template.
     */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        final Map<String, String> envNames = envNamesByField(ctx);
        if (spec.isPrimary()) {
            recordSchemeAuthenticator(spec, String.valueOf(ctx.get("className")), envNames);
        }
        final List<Map<String, String>> imports = new ArrayList<>(buildNodeImports(spec));
        final boolean credentialed = hasEnvCredentials(spec);
        if (credentialed) {
            imports.add(spec.isOAuth()
                    ? imp("resolveOAuthCredential", "../credentials")
                    : imp("resolveCredential", "./credentials"));
        }
        ctx.put("imports", imports);
        final List<Map<String, String>> constructorParams = new ArrayList<>();
        boolean secretParameter = false;
        for (final String name : spec.paramNames()) {
            final Map<String, String> param = new HashMap<>();
            param.put("name", name);
            param.put("type", "string");
            // A static credential falls back to the environment, so it may be omitted.
            if (credentialed && !"host".equals(name)) {
                param.put("optional", "true");
                if ("token".equals(name) || "apiKey".equals(name)) {
                    param.put("type", "string | CredentialProvider");
                }
            }
            if ((spec.kind() == SchemeKind.BASIC || spec.kind() == SchemeKind.BEARER || spec.kind() == SchemeKind.API_KEY)
                    && ("password".equals(name) || "token".equals(name) || "apiKey".equals(name))) {
                // The credential may also be given as the secret type (D288).
                param.put("type", LEADING_STRING.matcher(param.get("type"))
                        .replaceFirst("string | " + SensitiveValues.TYPE_NAME));
                secretParameter = true;
            }
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", buildNodeSuperArgs(spec, envNames));
        recordOAuth2MetadataUrl(ctx, spec.isPrimary(), NodeModelDescriptor.DESCRIPTOR::stringLiteral,
                c -> Map.of("className", c.get("className")));
        recordRevocationUrl(ctx, spec.isPrimary(), NodeModelDescriptor.DESCRIPTOR::stringLiteral,
                c -> Map.of("className", c.get("className"), "argumentsText", spec.paramNames().stream()
                        .map(name -> "host".equals(name) ? "'https://api.example.com'" : "'id'")
                        .collect(Collectors.joining(", "))));
        if (spec.isPrimary()) {
            recordDeviceAuthorizationScheme(spec, String.valueOf(ctx.get("className")));
        }
        final List<Map<String, String>> typeImports = new ArrayList<>();
        if (spec.kind() == SchemeKind.BEARER || spec.kind() == SchemeKind.API_KEY) {
            typeImports.add(imp("CredentialProvider", "./credentials"));
        }
        if (secretParameter) {
            typeImports.add(imp(SensitiveValues.TYPE_NAME, "../secret-string"));
        }
        if (!typeImports.isEmpty()) {
            ctx.put("typeImports", typeImports);
        }
        NodeSupportBlocks.schemeAuthenticator(ctx);
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /** The per-scheme authenticators of a device authorization flow, for the test template (D191). */
    private final List<Map<String, Object>> deviceAuthorizationSchemes = new ArrayList<>();

    /**
     * Lists a device authorization scheme under {@code deviceAuthorizationSchemes} with its spec
     * URLs and scopes as literals, so the generated test checks the wrapper passes them (D191).
     */
    private void recordDeviceAuthorizationScheme(SchemeAuthSpec spec, String className) {
        if (spec.kind() != SchemeKind.DEVICE_AUTHORIZATION) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", className);
        entry.put("deviceAuthorizationUrlLiteral",
                NodeModelDescriptor.DESCRIPTOR.stringLiteral(Objects.toString(spec.authorizationUrl(), "")));
        entry.put("tokenUrlLiteral", NodeModelDescriptor.DESCRIPTOR.stringLiteral(Objects.toString(spec.tokenUrl(), "")));
        entry.put("scopeLiteral", NodeModelDescriptor.DESCRIPTOR.stringLiteral(spec.scopes() == null
                ? "" : String.join(" ", spec.scopes().keySet())));
        deviceAuthorizationSchemes.add(entry);
        additionalProperties.put("deviceAuthorizationSchemes", deviceAuthorizationSchemes);
    }

    /**
     * Remembers a generated per-scheme authenticator so the package entry
     * point re-exports it and its unit test covers it.
     */
    private void recordSchemeAuthenticator(
            SchemeAuthSpec spec, String className, Map<String, String> envNames) {
        if (BASE_AUTHENTICATORS.contains(className)) {
            return;
        }
        final String stem = NamingConvention.SNAKE_CASE.apply(className).replace('_', '-');
        perSchemeAuthExports.add(Map.of(
                "className", className,
                "path", (spec.isOAuth() ? "auth/oauth/" : "auth/") + stem));
        final Map<String, String> entry = new HashMap<>();
        entry.put("className", className);
        entry.put("baseClass", spec.baseClass());
        final String envVars = schemeEnvVars(spec, envNames);
        if (!envVars.isEmpty()) {
            entry.put("envVars", envVars);
            entry.put("envVarsText", envVars.replace("'", "`"));
        }
        perSchemeAuthEntries.add(entry);
        for (final String name : List.of(className, spec.baseClass())) {
            if (perSchemeAuthImports.stream().noneMatch(m -> name.equals(m.get("name")))) {
                perSchemeAuthImports.add(Map.of("name", name));
            }
        }
    }

    private List<Map<String, String>> buildNodeImports(SchemeAuthSpec spec) {
        if (spec.kind() == SchemeKind.BASIC) {
            return List.of(imp("BasicAuthenticator", "./basic-authenticator"));
        }
        if (spec.kind() == SchemeKind.BEARER) {
            return List.of(imp("BearerAuthenticator", "./bearer-authenticator"));
        }
        if (spec.kind() == SchemeKind.DIGEST) {
            return List.of(imp("DigestAuthenticator", "./digest-authenticator"));
        }
        if (spec.kind() == SchemeKind.API_KEY) {
            return List.of(
                    imp("ApiKeyAuthenticator", "./api-key-authenticator"),
                    imp("ApiKeyLocation", "./api-key-location"));
        }
        if (spec.kind() == SchemeKind.CLIENT_CREDENTIALS) {
            return List.of(imp("OAuth2ClientCredentialsAuthenticator",
                    "./oauth2-client-credentials-authenticator"));
        }
        if (spec.kind() == SchemeKind.PASSWORD) {
            return List.of(imp("OAuth2PasswordAuthenticator",
                    "./oauth2-password-authenticator"));
        }
        if (spec.kind() == SchemeKind.AUTHORIZATION_CODE) {
            return List.of(imp("OAuth2AuthorizationCodeAuthenticator",
                    "./oauth2-authorization-code-authenticator"));
        }
        if (spec.kind() == SchemeKind.IMPLICIT) {
            return List.of(imp("OAuth2ImplicitAuthenticator",
                    "./oauth2-implicit-authenticator"));
        }
        if (spec.kind() == SchemeKind.DEVICE_AUTHORIZATION) {
            return List.of(imp("OAuth2DeviceAuthorizationAuthenticator",
                    "./oauth2-device-authorization-authenticator"));
        }
        if (spec.kind() == SchemeKind.OPENID_CONNECT) {
            return List.of(imp("OpenIdConnectAuthenticator",
                    "./openid-connect-authenticator"));
        }
        return List.of();
    }

    static String formatNodeScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                NodeModelDescriptor.DESCRIPTOR::stringLiteral);
    }

    /**
     * Whether the scheme's authenticator reads its credentials from the environment when none is
     * passed: every scheme with a credential field, the basic, bearer and API key ones and the
     * OAuth2 and OpenID Connect ones alike.
     */
    private static boolean hasEnvCredentials(SchemeAuthSpec spec) {
        return !credentialFields(spec).isEmpty();
    }

    /** The credential fields of a scheme, in constructor order: every parameter but the host. */
    private static List<String> credentialFields(SchemeAuthSpec spec) {
        final List<String> fields = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            if (!"host".equals(name)) {
                fields.add(name);
            }
        }
        return fields;
    }

    /** The label an OAuth2 or OpenID Connect credential is named by in its error message. */
    private static String oauthLabel(String field) {
        final String label = Map.of(
                "clientId", "OAuth2 client ID",
                "clientSecret", "OAuth2 client secret",
                "username", "OAuth2 username",
                "password", "OAuth2 password",
                "redirectUri", "OAuth2 redirect URI").get(field);
        return Objects.requireNonNull(label, "not an OAuth2 credential: " + field);
    }

    /**
     * An OAuth2 or OpenID Connect credential argument of the per-scheme constructor: the caller's
     * value, else the scheme's own environment variable, refused if it has a line break.
     */
    static String oauthArg(Map<String, String> envNames, String field) {
        return "resolveOAuthCredential(" + field + ", " + NodeModelDescriptor.DESCRIPTOR.stringLiteral(envName(envNames, field))
                + ", " + NodeModelDescriptor.DESCRIPTOR.stringLiteral(oauthLabel(field)) + ")";
    }

    /**
     * The environment variable of each credential field of a scheme, by field name, as the shared
     * generator computed them (F862); the per-scheme authenticator reads exactly this name.
     */
    @SuppressWarnings("unchecked")
    private static Map<String, String> envNamesByField(Map<String, Object> ctx) {
        final Map<String, String> byField = new HashMap<>();
        final Object envVars = ctx.get("envVars");
        if (envVars instanceof List) {
            for (final Object entry : (List<Object>) envVars) {
                final Map<String, Object> e = (Map<String, Object>) entry;
                byField.put(String.valueOf(e.get("field")), String.valueOf(e.get("envName")));
            }
        }
        return byField;
    }

    /** The environment variable of a credential field; a scheme the shared pass did not name has none. */
    static String envName(Map<String, String> envNames, String field) {
        return Objects.requireNonNull(envNames.get(field), "no environment variable for " + field);
    }

    /**
     * The environment variables a scheme's authenticator reads, as the quoted list the unit test
     * puts in an array literal ({@code 'PREFIX_TOKEN'}); empty for an authenticator that takes no
     * environment fallback.
     */
    private static String schemeEnvVars(SchemeAuthSpec spec, Map<String, String> envNames) {
        final List<String> quoted = new ArrayList<>();
        for (final String field : credentialFields(spec)) {
            quoted.add(NodeModelDescriptor.DESCRIPTOR.stringLiteral(envName(envNames, field)));
        }
        return String.join(", ", quoted);
    }

    private List<String> buildNodeSuperArgs(SchemeAuthSpec spec, Map<String, String> envNames) {
        if (spec.kind() != SchemeKind.API_KEY) {
            return NodeSchemeArguments.SUPER.of(spec, envNames);
        }
        // The key's name appears twice, once inside the label of a missing credential, so it is not a pattern.
        final String keyName = java.util.Objects.toString(spec.keyParamName(), "");
        return List.of("host", NodeModelDescriptor.DESCRIPTOR.stringLiteral(keyName),
                "typeof apiKey === 'function' ? apiKey : resolveCredential(apiKey, " + NodeModelDescriptor.DESCRIPTOR.stringLiteral(envName(envNames, "apiKey")) + ", "
                        + NodeModelDescriptor.DESCRIPTOR.stringLiteral("API key for '" + keyName + "'") + ")",
                "ApiKeyLocation." + spec.keyIn());
    }

    /**
     * F857: there is no per-call authenticator, so an Options object carries no
     * {@code auth} field.
     */
    @Override
    protected void injectAuthFieldContext(
            final CodegenOperation op, final Map<String, Object> context) {
        context.put("hasAuthField", false);
    }

    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final CodegenOperation op = options.operation();
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        if (optionsParams.isEmpty()) {
            return false;
        }
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("dataType", uploadType(p));
            param.put("isNullable", Boolean.TRUE.equals(p.isNullable));
            param.remove("description");
            if (p.description != null && !p.description.isBlank()) {
                param.put("description", p.description.strip());
            }
        }

        final boolean usesTemporal =
                optionsParams.stream()
                        .anyMatch(
                                p ->
                                        (p.dataType != null && p.dataType.contains("Temporal."))
                                                || (p.items != null
                                                        && p.items.dataType != null
                                                        && p.items.dataType.contains("Temporal.")));

        // Branded and decimal parameter types come from the brand module.
        final Set<String> brands = new java.util.TreeSet<>();
        for (final CodegenParameter p : optionsParams) {
            brands.addAll(brandsNamedBy(p));
        }

        // A file part of a multipart body is a BodySource, imported from the body-source module.
        final boolean usesBodySource =
                optionsParams.stream().anyMatch(p -> p.dataType != null && uploadType(p).contains("BodySource"));

        context.put("hasBodySourceImport", usesBodySource);
        context.put("brandImports", String.join(", ", brands));
        context.put("hasBrandImports", !brands.isEmpty());
        context.put("hasModelImports", !options.modelNames().isEmpty() || usesTemporal || !brands.isEmpty());
        context.put("hasTemporalImport", usesTemporal);
        NodeFileBlocks.options(context, options.rows(), docText());
        injectAuthFieldContext(op, context);
        return true;
    }

    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.KEBAB_CASE.apply(optionsClassName);
        return Path.of(outputFolder, "src", "api", "options", fileName + ".ts").toString();
    }

    @Override
    public void postProcess() {
        /* The shared pass writes the barrel only when an Options file exists; the
         * response headers types need it as well. */
        if (getAccumulatedOptionsFiles().isEmpty() && !responseHeadersClassNames.isEmpty()) {
            emitBarrelFiles(new ArrayList<>());
        }
        super.postProcess();
    }

    @Override
    public void emitBarrelFiles(List<Map<String, String>> optionsFiles) {
        final List<String> classNames = new ArrayList<>();
        for (final Map<String, String> meta : optionsFiles) {
            classNames.add(Objects.requireNonNull(meta.get("optionsClassName")));
        }
        classNames.addAll(responseHeadersClassNames);
        final List<Map<String, String>> exports = new ArrayList<>();
        for (final String className : classNames) {
            final Map<String, String> export = new HashMap<>();
            export.put("fileName", NamingConvention.KEBAB_CASE.apply(className));
            exports.add(export);
        }
        final Map<String, Object> context = new HashMap<>();
        context.put("exports", exports);
        final String content = renderOptionsTemplate("api/options_index.mustache", context);
        final String barrelPath =
                Path.of(outputFolder, "src", "api", "options", "index.ts").toString();
        writeCleanFile(barrelPath, content);
    }

    /**
     * Flags every {@code bigint} leaf of a property (the property itself, or the items of an
     * array, set or map) as {@code isBigint}, which the model and response templates read,
     * since mustache cannot compare a type name. A bare integer default is written as a bigint
     * literal ({@code 10n}). An unformatted integer is a number and is not flagged.
     *
     * @param property the property, parameter or response leaf to mark
     */
    static void markBigint(@Nullable final CodegenProperty property) {
        if (property == null) {
            return;
        }
        if ("bigint".equals(property.dataType) && !property.isContainer) {
            property.vendorExtensions.put("isBigint", true);
            if (property.defaultValue != null && WHOLE_NUMBER.matcher(property.defaultValue).matches()) {
                property.defaultValue = property.defaultValue + "n";
            }
        }
        markBigint(property.items);
    }

    /** Whether the schema is an enum, which is typed by its members and never as a Decimal. */
    private static boolean isEnumProperty(CodegenProperty prop) {
        return prop.isEnum || prop.isEnumRef;
    }

    /**
     * Whether a scalar schema is a number-shaped decimal: a {@code type: number} with no
     * format or with {@code format: decimal}, which this SDK reads as a {@code Decimal}.
     */
    private static boolean isNumberDecimalLeaf(@Nullable CodegenProperty leaf) {
        return leaf != null
                && !leaf.isContainer
                && !isEnumProperty(leaf)
                && (leaf.isNumber || "number".equals(leaf.openApiType))
                && (leaf.dataFormat == null || "decimal".equals(leaf.dataFormat))
                && !"string".equals(leaf.openApiType);
    }

    /** Whether a scalar schema is a {@code type: string} with {@code format: decimal}. */
    private static boolean isStringDecimalLeaf(@Nullable CodegenProperty leaf) {
        return leaf != null
                && !leaf.isContainer
                && "decimal".equals(leaf.dataFormat)
                && "string".equals(leaf.openApiType);
    }

    /**
     * Types a decimal response body, bare or the leaf of an array or map, as {@code Decimal}
     * and flags the leaf {@code isDecimalLeaf} (and {@code isStringDecimalLeaf} for the
     * string-shaped form), so the response deserializer reads it through
     * {@code ObjectSerializer.deserializeDecimal} from its exact text rather than casting the
     * double {@code JSON.parse} produced.
     *
     * @param op the operation whose return type to mark
     */
    static void markDecimalReturn(final CodegenOperation op) {
        if (op.returnProperty == null || op.returnType == null) {
            return;
        }
        CodegenProperty leaf = op.returnProperty;
        while (leaf != null && leaf.isContainer) {
            leaf = leaf.items;
        }
        final boolean number = isNumberDecimalLeaf(leaf);
        final boolean string = isStringDecimalLeaf(leaf);
        if (leaf == null || !(number || string)) {
            return;
        }
        leaf.vendorExtensions.put("isDecimalLeaf", true);
        leaf.vendorExtensions.put("isStringDecimalLeaf", string);
        final String scalar = number ? "number" : "string";
        if (!op.returnProperty.isContainer) {
            op.returnType = "Decimal";
            op.returnBaseType = "Decimal";
        } else {
            op.returnType = op.returnType.replace(scalar, "Decimal");
            if (scalar.equals(op.returnBaseType)) {
                op.returnBaseType = "Decimal";
            }
        }
    }

    @Override
    protected boolean plansModelImports() {
        return true;
    }

    @Override
    protected List<String> templateUses(
            final DecidedModel view, final Map<ModelId, DecidedModel> all) {
        return NodeModelDescriptor.fixedUses(view, all);
    }

    /**
     * The rows of {@code NESTED_MODELS} for one model: each property that holds another model, directly,
     * as list items or as map values, with the name of that model and whether the property is a map.
     */
    static List<Map<String, Object>> nestedModelRows(final CodegenModel model) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final CodegenProperty prop : model.vars) {
            final Object view = prop.vendorExtensions.get("decided");
            if (!(view instanceof io.github.mridang.codegen.generators.model.DecidedModel.Field field)) {
                continue;
            }
            final io.github.mridang.codegen.generators.model.Shape shape =
                    field.shape();
            if (shape == null) {
                continue;
            }
            io.github.mridang.codegen.generators.model.Shape held = shape;
            if (shape.list()) {
                held = shape.element();
            } else if (shape.map()) {
                held = shape.item();
            }
            if (held == null || !held.object()) {
                continue;
            }
            rows.add(Map.of("name", prop.name, "model", held.refName(), "map", shape.map()));
        }
        return rows;
    }

    /** Puts the type of the undeclared properties of a model on it. */
    private static void putAdditionalValueType(CodegenModel model) {
        final Object view = model.vendorExtensions.get("decided");
        if (view instanceof DecidedModel decidedModel) {
            model.vendorExtensions.put("nodeAdditionalValueType",
                    decidedModel.typedAdditionalProperties() ? decidedModel.additionalPropertiesType() : "unknown");
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>Writes the planned imports of each model file as TypeScript statements: the models first, then the
     * packages, then the support files of the parent directory. The names of one module share a statement.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(final Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        result.values().forEach(this::putFileHeader);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final Map<String, Object> extensions = modelMap.getModel().vendorExtensions;
                extensions.put("nestedModelRows", nestedModelRows(modelMap.getModel()));
                putAdditionalValueType(modelMap.getModel());
                new NodeModelBlocks(docText()).apply(modelMap.getModel());
            }
        }
        return result;
    }

    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header is text on the wire, so a format the kind does not parse (a date, a uuid) stays a
         * string; a date-time is a Date. */
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.MARKED,
                        (kind, declared) -> {
                            return switch (kind) {
                                case LONG ->
                                        "bigint".equals(declared)
                                                ? ResponseHeaderDialect.Value.of(
                                                        "bigint",
                                                        ResponseHeaderDialect.Parser.INT64,
                                                        "parseInt64Header")
                                                : ResponseHeaderDialect.Value.of(
                                                        "number",
                                                        ResponseHeaderDialect.Parser.INTEGER,
                                                        "parseIntegerHeader");
                                case INTEGER ->
                                        ResponseHeaderDialect.Value.of(
                                                "number",
                                                ResponseHeaderDialect.Parser.INTEGER,
                                                "parseIntegerHeader");
                                case NUMBER ->
                                        ResponseHeaderDialect.Value.of(
                                                "number",
                                                ResponseHeaderDialect.Parser.DOUBLE,
                                                "parseNumberHeader");
                                case BOOLEAN ->
                                        ResponseHeaderDialect.Value.of(
                                                "boolean",
                                                ResponseHeaderDialect.Parser.BOOLEAN,
                                                "parseBooleanHeader");
                                case DATE_TIME ->
                                        ResponseHeaderDialect.Value.of(
                                                "Date",
                                                ResponseHeaderDialect.Parser.DATE_TIME,
                                                "parseDateTimeHeader");
                                default -> ResponseHeaderDialect.Value.text("string");
                            };
                        })
                .fields((item, list) -> list ? "Array<" + item + ">" : item)
                .fieldNames((wireName, varName) -> toParamName(wireName));
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        final String fileName = NamingConvention.KEBAB_CASE.apply(headers.className());
        NodeFileBlocks.responseHeaders(context, headers, docText());
        return Map.of("api/response_headers.mustache",
                Path.of(outputFolder, "src", "api", "options", fileName + ".ts").toString());
    }

    @Override
    protected void responseHeadersWritten(String className) {
        responseHeadersClassNames.add(className);
        additionalProperties.put("hasAnyOptionsClasses", true);
    }

    /** The scopes of a call are written into double-quoted literals. */
    @Override
    protected String scopeStringLiteral(final String name) {
        return stringLiteralBody(name, '"');
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("*?", "undefined")
                .parameter("*", "%{name}: %{type}")
                .options("{ %{fields} }", "%{name}: %{value}")
                .fieldType(BetterNodeCodegen::referenceFieldType)
                .literals(text -> DECODED_BYTES.matcher(text).replaceAll("new Uint8Array(Buffer.from($1, 'base64'))"))
                .names(this::referenceNames);
    }

    private static final Pattern DECODED_BYTES = Pattern.compile("decodeBase64\\(('[^']*')\\)");

    /** The type of a parameter of an example: a file is passed as a body source. */
    private static String referenceFieldType(CodegenParameter parameter) {
        return parameter.isBinary || parameter.isFile || (parameter.items != null && parameter.items.isBinary)
                ? parameter.dataType.replace("Uint8Array", "BodySource") : parameter.dataType;
    }

    /** The names an example imports: the models and the classes of the package it uses. */
    private List<String> referenceNames(List<String> values, List<String> types) {
        final List<String> code = new ArrayList<>(values);
        code.addAll(types.stream().filter(type -> !type.endsWith("Options")).toList());
        final Set<String> exported = Set.of("BodySource", "SecretString", "Decimal", "URI", "UUID");
        return ReferenceSyntax.namesIn(code, name -> exported.contains(name) || isModelOrItsEnum(name));
    }
}
