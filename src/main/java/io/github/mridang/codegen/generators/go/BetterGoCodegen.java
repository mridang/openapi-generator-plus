package io.github.mridang.codegen.generators.go;

import com.samskivert.mustache.Escapers;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import com.google.common.base.Splitter;
import com.samskivert.mustache.Mustache;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.swagger.v3.oas.models.media.Schema;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Go API client that uses net/http for transport
 * and encoding/json for model serialization. All exported
 * identifiers use PascalCase per Go convention, while
 * unexported fields use camelCase. Filenames use snake_case.
 * The formatter pass invokes gofmt inside Docker to enforce
 * canonical Go formatting.
 */
@SuppressWarnings("unused")
public class BetterGoCodegen extends AbstractBetterCodegen {

    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_error.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(
                        outputFolder,
                        "pkg",
                        "errors",
                        org.openapitools.codegen.utils.StringUtils.underscore(className) + ".go")
                .toString();
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterGoCodegen.class);

    /**
     * Matches a Go data type that names the generated {@code models} wrapper
     * type {@code DateTime} as a whole word, including inside {@code []},
     * {@code *} and {@code map[...]} compositions.
     */
    private static final Pattern WRAPPER_TYPE = Pattern.compile("\\bDateTime\\b");

    /**
     * The behaviour id of the environment-failure test of each named scheme authenticator:
     * authscheme004 to authscheme008 name the scheme, so each test carries one id in its `// bhv:` line.
     */
    private static final Map<String, String> FAILS_NAMING_IDS = new HashMap<>();

    static {
        FAILS_NAMING_IDS.put("AdminBasicAuthenticator", "authscheme004");
        FAILS_NAMING_IDS.put("ApiKeyHeaderAuthenticator", "authscheme005");
        FAILS_NAMING_IDS.put("ApiKeyQueryAuthenticator", "authscheme006");
        FAILS_NAMING_IDS.put("SessionCookieAuthenticator", "authscheme007");
        FAILS_NAMING_IDS.put("SsoAuthAuthenticator", "authscheme008");
    }

    private static final String OPTION_REPOSITORY_URL = "repositoryUrl";
    private static final String OPTION_HOMEPAGE_URL = "homepageUrl";
    private static final String OPTION_AUTHORS = "authors";
    private static final String OPTION_DOCUMENTATION_URL = "documentationUrl";
    private static final String OPTION_ISSUE_TRACKER_URL = "issueTrackerUrl";

    protected String packageName = "openapiclient";
    protected String packageVersion = "1.0.0";

    /** One entry per security scheme, the fields of the generated {@code Credentials} struct. */
    private final List<Map<String, Object>> credentialSchemes = new ArrayList<>();

    /** One entry per per-scheme authenticator, read by {@code scheme_authenticator_test}. */
    private final List<Map<String, Object>> schemeAuthTests = new ArrayList<>();

    /**
     * Initializes type mappings, template paths, and reserved
     * words for the Go language. Type mappings convert OpenAPI
     * types to their Go equivalents (e.g. integer to int32,
     * DateTime to the generated models.DateTime wrapper). Reserved words are loaded from a
     * bundled word-list to avoid generating identifiers that
     * clash with Go keywords and predeclared identifiers.
     */
    public BetterGoCodegen() {
        declareImportFlags();
        outputFolder = Path.of("generated-code", "go").toString();
        embeddedTemplateDir = templateDir = "templates/go";

        modelTemplateFiles.put("models/model.mustache", ".go");
        apiTemplateFiles.put("api/api.mustache", ".go");

        modelPackage = "";
        apiPackage = "";

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated Go module (default: 1.0.0).").defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString(OPTION_REPOSITORY_URL,
                "Source repository URL, written to the README."));
        cliOptions.add(CliOption.newString(OPTION_HOMEPAGE_URL,
                "Project homepage URL, written to the README."));
        cliOptions.add(CliOption.newString(OPTION_AUTHORS,
                "Comma-separated author names, written to the README."));
        cliOptions.add(CliOption.newString(OPTION_DOCUMENTATION_URL,
                "Documentation URL, written to the README (optional)."));
        cliOptions.add(CliOption.newString(OPTION_ISSUE_TRACKER_URL,
                "Issue tracker URL, written to the README (optional)."));
    }

    /**
     * Go's model name casing, reserved words, reserved-word escape and enum member forms are
     * declared in its descriptor and applied by the shared layer.
     */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return GoModelDescriptor.DESCRIPTOR;
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "go-plus";
    }


    /** The server selector leads the Options object, required or not. */
    @Override
    protected ServerPlacement serverPlacement() {
        return ServerPlacement.MOVED_BEFORE_OPTIONS;
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Go client with net/http.";
    }

    /**
     * Declares Go as the target language so that the framework
     * can apply language-specific post-processing steps.
     */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.GO;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "testdata";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "spec";
    }

    /** Go ships an adapter on the OpenTelemetry API in the subpackage {@code pkg/otelhook}. */
    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        return "golang:1.26@sha256:2d6c80227255c3112a4d08e67ba98e58efd3846daf15d9d7d4c389565d881b1a";
    }

    /** {@inheritDoc} */
    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            // goimports is built once and kept on the shared cache volume.
            "export GOBIN=/cache/go-bin GOCACHE=/cache/go-build PATH=\"$PATH:/cache/go-bin\"",
            "[ -x /cache/go-bin/goimports ] || go install golang.org/x/tools/cmd/goimports@v0.45.0",
            "go mod tidy",
            "goimports -w .",
            // Drops the element type a composite literal repeats from its container.
            "gofmt -s -w ."
        };
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "pkg";
    }

    /**
     * Resolves user-supplied options and registers all
     * supporting files for the Go package structure.
     * Sets up the package layout including models, API
     * classes, errors, auth, configuration, and serializers
     * all in the root package directory.
     */
    @Override
    public void processOpts() {
        super.processOpts();
        packageName = getPropertyOrDefault("packageName", packageName);
        packageVersion = versionFromOptionOrSpec("packageVersion", packageVersion, io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageName", packageName);
        additionalProperties.put("userAgentDefault", packageName + "/" + packageVersion + " (go)");

        additionalProperties.put("schemeAuthTests", schemeAuthTests);
        additionalProperties.put(
                "goHeader",
                new GoFileHeader(additionalProperties, this::headerCommentText, text -> docText().comment(text)));

        /* Package metadata options: the README shows only the ones that were given. */
        final List<Map<String, String>> authorsList = new ArrayList<>();
        final Object authorsOption = additionalProperties.get(OPTION_AUTHORS);
        if (authorsOption != null) {
            for (final String author : Splitter.on(',').split(String.valueOf(authorsOption))) {
                if (!author.trim().isEmpty()) {
                    authorsList.add(Map.of("name", author.trim()));
                }
            }
        }
        additionalProperties.put("authorsList", authorsList);
        additionalProperties.put("hasAuthors", !authorsList.isEmpty());
        boolean hasProjectUrls = false;
        for (final String urlOption :
                new String[] {
                    OPTION_REPOSITORY_URL,
                    OPTION_HOMEPAGE_URL,
                    OPTION_DOCUMENTATION_URL,
                    OPTION_ISSUE_TRACKER_URL
                }) {
            final Object value = additionalProperties.get(urlOption);
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                hasProjectUrls = true;
            } else {
                additionalProperties.remove(urlOption);
            }
        }
        additionalProperties.put("hasProjectUrls", hasProjectUrls);

        additionalProperties.put(
                "pascalcase",
                (Mustache.Lambda)
                        (fragment, writer) ->
                                writer.write(
                                        goIdentifier(
                                                NamingConvention.PASCAL_CASE.apply(
                                                        fragment.execute()))));

        additionalProperties.put(
                "goStringLiteral",
                (Mustache.Lambda)
                        (fragment, writer) -> writer.write(goStringBody(fragment.execute())));

        setModelPackage("");
        setApiPackage("");

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        filePlan.add("client.mustache", "pkg", clientClassFile + ".go");
        additionalProperties.put("credentialSchemes", credentialSchemes);
        filePlan.add("credentials.mustache", "pkg", "credentials.go");

        filePlan.when(FileCondition.EXAMPLES, () -> {
            filePlan.add(
                            "examples/quickstart.mustache", "examples/quickstart", "main.go");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(
                            "test/testcontainers_helper_test.mustache",
                            "test",
                            "testcontainers_helper_test.go");
            filePlan.add(
                            "test/api/pet_api_test.mustache", "test", "pet_api_test.go");
            /* Golden only: it is written against the fixture's own operations. */
            filePlan.add(
                            "test/paginator_test.mustache", "pkg", "paginator_test.go");
            filePlan.add(
                            "test/tuple_test.mustache", "pkg/tuple", "tuple_test.go");
            filePlan.add("test/model_test.mustache", "test", "model_test.go");
            filePlan.add("test/readme_test.mustache", "test", "readme_test.go");
            filePlan.add("test/skills_test.mustache", "test", "skills_test.go");
            filePlan.add(
                            "test/api/store_api_test.mustache", "test", "store_api_test.go");
            filePlan.add(
                            "test/default_api_client_test.mustache",
                            "test",
                            "default_api_client_test.go");
            filePlan.add(
                            "test/object_serializer_test.mustache",
                            "pkg",
                            "object_serializer_test.go");
            filePlan.add(
                            "test/iso8601_test.mustache",
                            "test",
                            "iso8601_test.go");
            filePlan.add(
                            "test/base_api_test.mustache",
                            "test",
                            "base_api_test.go");
            filePlan.add(
                            "test/metadata_test.mustache",
                            "test",
                            "metadata_test.go");
            filePlan.add(
                            "test/composed_schema_test.mustache",
                            "test",
                            "composed_schema_test.go");
            filePlan.add(
                            "test/client_test.mustache",
                            "test",
                            "client_test.go");
            filePlan.add(
                            "test/api_error_test.mustache",
                            "test",
                            "api_error_test.go");
            filePlan.add(
                            "test/server_configuration_test.mustache",
                            "test",
                            "server_configuration_test.go");
            filePlan.add(
                            "test/server_variable_test.mustache",
                            "test",
                            "server_variable_test.go");
            filePlan.add(
                            "test/otelhook_test.mustache", "test", "otelhook_test.go");
            filePlan.add(
                            "test/api_result_test.mustache",
                            "test",
                            "api_result_test.go");
        });

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            filePlan.add(
                            "test/value_serializer_test.mustache",
                            "pkg",
                            "value_serializer_test.go");
            filePlan.add(
                            "test/header_selector_test.mustache",
                            "pkg",
                            "header_selector_test.go");
            filePlan.add(
                            "test/configuration_test.mustache",
                            "test",
                            "configuration_test.go");
            filePlan.add(
                            "test/transport_options_test.mustache",
                            "test",
                            "transport_options_test.go");
            filePlan.add(
                            "test/trace_context_util_test.mustache",
                            "pkg",
                            "trace_context_util_test.go");
            filePlan.add(
                            "test/call_hook_test.mustache", "pkg", "call_hook_test.go");
            filePlan.add(
                            "test/event_stream_test.mustache", "pkg", "event_stream_test.go");
            filePlan.add(
                            "test/default_api_client_unit_test.mustache",
                            "pkg",
                            "default_api_client_unit_test.go");
            filePlan.add(
                            "test/base_api_unit_test.mustache",
                            "pkg",
                            "base_api_test.go");
            filePlan.add(
                            "test/request_option_test.mustache",
                            "pkg",
                            "request_option_test.go");
        });
    }

    /** {@inheritDoc} */
    @Override
    protected void planFiles() {
        
                filePlan.add("readme.mustache", "", "README.md");
                filePlan.add("skills.mustache", "", "SKILLS.md");
                filePlan.add("doc.mustache", "pkg", "doc.go");
                filePlan.add("configuration.mustache", "pkg", "configuration.go");
                filePlan.add(
                        "transport_options.mustache", "pkg", "transport_options.go");
                filePlan.add(
                        "server_configuration.mustache", "pkg", "server_configuration.go");
                filePlan.add("servers.mustache", "pkg", "servers.go");
                filePlan.add(
                        "errors/root_error.mustache", "pkg/errors", errorPrefixSnake() + "_exception.go");
                filePlan.add("api_error.mustache", "pkg/errors", "api_exception.go");
                filePlan.add(
                        "errors/client_error.mustache", "pkg/errors", "client_exception.go");
                filePlan.add(
                        "errors/server_error.mustache", "pkg/errors", "server_exception.go");
                filePlan.add(
                        "errors/bad_request_error.mustache",
                        "pkg/errors",
                        "bad_request_exception.go");
                filePlan.add(
                        "errors/unauthorized_error.mustache",
                        "pkg/errors",
                        "unauthorized_exception.go");
                filePlan.add(
                        "errors/forbidden_error.mustache", "pkg/errors", "forbidden_exception.go");
                filePlan.add(
                        "errors/not_found_error.mustache", "pkg/errors", "not_found_exception.go");
                filePlan.add(
                        "errors/conflict_error.mustache", "pkg/errors", "conflict_exception.go");
                filePlan.add(
                        "errors/payment_required_error.mustache", "pkg/errors", "payment_required_exception.go");
                filePlan.add(
                        "errors/method_not_allowed_error.mustache", "pkg/errors", "method_not_allowed_exception.go");
                filePlan.add(
                        "errors/request_timeout_error.mustache", "pkg/errors", "request_timeout_exception.go");
                filePlan.add(
                        "errors/gone_error.mustache", "pkg/errors", "gone_exception.go");
                filePlan.add(
                        "errors/payload_too_large_error.mustache", "pkg/errors", "payload_too_large_exception.go");
                filePlan.add(
                        "errors/unsupported_media_type_error.mustache", "pkg/errors", "unsupported_media_type_exception.go");
                filePlan.add(
                        "errors/locked_error.mustache", "pkg/errors", "locked_exception.go");
                filePlan.add(
                        "errors/not_implemented_error.mustache", "pkg/errors", "not_implemented_exception.go");
                filePlan.add(
                        "errors/bad_gateway_error.mustache", "pkg/errors", "bad_gateway_exception.go");
                filePlan.add(
                        "errors/service_unavailable_error.mustache", "pkg/errors", "service_unavailable_exception.go");
                filePlan.add(
                        "errors/gateway_timeout_error.mustache", "pkg/errors", "gateway_timeout_exception.go");
                filePlan.add(
                        "errors/unprocessable_entity_error.mustache",
                        "pkg/errors",
                        "unprocessable_entity_exception.go");
                filePlan.add(
                        "errors/too_many_requests_error.mustache",
                        "pkg/errors",
                        "too_many_requests_exception.go");
                filePlan.add(
                        "errors/internal_server_error.mustache",
                        "pkg/errors",
                        "internal_server_error_exception.go");
                filePlan.add(
                        "errors/network_error.mustache", "pkg/errors", "network_exception.go");
                filePlan.add(
                        "errors/network_timeout_error.mustache",
                        "pkg/errors",
                        "network_timeout_exception.go");
                filePlan.add(
                        "errors/stream_error.mustache", "pkg/errors", "stream_exception.go");
                filePlan.add(
                        "errors/response_too_large_error.mustache",
                        "pkg/errors",
                        "response_too_large_exception.go");
                filePlan.add(
                        "errors/pagination_error.mustache", "pkg/errors", "pagination_exception.go");
                filePlan.add(
                        "errors/serialization_error.mustache",
                        "pkg/errors",
                        "serialization_exception.go");
                filePlan.add(
                        "errors/oauth2_server_error.mustache",
                        "pkg/errors",
                        "oauth2_server_exception.go");
                filePlan.add(
                        "errors/oauth2_token_error.mustache",
                        "pkg/errors",
                        "oauth2_token_exception.go");
                filePlan.add("errors_exports.mustache", "pkg", "errors.go");
                filePlan.add("header_selector.mustache", "pkg", "header_selector.go");
                filePlan.add(
                        "object_serializer.mustache", "pkg", "object_serializer.go");
                filePlan.add("iso8601.mustache", "pkg", "iso8601.go");
                filePlan.add("value_serializer.mustache", "pkg", "value_serializer.go");
                filePlan.add(
                        "trace_context_util.mustache", "pkg", "trace_context_util.go");
                filePlan.add("call_hook.mustache", "pkg", "call_hook.go");
                filePlan.add("otelhook.mustache", "pkg/otelhook", "otelhook.go");
                filePlan.add("api_response.mustache", "pkg", "api_http_response.go");
                filePlan.add("api_result.mustache", "pkg", "api_result.go");
                filePlan.add(
                        "api_stream_response.mustache", "pkg", "api_stream_response.go");
                filePlan.add("body_source_alias.mustache", "pkg", "body_source.go");
                filePlan.add(
                        "body_source.mustache", "pkg/internal/bodysource", "body_source.go");
                filePlan.add("page.mustache", "pkg", "page.go");
                filePlan.add("paginator.mustache", "pkg", "paginator.go");
                filePlan.add("link_header.mustache", "pkg", "link_header.go");
                filePlan.add("byte_stream.mustache", "pkg", "byte_stream.go");
                filePlan.add("event_stream.mustache", "pkg", "event_stream.go");
                filePlan.add(
                        "server_sent_event.mustache", "pkg", "server_sent_event.go");
                filePlan.add(
                        "json_lines_stream.mustache", "pkg", "json_lines_stream.go");
                filePlan.add("sse_stream.mustache", "pkg", "sse_stream.go");
                filePlan.add("api_client.mustache", "pkg", "api_client.go");
                filePlan.add(
                        "default_api_client.mustache", "pkg", "default_api_client.go");
                filePlan.add("base_api.mustache", "pkg", "base_api.go");
                filePlan.add(
                        "constraint_validator.mustache", "pkg", "constraint_validator.go");
                filePlan.add("request_option.mustache", "pkg", "request_option.go");
                filePlan.add("path_utils.mustache", "pkg", "path_utils.go");
                filePlan.add("authenticator.mustache", "pkg", "authenticator.go");
                filePlan.add("go_mod.mustache", "", "go.mod");
                filePlan.add("makefile.mustache", "", "Makefile");
                filePlan.add("editorconfig.mustache", "", ".editorconfig");
                filePlan.add("gitignore.mustache", "", ".gitignore");
                filePlan.add(
                        "dev_dependencies.mustache",
                        ".openapi-generator",
                        "DEV-DEPENDENCIES");
                filePlan.add("golangci.mustache", "", ".golangci.yml");
                filePlan.add("models/set.mustache", "pkg/models", "set.go");
                filePlan.add(
                        "models/json_marshal.mustache", "pkg/models", "json_marshal.go");
                filePlan.add(
                        "internal/protoduration.mustache",
                        "pkg/internal/protoduration",
                        "protoduration.go");
                filePlan.add(
                        "internal/exactdecimal.mustache",
                        "pkg/internal/exactdecimal",
                        "exactdecimal.go");
                filePlan.add(
                        "internal/clock.mustache",
                        "pkg/internal/clock",
                        "clock.go");
                filePlan.add(
                        "internal/tuple.mustache",
                        "pkg/tuple",
                        "tuple.go");
                filePlan.add(
                        "models/date_time.mustache", "pkg/models", "date_time.go");
    }

    /**
     * Names the local variable that unmarshals one union variant from the variant's name. A
     * predeclared identifier such as {@code string} is never used as the name, since the local
     * would shadow the type it is declared with.
     */
    String goVarName(final String variant) {
        final String name = Character.toLowerCase(variant.charAt(0)) + variant.substring(1);
        return reservedWords.contains(name) || IMPORTED_PACKAGE_NAMES.contains(name) ? name + "Value" : name;
    }

    /**
     * The package names the generated Go files import. A local named one of these would shadow the
     * package in its function (a union variant {@code Decimal} unmarshalled into {@code decimal} hid the
     * decimal package, and the file then failed to compile), so such a local takes the {@code Value}
     * suffix like a predeclared identifier does.
     */
    private static final Set<String> IMPORTED_PACKAGE_NAMES = Set.of(
            "bytes", "civil", "context", "decimal", "errors", "fmt", "io", "iter", "json", "maps", "math",
            "netip", "slices", "strconv", "strings", "time", "tuple", "url", "uuid", "base64", "sort", "sync",
            "atomic", "reflect", "os", "net", "http", "log", "regexp", "filepath", "multipart", "mime",
            "rand", "sha256", "tls", "x509", "gzip", "iso8601", "protoduration", "exactdecimal");

    /** {@inheritDoc} */
    @Override
    protected String escapeStringDefault(final String text) {
        return GoModelDescriptor.DESCRIPTOR.escapeString(text);
    }

    /** {@inheritDoc} */
    @Override
    protected Map<String, String> getOperationContextFlags() {
        return Map.of(
                "type:io.Reader", "hasIoImport",
                "type:uuid.UUID", "hasUuidImport",
                "type:netip.Addr", "hasNetipImport",
                "type:civil.Date", "hasCivilImport",
                "type:time.Duration", "hasTimeImport",
                "type:decimal.Decimal", "hasDecimalImport",
                "servers", "hasStringsImport",
                "cookieParams", "hasStringsImport");
    }

    /** {@inheritDoc} */
    @Override
    protected List<FileContentFixup> getFileContentFixups() {
        return List.of(new FileContentFixup(
                ".go",
                Pattern.compile(", \\)"),
                ")"));
    }

    /**
     * Adds to the row of one Options parameter the lists the options template loops over.
     *
     * @param param the row, with its Go name, reader flag and enum already set
     * @param required whether the parameter must be given
     * @param doc how text is written in a comment
     */
    @SuppressWarnings("unchecked")
    static void prepareOptionsParameter(final Map<String, Object> param, final boolean required,
            final DocText doc) {
        final boolean reader = isSet(param.get("isReader"));
        param.put("goRequiredFields", OptionalBlock.when(required));
        param.put("goPointerMarks", OptionalBlock.when(required && isSet(param.get("requiredNullable"))));
        param.put("goReaderFields", OptionalBlock.when(!required && reader));
        param.put("goPointerFields", OptionalBlock.when(!required && !reader));
        final Object description = param.get("description");
        param.put("goDescriptions", OptionalBlock.of(isSet(description) ? description : null));
        param.put("goDeprecations", OptionalBlock.when(isSet(param.get("deprecated"))));
        param.put("goDeprecationSeparators",
                OptionalBlock.when(isSet(param.get("deprecated")) && isSet(description)));
        final boolean enumerated = isSet(param.get("enumTypeName"));
        param.put("goEnums", OptionalBlock.when(enumerated));
        param.put("goStringEnums", OptionalBlock.when(enumerated && isSet(param.get("isStringEnum"))));
        param.put("goIntegerEnums", OptionalBlock.when(enumerated && !isSet(param.get("isStringEnum"))));
        final Object values = param.get("enumValues");
        for (final Object value : values instanceof List ? (List<?>) values : List.of()) {
            final Map<String, Object> constant = (Map<String, Object>) value;
            final Object note = constant.get("enumDescription");
            constant.put("goComments", OptionalBlock.of(isSet(note)
                    ? doc.line(DocText.Unescape.DOUBLE_QUOTED.apply(String.valueOf(note))) : null));
        }
    }

    /** {@inheritDoc} */
    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        final Set<String> goPrimitives =
                Set.of(
                        "string", "bool", "int32", "int64", "float32", "float64",
                        "any", "byte", "[]byte");
        boolean hasModelImport = false;
        boolean hasIoImport = false;
        boolean hasBodySourceImport = false;
        boolean hasUuidImport = false;
        boolean hasNetipImport = false;
        boolean hasCivilImport = false;
        boolean hasTimeImport = false;
        boolean hasDecimalImport = false;
        boolean hasIntEnum = false;
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("name", optionsFieldName(p.paramName));
            param.put("isReader", "io.Reader".equals(p.dataType) || "*BodySource".equals(p.dataType));
            final String className = options.className();
            /* An inline enum parameter is a named type with a constant per allowed
             * value, like an inline enum on a model (F876). */
            final boolean inlineEnum =
                    p.isEnum
                            && !p.isContainer
                            && p._enum != null
                            && !p._enum.isEmpty()
                            && (p.isString || p.isInteger || p.isLong);
            if (inlineEnum) {
                final String optionsBase =
                        className.endsWith("Options")
                                ? className.substring(0, className.length() - "Options".length())
                                : className;
                final String enumType = optionsBase + optionsFieldName(p.paramName);
                final String enumBase = p.isInteger ? "int32" : p.isLong ? "int64" : "string";
                final List<Map<String, Object>> enumValues = new ArrayList<>();
                final Set<String> usedNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                for (final String value : p._enum) {
                    final Map<String, Object> declared = declaredEnumVar(p.allowableValues, value);
                    final String memberName =
                            declared != null && Boolean.TRUE.equals(declared.get("nameSupplied"))
                                    ? String.valueOf(declared.get("name"))
                                    : toEnumVarName(value, enumBase);
                    String constName = enumType + memberName;
                    while (!usedNames.add(constName)) {
                        constName = constName + "2";
                    }
                    final Map<String, Object> constant = new LinkedHashMap<>();
                    constant.put("constName", constName);
                    constant.put(
                            "literal",
                            "string".equals(enumBase) ? "\"" + goStringBody(value) + "\"" : value);
                    if (declared != null && declared.get("enumDescription") != null) {
                        constant.put("enumDescription", String.valueOf(declared.get("enumDescription")));
                    }
                    enumValues.add(constant);
                }
                param.put("enumTypeName", enumType);
                param.put("enumBase", enumBase);
                param.put("isStringEnum", "string".equals(enumBase));
                param.put("enumValues", enumValues);
                param.put("dataType", enumType);
                if (!"string".equals(enumBase)) {
                    hasIntEnum = true;
                }
            }
            // A date-time options param emits the generated
            // models.DateTime wrapper, which is reported as a
            // primitive (or sits inside a map) and would otherwise skip the model
            // import. Detected on the raw dataType, as a whole word so a user model
            // that merely ends in "DateTime" does not match.
            final String dataType = p.dataType;
            if (dataType != null && dataType.contains("BodySource")) {
                hasBodySourceImport = true;
            }
            final String baseType =
                    dataType == null ? "" : dataType.replace("[]", "").replace("*", "");
            if (dataType != null && WRAPPER_TYPE.matcher(dataType).find()) {
                hasModelImport = true;
            } else if ((p.isFile && dataType != null && !dataType.contains("BodySource"))
                    || (dataType != null && dataType.contains("io.Reader"))) {
                hasIoImport = true;
            } else if (dataType != null && dataType.contains("uuid.UUID")) {
                hasUuidImport = true;
            } else if (dataType != null && dataType.contains("netip.Addr")) {
                hasNetipImport = true;
            } else if (dataType != null && dataType.contains("civil.Date")) {
                hasCivilImport = true;
            } else if (dataType != null && dataType.contains("time.Duration")) {
                hasTimeImport = true;
            } else if (dataType != null && dataType.contains("decimal.Decimal")) {
                hasDecimalImport = true;
            } else if ((!p.isPrimitiveType || p.isEnumRef)
                    && dataType != null
                    && !goPrimitives.contains(baseType)
                    && !baseType.startsWith("map[")
                    && !baseType.equals("uuid.UUID")
                    && !baseType.equals("civil.Date")
                    && !baseType.equals("time.Duration")
                    && !baseType.equals("decimal.Decimal")
                    && !baseType.equals("BodySource")) {
                /* The models package also holds helper types a parameter can print, such as Set. */
                hasModelImport = true;
            }
            prepareOptionsParameter(param, p.required, docText());
            /* A model the decided type names inside a map needs the dot-import too. */
            hasModelImport |= !decidedModels(p).isEmpty();
        }

        context.put("packageName", "options");
        context.put("hasIntEnum", hasIntEnum);
        context.put("moduleName", packageName);
        if (hasModelImport) {
            context.put("hasModelImport", true);
        }
        if (hasIoImport) {
            context.put("hasIoImport", true);
        }
        if (hasBodySourceImport) {
            context.put("hasBodySourceImport", true);
        }
        if (hasUuidImport) {
            context.put("hasUuidImport", true);
        }
        if (hasNetipImport) {
            context.put("hasNetipImport", true);
        }
        if (hasCivilImport) {
            context.put("hasCivilImport", true);
        }
        if (hasTimeImport) {
            context.put("hasTimeImport", true);
        }
        if (hasDecimalImport) {
            context.put("hasDecimalImport", true);
        }
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(getOutputDir(), "pkg", "options", fileName + ".go").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return "pkg/auth";
    }

    /** {@inheritDoc} */
    @Override
    protected String getOAuthDir() {
        return "pkg/auth/oauth";
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".go";
    }

    /**
     * Registers the Basic, Bearer and API-key authenticator tests. They must be
     * added here rather than in processOpts: the security-scheme flags are only
     * set once the spec has been read, so a check in processOpts always saw
     * them false and the tests were never generated.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        additionalProperties.put("hasSchemeBasic", hasBasicAuth);
        additionalProperties.put("hasSchemeBearer", hasBearerAuth);
        additionalProperties.put("hasSchemeApiKey", hasApiKeyAuth);
        additionalProperties.put("hasSchemeOAuth", hasAnyOAuth2 || hasOpenIdConnect);
        filePlan.when(FileCondition.DIGEST, () -> {
            /* D192: the module-internal seam the tests use to fix a digest answer's client nonce. */
            filePlan.add("internal/digestseam.mustache", "internal/digestseam", "digestseam.go");
        });
        filePlan.when(FileCondition.TESTS, () -> {
        filePlan.when(FileCondition.BASIC, () -> {
            filePlan.add(
                            "test/basic_authenticator_test.mustache",
                            "test",
                            "basic_authenticator_test.go");
        });
        filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                            "test/bearer_authenticator_test.mustache",
                            "test",
                            "bearer_authenticator_test.go");
        });
        filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                            "test/api_key_authenticator_test.mustache",
                            "test",
                            "api_key_authenticator_test.go");
        });
        filePlan.when(FileCondition.SCHEME_ENV_VARS, () -> {
            filePlan.add(
                            "test/scheme_authenticator_test.mustache",
                            "test",
                            "scheme_authenticator_test.go");
        });
        });
    }

    /**
     * The OAuth2 and OpenID Connect tests, each gated on the scheme it
     * exercises. Like the Basic, Bearer and API-key tests they are registered
     * once the spec has been read, never from processOpts.
     */
    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/oauth2_token_manager_test.mustache", "test", "oauth2_token_manager_test.go");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/oauth2_auth_code_authenticator_test.mustache", "test", "oauth2_authorization_code_authenticator_test.go");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/oauth2_pkce_unit_test.mustache", "pkg/auth/oauth", "oauth2_pkce_test.go");
            filePlan.add(FileCondition.IMPLICIT, "test/oauth2_implicit_authenticator_test.mustache", "test", "oauth2_implicit_authenticator_test.go");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/oauth2_client_credentials_authenticator_test.mustache", "test", "oauth2_client_credentials_authenticator_test.go");
            filePlan.add(FileCondition.PASSWORD, "test/oauth2_password_authenticator_test.mustache", "test", "oauth2_password_authenticator_test.go");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/openid_connect_authenticator_test.mustache", "test", "openid_connect_authenticator_test.go");
        });
    }

    /**
     * Renders the per-scheme authenticator. Every constructor takes the credentials as strings:
     * an empty one is read once, in the constructor, from the scheme's environment variable
     * (F862), and a credential that is neither passed nor set returns an error wrapping
     * {@code ErrMissingCredential}, so every constructor returns {@code (T, error)}. The
     * variable names come from the shared {@code envVars} entries of {@link #baseSchemeContext},
     * so all twelve languages read the same names. A Bearer scheme also gets a
     * {@code ...WithProvider} constructor that asks a token callback for every request.
     */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> envVars =
                (List<Map<String, Object>>) Objects.requireNonNull(ctx.get("envVars"));
        final Map<String, String> envNames = new HashMap<>();
        for (final Map<String, Object> envVar : envVars) {
            envNames.put(String.valueOf(envVar.get("field")), String.valueOf(envVar.get("envName")));
        }
        final boolean isBearer = spec.kind() == SchemeKind.BEARER;
        final String resolver = spec.isOAuth() ? "auth.ResolveCredential" : "ResolveCredential";
        ctx.put("package", spec.isOAuth() ? "oauth" : "auth");
        final List<String> imports = new ArrayList<>();
        if (spec.isOAuth()) {
            imports.add("\"" + packageName + "/pkg/auth\"");
        } else if (isBearer) {
            imports.add("\"fmt\"");
        }
        ctx.put("imports", imports);
        ctx.put("credentialResolver", resolver);
        ctx.put("isBearer", isBearer);
        final List<Map<String, Object>> constructorParams = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, Object> param = new HashMap<>();
            param.put("name", name);
            param.put("type", "string");
            param.put("envName", envNames.get(name));
            constructorParams.add(param);
        }
        ctx.put("constructorParams", constructorParams);
        ctx.put("superArgs", GoSchemeArguments.SUPER.of(spec));
        // Basic, Bearer, API-key and Digest base constructors validate their credentials and
        // return (T, error); the scheme wrapper forwards that error.
        ctx.put("fallible", spec.kind().validatesCredentials());
        if (spec.isPrimary()) {
            recordSchemeAuthTest(spec, envVars, isBearer, ctx);
        }
        final Map<String, Object> credentialScheme = new HashMap<>();
        credentialScheme.put("schemeId", spec.schemeName());
        credentialScheme.put("fieldName", goIdentifier(NamingConvention.PASCAL_CASE.apply(spec.schemeName())));
        if (spec.isPrimary()) {
            credentialSchemes.add(credentialScheme);
        }
        ctx.put("go", new GoSchemeView(ctx, modelDescriptor()::stringLiteral));
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * Records what {@code scheme_authenticator_test} needs to exercise one per-scheme
     * authenticator: its class and package, its base kind and its environment variables.
     */
    private void recordSchemeAuthTest(
            final SchemeAuthSpec spec,
            final List<Map<String, Object>> envVars,
            final boolean isBearer,
            final Map<String, Object> ctx) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", spec.className());
        /* D190: authscheme700 reads the metadata URL constant of the first scheme that declares one. */
        entry.put(
                "metadataUrlTest",
                Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))
                        && claimFirstScheme("metadata_url", spec));
        entry.put("oauth2MetadataUrl", ctx.get("oauth2MetadataUrl"));
        entry.put("failsNamingId", nullIfEmpty(FAILS_NAMING_IDS.getOrDefault((String) entry.get("className"), "")));
        entry.put("package", spec.isOAuth() ? "oauth" : "auth");
        final boolean isBasic = spec.kind() == SchemeKind.BASIC;
        entry.put("isBasic", isBasic);
        /* The basic-credential behaviours carry one behaviour id each, so only the
         * first Basic scheme names its tests with them (one test per id). */
        final boolean firstBasic = isBasic && schemeAuthTests.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("isBasic")));
        entry.put("firstBasic", firstBasic);
        /* The api-key behaviour ids name the first API-key scheme only, so one test name carries one id. */
        entry.put(
                "firstApiKey",
                spec.kind() == SchemeKind.API_KEY
                        && schemeAuthTests.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("firstApiKey"))));
        /* authscheme001 names the first scheme that does not carry the basic id, so one
         * test name never carries two behaviour ids. */
        entry.put(
                "firstEnvScheme",
                !firstBasic && schemeAuthTests.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("firstEnvScheme"))));
        /* The explicit-credential and reads-once behaviours carry one id each, so only the
         * first Bearer and the first API-key scheme name their tests with those ids. */
        final boolean firstBearer = isBearer && schemeAuthTests.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("firstBearer")));
        entry.put("firstBearer", firstBearer);
        final boolean isApiKey = spec.kind() == SchemeKind.API_KEY;
        final boolean firstApiKey = isApiKey && schemeAuthTests.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("firstApiKey")));
        entry.put("firstApiKey", firstApiKey);
        entry.put("isBearer", isBearer);
        entry.put("isApiKey", isApiKey);
        entry.put("isOAuth", spec.isOAuth());
        final List<Map<String, Object>> vars = new ArrayList<>();
        for (final Map<String, Object> envVar : envVars) {
            final Map<String, Object> var = new HashMap<>();
            var.put("field", envVar.get("field"));
            var.put("envName", envVar.get("envName"));
            vars.add(var);
        }
        entry.put("envVars", vars);
        /* The environment-variable rejection carries one behaviour id per scheme kind: the four
         * OAuth2 flows, the second bearer and the second API-key scheme. */
        final long bearersBefore = schemeAuthTests.stream().filter(e -> Boolean.TRUE.equals(e.get("isBearer"))).count();
        final long apiKeysBefore = schemeAuthTests.stream().filter(e -> Boolean.TRUE.equals(e.get("isApiKey"))).count();
        entry.put(
                "failsId",
                nullIfEmpty(failsNamingId(spec.baseClass(), isBearer && bearersBefore == 1, isApiKey && apiKeysBefore == 1)));
        schemeAuthTests.add(entry);
    }

    /** Null for an absent id, so the template's section tests a real id and not an empty string. */
    private static @Nullable String nullIfEmpty(final String id) {
        return id.isEmpty() ? null : id;
    }

    /** The behaviour id that names a scheme's FailsNamingAVariableThatIsEmptyOrUnset test, or empty. */
    private static String failsNamingId(final String baseClass, final boolean secondBearer, final boolean secondApiKey) {
        switch (baseClass) {
            case "OAuth2ClientCredentialsAuthenticator":
                return "authscheme013";
            case "OAuth2PasswordAuthenticator":
                return "authscheme014";
            case "OAuth2AuthorizationCodeAuthenticator":
                return "authscheme015";
            case "OAuth2ImplicitAuthenticator":
                return "authscheme016";
            default:
                break;
        }
        if (secondBearer) {
            return "authscheme011";
        }
        if (secondApiKey) {
            return "authscheme012";
        }
        return "";
    }

    /**
     * F857: the generic parser lists an operation's security schemes in the order the
     * components declare them, not the order the operation requires them. The client
     * uses the first accepted scheme in spec order that has a credential, so the schemes
     * are put back in the order of the operation's own security requirements (the global
     * ones when it declares none).
     */
    @Override
    public CodegenOperation fromOperation(
            final String path,
            final String httpMethod,
            final io.swagger.v3.oas.models.Operation operation,
            final List<io.swagger.v3.oas.models.servers.Server> servers) {
        final CodegenOperation op = super.fromOperation(path, httpMethod, operation, servers);
        final List<io.swagger.v3.oas.models.security.SecurityRequirement> requirements =
                operation.getSecurity() != null ? operation.getSecurity() : openAPI.getSecurity();
        if (requirements == null) {
            return op;
        }
        final List<String> order = new ArrayList<>();
        for (final io.swagger.v3.oas.models.security.SecurityRequirement requirement : requirements) {
            for (final String name : requirement.keySet()) {
                if (!order.contains(name)) {
                    order.add(name);
                }
            }
        }
        op.vendorExtensions.put("x-security-order", order);
        return op;
    }

    /** Puts the operation's auth methods in the order recorded by {@link #fromOperation}. */
    @SuppressWarnings("unchecked")
    private static void sortAuthMethods(final CodegenOperation op) {
        final Object recorded = op.vendorExtensions.get("x-security-order");
        if (op.authMethods == null || !(recorded instanceof List)) {
            return;
        }
        final List<String> order = (List<String>) recorded;
        final List<org.openapitools.codegen.CodegenSecurity> sorted = new ArrayList<>(op.authMethods);
        sorted.sort(java.util.Comparator.comparingInt(m -> {
            final int index = order.indexOf(m.name);
            return index < 0 ? Integer.MAX_VALUE : index;
        }));
        op.authMethods = sorted;
    }

    /**
     * F827: Go does not mint an Options struct for an operation that has no parameter and no
     * security. Every operation, such an operation included, already ends in a variadic
     * {@code ...RequestOption} (WithTimeout, WithHeaders, WithMaxRetries), which is where Go
     * carries the optional per-call settings; an empty struct in front of it would add a
     * parameter and no capability.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return false;
    }

    static String formatGoScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "nil", "[]string{", "}",
                GoModelDescriptor.DESCRIPTOR::stringLiteral);
    }


    /**
     * Rewrites binary ({@code format: binary}) response bodies from
     * {@code io.Reader} to the idiomatic {@code []byte}.
     *
     * <p>OpenAPI's {@code DefaultCodegen} resolves a
     * {@code type: string, format: binary} schema to the {@code file}
     * type, which {@link #typeMapping} maps to {@code io.Reader}. For a
     * response body the codegen then sets {@code op.returnType} to that
     * pointer type and the api template wraps the convenience variant in
     * a further pointer ({@code *T}), yielding a non-idiomatic
     * {@code *io.Reader} double pointer (and {@code ApiResult[io.Reader]}
     * for the WithHTTPInfo variant).
     *
     * <p>The transport layer carries the response body as a base64
     * string in {@code ApiHttpResponse.Body} and the api template's
     * deserialization path already decodes a {@code *[]byte} return type
     * via {@code decodeBinaryResponse}, so {@code []byte} is the single
     * type the transport can cleanly produce. Rewriting the return type
     * here (rather than globally in {@code getSchemaType}) leaves binary
     * <em>request</em> bodies and multipart file uploads as {@code io.Reader},
     * which is the idiomatic Go type for streaming a file from disk.
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    decideEmptyTextGuards(op);
                    if ("io.Reader".equals(op.returnBaseType)
                            || (op.returnType != null && op.returnType.contains("io.Reader"))) {
                        op.returnType = "[]byte";
                        op.returnBaseType = "byte";
                        op.returnContainer = "array";
                        op.isArray = true;
                    }
                    // Query/header/form/cookie params live on the per-operation
                    // Options object passed to the generated method. A required one
                    // therefore implies the caller must pass a non-nil options, and
                    // the api template guards that with `if options == nil { ... }`.
                    //
                    // That guard must be emitted exactly once per operation. Emitting
                    // it inside the per-param `{{#required}}` loops (as the template
                    // previously did) produced byte-identical, unreachable duplicate
                    // guards whenever an operation had two or more required non-string
                    // params of the same kind — the second guard could never run
                    // because the first already returned. Mustache cannot express
                    // "emit once across these four sublists" without a positional or
                    // boolean signal, so derive that boolean here. It is true when the
                    // operation has any required param that is carried on the Options
                    // object (path and body params are passed as plain arguments and
                    // are validated separately, so they are deliberately excluded).
                    /* A slice, map, string or byte slice is returned by value (F877):
                     * its zero value already means "nothing", so a pointer to it adds
                     * nothing but a second nil to check. */
                    sortAuthMethods(op);
                    op.vendorExtensions.put("returnByValue", returnsByValue(op.returnType));
                    stampOptionsFieldNames(op);
                    final boolean hasRequiredOptionsParam =
                            anyRequiredOptionsParam(op);
                    op.vendorExtensions.put(
                            "hasRequiredOptionsParam", hasRequiredOptionsParam);

                    // An operation may declare more than one request Content-Type
                    // (e.g. setPetAvatar declares image/jpeg, image/png and
                    // application/json). The generated method historically pinned
                    // the header to effectiveConsumes (the first declared type),
                    // leaving the other declared types unreachable.
                    //
                    // When more than one type is declared we expose an OPTIONAL
                    // request-content-type selector on the generated method (a
                    // trailing variadic `requestContentType ...string` argument).
                    // Mustache cannot test "consumes has more than one element", so
                    // derive that boolean here, mirroring the hasRequiredOptionsParam
                    // pattern above. Existing call sites omit the variadic argument
                    // and keep sending the first declared type unchanged.
                    final boolean hasMultipleConsumes = offersRequestContentTypeSelector(op);
                    op.vendorExtensions.put(
                            "hasMultipleConsumes", hasMultipleConsumes);
                    stampContentParams(op);
                    DecidedBody.retypeStreamedUpload(op, "*BodySource", "BodySource");
                    MultipartFileParts.replacePrintedType(op, "io.Reader", "*BodySource", "BodySource");
                }
                /* The API file dot-imports the models package only when one of its operations names a
                 * model type in a signature or a response; a group of primitive-only operations
                 * would otherwise import a package it never uses, which the compiler refuses. */
                final Set<String> modelNames = new HashSet<>();
                if (allModels != null) {
                    for (final ModelMap model : allModels) {
                        if (model.getModel() != null) {
                            modelNames.add(model.getModel().getClassname());
                        }
                    }
                }
                objs.put(
                        "hasModelsImport",
                        ops.stream().anyMatch(op -> namesModelType(op, modelNames)));
            }
        }
        final OperationsMap processed = super.postProcessOperationsWithModels(objs, allModels);
        markBinaryStreams(processed);
        printOperationTexts(processed);
        stampViews(processed);
        return processed;
    }

    /** Gives the api templates the prepared lists of the file, its operations and their parameters. */
    @SuppressWarnings("unchecked")
    private void stampViews(final OperationsMap objs) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null) {
            return;
        }
        objs.put("goFile", new GoApiFileView(objs, operations, docText()));
        final Object typeDefs = operations.get("serverTypeDefs");
        for (final Object typeDef : typeDefs instanceof List ? (List<?>) typeDefs : List.of()) {
            prepareServerTypeDef((Map<String, Object>) typeDef, docText());
        }
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        final String terminator = isSet(additionalProperties.get("hasSseTerminator"))
                ? Objects.toString(additionalProperties.get("sseTerminator"), "") : null;
        for (final CodegenOperation op : ops) {
            op.vendorExtensions.put("go", new GoOperationView(op, docText(), terminator));
            for (final List<CodegenParameter> list : List.of(
                    op.pathParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams)) {
                for (final CodegenParameter p : list) {
                    p.vendorExtensions.put("go", new GoParameterView(p));
                }
            }
        }
    }

    /**
     * Adds to the variants and variables of one server type the lists the api template loops over.
     *
     * @param typeDef the server type, as the shared generator built it
     * @param doc how text is written in a comment
     */
    @SuppressWarnings("unchecked")
    static void prepareServerTypeDef(final Map<String, Object> typeDef, final DocText doc) {
        for (final Map<String, Object> variant : (List<Map<String, Object>>) Objects.requireNonNull(typeDef.get("variants"))) {
            variant.put("goDescriptionComments", OptionalBlock.of(isSet(variant.get("hasDescription"))
                    ? doc.comment(Objects.toString(variant.get("description"), "")) : null));
            final Object variables = variant.get("serverVariables");
            for (final Object entry : variables instanceof List ? (List<?>) variables : List.of()) {
                final Map<String, Object> variable = (Map<String, Object>) entry;
                final boolean hasEnum = isSet(variable.get("hasEnumValues"));
                variable.put("goEnums", OptionalBlock.when(hasEnum));
                variable.put("goPlains", OptionalBlock.when(!hasEnum));
                final String fallback = Objects.toString(variable.get("defaultValue"), "");
                variable.put("goDefaults",
                        OptionalBlock.of(fallback.isEmpty() ? null : goStringBody(fallback)));
                final Object values = variable.get("enumValues");
                for (final Object value : values instanceof List ? (List<?>) values : List.of()) {
                    final Map<String, String> constant = (Map<String, String>) value;
                    constant.put("goValueLiteral", goStringBody(Objects.toString(constant.get("value"), "")));
                }
            }
        }
    }

    /** Stamps on every operation the Go text the api templates print for it, so they choose nothing. */
    @SuppressWarnings("unchecked")
    private void printOperationTexts(final OperationsMap objs) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null) {
            return;
        }
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        for (final CodegenOperation op : ops) {
            final Object decorators = op.vendorExtensions.get("op");
            op.vendorExtensions.putAll(operationTexts(op,
                    decorators instanceof Map ? (Map<String, Object>) decorators : Map.of()));
            op.vendorExtensions.putAll(snippetTexts(op,
                    decorators instanceof Map ? (Map<String, Object>) decorators : Map.of(),
                    Objects.toString(additionalProperties.get("packageName"), "")));
            stampParameterTexts(op);
        }
    }

    /**
     * The Go text of one operation, by the name a template prints it under.
     *
     * @param op the operation, with its return type final
     * @param d the shared decisions about the operation
     * @return the texts
     */
    static Map<String, Object> operationTexts(final CodegenOperation op, final Map<String, Object> d) {
        final Map<String, Object> texts = new LinkedHashMap<>();
        final String type = op.returnType;
        final boolean byValue = Boolean.TRUE.equals(op.vendorExtensions.get("returnByValue"));
        final String zero = byValue ? "empty" : "nil";
        texts.put("goReturns", type == null ? "" : (byValue ? "" : "*") + type + ", ");
        texts.put("goResultType", type == null ? "any" : type);
        texts.put("goErrReturn", type == null ? "" : zero + ", ");
        texts.put("goZero", zero);
        texts.put("goDeref", byValue ? "*" : "");
        texts.put("goStreamDecoder", isSet(d.get("streamTyped"))
                ? "decodeItem[" + Objects.toString(d.get("streamItem"), "") + "]" : "decodeText");
        texts.put("goRecordSeparated", String.valueOf(isSet(d.get("streamRecordSeparated"))));
        texts.put("goAuth", !op.hasAuthMethods && isSet(d.get("securityNone")) ? "noAuth" : "nil");
        texts.put("goContentType", isSet(op.vendorExtensions.get("hasMultipleConsumes"))
                ? "requestContentTypeValue"
                : "\"" + Escapers.HTML.escape(Objects.toString(d.get("effectiveConsumes"), "")) + "\"");
        final String specId = op.operationIdOriginal == null || op.operationIdOriginal.isEmpty()
                ? op.operationId : op.operationIdOriginal;
        texts.put("goOperationIdLiteral", goStringBody(Objects.toString(specId, "")));
        texts.put("goUrlTemplateLiteral", goStringBody(Objects.toString(op.path, "")));
        texts.put("goMethodName", isSet(d.get("streamOnly"))
                ? Objects.toString(d.get("streamMethodName"), "") : Objects.toString(op.operationId, ""));
        texts.put("goDecodeCall", isSet(d.get("hasMultiple2xx"))
                ? "decodeSuccess(response.StatusCode, []byte(response.Body), &data)"
                : "deserialize([]byte(response.Body), &data)");
        texts.put("goInvoke", isSet(d.get("streamsBinary"))
                ? "streamed, err := a.invokeApiForStream(" : "response, err := a.invokeApi(");
        final StringBuilder doc = new StringBuilder("WithTimeout, WithHeaders, WithMaxRetries");
        if (isSet(op.vendorExtensions.get("hasMultipleConsumes"))) {
            doc.append(" and WithRequestContentType");
        }
        if (isSet(d.get("streamOnly"))) {
            doc.append(", WithIdleTimeout and WithMaxEventBytes");
            if (isSet(d.get("streamsSse"))) {
                doc.append(", and for the reconnections WithMaxReconnects, WithReconnectDelay and WithLastEventID");
            }
        }
        texts.put("goCallOptionsDoc", doc.toString());
        final Object pagination = d.get("pagination");
        final Object hasMore = pagination instanceof Map ? ((Map<?, ?>) pagination).get("hasMorePropertyName") : null;
        texts.put("goPageHasMore", pagination instanceof Map && isSet(((Map<?, ?>) pagination).get("hasHasMore"))
                ? "func(body " + type + ") *bool { return pageFlag(body." + hasMore + ") }" : "nil");
        texts.put("goExampleAssign", type == null ? "err =" : "result, err :=");
        texts.put("goExamplePrint", type == null ? "fmt.Println(\"done\")" : "fmt.Println(result)");
        texts.put("goInterfaceMethods", isSet(d.get("streamOnly"))
                ? "\"" + Objects.toString(d.get("streamMethodName"), "") + "\", "
                : "\"" + op.operationId + "\", \"" + op.operationId + "WithHTTPInfo\", ");
        texts.put("goScopeCell", isSet(d.get("hasScopeSummary"))
                ? Objects.toString(d.get("scopeSummary"), "") : "none");
        texts.put("goPageSummary", op.summary == null || op.summary.isEmpty()
                ? "lists " + op.operationId + " one page at a time" : op.summary);
        return texts;
    }

    /**
     * The Go text of the usage snippets the readme and the skills file show for one operation: its
     * parameters as a caller outside the SDK declares them, and the imports those types need.
     *
     * @param op the operation
     * @param d the shared decisions about the operation
     * @param packageName the import path of the SDK
     * @return the texts, by the name a template prints them under
     */
    static Map<String, Object> snippetTexts(
            final CodegenOperation op, final Map<String, Object> d, final String packageName) {
        final StringBuilder params = new StringBuilder();
        final StringBuilder pagedParams = new StringBuilder();
        String optionsImport = "";
        final boolean model = op.bodyParam != null && op.bodyParam.isModel;
        final Object args = d.get("signatureArgs");
        for (final Object entry : args instanceof List ? (List<?>) args : List.of()) {
            final Map<?, ?> arg = (Map<?, ?>) entry;
            final Object name = arg.get("paramName");
            final String type = Objects.toString(arg.get("dataType"), "");
            String declared = "";
            String paged = "";
            switch (String.valueOf(arg.get("kind"))) {
                case "path":
                    declared = name + " " + type;
                    paged = declared;
                    break;
                case "body":
                    declared = name + " " + (Boolean.TRUE.equals(arg.get("nullable")) ? "*" : "")
                            + (model ? "models." : "") + type;
                    break;
                case "options":
                    declared = "options *opts." + type;
                    paged = declared;
                    optionsImport = "\topts \"" + packageName + "/pkg/options\"\n";
                    break;
                default:
                    declared = "server " + packageName + "." + type;
            }
            params.append(", ").append(declared);
            pagedParams.append(", ").append(paged);
        }
        final Map<String, Object> texts = new LinkedHashMap<>();
        texts.put("goSnippetParams", params.toString());
        texts.put("goSnippetPagedParams", pagedParams.toString());
        texts.put("goSnippetImports",
                (model ? "\t\"" + packageName + "/pkg/models\"\n" : "") + optionsImport);
        texts.put("goSnippetPagedImports", optionsImport);
        texts.put("goBlankResult", op.returnType == null ? "" : "_, ");
        return texts;
    }

    /**
     * Stamps on every parameter the Go expressions the prelude of an operation prints for it.
     *
     * @param op the operation, with its parameters decided
     */
    static void stampParameterTexts(final CodegenOperation op) {
        for (final List<CodegenParameter> list : List.of(op.pathParams, op.queryParams, op.formParams)) {
            for (final CodegenParameter p : list) {
                p.vendorExtensions.putAll(parameterTexts(p, decidedParameter(p)));
            }
        }
    }

    private static DecidedParameter decidedParameter(final CodegenParameter p) {
        return Objects.requireNonNull((DecidedParameter) p.vendorExtensions.get("decided"), p.paramName);
    }

    /**
     * The Go expressions that write one parameter into the request, by the name a template prints them under.
     *
     * @param p the parameter
     * @param decided the shared decisions about it
     * @return the texts
     */
    static Map<String, Object> parameterTexts(final CodegenParameter p, final DecidedParameter decided) {
        final Map<String, Object> texts = new LinkedHashMap<>();
        texts.put("goAllowReserved", String.valueOf(decided.allowReserved()));
        texts.put("goFormAllowReserved", String.valueOf(decided.formAllowReserved()));
        final String styled = "fmt.Sprintf(\"%v\", styledValue)";
        texts.put("goPathValue", decided.pathAllowReserved() ? "allowReservedInPath(" + styled + ")" : styled);
        texts.put("goFormValue", formValue("options." + p.nameInPascalCase, decided));
        texts.put("goFormDerefValue", formValue("*options." + p.nameInPascalCase, decided));
        return texts;
    }

    private static String formValue(final String field, final DecidedParameter decided) {
        String value = decided.formAllowReserved() ? "maybeAllowReserved(" + field + ", true)" : field;
        if (decided.partEncoded()) {
            final StringBuilder part = new StringBuilder("newEncodedPart(").append(value).append(", \"")
                    .append(Objects.toString(decided.partContentType(), "")).append('"');
            final Object headers = decided.partHeaders();
            for (final Object header : headers instanceof List ? (List<?>) headers : List.of()) {
                final Map<?, ?> pair = (Map<?, ?>) header;
                part.append(", [2]string{\"").append(pair.get("name")).append("\", \"")
                        .append(pair.get("value")).append("\"}");
            }
            value = part.append(')').toString();
        }
        return value;
    }

    /** Whether a decided value counts as set, the way a mustache section reads it. */
    private static boolean isSet(@Nullable final Object value) {
        return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
    }

    /**
     * The type under its leading pointer, slice and string-keyed map wrappers. A regular expression for the
     * repeated wrapper recursed once per wrapper, so a long run of them overflowed the stack; this is one pass.
     */
    static String withoutContainerPrefixes(String type) {
        int start = 0;
        while (true) {
            if (type.startsWith("*", start)) {
                start += 1;
            } else if (type.startsWith("[]", start)) {
                start += 2;
            } else if (type.startsWith("map[string]", start)) {
                start += "map[string]".length();
            } else {
                return type.substring(start);
            }
        }
    }

    /**
     * Whether an operation names a model of the spec in its signature. A type is a
     * model when its bare name (under any pointer, slice or string-keyed map wrapper) is the name of a
     * model: a per-operation server type or an options type is a bare name too, but not a model.
     */
    static boolean namesModelType(CodegenOperation op, Set<String> modelNames) {
        final List<String> types = new ArrayList<>();
        types.add(op.returnType);
        types.add(op.returnBaseType);
        if (op.allParams != null) {
            for (final CodegenParameter p : op.allParams) {
                types.add(p.dataType);
                types.add(p.baseType);
            }
        }
        for (final String type : types) {
            if (type != null && modelNames.contains(withoutContainerPrefixes(type))) {
                return true;
            }
        }
        return false;
    }

    /**
     * A paged operation needs the Go paginator type, the cursor type ({@code NoCursor} for a list whose
     * next page is a URL) and the field of the options struct that holds the cursor.
     */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        final String cursorType = paged.urlPaged() ? "NoCursor" : String.valueOf(paged.cursorType());
        view.put("goCursorType", cursorType);
        view.put("paginatorType", "*Paginator[" + paged.itemType() + ", " + cursorType + "]");
        if (paged.sendsCursor()) {
            view.put("goCursorField", optionsFieldName(String.valueOf(paged.requestParamName())));
        }
    }

    /**
     * A binary success response is returned as a {@code *ByteStream} by the one operation method
     * (D119), so after the shared pass has computed {@code streamKind} the return type becomes
     * {@code ByteStream} and the decorator {@code streamsBinary} tells the api template to call
     * {@code invokeApiForStream}.
     *
     * @param objs the processed operations map
     */
    @SuppressWarnings("unchecked")
    private void markBinaryStreams(final OperationsMap objs) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations == null) {
            return;
        }
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        for (final CodegenOperation op : ops) {
            printStreamReturn(op, decidedOperation(op).stream());
        }
    }

    @Override
    protected String streamTextType() {
        return "string";
    }

    @Override
    protected boolean isStreamTyped(DecidedStream stream) {
        return stream.decodedItemType() != null;
    }

    /**
     * A streamed success response is returned as a pointer to the stream type that carries it (D119), never
     * by value and never as a slice.
     */
    @SuppressWarnings("unchecked")
    static void printStreamReturn(final CodegenOperation op, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        final Object decorators = op.vendorExtensions.get("op");
        if (!(decorators instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorators;
        if (!stream.binary() && !stream.events()) {
            return;
        }
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else {
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
            op.returnType = op.returnBaseType + "[" + d.get("streamItem") + "]";
        }
        op.returnContainer = null;
        op.isArray = false;
        op.vendorExtensions.put("returnByValue", false);
    }

    /**
     * Marks every parameter declared with {@code content} (instead of
     * {@code schema}) so the api template encodes it through the SDK's own
     * object serializer in every location (decision F054). The per-location
     * lists hold copies, so each list is stamped.
     *
     * @param op the operation whose parameters to stamp
     */
    private static void stampContentParams(final CodegenOperation op) {
        for (final List<CodegenParameter> params :
                Arrays.asList(
                        op.allParams,
                        op.pathParams,
                        op.queryParams,
                        op.headerParams,
                        op.cookieParams)) {
            if (params == null) {
                continue;
            }
            for (final CodegenParameter p : params) {
                final boolean hasContent = p.getContent() != null && !p.getContent().isEmpty();
                if (p.vendorExtensions == null) {
                    p.vendorExtensions = new HashMap<>();
                }
                p.vendorExtensions.put("goContent", hasContent);
            }
        }
    }

    /**
     * Returns whether the operation has any required parameter that is carried
     * on the per-operation Options object — that is, a required query, header,
     * form, or cookie parameter.
     *
     * <p>These are the parameters whose absence the generated method detects via
     * a nil-options check, so the api template uses this to emit that guard
     * exactly once. Path and body parameters are intentionally excluded: they
     * are passed as plain positional arguments (not on the Options object) and
     * are validated by their own dedicated checks in the template.
     *
     * @param op the operation to inspect
     * @return {@code true} if at least one required query/header/form/cookie
     *     parameter exists
     */
    private static boolean anyRequiredOptionsParam(final CodegenOperation op) {
        final List<List<CodegenParameter>> optionsBorneParams =
                Arrays.asList(
                        op.queryParams, op.headerParams, op.formParams, op.cookieParams);
        return optionsBorneParams.stream()
                .filter(Objects::nonNull)
                .flatMap(List::stream)
                .anyMatch(p -> p.required);
    }

    /**
     * The exported Go field name of a parameter on its Options struct, for
     * example {@code petId} becomes {@code PetId} and {@code 2ndPage} becomes
     * {@code N2ndPage}. The Options file and the api template both read it, so
     * the field a method dereferences is always the field the struct declares.
     *
     * @param paramName the parameter's codegen name
     * @return the Options struct field name
     */
    static String optionsFieldName(String paramName) {
        return goIdentifier(NamingConvention.PASCAL_CASE.apply(paramName));
    }

    /**
     * Sets the native {@code nameInPascalCase} of every parameter of the
     * operation to its Options struct field name, so the api template reads
     * {@code nameInPascalCase} instead of re-deriving the name with a lambda.
     * The per-location lists hold copies of the {@code allParams} entries, so
     * each list is stamped.
     *
     * @param op the operation whose parameters to stamp
     */
    private static void stampOptionsFieldNames(CodegenOperation op) {
        for (final List<CodegenParameter> params :
                Arrays.asList(
                        op.allParams,
                        op.pathParams,
                        op.queryParams,
                        op.headerParams,
                        op.formParams,
                        op.cookieParams,
                        op.bodyParams,
                        op.requiredParams,
                        op.optionalParams)) {
            if (params == null) {
                continue;
            }
            for (final CodegenParameter p : params) {
                p.nameInPascalCase = optionsFieldName(p.paramName);
            }
        }
    }

    /**
     * Turns a PascalCase name into a legal exported Go identifier: characters
     * Go does not allow in an identifier are dropped and a name that would
     * start with a digit gets an {@code N} prefix, so a spec name such as
     * {@code 2ndPage} still compiles.
     *
     * @param name the PascalCase name
     * @return a legal Go identifier
     */
    static String goIdentifier(String name) {
        final String clean = name.replaceAll("[^A-Za-z0-9_]", "");
        if (clean.isEmpty() || Character.isDigit(clean.charAt(0))) {
            return "N" + clean;
        }
        return clean;
    }

    /**
     * Escapes text for the inside of a Go interpreted string literal.
     *
     * @param text the raw text
     * @return the text with backslashes, quotes and control characters escaped
     */
    static String goStringBody(String text) {
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == '"') {
                out.append("\\\"");
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\r') {
                out.append("\\r");
            } else if (c == '\t') {
                out.append("\\t");
            } else if (c < 0x20) {
                out.append(String.format(Locale.ROOT, "\\x%02x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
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
        return GoModelDescriptor.fixedUses(view, all);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Lays the planned imports of each model file out as gofmt does: the standard library, then this
     * module's own packages and the external ones, each on a line of its own and set apart by a blank line.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(final Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                nameVariantVariables(modelMap);
                stampModelViews(modelMap);
                final Map<String, Object> extensions = modelMap.getModel().vendorExtensions;
                final Object planned = extensions.get("libraryImportLines");
                if (planned == null) {
                    continue;
                }
                final List<String> standard = new ArrayList<>();
                final List<String> others = new ArrayList<>();
                for (final Object line : (List<?>) planned) {
                    final String path = line.toString().replace("\"", "");
                    (isGoStandardLibrary(path) ? standard : others).add(line.toString());
                }
                if (standard.isEmpty() && others.isEmpty()) {
                    continue;
                }
                extensions.put("goImports", List.of(importGroups(standard, others, packageName)));
            }
        }
        return result;
    }

    /**
     * The imports of one model file in the order gofmt lays them out: the standard library, then this
     * module's own packages and the external ones, each of those after a blank line.
     *
     * @param standard the quoted standard library paths
     * @param others the quoted paths of every other package
     * @param packageName the import path of the SDK
     * @return the standard lines, and the others with whether a blank line precedes each
     */
    static Map<String, Object> importGroups(final List<String> standard, final List<String> others,
            final String packageName) {
        final List<String> own = new ArrayList<>();
        final List<String> external = new ArrayList<>();
        for (final String line : others) {
            final String path = line.replace("\"", "");
            (path.equals(packageName) || path.startsWith(packageName + "/") ? own : external).add(line);
        }
        final List<String> rest = new ArrayList<>(own);
        rest.addAll(external);
        final List<Map<String, Object>> groups = new ArrayList<>();
        for (int i = 0; i < rest.size(); i++) {
            groups.add(Map.of("line", rest.get(i), "gaps", OptionalBlock.when(i > 0 || !standard.isEmpty())));
        }
        return Map.of("standard", standard, "groups", groups);
    }

    /** Gives the model template the prepared lists of a model and of each of its properties. */
    private void stampModelViews(final ModelMap modelMap) {
        final CodegenModel model = modelMap.getModel();
        modelMap.put("goModels", List.of(model));
        final Object decided = model.vendorExtensions.get("decided");
        if (decided instanceof DecidedModel) {
            model.vendorExtensions.put("goDecided", List.of(decided));
            model.vendorExtensions.put("go", new GoModelView(model, (DecidedModel) decided, docText()));
        }
        for (final CodegenProperty property : model.vars) {
            property.vendorExtensions.put("go", new GoModelView.Property(property, docText()));
        }
    }

    /** A path whose first segment has no dot is standard library, unless this module owns it. */
    private boolean isGoStandardLibrary(final String path) {
        if (path.equals(packageName) || path.startsWith(packageName + "/")) {
            return false;
        }
        final int slash = path.indexOf('/');
        final String first = slash < 0 ? path : path.substring(0, slash);
        return !first.contains(".");
    }

    /**
     * {@code Credentials} is the root package's own type (the one-credential-per-scheme struct), and the
     * models package is dot-imported beside it, so a model of that name would be declared twice.
     */
    @Override
    protected Set<String> sdkOwnTypeNames() {
        return Set.of("Credentials");
    }

    /**
     * The methods a generated struct carries: a property of the same name is a field and a method
     * with the same name, which Go rejects, so it takes a suffix (String, MarshalJSON, ...).
     */
    @Override
    protected Set<String> reservedMemberNames() {
        return Set.of(
                "String",
                "MarshalJSON",
                "UnmarshalJSON",
                "GetAdditionalProperties",
                "WithAdditionalProperties");
    }

    /**
     * Whether an operation returning this Go type hands it back by value: a
     * slice (byte slices included), a map or a string (F877).
     *
     * @param returnType the Go return type, or null for a void operation
     * @return true when the type is returned by value
     */
    static boolean returnsByValue(@Nullable final String returnType) {
        return returnType != null
                && (returnType.startsWith("[]")
                        || returnType.startsWith("map[")
                        || "string".equals(returnType));
    }
    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* The parser of a number takes the bit size of the type. */
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.MARKED, (kind, declared) -> {
                    switch (kind) {
                        case INTEGER:
                            return ResponseHeaderDialect.Value.of("int32", ResponseHeaderDialect.Parser.INTEGER, "32");
                        case LONG:
                            return ResponseHeaderDialect.Value.of("int64", ResponseHeaderDialect.Parser.LONG, "64");
                        case NUMBER:
                            return "float32".equals(declared)
                                    ? ResponseHeaderDialect.Value.of("float32", ResponseHeaderDialect.Parser.FLOAT, "32")
                                    : ResponseHeaderDialect.Value.of("float64", ResponseHeaderDialect.Parser.DOUBLE, "64");
                        case BOOLEAN:
                            return ResponseHeaderDialect.Value.of("bool", ResponseHeaderDialect.Parser.BOOLEAN, "64");
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of(
                                    "models.DateTime", ResponseHeaderDialect.Parser.DATE_TIME, "64");
                        default:
                            return ResponseHeaderDialect.Value.of("string", ResponseHeaderDialect.Parser.NONE, "64");
                    }
                })
                .fields((item, list) -> (list ? "[]" : "*") + item)
                .fieldNames((wireName, getter) -> {
                    final String field = getter.isEmpty()
                            ? "value"
                            : getter.substring(0, 1).toLowerCase(Locale.ROOT) + getter.substring(1);
                    return reservedWords.contains(field.toLowerCase(Locale.ROOT)) ? field + "Value" : field;
                });
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("packageName", "options");
        context.put("moduleName", packageName);
        context.put("goHeaders", new GoResponseHeadersView(headers, docText()));
        return Map.of("api/response_headers.mustache", Path.of(
                getOutputDir(), "pkg", "options",
                NamingConvention.SNAKE_CASE.apply(headers.className()) + ".go").toString());
    }


    /** Names the local variable that holds each variant of the union a model is, if it is one. */
    private void nameVariantVariables(final ModelMap model) {
        final Object view = model.getModel().vendorExtensions.get("decided");
        if (view instanceof DecidedModel) {
            for (final DecidedModel.Variant variant : ((DecidedModel) view).variants()) {
                variant.localName(goVarName(variant.name()));
            }
        }
    }


    /** How a model writes the fields it masks, replaces and presets, by whether the field is a pointer. */
    @Override
    protected PresenceSyntax fieldSyntax() {
        final String maskPointer = "\tif masked.%{name} != nil {\n\t\tmask := \"***\"\n"
                + "\t\tmasked.%{name} = &mask\n\t}";
        return new PresenceSyntax()
                .form("mask", "required", "\tmasked.%{name} = \"***\"")
                .form("mask", "nullable", maskPointer)
                .form("mask", "optional", maskPointer)
                .form("with", "required", "\to.%{name} = value")
                .form("with", "nullable", "\to.%{name} = &value")
                .form("with", "optional", "\to.%{name} = &value")
                .form("preset", "required", "\t\t%{name}: default%{name},")
                .form("preset", "nullable", "\t\t%{name}: &default%{name},")
                .form("preset", "optional", "\t\t%{name}: &default%{name},");
    }


    /** {@inheritDoc} */
    @Override
    public Map<String, Object> postProcessSupportingFileData(final Map<String, Object> objs) {
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        final Object servers = additionalProperties.get("serverConfigs");
        for (final Object server : servers instanceof List ? (List<?>) servers : List.of()) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> row = (Map<String, Object>) server;
            row.putAll(serverTexts(row));
            row.put("goDescriptions", serverDescriptions(row));
        }
        data.put("goClient", new GoClientView(data, docText(), BetterGoCodegen::goStringBody));
        data.put("goDocs", new GoDocsView(data, docText()));
        data.put("goSchemeTests", new GoSchemeTestsView(data, modelDescriptor()::stringLiteral));
        return data;
    }

    /** The description of a server as a block comment prints it, when the server has one. */
    static List<String> serverDescriptions(final Map<String, Object> server) {
        return OptionalBlock.of(GoOperationView.set(server.get("serverDescription"))
                ? ((DecidedClient.Row) Objects.requireNonNull(server.get("decided"))).rowDescriptionBlockComment()
                : null);
    }

    /** {@inheritDoc} */
    @Override
    protected String renderOptionsTemplate(final String templateName, final Map<String, Object> context) {
        if (templateName.equals(errorSchemaTemplate())) {
            context.putAll(GoClientView.schemaError(context));
        }
        return super.renderOptionsTemplate(templateName, context);
    }

    /**
     * The Go text of one declared server, by the name the servers template prints it under.
     *
     * @param server the server as the shared generator describes it
     * @return the literal bodies of its name, URL and description, and the map of its variables
     */
    static Map<String, Object> serverTexts(final Map<String, Object> server) {
        final Map<String, Object> texts = new LinkedHashMap<>();
        texts.put("goNameLiteral", goStringBody(Objects.toString(server.get("serverName"), "")));
        texts.put("goUrlLiteral", goStringBody(Objects.toString(server.get("serverUrl"), "")));
        texts.put("goDescriptionLiteral", goStringBody(Objects.toString(server.get("serverDescription"), "")));
        final StringBuilder variables = new StringBuilder("map[string]ServerVariable{");
        final Object declared = server.get("serverVariables");
        if (declared instanceof List) {
            variables.append('\n');
            for (final Object entry : (List<?>) declared) {
                final Map<?, ?> variable = (Map<?, ?>) entry;
                String values = "nil";
                final Object enumValues = variable.get("varEnumValues");
                if (enumValues instanceof List) {
                    final StringBuilder list = new StringBuilder("[]string{ ");
                    String separator = "";
                    for (final Object value : (List<?>) enumValues) {
                        list.append(separator).append('"').append(goStringBody(String.valueOf(value))).append('"');
                        separator = ", ";
                    }
                    values = list.append(" }").toString();
                }
                variables.append("\t\t\t\"").append(goStringBody(Objects.toString(variable.get("varName"), "")))
                        .append("\": NewServerVariable(\n\t\t\t\t\"")
                        .append(goStringBody(Objects.toString(variable.get("varDefault"), "")))
                        .append("\",\n\t\t\t\t\"")
                        .append(goStringBody(Objects.toString(variable.get("varDescription"), "")))
                        .append("\",\n\t\t\t\t").append(values).append(",\n\t\t\t),\n");
            }
            variables.append("\t\t");
        }
        texts.put("goVariables", variables.append('}').toString());
        return texts;
    }


    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkOpen", "minLength", "constraintMinLength")
                .rule("checkOpen", "maxLength", "constraintMaxLength")
                .rule("checkOpen", "pattern", "constraintPattern")
                .rule("checkOpen", "minimum", "constraintMinimum")
                .rule("checkOpen", "maximum", "constraintMaximum")
                .rule("checkOpen", "exclusiveMinimum", "constraintExclusiveMinimum")
                .rule("checkOpen", "exclusiveMaximum", "constraintExclusiveMaximum")
                .rule("checkOpen", "multipleOf", "constraintMultipleOf")
                .rule("checkOpen", "minItems", "constraintMinItems")
                .rule("checkOpen", "maxItems", "constraintMaxItems")
                .rule("checkOpen", "minProperties", "constraintMinProperties")
                .rule("checkOpen", "maxProperties", "constraintMaxProperties")
                .rule("checkOperand", "pattern", "pattern: %{literal}")
                .rule("checkOperand", "", "limit: %{limit}")
                .literal(pattern -> "\"" + goStringBody(pattern) + "\"");
    }


    /** Declares the packages a generated file imports when the matching flag of the file is set, in order. */
    private void declareImportFlags() {
        final Map<String, String> standard = new LinkedHashMap<>();
        standard.put("hasIntEnum", "strconv");
        standard.put("hasIoImport", "io");
        standard.put("hasNetipImport", "net/netip");
        standard.put("hasStringsImport", "strings");
        standard.put("hasTimeImport", "time");
        additionalProperties.put("standardImportFlags", standard);
        final Map<String, String> own = new LinkedHashMap<>();
        own.put("hasModelImport", "models");
        own.put("hasModelsImport", "models");
        own.put("hasBodySourceImport", "internal/bodysource");
        additionalProperties.put("ownImportFlags", own);
        final Map<String, String> external = new LinkedHashMap<>();
        external.put("hasUuidImport", "github.com/google/uuid");
        external.put("hasCivilImport", "cloud.google.com/go/civil");
        external.put("hasDecimalImport", "github.com/shopspring/decimal");
        additionalProperties.put("externalImportFlags", external);
    }


    /** {@inheritDoc} */
    @Override
    protected String docProseText(final String text) {
        return text.replaceAll("\r?\n", "\n// ");
    }

    /** {@inheritDoc} */
    @Override
    protected String docBlockText(final String text) {
        return docProseText(text);
    }


    /** How this language writes the arguments of an operation's signature. */
    @Override
    protected io.github.mridang.codegen.generators.operation.ArgumentSyntax argumentSyntax() {
        return new io.github.mridang.codegen.generators.operation.ArgumentSyntax()
                .form("parameter", "path", "%{name} %{type}")
                .form("parameter", "body", "%{name} %{type}")
                .form("parameter", "body?", "%{name} *%{type}")
                .form("parameter", "options", "options *opts.%{type}")
                .form("parameter", "server", "server %{type}")
                .form("nilArgument", "*", "")
                .form("nilArgument", "options", "nil")
                .form("nilArgument", "server", "nil")
                .form("pageArgument", "*", "%{name}")
                .form("pageArgument", "options", "&page")
                .form("pageBase", "*", "")
                .form("pageBase", "options",
                        "\tvar base opts.%{type}\n\tif options != nil {\n\t\tbase = *options\n\t}\n")
                .form("pageDoc", "*", "")
                .form("pageDoc", "options",
                        "// param options: Options for query, header, form, and cookie parameters;"
                                + " they are repeated on every page.\n");
    }
}
