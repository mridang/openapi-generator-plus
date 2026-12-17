package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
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
import com.samskivert.mustache.Escapers;
import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.regex.Matcher;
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
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterNodeCodegen.class);

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema-error.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, "src", "errors", NamingConvention.KEBAB_CASE.apply(className) + ".ts")
                .toString();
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

        cliOptions.add(CliOption.newString("repositoryUrl",
                "URL of the source repository, written to the package manifest and the README."));
        cliOptions.add(CliOption.newString("homepageUrl",
                "URL of the project home page, written to the package manifest and the README."));
        cliOptions.add(CliOption.newString("authors",
                "Authors of the package, written to the package manifest and the README."));
        cliOptions.add(CliOption.newString("license",
                "SPDX identifier of the package license (default: MIT). Same as licenseId."));
        cliOptions.add(CliOption.newString("documentationUrl",
                "URL of the documentation, written to the README."));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "URL of the issue tracker, written to the package manifest and the README."));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated npm package (default: 1.0.0).").defaultValue("1.0.0"));
    }

    /** Node's models are declared by {@link NodeModelDescriptor}. */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return NodeModelDescriptor.DESCRIPTOR;
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "node-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal TypeScript client using the Fetch API.";
    }

    /** {@inheritDoc} */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.TYPESCRIPT;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "spec";
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "node:24-slim@sha256:242549cd46785b480c832479a730f4f2a20865d61ea2e404fdb2a5c3d3b73ecf";
    }

    /** {@inheritDoc} */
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

    /** {@inheritDoc} */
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
            filePlan.add("paginator.mustache", "src", "paginator.ts");
            filePlan.add("link_header.mustache", "src", "link-header.ts");
            filePlan.add("errors/pagination-error.mustache", "src/errors", "pagination-exception.ts");
            filePlan.add("event_stream.mustache", "src", "event-stream.ts");
            filePlan.add("server_sent_event.mustache", "src", "server-sent-event.ts");
            filePlan.add("stream_options.mustache", "src", "stream-options.ts");
            filePlan.add("json_lines_stream.mustache", "src", "json-lines-stream.ts");
            filePlan.add("sse_stream.mustache", "src", "sse-stream.ts");
            filePlan.add("api_result.mustache", "src", "api-result.ts");
            filePlan.add("configuration.mustache", "src", "configuration.ts");
            filePlan.add("transport_options.mustache", "src", "transport-options.ts");
            filePlan.add("server_configuration.mustache", "src", "server-configuration.ts");
            filePlan.add("servers.mustache", "src", "servers.ts");
            filePlan.add("errors/api-error.mustache", "src/errors", "api-exception.ts");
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
            filePlan.add("object_serializer.mustache", "src", "object-serializer.ts");
            filePlan.add("value_serializer.mustache", "src", "value-serializer.ts");
            filePlan.add("header_selector.mustache", "src", "header-selector.ts");
            filePlan.add("trace_context_util.mustache", "src", "trace-context-util.ts");
            filePlan.add("call_hook.mustache", "src", "call-hook.ts");
            filePlan.add("constraint_validator.mustache", "src", "constraint-validator.ts");
            filePlan.add("opentelemetry_call_hook.mustache", "src", "opentelemetry-call-hook.ts");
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
        NodeTemplateBlocks.putProjectBlocks(additionalProperties, BetterNodeCodegen::toStringLiteral);
        NodeTemplateBlocks.putProjectBlocks(objs, BetterNodeCodegen::toStringLiteral);
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        NodeTemplateBlocks.putSupportingBlocks(data, BetterNodeCodegen::toStringLiteral);
        return data;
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
    public void processOpts() {
        // `license` is the SPDX identifier under its package-metadata name; the shared
        // option that fills the manifest is `licenseId`, which wins when both are given.
        if (additionalProperties.containsKey("license") && !additionalProperties.containsKey("licenseId")) {
            additionalProperties.put("licenseId", additionalProperties.get("license"));
        }
        super.processOpts();
        for (final String key : List.of("repositoryUrl", "homepageUrl", "authors", "issueTrackerUrl")) {
            final Object value = additionalProperties.get(key);
            if (value != null && !value.toString().isBlank()) {
                additionalProperties.put(key + "Json", jsonEscape(value.toString().strip()));
            } else {
                additionalProperties.remove(key);
            }
        }
        for (final String key : List.of("documentationUrl")) {
            final Object value = additionalProperties.get(key);
            if (value == null || value.toString().isBlank()) {
                additionalProperties.remove(key);
            }
        }
        additionalProperties.put("perSchemeAuthExports", perSchemeAuthExports);
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);
        additionalProperties.put("perSchemeAuthImports", perSchemeAuthImports);
        final String packageVersion =
                versionFromOptionOrSpec("packageVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageVersion", packageVersion);
        final String npmName = getPropertyOrDefault("npmName", "openapi-typescript-client");
        additionalProperties.put(
                "userAgentDefault", npmName + "/" + packageVersion + " (node)");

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
            filePlan.add("test/fake-clock.mustache", "test", "fake-clock.ts");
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
                            "test/api-error.test.mustache",
                            "test",
                            "api-error.test.ts");
        });
    }

    /**
     * Renders {@code value} as a single-quoted TypeScript string literal
     * that evaluates to exactly that text: backslash, quote and line
     * terminators are escaped, everything else is kept verbatim.
     */
    static String toStringLiteral(String value) {
        return Objects.requireNonNull(NodeModelDescriptor.DESCRIPTOR
                .literal(io.github.mridang.codegen.generators.model.Literal.Kind.STRING))
                .replace("{0}", NodeModelDescriptor.DESCRIPTOR.escapeString(value));
    }

    /**
     * Types a {@code format: decimal} parameter, number- or string-shaped, as
     * decimal.js's {@code Decimal}, like the model fields, so the value is
     * exact and written in plain notation.
     */
    @Override
    public CodegenParameter fromParameter(
            io.swagger.v3.oas.models.parameters.Parameter parameter, Set<String> imports) {
        final CodegenParameter p = super.fromParameter(parameter, imports);
        if ("decimal".equals(p.dataFormat)
                && ("number".equals(p.dataType) || "string".equals(p.dataType))) {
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
            for (final String word : Splitter.on(Pattern.compile("\\W+")).split(p.dataType)) {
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
                .put("tsString", (fragment, writer) -> writer.write(toStringLiteral(fragment.execute())));
    }

    /** {@inheritDoc} */
    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    /** {@inheritDoc} */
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
                markWrappedSuccessResponses(ops, allModels);
                printSuccessMemberDecoders(ops, sharedModels());
                boolean hasEnums = false;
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
                    hasEnums |= markDeclaredInlineEnums(op);
                    for (final CodegenParameter param : op.allParams) {
                        if (param.isEnum) {
                            final String opIdCamelCase =
                                    NamingConvention.PASCAL_CASE.apply(
                                            op.operationId);
                            param.datatypeWithEnum =
                                    opIdCamelCase + param.enumName;
                        }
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
                objs.put("hasEnums", hasEnums);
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
        final Object decorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return false;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            final String item = String.valueOf(d.get("streamItem"));
            d.put("streamIsModel", item.matches("[A-Z]\\w*") && !STREAM_ITEM_NON_MODELS.contains(item));
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
            op.returnType = op.returnBaseType + "<" + item + ">";
        }
        return stream.binary();
    }

    /**
     * A multi-2xx operation whose return type is a oneOf wrapper class builds each success row through
     * that wrapper, so the declared return type holds the wrapper and never a bare variant (TS2740).
     * Each row carries {@code wrapsReturn} and, when it wraps, {@code wrapClass}; the template reads them.
     */
    static void markWrappedSuccessResponses(
            final List<CodegenOperation> ops, final List<ModelMap> allModels) {
        final Set<String> wrapperNames = new HashSet<>();
        for (final ModelMap modelMap : allModels) {
            final CodegenModel candidate = modelMap.getModel();
            final Object view = candidate == null ? null : candidate.vendorExtensions.get("decided");
            if (view instanceof io.github.mridang.codegen.generators.model.DecidedModel
                    && ((io.github.mridang.codegen.generators.model.DecidedModel) view).exclusiveUnion()
                    && !((io.github.mridang.codegen.generators.model.DecidedModel) view).aliasUnion()) {
                wrapperNames.add(modelMap.getModel().classname);
            }
        }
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
        if (node instanceof TypeNode.ListOf) {
            final TypeNode.ListOf list = (TypeNode.ListOf) node;
            final String array = "ObjectSerializer.deserializeArray(" + source + ", "
                    + elementDecoder(list.item(), generated) + ")";
            return type.startsWith("Set<") ? "new Set(" + array + ")" : array;
        }
        if (node instanceof TypeNode.MapOf && !((TypeNode.MapOf) node).freeForm()) {
            return "ObjectSerializer.deserializeMap(" + source + ", "
                    + elementDecoder(((TypeNode.MapOf) node).value(), generated) + ")";
        }
        return source + " as " + type;
    }

    private static String elementDecoder(final TypeNode node, final SharedModelGenerator.Result generated) {
        if (node instanceof TypeNode.ListOf) {
            return "(x: unknown) => ObjectSerializer.deserializeArray(x, "
                    + elementDecoder(((TypeNode.ListOf) node).item(), generated) + ")";
        }
        if (node instanceof TypeNode.MapOf) {
            return "(x: unknown) => ObjectSerializer.deserializeMap(x, "
                    + elementDecoder(((TypeNode.MapOf) node).value(), generated) + ")";
        }
        final String text = generated.printOperationType(node, false).text();
        if (node instanceof TypeNode.Ref) {
            final DecidedModel model = generated.models().get(((TypeNode.Ref) node).target());
            return model != null && model.object() && !model.positional()
                    ? text
                    : "(x: unknown) => ObjectSerializer.deserialize(x, " + text + ")";
        }
        if (node instanceof TypeNode.Scalar) {
            final TypeNode.Scalar scalar = (TypeNode.Scalar) node;
            switch (scalar.kind()) {
                case STRING:
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<string>(x, 'string')";
                case BOOL:
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<boolean>(x, 'boolean')";
                case INT32:
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'int32')";
                case INT64:
                    return scalar.origin() == TypeNode.Origin.UNFORMATTED_INTEGER
                            ? "(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'int64')"
                            : "(x: unknown) => ObjectSerializer.deserializeLeaf<bigint>(x, 'bigint')";
                case FLOAT32:
                case FLOAT64:
                case NUMBER:
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<number>(x, 'double')";
                case DATE_TIME:
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<Date | null>(x, 'date')";
                case BYTES:
                    return "(x: unknown) => ObjectSerializer.deserializeLeaf<Uint8Array>(x, 'byte')";
                default:
                    break;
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
            final Object deco = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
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
                    named.add(0, member.get("returnType"));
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
        final java.util.regex.Pattern word = java.util.regex.Pattern.compile("\\w+");
        for (final CodegenOperation op : ops) {
            final List<String> types = new ArrayList<>();
            if (op.returnType != null) {
                types.add(op.returnType);
            }
            final Object deco = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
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
                final java.util.regex.Matcher m = word.matcher(type);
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
        writeDocText(op, text);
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
        final String cursorOption = named == null ? "" : Escapers.HTML.escape(named.toString());
        final List<String> signature = new ArrayList<>();
        final List<String> args = new ArrayList<>();
        final List<String> cursor = new ArrayList<>();
        final List<String> offset = new ArrayList<>();
        final List<String> pageNumber = new ArrayList<>();
        for (final Object entry : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> field = (Map<?, ?>) entry;
            final String name = String.valueOf(field.get("name"));
            signature.add(name + (Boolean.TRUE.equals(field.get("optional")) ? "?" : "") + ": " + field.get("type"));
            args.add(name);
            final boolean options = Boolean.TRUE.equals(field.get("isOptions"));
            final String spread = "{ ...options, " + cursorOption + ": ";
            cursor.add(options ? spread + "cursor }" : name);
            offset.add(options ? spread + "offset }" : name);
            pageNumber.add(options ? spread + "pageNumber }" : name);
        }
        text.put("signature", String.join(", ", signature));
        text.put("signatureLead", signature.stream().map(part -> part + ", ").collect(Collectors.joining()));
        text.put("args", String.join(", ", args));
        text.put("argsLead", args.stream().map(part -> part + ", ").collect(Collectors.joining()));
        text.put("argsCursor", String.join(", ", cursor));
        text.put("argsOffset", String.join(", ", offset));
        text.put("argsPageNumber", String.join(", ", pageNumber));
        text.put("result", op.returnType == null || op.returnType.isEmpty() ? "void" : op.returnType);
    }

    /** The arguments of the request call that follow from the body and the declared error responses. */
    void writeRequestText(CodegenOperation op, Map<String, String> text) {
        final boolean form = op.getHasFormParams();
        final boolean selector = truthy(nodeOpFlag(op, "hasContentTypeSelector"));
        final Object consumes = nodeOpFlag(op, "effectiveConsumes");
        final String first = "'" + (consumes == null ? "" : Escapers.HTML.escape(consumes.toString())) + "'";
        text.put("contentType", selector ? "requestContentType ?? " + first : first);
        final CodegenParameter body = form ? null : op.bodyParam;
        text.put("bodyArgument", form ? (selector ? "requestBody" : "formBody") : body == null ? "null" : body.paramName);
        final StringBuilder types = new StringBuilder();
        if (body != null && body.isModel) {
            types.append(",\n      ").append(toStringLiteral(body.baseType));
        }
        if (body != null && body.isArray && body.items != null && body.items.isModel) {
            types.append(",\n      ").append(toStringLiteral(body.items.complexType));
        }
        text.put("bodyTypes", types.toString());
        text.put("operationId", op.operationIdOriginal == null ? op.operationId : op.operationIdOriginal);
        text.put("errorDecoders", errorDecoders(op));
        text.put("returnTag", op.returnType == null || op.returnType.isEmpty()
                ? "" : "   * @return " + op.returnType + "\n");
        final Object members = nodeOpFlag(op, "successResponses");
        for (final Object entry : members instanceof List ? (List<?>) members : List.of()) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> member = (Map<String, Object>) entry;
            writeMemberText(member);
        }
    }

    /** The condition and the two decoding expressions of one of several success responses. */
    static void writeMemberText(Map<String, Object> member) {
        member.put("nodeCondition", truthy(member.get("isRange"))
                ? "statusCode >= 200 && statusCode < 300" : "statusCode === " + member.get("statusCode"));
        final boolean wraps = truthy(member.get("wrapsReturn"));
        final String open = wraps ? "new " + member.get("wrapClass") + "(" : "";
        final String close = wraps ? ")" : "";
        member.put("nodeFromJson", open + orEmpty(member.get("decodeJson")) + close);
        member.put("nodeFromValue", open + orEmpty(member.get(wraps ? "decodeWrappedValue" : "decodeValue")) + close);
    }

    private static String orEmpty(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }

    /** The map from an error status to the function that decodes its body, or {@code undefined}. */
    static String errorDecoders(CodegenOperation op) {
        if (!truthy(nodeOpFlag(op, "hasErrorSchemaResponses"))) {
            return "      undefined,\n";
        }
        final StringBuilder out = new StringBuilder("      {\n");
        final Object responses = nodeOpFlag(op, "errorSchemaResponses");
        for (final Object entry : responses instanceof List ? (List<?>) responses : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            out.append("        '").append(response.get("status"))
                    .append("': (statusCode, responseHeaders, responseBody, request) =>\n          ")
                    .append(response.get("schemaClassName"))
                    .append(".fromErrorResponse(statusCode, responseHeaders, responseBody, request)")
                    .append(truthy(response.get("isLast")) ? "" : ",")
                    .append('\n');
        }
        return out.append("      },\n").toString();
    }

    /** The lines of the operation's documentation comments that depend on what the operation declares. */
    private void writeDocText(CodegenOperation op, Map<String, String> text) {
        final DocText doc = docText();
        text.put("deprecatedMember", op.isDeprecated ? "  /** @deprecated This operation is deprecated. */\n" : "");
        text.put("deprecatedTag", op.isDeprecated ? "   * @deprecated This operation is deprecated.\n" : "");
        text.put("externalDocsTag", externalDocsTag(doc, op.externalDocs));
        text.put("throwsDocs", throwsDocs(nodeOpFlag(op, "errorResponses")));
        text.put("paramDocs", parameterDocs(doc, op));
        text.put("pageParamDocs", pageParameterDocs(doc, op));
    }

    /** The {@code @see} line that links the operation's external documentation, empty when it has none. */
    static String externalDocsTag(DocText doc, @Nullable ExternalDocumentation docs) {
        if (docs == null) {
            return "";
        }
        return "   * @see {@link " + (docs.getUrl() == null ? "" : Escapers.HTML.escape(docs.getUrl())) + "} "
                + doc.line(docs.getDescription() == null ? "" : docs.getDescription()) + "\n";
    }

    /** One {@code @throws} line per declared error response. */
    static String throwsDocs(@Nullable Object responses) {
        final StringBuilder out = new StringBuilder();
        for (final Object entry : responses instanceof List ? (List<?>) responses : List.of()) {
            final Map<?, ?> response = (Map<?, ?>) entry;
            final boolean typed = Boolean.TRUE.equals(response.get("hasSchema"));
            out.append("   * @throws ")
                    .append(response.get(typed ? "schemaClassName" : "statusClassName"))
                    .append(" on HTTP ")
                    .append(response.get("status"))
                    .append(typed ? " with a " + response.get("schemaName") + " body" : "")
                    .append('\n');
        }
        return out.toString();
    }

    private static final String OPTIONS_PARAM_DOC =
            "   * @param options options for query, header, form, and cookie parameters\n";

    /** The {@code @param} lines of a method that sends the request. */
    static String parameterDocs(DocText doc, CodegenOperation op) {
        final StringBuilder out = new StringBuilder();
        op.pathParams.forEach(p -> appendParameterDoc(out, doc, p, ""));
        if (op.bodyParam != null) {
            appendParameterDoc(out, doc, op.bodyParam, "");
        }
        if (truthy(nodeOpFlag(op, "hasOptionsParam"))) {
            out.append(OPTIONS_PARAM_DOC);
        }
        for (final List<CodegenParameter> params
                : List.of(op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            params.forEach(p -> appendParameterDoc(out, doc, p, "options."));
        }
        if (truthy(nodeOpFlag(op, "hasContentTypeSelector"))) {
            final List<String> types = new ArrayList<>();
            final Object options = nodeOpFlag(op, "contentTypeOptions");
            for (final Object option : options instanceof List ? (List<?>) options : List.of()) {
                types.add(String.valueOf(((Map<?, ?>) option).get("mediaTypeDoc")));
            }
            final Object first = nodeOpFlag(op, "effectiveConsumes");
            out.append("   * @param requestContentType optional request Content-Type; one of ")
                    .append(String.join(", ", types))
                    .append(". Defaults to the first declared type (")
                    .append(first == null ? "" : Escapers.HTML.escape(first.toString()))
                    .append(") when omitted.\n");
        }
        return out.toString();
    }

    /** The {@code @param} lines of a method that returns a paginator. */
    static String pageParameterDocs(DocText doc, CodegenOperation op) {
        final StringBuilder out = new StringBuilder();
        op.pathParams.forEach(p -> appendParameterLine(out, doc, p, "").append('\n'));
        if (op.bodyParam != null) {
            appendParameterLine(out, doc, op.bodyParam, "").append('\n');
        }
        if (truthy(nodeOpFlag(op, "hasOptionsParam"))) {
            out.append(OPTIONS_PARAM_DOC);
        }
        return out.toString();
    }

    private static StringBuilder appendParameterLine(StringBuilder out, DocText doc, CodegenParameter parameter,
            String prefix) {
        final Object label = parameter.vendorExtensions.get("requiredLabel");
        return out.append("   * @param ").append(prefix).append(parameter.paramName).append(' ')
                .append(doc.line(parameter.description == null ? "" : parameter.description))
                .append(label == null ? "" : label);
    }

    private static void appendParameterDoc(StringBuilder out, DocText doc, CodegenParameter parameter,
            String prefix) {
        appendParameterLine(out, doc, parameter, prefix).append(parameter.isDeprecated ? " (deprecated)" : "")
                .append('\n');
        final Object named = parameter.vendorExtensions.get("pluralExamples");
        for (final Object example : named instanceof List ? (List<?>) named : List.of()) {
            final Map<?, ?> entry = (Map<?, ?>) example;
            out.append("   * @example ").append(prefix).append(parameter.paramName).append(": ")
                    .append(doc.line(entry.get("summary") + " - " + entry.get("value"))).append('\n');
        }
    }

    private static boolean truthy(@Nullable Object value) {
        return value != null && !Boolean.FALSE.equals(value);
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
                    + "', " + value + ", 'form', '" + parameter.dataType + "', null, 'form', true), true)";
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
        return "ValueSerializer.encodedPart(" + value + ", "
                + (contentType == null || "".equals(contentType) ? "null" : "'" + contentType + "'")
                + ", [" + String.join(", ", headers) + "])";
    }

    private static String styledValue(CodegenParameter parameter, String value, String location, String joining) {
        return "ValueSerializer.serializeStyled('" + wireLiteral(parameter) + "', " + dateAware(parameter, value)
                + ", '" + location + "', '" + parameter.dataType + "', " + joining + ", '"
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
        // Every element ends with a line break, which the formatter of the generated SDK removes.
        return elementFunction(element) + "\n";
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
            return "this.resolveSchemeAuth([" + schemeIdList(nodeOpFlag(op, "securitySchemeOrder")) + "])";
        }
        final List<String> alternatives = new ArrayList<>();
        final Object declared = nodeOpFlag(op, "securityAlternatives");
        for (final Object alternative : declared instanceof List ? (List<?>) declared : List.of()) {
            alternatives.add("[" + schemeIdList(((Map<?, ?>) alternative).get("schemeIds")) + "]");
        }
        return "this.resolveRequirementAuth([" + String.join(", ", alternatives) + "])";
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
        final CodegenProperty property = op.returnProperty;
        if (property == null) {
            return "'model'";
        }
        if (property.isBinary || property.isFile) {
            return "'binary'";
        }
        if (property.isByteArray || !property.isString || property.isEnumRef) {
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
        if (op.vendorExtensions == null) {
            op.vendorExtensions = new HashMap<>();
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
            return p.dataType.replaceAll("\\bUint8Array\\b", "BodySource");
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
            return type.replaceFirst("^string$", "string | Date");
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

    /** {@inheritDoc} */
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

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return "src/auth";
    }

    /** {@inheritDoc} */
    @Override
    protected String getOAuthDir() {
        return "src/auth/oauth";
    }

    /** {@inheritDoc} */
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
        for (final String name : spec.paramNames()) {
            final Map<String, String> param = new HashMap<>();
            param.put("name", name);
            param.put("type", "string");
            // A static credential falls back to the environment, so it may be omitted.
            if (credentialed && !"host".equals(name)) {
                param.put("optional", "true");
                if ("token".equals(name)) {
                    param.put("type", "string | CredentialProvider");
                }
            }
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", buildNodeSuperArgs(spec, envNames));
        recordOAuth2MetadataUrl(ctx, spec.isPrimary());
        if (spec.isPrimary()) {
            recordDeviceAuthorizationScheme(spec, String.valueOf(ctx.get("className")));
        }
        if (spec.kind() == SchemeKind.BEARER) {
            ctx.put("typeImports", List.of(imp("CredentialProvider", "./credentials")));
        }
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
                toStringLiteral(Objects.toString(spec.authorizationUrl(), "")));
        entry.put("tokenUrlLiteral", toStringLiteral(Objects.toString(spec.tokenUrl(), "")));
        entry.put("scopeLiteral", toStringLiteral(spec.scopes() == null
                ? "" : String.join(" ", spec.scopes().keySet())));
        deviceAuthorizationSchemes.add(entry);
        additionalProperties.put("deviceAuthorizationSchemes", deviceAuthorizationSchemes);
    }

    /** The per-scheme authenticators that declare an oauth2MetadataUrl, for the test template (D190). */
    private final List<Map<String, Object>> oauth2MetadataUrlSchemes = new ArrayList<>();

    /**
     * Adds the quoted {@code oauth2MetadataUrlLiteral} to a scheme context that declares a metadata
     * URL, for every flow's class (the template reads it there), and lists only the primary
     * authenticator of the scheme under {@code oauth2MetadataUrlSchemes} for the generated test (D190).
     */
    private void recordOAuth2MetadataUrl(Map<String, Object> ctx, boolean primary) {
        if (!Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))) {
            return;
        }
        final String literal = toStringLiteral(String.valueOf(ctx.get("oauth2MetadataUrl")));
        ctx.put("oauth2MetadataUrlLiteral", literal);
        if (!primary) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", ctx.get("className"));
        entry.put("oauth2MetadataUrlLiteral", literal);
        oauth2MetadataUrlSchemes.add(entry);
        additionalProperties.put("oauth2MetadataUrlSchemes", oauth2MetadataUrlSchemes);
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
     * Wraps a value in a single-quoted TypeScript string literal, escaping the
     * backslash, the single quote and line terminators so a legal header or
     * query name cannot break the generated source.
     */
    static String quoteSingle(String value) {
        return "'" + value.replace("\\", "\\\\").replace("'", "\\'")
                .replace("\n", "\\n").replace("\r", "\\r") + "'";
    }

    /** The text as a JSON string body: backslash, quote and control characters escaped. */
    static String jsonEscape(String text) {
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '"':
                    out.append("\\\"");
                    break;
                case '\\':
                    out.append("\\\\");
                    break;
                case '\n':
                    out.append("\\n");
                    break;
                case '\r':
                    out.append("\\r");
                    break;
                case '\t':
                    out.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        return out.toString();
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
        return "resolveOAuthCredential(" + field + ", " + quoteSingle(envName(envNames, field))
                + ", " + quoteSingle(oauthLabel(field)) + ")";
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
            quoted.add(quoteSingle(envName(envNames, field)));
        }
        return String.join(", ", quoted);
    }

    private List<String> buildNodeSuperArgs(SchemeAuthSpec spec, Map<String, String> envNames) {
        if (spec.kind() != SchemeKind.API_KEY) {
            return NodeSchemeArguments.SUPER.of(spec, envNames);
        }
        // The key's name appears twice, once inside the label of a missing credential, so it is not a pattern.
        final String keyName = java.util.Objects.toString(spec.keyParamName(), "");
        return List.of("host", quoteSingle(keyName),
                "resolveCredential(apiKey, " + quoteSingle(envName(envNames, "apiKey")) + ", "
                        + quoteSingle("API key for '" + keyName + "'") + ")",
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

    /** {@inheritDoc} */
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

        final Set<String> modelTypes = new LinkedHashSet<>();
        for (final CodegenParameter p : optionsParams) {
            modelTypes.addAll(decidedModels(p));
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
        context.put("modelImports", new ArrayList<>(modelTypes));
        context.put("hasModelImports", !modelTypes.isEmpty() || usesTemporal || !brands.isEmpty());
        context.put("hasTemporalImport", usesTemporal);
        injectAuthFieldContext(op, context);
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.KEBAB_CASE.apply(optionsClassName);
        return Path.of(outputFolder, "src", "api", "options", fileName + ".ts").toString();
    }

    /** {@inheritDoc} */
    @Override
    public void postProcess() {
        /* The shared pass writes the barrel only when an Options file exists; the
         * response headers types need it as well. */
        if (getAccumulatedOptionsFiles().isEmpty() && !responseHeadersClassNames.isEmpty()) {
            emitBarrelFiles(new ArrayList<>());
        }
        super.postProcess();
    }

    /** {@inheritDoc} */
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
        writeFile(barrelPath, content);
        postProcessFile(Path.of(barrelPath).toFile(), "source");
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
            if (property.defaultValue != null && property.defaultValue.matches("-?\\d+")) {
                property.defaultValue = property.defaultValue + "n";
            }
        }
        if (property.dataType != null && property.dataType.contains("bigint")) {
            property.vendorExtensions.put("hasBigint", true);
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
     * Decides which of an operation's inline enums this API file declares, and records the decision in the
     * operation's {@code op} decorator as {@code declaresEnums}. The same operation can sit under several tags,
     * so the generator writes it into several API files, and each file would export the same enum name; the
     * barrel re-exports every API file, which makes those names clash (TS2308). An enum is therefore declared
     * by the first API file that carries it, and a later file declares it again only when its values differ.
     *
     * @return {@code true} when this file declares at least one enum
     */
    private boolean markDeclaredInlineEnums(final CodegenOperation op) {
        boolean declares = false;
        for (final CodegenParameter param : op.allParams) {
            if (!param.isEnum) {
                continue;
            }
            final String name = NamingConvention.PASCAL_CASE.apply(op.operationId) + param.enumName;
            final Object values =
                    param.allowableValues == null ? null : param.allowableValues.get("values");
            if (!declaredInlineEnums.containsKey(name)
                    || !Objects.equals(declaredInlineEnums.get(name), values)) {
                declares = true;
                declaredInlineEnums.putIfAbsent(name, values);
            }
        }
        if (op.vendorExtensions == null) {
            op.vendorExtensions = new HashMap<>();
        }
        final Object existing = op.vendorExtensions.get("op");
        @SuppressWarnings("unchecked")
        final Map<String, Object> deco =
                existing instanceof Map ? (Map<String, Object>) existing : new HashMap<>();
        deco.put("declaresEnums", declares);
        op.vendorExtensions.put("op", deco);
        return declares;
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

    /** The imports of every model file come from the shared generator's plan. */
    @Override
    protected boolean plansModelImports() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected List<String> templateUses(
            final DecidedModel view, final Map<ModelId, DecidedModel> all) {
        return NodeModelDescriptor.fixedUses(view, all);
    }

    /** Inline enum name to its values, for every inline enum an API file has declared so far. */
    private final Map<String, Object> declaredInlineEnums = new HashMap<>();

    /**
     * The rows of {@code NESTED_MODELS} for one model: each property that holds another model, directly,
     * as list items or as map values, with the name of that model and whether the property is a map.
     */
    static List<Map<String, Object>> nestedModelRows(final CodegenModel model) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final CodegenProperty prop : model.vars) {
            final Object view = prop.vendorExtensions.get("decided");
            if (!(view instanceof io.github.mridang.codegen.generators.model.DecidedModel.Field)) {
                continue;
            }
            final io.github.mridang.codegen.generators.model.Shape shape =
                    ((io.github.mridang.codegen.generators.model.DecidedModel.Field) view).shape();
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

    /** Puts the documentation comments of a model and of its properties on them, as the template prints them. */
    private void writeDocBlocks(CodegenModel model) {
        final Object view = model.vendorExtensions.get("decided");
        if (!(view instanceof DecidedModel)) {
            return;
        }
        final DecidedModel decidedModel = (DecidedModel) view;
        model.vendorExtensions.put("nodeAdditionalValueType",
                decidedModel.typedAdditionalProperties() ? decidedModel.additionalPropertiesType() : "unknown");
        final DocText text = docText();
        final boolean deprecated = ((DecidedModel) view).notedDeprecated();
        final ExternalDocumentation docs = model.externalDocumentation;
        model.vendorExtensions.put("nodeEnumDoc", schemaDocBlock(text, model.description, null, deprecated));
        model.vendorExtensions.put("nodeSchemaDoc", schemaDocBlock(text, model.description, docs, deprecated));
        model.vendorExtensions.put("nodeTupleDoc", schemaDocBlock(text, model.description, null, false));
        for (final CodegenProperty property : model.vars) {
            final Object field = property.vendorExtensions.get("decided");
            if (field instanceof DecidedModel.Field) {
                property.vendorExtensions.put("nodePropertyDoc",
                        propertyDocBlock(text, property, ((DecidedModel.Field) field).notedDeprecated(),
                                ((DecidedModel.Field) field).notedReadOnly(),
                                ((DecidedModel.Field) field).notedWriteOnly()));
                final DecidedModel.Field decided = (DecidedModel.Field) field;
                property.vendorExtensions.put("nodeDeclaration", fieldDeclaration(
                        decided.name(), decided.required(), decided.typeText(), decided.defaultText()));
            }
        }
    }

    /**
     * A property as its class declares it: optional, definitely assigned when it is required and has no
     * default, or initialised with its default.
     */
    static String fieldDeclaration(String name, boolean required, String type, @Nullable String defaultText) {
        final String marker = !required ? "?" : defaultText == null ? "!" : "";
        return name + marker + ": " + type + (defaultText == null ? "" : " = " + defaultText);
    }

    /** The documentation comment above a schema's declaration, empty when there is nothing to say. */
    static String schemaDocBlock(DocText text, @Nullable String description, @Nullable ExternalDocumentation docs,
            boolean deprecated) {
        final List<String> body = new ArrayList<>();
        if (description != null) {
            // Without a deprecation note the comment prints the external documentation object here (kept as is).
            body.add(" * " + text.comment(!deprecated && docs != null ? docs.toString() : description));
        }
        if (deprecated) {
            if (description != null) {
                body.add(" *");
            }
            body.add(" * @deprecated This schema is deprecated.");
        } else if (description != null && docs != null) {
            body.add(" *");
        }
        if (docs != null) {
            body.add(" * @see {@link " + (docs.getUrl() == null ? "" : Escapers.HTML.escape(docs.getUrl())) + "} "
                    + text.line(docs.getDescription() == null ? "" : docs.getDescription()));
        }
        return body.isEmpty() ? "" : "/**\n" + String.join("\n", body) + "\n */\n";
    }

    /**
     * The documentation above a property: one comment holding every tag when the property is described,
     * otherwise a one-line comment per tag, or only the deprecation note of a deprecated property.
     */
    static String propertyDocBlock(DocText text, CodegenProperty property, boolean deprecated, boolean readOnly,
            boolean writeOnly) {
        final boolean described = property.description != null;
        if (!described && deprecated) {
            return "  /** @deprecated This property is deprecated. */\n";
        }
        final List<String> constraints = new ArrayList<>();
        if (property.pattern != null) {
            constraints.add("@pattern " + text.line(property.pattern));
        }
        addTag(constraints, text, "minLength", property.getMinLength());
        addTag(constraints, text, "maxLength", property.getMaxLength());
        addTag(constraints, text, "minimum", property.getMinimum());
        addTag(constraints, text, "maximum", property.getMaximum());
        addTag(constraints, text, "multipleOf", property.getMultipleOf());
        addTag(constraints, text, "minItems", property.getMinItems());
        addTag(constraints, text, "maxItems", property.getMaxItems());
        final List<String> examples = new ArrayList<>();
        if (property.example != null) {
            examples.add("@example " + text.comment(property.example));
        }
        final Object named = property.vendorExtensions.get("pluralExamples");
        for (final Object example : named instanceof List ? (List<?>) named : List.of()) {
            final Map<?, ?> entry = (Map<?, ?>) example;
            examples.add("@example " + text.line(entry.get("summary") + " - " + entry.get("value")));
        }
        final List<String> tags = new ArrayList<>(described ? examples : constraints);
        tags.addAll(described ? constraints : examples);
        if (readOnly) {
            tags.add("@readonly");
        }
        if (writeOnly) {
            tags.add("@writeOnly");
        }
        final StringBuilder out = new StringBuilder();
        if (!described) {
            tags.forEach(tag -> out.append("  /** ").append(tag).append(" */\n"));
            return out.toString();
        }
        if (deprecated) {
            tags.add("@deprecated This property is deprecated.");
        }
        out.append("  /**\n   * ").append(text.comment(property.description)).append('\n');
        tags.forEach(tag -> out.append("   * ").append(tag).append('\n'));
        return out.append("   */\n").toString();
    }

    private static void addTag(List<String> tags, DocText text, String name, @Nullable Object value) {
        if (value != null) {
            tags.add("@" + name + " " + text.comment(value.toString()));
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
                writeDocBlocks(modelMap.getModel());
                final Object libraries = extensions.get("libraryImportLines");
                final Object models = extensions.get("modelImportLines");
                if (libraries == null || models == null) {
                    continue;
                }
                final StringBuilder block = new StringBuilder();
                final Map<String, String> modelByModule = new TreeMap<>();
                for (final Object line : (List<?>) models) {
                    final String text = line.toString();
                    final int from = text.indexOf("from '");
                    modelByModule.put(text.substring(from + 6, text.indexOf('\'', from + 6)), text);
                }
                modelByModule.values().forEach(line -> block.append(line).append('\n'));
                final Map<String, TreeSet<String>> namesByModule = new TreeMap<>();
                for (final Object line : (List<?>) libraries) {
                    final String path = line.toString();
                    final int hash = path.indexOf('#');
                    namesByModule
                            .computeIfAbsent(path.substring(0, hash), module -> new TreeSet<>())
                            .add(path.substring(hash + 1));
                }
                final List<String> modules = new ArrayList<>(namesByModule.keySet());
                modules.sort(Comparator.comparingInt(BetterNodeCodegen::importRank));
                for (final String module : modules) {
                    block.append("import { ")
                            .append(String.join(", ", namesByModule.get(module)))
                            .append(" } from '")
                            .append(module)
                            .append("';\n");
                }
                if (block.length() > 0) {
                    extensions.put("importBlock", block.toString());
                }
            }
        }
        return result;
    }

    /** Sort rank of a module: the generated models, then the packages, then the parent directory. */
    private static int importRank(final String module) {
        if (module.startsWith("./")) {
            return 0;
        }
        return module.startsWith("../") ? 2 : 1;
    }

    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header is text on the wire, so a format the kind does not parse (a date, a uuid) stays a
         * string; a date-time is a Date. */
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.MARKED, (kind, declared) -> {
                    switch (kind) {
                        case LONG:
                            return "bigint".equals(declared)
                                    ? ResponseHeaderDialect.Value.of(
                                            "bigint", ResponseHeaderDialect.Parser.INT64, "parseInt64Header")
                                    : ResponseHeaderDialect.Value.of(
                                            "number", ResponseHeaderDialect.Parser.INTEGER, "parseIntegerHeader");
                        case INTEGER:
                            return ResponseHeaderDialect.Value.of(
                                    "number", ResponseHeaderDialect.Parser.INTEGER, "parseIntegerHeader");
                        case NUMBER:
                            return ResponseHeaderDialect.Value.of(
                                    "number", ResponseHeaderDialect.Parser.DOUBLE, "parseNumberHeader");
                        case BOOLEAN:
                            return ResponseHeaderDialect.Value.of(
                                    "boolean", ResponseHeaderDialect.Parser.BOOLEAN, "parseBooleanHeader");
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of(
                                    "Date", ResponseHeaderDialect.Parser.DATE_TIME, "parseDateTimeHeader");
                        default:
                            return ResponseHeaderDialect.Value.text("string");
                    }
                })
                .fields((item, list) -> list ? "Array<" + item + ">" : item)
                .fieldNames((wireName, varName) -> toParamName(wireName));
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        final String fileName = NamingConvention.KEBAB_CASE.apply(headers.className());
        return Map.of("api/response_headers.mustache",
                Path.of(outputFolder, "src", "api", "options", fileName + ".ts").toString());
    }

    @Override
    protected void responseHeadersWritten(String className) {
        responseHeadersClassNames.add(className);
        additionalProperties.put("hasAnyOptionsClasses", true);
    }

}
