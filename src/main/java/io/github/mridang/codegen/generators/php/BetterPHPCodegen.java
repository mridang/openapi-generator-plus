package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.files.PackageOptions;
import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.files.LineLengthDirectives;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.files.FileCondition;

import static org.apache.commons.lang3.StringUtils.isNotBlank;

import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.stream.Stream;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;

/**
 * Generates a PHP API client that uses Symfony HTTP Client
 * for transport and Symfony Serializer for model
 * deserialization. All identifiers follow camelCase naming
 * for variables and methods, and PascalCase for classes.
 * Output is formatted with PHP-CS-Fixer and PHPCBF inside a
 * Docker container to ensure consistent style across all
 * generated source files.
 */
@SuppressWarnings("unused")
public class BetterPHPCodegen extends AbstractBetterCodegen {

    /** A run of characters a PHP name cannot hold. */
    private static final Pattern NOT_WORD_CHARACTERS = Pattern.compile("[^A-Za-z0-9_]+");

    /** A run of underscores. */
    private static final Pattern UNDERSCORES = Pattern.compile("_+");

    /** The underscore at the start and at the end of a name. */
    private static final Pattern OUTER_UNDERSCORE = Pattern.compile("^_|_$");

    /** What separates the parts of a package name. */
    private static final Pattern PATH_SEPARATOR = Pattern.compile("[\\\\/.]");

    /** The separator at the end of a path. */
    private static final Pattern TRAILING_SEPARATOR = Pattern.compile("[\\\\/]$");

    /** A map with no type arguments. */
    private static final Pattern RAW_MAP = Pattern.compile("\\\\Ds\\\\Map(?!<)");

    /** A vector with no type arguments. */
    private static final Pattern RAW_VECTOR = Pattern.compile("\\\\Ds\\\\Vector(?!<)");

    /** A set with no type arguments. */
    private static final Pattern RAW_SET = Pattern.compile("\\\\Ds\\\\Set(?!<)");

    /** A scalar type or the full name of a class. */
    private static final Pattern NATIVE_TYPE = Pattern.compile("string|int|float|bool|\\\\[A-Za-z_][A-Za-z0-9_\\\\]*");

    private static final String SRC_BASE_PATH = "lib";
    private static final String API_DIR_NAME = "Api";

    private static final String MODEL_DIR_NAME = "Models";

    /** Scheme constructor parameters that carry a secret and must stay out of stack traces. */
    private static final Set<String> SENSITIVE_PARAMS = Set.of("apiKey", "token", "password", "clientSecret");

    /**
     * The name of the body source class, which is the declared type of a raw {@code format: binary}
     * request body: the content is sent as it is read, so it never has to fit in memory.
     */
    private static final String BINARY_BODY_CLASS = "BodySource";

    /** The authenticators whose generated scheme class reads a credential from the environment when none is passed. */
    private static final Set<String> CREDENTIAL_FALLBACK_BASES =
            Set.of(
                    "BasicAuthenticator",
                    "DigestAuthenticator",
                    "BearerAuthenticator",
                    "ApiKeyAuthenticator",
                    "OAuth2ClientCredentialsAuthenticator",
                    "OAuth2PasswordAuthenticator",
                    "OAuth2AuthorizationCodeAuthenticator",
                    "OAuth2ImplicitAuthenticator",
                    "OAuth2DeviceAuthorizationAuthenticator",
                    "OpenIdConnectAuthenticator");

    protected String invokerPackage = "OpenAPI\\Client";

    /**
     * Initializes all PHP-specific type mappings, language
     * primitives, instantiation types, and template file
     * registrations. Uses standard PHP types for date, time,
     * and numeric schemas, and maps OpenAPI container types
     * to native PHP arrays.
     */
    public BetterPHPCodegen() {
        outputFolder = "generated-code/php";
        embeddedTemplateDir = templateDir = "templates/php";

        modelTemplateFiles.put("models/model.mustache", ".php");
        apiTemplateFiles.put("api/api.mustache", ".php");
        apiTemplateFiles.put("api/api_interface.mustache", "Interface.php");

        /* The type mapping, the language primitives and the instantiation types are derived from
         * PhpModelDescriptor by the shared code. */

        cliOptions.add(CliOption.newString(CodegenConstants.INVOKER_PACKAGE,
                CodegenConstants.INVOKER_PACKAGE_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated package (default: 1.0.0).").defaultValue("1.0.0"));
    }

    @Override
    public String getName() {
        return "php-plus";
    }

    @Override
    public String getHelp() {
        return "Generates a minimal PHP client with Symfony HTTP Client and Symfony Serializer.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.PHP;
    }

    @Override
    protected String getTestFixturesDir() {
        return "tests/fixtures";
    }

    @Override
    protected String getSpecDir() {
        return "spec";
    }

    /** The PHP model names and identifier rules, declared as data (see {@link PhpModelDescriptor}). */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return PhpModelDescriptor.DESCRIPTOR;
    }

    /**
     * Computes the client's credential parameters (F857): one optional parameter per distinct
     * security scheme of the document, named after the scheme, as {@code schemeCredentials}
     * (each entry has {@code param}, the PHP parameter name, and {@code scheme}, the scheme id
     * that an operation's requirement names).
     */
    @Override
    public void processOpenAPI(OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        final List<Map<String, Object>> credentials = new ArrayList<>();
        if (openAPI.getComponents() != null && openAPI.getComponents().getSecuritySchemes() != null) {
            final Set<String> taken = new HashSet<>(Set.of("authenticator", "transportOptions", "apiClient"));
            for (final Map.Entry<String, SecurityScheme> entry :
                    openAPI.getComponents().getSecuritySchemes().entrySet()) {
                final SchemeAuthSpec schemeSpec =
                        buildSchemeAuthSpec(entry.getKey(), entry.getValue());
                if (schemeSpec == null) {
                    continue;
                }
                String param = NamingConvention.CAMEL_CASE.apply(entry.getKey());
                while (!taken.add(param)) {
                    param = param + "Scheme";
                }
                final Map<String, Object> credential = new HashMap<>();
                credential.put("param", param);
                credential.put("scheme", entry.getKey());
                credential.put("schemeLiteral", toPhpStringLiteral(entry.getKey()));
                final String classFqcn =
                        (schemeSpec.isOAuth()
                                        ? invokerPackage + "\\Auth\\OAuth"
                                        : invokerPackage + "\\Auth")
                                + "\\"
                                + schemeSpec.schemeClass()
                                + schemeSpec.oauthSuffix()
                                + "Authenticator";
                credential.put("escapedClassFqcn", PhpModelDescriptor.DESCRIPTOR.stringBody(classFqcn));
                credentials.add(credential);
            }
        }
        additionalProperties.put("schemeCredentials", credentials);
        additionalProperties.put("hasSchemeCredentials", !credentials.isEmpty());
    }

    /**
     * Adds the security requirement of the operation as a PHP array literal
     * ({@code phpSecurityRequirements}): the alternatives, each the list of scheme ids that must
     * all be configured. The operation's own requirement wins, else the document's; an empty
     * requirement gives {@code []}.
     */
    @Override
    public CodegenOperation fromOperation(
            String path, String httpMethod, Operation operation, List<Server> servers) {
        final CodegenOperation op = super.fromOperation(path, httpMethod, operation, servers);
        final List<SecurityRequirement> requirements =
                operation.getSecurity() != null
                        ? operation.getSecurity()
                        : (openAPI == null ? null : openAPI.getSecurity());
        op.vendorExtensions.put("phpSecurityRequirements", securityRequirementsLiteral(requirements));
        return op;
    }

    /**
     * The PHP array literal of a security requirement list: {@code [['a'], ['b', 'c']]}.
     *
     * @param requirements the requirement alternatives, or {@code null} for none
     * @return the literal, {@code []} when there is no alternative
     */
    static String securityRequirementsLiteral(@Nullable List<SecurityRequirement> requirements) {
        if (requirements == null) {
            return "[]";
        }
        final List<String> alternatives = new ArrayList<>();
        for (final SecurityRequirement requirement : requirements) {
            final List<String> names = new ArrayList<>();
            for (final Map.Entry<String, List<String>> entry : requirement.entrySet()) {
                final String name = entry.getKey();
                final List<String> scopes = entry.getValue();
                if (scopes == null || scopes.isEmpty()) {
                    names.add(toPhpStringLiteral(name));
                    continue;
                }
                final List<String> literals = new ArrayList<>();
                for (final String scope : scopes) {
                    literals.add(toPhpStringLiteral(scope));
                }
                names.add(toPhpStringLiteral(name) + " => [" + String.join(", ", literals) + "]");
            }
            if (!names.isEmpty()) {
                alternatives.add("[" + String.join(", ", names) + "]");
            }
        }
        return "[" + String.join(", ", alternatives) + "]";
    }

    /**
     * An operation takes no per-call authenticator (F857): the credential of each scheme is set
     * once on the client, so the options object has no {@code auth} field.
     */
    @Override
    protected void injectAuthFieldContext(CodegenOperation op, Map<String, Object> context) {
        context.put("hasAuthField", false);
        context.put("authFieldType", getAuthenticatorTypeName());
    }

    /**
     * Every operation gets an options object, so each call can carry its own timeout, headers and
     * retry count even when it has no query, header, form or cookie parameter and no security.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    @Override
    protected String getFormatterDockerImage() {
        return "composer:2@sha256:b09bccd91a78fe8a9ab4b33d707b862e8fe54fec17782e32683ad2a69c46867d";
    }

    /** The limit PSR-12's Generic.Files.LineLength sniff enforces in phpcs.xml. */
    @Override
    protected int maxLineLength() {
        return 120;
    }

    /**
     * phpcs checks every PHP file outside vendor/, and a heredoc is the one multi-line string. The marks are
     * block comments, because generated PHP carries no {@code //} comment.
     */
    @Override
    @Nullable
    protected LineLengthDirectives lineLengthDirectives(String relativePath) {
        if (!relativePath.endsWith(".php") || relativePath.startsWith("vendor/")) {
            return null;
        }
        return new LineLengthDirectives(
                "/*",
                "*/",
                "phpcs:ignore Generic.Files.LineLength.TooLong",
                "phpcs:disable Generic.Files.LineLength.TooLong",
                "phpcs:enable Generic.Files.LineLength.TooLong",
                PHP_HEREDOC_OPEN);
    }

    private static final Pattern PHP_HEREDOC_OPEN = Pattern.compile("<<<\\s*['\"]?([A-Za-z_][A-Za-z0-9_]*)['\"]?\\s*$");

    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            // Start from a clean install dir so a leftover vendor/ or
            // composer.lock (e.g. from an integration-test run sharing this
            // directory, or a previous formatter attempt) cannot cause a
            // partial install or bin-name conflict.
            "rm -rf vendor composer.lock",
            // vendor/ holds thousands of small files; extracting them onto the
            // bind-mounted output directory takes minutes on Docker Desktop, so it
            // lives on the container's own disk and is only linked into place.
            "mkdir -p /opt/vendor",
            "ln -s /opt/vendor vendor",
            "export COMPOSER_VENDOR_DIR=/opt/vendor",
            "COMPOSER_PROCESS_TIMEOUT=600 composer install --no-interaction --prefer-dist",
            // The three tools are CPU-bound, and on a large spec they take longer than
            // generation itself. The JIT applies to each of them and to the worker
            // processes they start, which inherit the variable.
            "mkdir -p /tmp/php-ini",
            "printf '%s\\n' opcache.enable_cli=1 opcache.jit=tracing opcache.jit_buffer_size=128M"
                + " > /tmp/php-ini/jit.ini",
            "export PHP_INI_SCAN_DIR=:/tmp/php-ini",
            // Rector first, as a client's own `make format` does after
            // generating: it rewrites to the configured PHP level and
            // quality sets, and php-cs-fixer then settles the layout. It runs in
            // parallel from rector.php. Without --no-diffs a worker sends the diff of
            // every file back in one message, and a large spec overflows that buffer.
            "vendor/bin/rector process --no-progress-bar --no-diffs",
            // php-cs-fixer takes its parallel mode from the config only, and the shipped
            // config is the client's, so it is switched on by a config that wraps it.
            "printf '%s\\n' \"<?php return (require '/app/.php-cs-fixer.dist.php')"
                + "->setParallelConfig(new PhpCsFixer\\\\Runner\\\\Parallel\\\\ParallelConfig($(nproc), 4, 1800));\""
                + " > /tmp/php-cs-fixer.php",
            "vendor/bin/php-cs-fixer fix --quiet --config=/tmp/php-cs-fixer.php",
            // phpcbf's own --parallel needs ext-pcntl, which the image does not have, so
            // the files phpcs would visit are dealt out, largest first, to shards that run
            // side by side.
            "shards=$(mktemp -d)",
            "find . \\( -path ./vendor -o -name '.?*' \\) -prune -o -type f"
                + " \\( -name '*.php' -o -name '*.inc' -o -name '*.js' -o -name '*.css' \\)"
                + " -exec stat -c '%s %n' {} + | sort -rn | cut -d' ' -f2-"
                + " | awk -v dir=\"$shards\" -v n=\"$(($(nproc) * 4))\""
                + " '{ print > (dir \"/shard.\" (NR - 1) % n) }'",
            // phpcbf exits 1 when it successfully fixes violations and 2/3 on a
            // real error; tolerate only the success-with-fixes case so genuine
            // failures still fail loud (a failing shard makes xargs exit non-zero).
            "find \"$shards\" -name 'shard.*' -print0 | xargs -0 -n1 -P \"$(nproc)\" sh -c"
                + " 'tr \"\\n\" \"\\0\" < \"$0\" | xargs -0 sh -c"
                + " '\\''out=$(vendor/bin/phpcbf \"$@\") || [ $? -eq 1 ]"
                + " || { printf \"%s\\n\" \"$out\"; exit 1; }'\\'' phpcbf'",
            "rm -r \"$shards\"",
            "rm -rf vendor"
        };
    }

    /**
     * Processes user-supplied codegen options after they are
     * resolved. Reads the invoker package and derives API and
     * model packages from it, then registers all supporting
     * files for the client skeleton, exceptions, auth,
     * serialization, and optional test scaffolding.
     */
    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    @Override
    protected void planFiles() {
        final String invokerFolder = SRC_BASE_PATH;
        final String apiFolder = Path.of(SRC_BASE_PATH, API_DIR_NAME).toString();
        final String errorsFolder = Path.of(SRC_BASE_PATH, "Errors").toString();
        final String serializerFolder = Path.of(SRC_BASE_PATH, "Serializer").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reference.mustache", "", "REFERENCE.md");
            filePlan.add("configuration.mustache", invokerFolder, "Configuration.php");
            filePlan.add("configuration_builder.mustache", invokerFolder, "ConfigurationBuilder.php");
            filePlan.add("object_serializer.mustache", invokerFolder, "ObjectSerializer.php");
            filePlan.add("value_serializer.mustache", invokerFolder, "ValueSerializer.php");
            filePlan.add("precise_duration.mustache", invokerFolder, "PreciseDuration.php");
            filePlan.add("system_clock.mustache", invokerFolder, "SystemClock.php");
            filePlan.add("sleeper.mustache", invokerFolder, "Sleeper.php");
            filePlan.add("system_sleeper.mustache", invokerFolder, "SystemSleeper.php");
            filePlan.add("serializer/duration_normalizer.mustache", serializerFolder, "DurationNormalizer.php");
            filePlan.add("serializer/decimal_normalizer.mustache", serializerFolder, "DecimalNormalizer.php");
            filePlan.add("serializer/secret_string_normalizer.mustache", serializerFolder, "SecretStringNormalizer.php");
            filePlan.add("serializer/ds_vector_normalizer.mustache", serializerFolder, "DsVectorNormalizer.php");
            filePlan.add("serializer/ds_set_normalizer.mustache", serializerFolder, "DsSetNormalizer.php");
            filePlan.add("serializer/ds_map_normalizer.mustache", serializerFolder, "DsMapNormalizer.php");
            filePlan.add("serializer/ds_aware_object_normalizer.mustache", serializerFolder, "DsAwareObjectNormalizer.php");
            filePlan.add("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".php");
            filePlan.add("api_error.mustache", errorsFolder, "ApiException.php");
            filePlan.add("errors/SerializationException.mustache", errorsFolder, "SerializationException.php");
            filePlan.add("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.php");
            filePlan.add("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.php");
            filePlan.add("errors/ClientException.mustache", errorsFolder, "ClientException.php");
            filePlan.add("errors/ServerException.mustache", errorsFolder, "ServerException.php");
            filePlan.add("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.php");
            filePlan.add("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.php");
            filePlan.add("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.php");
            filePlan.add("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.php");
            filePlan.add("errors/ConflictException.mustache", errorsFolder, "ConflictException.php");
            filePlan.add("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.php");
            filePlan.add("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.php");
            filePlan.add("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.php");
            filePlan.add("errors/GoneException.mustache", errorsFolder, "GoneException.php");
            filePlan.add("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.php");
            filePlan.add("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.php");
            filePlan.add("errors/LockedException.mustache", errorsFolder, "LockedException.php");
            filePlan.add("errors/NotImplementedException.mustache", errorsFolder, "NotImplementedException.php");
            filePlan.add("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.php");
            filePlan.add("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.php");
            filePlan.add("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.php");
            filePlan.add("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.php");
            filePlan.add("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.php");
            filePlan.add("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.php");
            filePlan.add("errors/NetworkException.mustache", errorsFolder, "NetworkException.php");
            filePlan.add("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.php");
            filePlan.add("errors/StreamException.mustache", errorsFolder, "StreamException.php");
            filePlan.add("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.php");
            filePlan.add("header_selector.mustache", invokerFolder, "HeaderSelector.php");
            filePlan.add("trace_context_util.mustache", invokerFolder, "TraceContextUtil.php");
            filePlan.add("constraint_validator.mustache", invokerFolder, "ConstraintValidator.php");
            filePlan.add("call_hook.mustache", invokerFolder, "CallHook.php");
            filePlan.add("call_observer.mustache", invokerFolder, "CallObserver.php");
            filePlan.add("call_info.mustache", invokerFolder, "CallInfo.php");
            filePlan.add("operation_metadata.mustache", invokerFolder, "OperationMetadata.php");
            filePlan.add("operation_details.mustache", invokerFolder, "OperationDetails.php");
            filePlan.add("security_requirement.mustache", invokerFolder, "SecurityRequirement.php");
            filePlan.add("call_outcome.mustache", invokerFolder, "CallOutcome.php");
            filePlan.add("retry_observer.mustache", invokerFolder, "RetryObserver.php");
            filePlan.add("retry_info.mustache", invokerFolder, "RetryInfo.php");
            filePlan.add("wire_format.mustache", invokerFolder, "WireFormat.php");
            filePlan.add("call_hook_chain.mustache", invokerFolder, "CallHookChain.php");
            filePlan.add(
                "open_telemetry_call_hook.mustache", invokerFolder, "OpenTelemetryCallHook.php");
            filePlan.add("logging_call_hook.mustache", invokerFolder, "LoggingCallHook.php");
            filePlan.add("api_response.mustache", invokerFolder, "ApiHttpResponse.php");
            filePlan.add("api_result.mustache", invokerFolder, "ApiResult.php");
            filePlan.add("built_request.mustache", invokerFolder, "BuiltRequest.php");
            filePlan.add("response_headers.mustache", invokerFolder, "ResponseHeaders.php");
            filePlan.add("api_client.mustache", invokerFolder, "ApiClient.php");
            filePlan.add("client_lifecycle.mustache", invokerFolder, "ClientLifecycle.php");
            filePlan.add("cancellation_token.mustache", invokerFolder, "CancellationToken.php");
            filePlan.add("cancellation_scope.mustache", invokerFolder, "CancellationScope.php");
            filePlan.add("errors/CancelledException.mustache", errorsFolder, "CancelledException.php");
            filePlan.add("raw_http_response.mustache", invokerFolder, "RawHttpResponse.php");
            filePlan.add("raw_stream_response.mustache", invokerFolder, "RawStreamResponse.php");
            filePlan.add("body_source.mustache", invokerFolder, "BodySource.php");
            filePlan.add("encoded_part.mustache", invokerFolder, "EncodedPart.php");
            filePlan.add("exploded_fields.mustache", invokerFolder, "ExplodedFields.php");
            filePlan.add("ordered_parts.mustache", invokerFolder, "OrderedParts.php");
            filePlan.add("paginator.mustache", invokerFolder, "Paginator.php");
            filePlan.add("page.mustache", invokerFolder, "Page.php");
            filePlan.add("link_header.mustache", invokerFolder, "LinkHeader.php");
            filePlan.add("errors/PaginationException.mustache", errorsFolder, "PaginationException.php");
            filePlan.add("byte_stream.mustache", invokerFolder, "ByteStream.php");
            filePlan.add("secret_string.mustache", invokerFolder, "SecretString.php");
            filePlan.add(FileCondition.THREE_STATE, "patch_value.mustache", invokerFolder, "PatchValue.php");
            filePlan.add("event_stream.mustache", invokerFolder, "EventStream.php");
            filePlan.add("server_sent_event.mustache", invokerFolder, "ServerSentEvent.php");
            filePlan.add("sse_stream.mustache", invokerFolder, "SseStream.php");
            filePlan.add("stream_options.mustache", invokerFolder, "StreamOptions.php");
            filePlan.add("request_options.mustache", invokerFolder, "RequestOptions.php");
            filePlan.add("streaming_api_client.mustache", invokerFolder, "StreamingApiClient.php");
            filePlan.add("abstract_api_client.mustache", invokerFolder, "AbstractApiClient.php");
            filePlan.add("default_api_client.mustache", invokerFolder, "DefaultApiClient.php");
            filePlan.add("psr18_api_client.mustache", invokerFolder, "Psr18ApiClient.php");
            filePlan.add("transport_options.mustache", invokerFolder, "TransportOptions.php");
            filePlan.add("transport_options_builder.mustache", invokerFolder, "TransportOptionsBuilder.php");
            filePlan.add("server_variable.mustache", invokerFolder, "ServerVariable.php");
            filePlan.add("server_configuration.mustache", invokerFolder, "ServerConfiguration.php");
            filePlan.add("servers.mustache", invokerFolder, "Servers.php");
            filePlan.add("base_api.mustache", apiFolder, "BaseApi.php");
            filePlan.add("request_api.mustache", apiFolder, "RequestApi.php");
            filePlan.add("authenticator.mustache", Path.of(SRC_BASE_PATH, "Auth").toString(), "Authenticator.php");
            filePlan.add("auth/no_auth.mustache", Path.of(SRC_BASE_PATH, "Auth").toString(), "NoAuth.php");
            filePlan.add("auth/composite_authenticator.mustache", Path.of(SRC_BASE_PATH, "Auth").toString(), "CompositeAuthenticator.php");
            filePlan.add("composer.mustache", "", "composer.json");
            filePlan.add("phpstan_neon.mustache", "", "phpstan.neon");
            filePlan.add("rector.mustache", "", "rector.php");
            filePlan.add("phpcs_xml.mustache", "", "phpcs.xml");
            filePlan.add("php_cs_fixer.mustache", "", ".php-cs-fixer.dist.php");
            filePlan.add("phpdoc_dist_xml.mustache", "", "phpdoc.dist.xml");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add("gitattributes.mustache", "", ".gitattributes");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* A script outside the PSR-4 root: it needs only vendor/autoload.php, and the
             * shipped phpstan.neon and phpcs.xml already cover every directory but vendor. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.php");
        });
    }

    /**
     * Registers the PHP-only lambdas: a regex delimiter wrapper and the
     * single-quoted string escaping.
     */
    @Override
    protected com.google.common.collect.ImmutableMap.Builder<
                    String, com.samskivert.mustache.Mustache.Lambda>
            addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "phpSingleQuoted",
                        (fragment, writer) ->
                                writer.write(PhpModelDescriptor.DESCRIPTOR.escapeString(fragment.execute())));
    }

    /**
     * An Options field is documented with the plain list or map its native {@code array} type is;
     * a property, a path or a body parameter with the collection class it is declared as.
     */
    @Override
    protected String docArrayType(String item, @Nullable String container, boolean parameter) {
        if (parameter) {
            return "list<" + item + ">";
        }
        return (container != null && container.contains("Set") ? "\\Ds\\Set<" : "\\Ds\\Vector<") + item + ">";
    }

    @Override
    protected String docMapType(String value, boolean parameter) {
        return parameter ? "array<string, " + value + ">" : "\\Ds\\Map<string, " + value + ">";
    }

    @Override
    protected String docLeafType(@Nullable String dataType, Map<String, Object> vendorExtensions) {
        return withDsGenerics(dataType == null ? "mixed" : dataType);
    }

    /** {@inheritDoc} Also writes one file per inline enum the shared model generator named. */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        writeInlineEnumFiles(result.keySet());
        for (final ModelsMap models : result.values()) {
            for (final ModelMap entry : models.getModels()) {
                PhpModelView.attach(entry.getModel(), docText(), invokerPackage);
                printConstraintConditions(entry.getModel());
            }
        }
        return result;
    }

    /**
     * Writes the condition under which each validation check of a model refuses a value. A bound of a property
     * that is read into a decimal is compared as a decimal.
     *
     * @param model the model, with its constraint checks marked
     */
    @SuppressWarnings("unchecked")
    static void printConstraintConditions(final CodegenModel model) {
        final Object properties = model.vendorExtensions.get("constraintProps");
        if (!(properties instanceof List)) {
            return;
        }
        for (final Map<String, Object> property : (List<Map<String, Object>>) properties) {
            final boolean decimal = Boolean.TRUE.equals(property.get("decimalNumber"));
            property.put("phpNullables", OptionalBlock.when(OptionalBlock.isSet(property.get("admitsNull"))));
            property.put("phpNestedModels", OptionalBlock.of(OptionalBlock.isSet(property.get("hasNestedModel"))
                    ? property.get("nestedModel")
                    : null));
            property.put("phpNestedItems", OptionalBlock.when(OptionalBlock.isSet(property.get("hasNestedItemsModel"))));
            property.put("phpHeld", OptionalBlock.when(OptionalBlock.isSet(property.get("hasNestedModel"))
                    || OptionalBlock.isSet(property.get("hasNestedItemsModel"))));
            final Object checks = property.get("checks");
            if (!(checks instanceof List)) {
                continue;
            }
            for (final Map<String, Object> check : (List<Map<String, Object>>) checks) {
                markConstraintCondition(check, decimal);
                check.put("phpMessage", PhpModelDescriptor.DESCRIPTOR.escapeString(
                        Objects.toString(check.get("message"), "")));
            }
        }
    }

    /**
     * The name of the form in which a check is printed, and the value that form holds. The template has
     * the text of each form.
     */
    private static void markConstraintCondition(final Map<String, Object> check, final boolean decimal) {
        final String limit = Objects.toString(check.get("limit"), "");
        final String keyword = Objects.toString(check.get("keyword"), "");

        final String form =
                switch (keyword) {
                    case "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum" ->
                            decimal
                                    ? "decimal"
                                            + Character.toUpperCase(keyword.charAt(0))
                                            + keyword.substring(1)
                                    : keyword;
                    case "minItems", "minProperties" -> "minCount";
                    case "maxItems", "maxProperties" -> "maxCount";
                    case "minLength", "maxLength", "pattern", "multipleOf" -> keyword;
                    default ->
                            throw new IllegalArgumentException(
                                    "No condition for the constraint " + keyword);
                };
        final String value = "pattern".equals(keyword)
                ? PhpModelDescriptor.DESCRIPTOR.escapeString(Objects.toString(check.get("patternText"), ""))
                : limit;
        // The helper of ConstraintValidator that tests the form, and the limit as a PHP literal: a pattern and a
        // decimal bound are strings, every other bound is a number.
        check.put("phpHelper", form);
        check.put("phpLimit", "pattern".equals(form) || form.startsWith("decimal") ? "'" + value + "'" : value);
    }

    /**
     * Wraps a pattern in the {@code /} delimiters of PCRE with the {@code u} modifier, escaping
     * every {@code /} that is not already escaped.
     *
     * @param pattern the pattern as written in the schema
     * @return the delimited pattern
     */
    static String phpRegex(String pattern) {
        final StringBuilder out = new StringBuilder(pattern.length() + 4).append('/');
        boolean escaped = false;
        for (int i = 0; i < pattern.length(); i++) {
            final char c = pattern.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '/') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.append("/uD").toString();
    }

    /**
     * Renders a raw string as a PHP string literal that evaluates to exactly that string, by the
     * descriptor: single-quoted unless the text holds a control character, which only a double-quoted
     * literal can spell. Operation code (credentials, URLs, scopes) writes its literals with it.
     *
     * @param text the raw string value
     * @return a PHP string literal, quotes included
     */
    static String toPhpStringLiteral(String text) {
        return PhpModelDescriptor.DESCRIPTOR.stringLiteral(text);
    }

    /**
     * Turns an arbitrary enum value into a PHP enum case identifier: every
     * character that cannot appear in an identifier becomes an underscore.
     *
     * @param name the case name computed from the wire value
     * @return a valid PHP identifier
     */
    static String toPhpEnumCaseName(String name) {
        String cleaned = UNDERSCORES.matcher(NOT_WORD_CHARACTERS.matcher(name).replaceAll("_")).replaceAll("_");
        if (cleaned.length() > 1) {
            cleaned = OUTER_UNDERSCORE.matcher(cleaned).replaceAll("");
        }
        if (cleaned.isEmpty() || Character.isDigit(cleaned.charAt(0))) {
            cleaned = "V_" + cleaned;
        }
        return cleaned;
    }

    /**
     * The composer name used when no packageName is configured.
     *
     * @param invokerPackage the PHP root namespace
     * @return {@code openapi/<namespace in lower case, with backslashes as hyphens>}, a valid
     *     Composer name (a namespace separator is not allowed in one, and would need escaping)
     */
    private static String defaultComposerName(String invokerPackage) {
        return "openapi/" + invokerPackage.toLowerCase(java.util.Locale.ROOT).replace('\\', '-');
    }

    /**
     * The package metadata lines of {@code composer.json} that the generator options produce
     * ({@code authors}, {@code homepageUrl}, {@code repositoryUrl}, {@code documentationUrl},
     * {@code issueTrackerUrl}), each one a complete JSON member; empty when
     * none is set. {@code authors} is a comma separated list of {@code Name} or
     * {@code Name <email>}; without the option, the contact of the document is the author.
     */
    static List<String> composerExtras(Map<String, Object> options) {
        final List<String> extras = new ArrayList<>();
        final String homepage = optionText(options, "homepageUrl");
        if (homepage != null) {
            extras.add("\"homepage\": " + toDoubleQuotedLiteral(homepage));
        }
        final List<String> authorLines = new ArrayList<>();
        for (final String trimmed : PackageOptions.authorNames(options)) {
            final int open = trimmed.indexOf('<');
            final int close = trimmed.indexOf('>', open + 1);
            if (open > 0 && close > open) {
                authorLines.add(
                        "{\"name\": " + toDoubleQuotedLiteral(trimmed.substring(0, open).trim())
                                + ", \"email\": "
                                + toDoubleQuotedLiteral(trimmed.substring(open + 1, close).trim()) + "}");
            } else {
                authorLines.add("{\"name\": " + toDoubleQuotedLiteral(trimmed) + "}");
            }
        }
        final String contact = optionText(options, "infoContactName");
        if (authorLines.isEmpty() && contact != null) {
            final List<String> members = new ArrayList<>();
            addMember(members, "name", contact);
            addMember(members, "email", optionText(options, "infoContactEmail"));
            addMember(members, "homepage", optionText(options, "infoContactUrl"));
            authorLines.add("{" + String.join(", ", members) + "}");
        }
        if (!authorLines.isEmpty()) {
            extras.add("\"authors\": [" + String.join(", ", authorLines) + "]");
        }
        final List<String> support = new ArrayList<>();
        addMember(support, "source", optionText(options, "repositoryUrl"));
        addMember(support, "docs", optionText(options, "documentationUrl"));
        addMember(support, "issues", optionText(options, "issueTrackerUrl"));
        if (!support.isEmpty()) {
            extras.add("\"support\": {" + String.join(", ", support) + "}");
        }
        return extras;
    }

    private static void addMember(List<String> members, String key, @Nullable String value) {
        if (value != null) {
            members.add("\"" + key + "\": " + toDoubleQuotedLiteral(value));
        }
    }

    @Nullable
    private static String optionText(Map<String, Object> options, String key) {
        final Object value = options.get(key);
        return value != null && isNotBlank(value.toString()) ? value.toString().trim() : null;
    }

    @Override
    public void processOpts() {
        super.processOpts();
        additionalProperties.put(
                "phpHeader", new PhpFileHeader(additionalProperties, text -> docText().comment(text)));

        invokerPackage = getPropertyOrDefault(CodegenConstants.INVOKER_PACKAGE, invokerPackage);
        additionalProperties.put("invokerPackage", invokerPackage);
        final String packageVersion =
                versionFromOptionOrSpec("packageVersion", "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageVersion", packageVersion);
        final Object packageNameProp = additionalProperties.get("packageName");
        final String composerName =
                packageNameProp != null && isNotBlank(packageNameProp.toString())
                        ? packageNameProp.toString()
                        : defaultComposerName(invokerPackage);
        final String composerPackage = composerName.substring(composerName.indexOf('/') + 1);
        putUserAgentDefault(composerPackage, packageVersion);
        additionalProperties.put("composerPackageName", composerName);

        additionalProperties.put("credentialSchemeEnvVars", new ArrayList<Map<String, Object>>());
        additionalProperties.remove("bearerScheme");
        additionalProperties.remove("basicScheme");
        additionalProperties.remove("apiKeyScheme");
        additionalProperties.put(
                "authorsText", Objects.toString(additionalProperties.get(PackageOptions.AUTHORS), ""));

        apiPackage = invokerPackage + "\\" + API_DIR_NAME;
        modelPackage = invokerPackage + "\\" + MODEL_DIR_NAME;

        if (additionalProperties.containsKey(CodegenConstants.MODEL_PACKAGE)) {
            modelPackage =
                    invokerPackage
                            + "\\"
                            + additionalProperties.get(CodegenConstants.MODEL_PACKAGE);
        }
        additionalProperties.put(CodegenConstants.MODEL_PACKAGE, modelPackage);
        additionalProperties.put("modelPackageLiteral", modelDescriptor().stringBody(modelPackage));

        if (additionalProperties.containsKey(CodegenConstants.API_PACKAGE)) {
            apiPackage =
                    invokerPackage
                            + "\\"
                            + additionalProperties.get(CodegenConstants.API_PACKAGE);
        }
        additionalProperties.put(CodegenConstants.API_PACKAGE, apiPackage);

        additionalProperties.put("escapedInvokerPackage", jsonStringBody(invokerPackage));

        final String invokerFolder = toSrcPath(invokerPackage);
        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        filePlan.add(
                        "client.mustache", invokerFolder, clientClassName + ".php");
        filePlan.add(
                        "client_interface.mustache",
                        invokerFolder,
                        clientInterfaceName() + ".php");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            // Spec-independent pure-unit tests. These reference only supporting
            // classes (ValueSerializer, HeaderSelector, Configuration,
            // TransportOptions, TraceContextUtil, DefaultApiClient) and no
            // spec-derived models, Api classes, or scheme-gated authenticators,
            // so they are safe to emit into any real client. They run under the
            // client's own phpunit.xml and need no container bootstrap — the
            // generator's bootstrap.php / phpunit.xml (Docker chasm/squid) stay
            // golden-only.
            filePlan.add(
                            "tests/ValueSerializerTest.mustache",
                            "tests",
                            "ValueSerializerTest.php");
            filePlan.add(
                            "tests/SerializerProbe.mustache",
                            "tests",
                            "SerializerProbe.php");
            filePlan.add(
                            "tests/WireValueProbeEnum.mustache",
                            "tests",
                            "WireValueProbeEnum.php");
            filePlan.add(
                            "tests/HeaderSelectorTest.mustache",
                            "tests",
                            "HeaderSelectorTest.php");
            filePlan.add(
                            "tests/ConfigurationTest.mustache",
                            "tests",
                            "ConfigurationTest.php");
            filePlan.add(
                            "tests/TransportOptionsTest.mustache",
                            "tests",
                            "TransportOptionsTest.php");
            filePlan.add(
                            "tests/TestAuthenticator.mustache",
                            "tests",
                            "TestAuthenticator.php");
            filePlan.add(
                            "tests/CompositeAuthenticatorTest.mustache",
                            "tests",
                            "CompositeAuthenticatorTest.php");
            filePlan.add(
                            "tests/TraceContextUtilTest.mustache",
                            "tests",
                            "TraceContextUtilTest.php");
            filePlan.add(
                            "tests/RecordingCallHook.mustache",
                            "tests",
                            "RecordingCallHook.php");
            filePlan.add(
                            "tests/ScriptedApiClient.mustache",
                            "tests",
                            "ScriptedApiClient.php");
            filePlan.add(
                            "tests/HookTelemetry.mustache",
                            "tests",
                            "HookTelemetry.php");
            filePlan.add(
                            "tests/CallHookChainTest.mustache",
                            "tests",
                            "CallHookChainTest.php");
            filePlan.add(
                            "tests/OpenTelemetryCallHookTest.mustache",
                            "tests",
                            "OpenTelemetryCallHookTest.php");
            filePlan.add(
                            "tests/DefaultApiClientUnitTest.mustache",
                            "tests",
                            "DefaultApiClientUnitTest.php");
            filePlan.add(
                            "tests/StubbedDefaultApiClient.mustache",
                            "tests",
                            "StubbedDefaultApiClient.php");
            filePlan.add(
                            "tests/FakeClock.mustache",
                            "tests",
                            "FakeClock.php");
            filePlan.add(
                            "tests/FakeSleeper.mustache",
                            "tests",
                            "FakeSleeper.php");
            filePlan.add(
                            "tests/EventStreamTest.mustache",
                            "tests",
                            "EventStreamTest.php");
            filePlan.add(
                            "tests/RawServer.mustache",
                            "tests",
                            "RawServer.php");
            filePlan.add(
                            "tests/Psr18ApiClientUnitTest.mustache",
                            "tests",
                            "Psr18ApiClientUnitTest.php");
            filePlan.add(
                            "tests/StubPsr18Client.mustache",
                            "tests",
                            "StubPsr18Client.php");
            filePlan.add(
                            "tests/MultipartModelPart.mustache",
                            "tests",
                            "MultipartModelPart.php");
            filePlan.add(
                            "tests/ServerConfigurationTest.mustache",
                            "tests",
                            "ServerConfigurationTest.php");
            filePlan.add(
                            "tests/ServerVariableTest.mustache",
                            "tests",
                            "ServerVariableTest.php");
            filePlan.add(
                            "tests/ApiResultTest.mustache",
                            "tests",
                            "ApiResultTest.php");
        });

        filePlan.when(FileCondition.TESTS, () -> {
            // PHPUnit bootstrap + config wiring the Docker chasm/squid container
            // harness — only the golden's container tests use these; real
            // clients ship their own keep-listed phpunit.xml, so keep them
            // golden-only.
            filePlan.add("tests/bootstrap.php", "tests", "bootstrap.php");
            filePlan.add("tests/phpunit.xml", "", "phpunit.xml");
            filePlan.add(
                            "tests/Api/PetMockApiClient.mustache",
                            Path.of("tests", "Api").toString(),
                            "PetMockApiClient.php");
            filePlan.add(
                            "tests/Api/StoreMockApiClient.mustache",
                            Path.of("tests", "Api").toString(),
                            "StoreMockApiClient.php");
            filePlan.add(
                            "tests/Api/PetApiTest.mustache",
                            Path.of("tests", "Api").toString(),
                            "PetApiTest.php");
            filePlan.add(
                            "tests/Api/StoreApiTest.mustache",
                            Path.of("tests", "Api").toString(),
                            "StoreApiTest.php");
            filePlan.add(
                            "tests/DefaultApiClientTest.mustache",
                            "tests",
                            "DefaultApiClientTest.php");
            filePlan.add("tests/SecretStringTest.mustache", "tests", "SecretStringTest.php");
            filePlan.add(
                            "tests/ObjectSerializerTest.mustache",
                            "tests",
                            "ObjectSerializerTest.php");
            filePlan.add(
                            "tests/BaseApiTest.mustache",
                            "tests",
                            "BaseApiTest.php");
            filePlan.add(
                            "tests/PaginatorTest.mustache",
                            "tests",
                            "PaginatorTest.php");
            filePlan.add(
                            "tests/CapturingApiClient.mustache",
                            "tests",
                            "CapturingApiClient.php");
            filePlan.add(
                            "tests/TestableApi.mustache",
                            "tests",
                            "TestableApi.php");
            filePlan.add(
                            "tests/MetadataTest.mustache",
                            "tests",
                            "MetadataTest.php");
            filePlan.add(
                            "tests/ComposedSchemaTest.mustache",
                            "tests",
                            "ComposedSchemaTest.php");
            filePlan.add(
                            "tests/ClientTest.mustache",
                            "tests",
                            "ClientTest.php");
            filePlan.add(
                            "tests/ApiExceptionTest.mustache",
                            "tests",
                            "ApiExceptionTest.php");
        });
    }

    @Override
    protected String rootPackage() {
        return invokerPackage;
    }

    /**
     * Converts a PHP namespace to a filesystem path relative
     * to the source base directory. Strips the invoker package
     * prefix and replaces namespace separators with directory
     * separators.
     */
    private String toSrcPath(String packageName) {
        final String relative = packageName.replace(invokerPackage, "");
        String packagePath = PATH_SEPARATOR.matcher(relative).replaceAll("/");
        if (packagePath.startsWith("/")) {
            packagePath = packagePath.substring(1);
        }
        if (!SRC_BASE_PATH.isEmpty()) {
            final String base = TRAILING_SEPARATOR.matcher(SRC_BASE_PATH).replaceAll("");
            if (packagePath.isEmpty()) {
                return base;
            }
            return Path.of(base, packagePath).toString();
        }
        return packagePath;
    }

    @Override
    protected String getSourceFolder() {
        return "src";
    }


    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.BASIC, "tests/BasicAuthenticatorTest.mustache", "tests", "BasicAuthenticatorTest.php");
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "tests/MockTokenApiClient.mustache", "tests", "MockTokenApiClient.php");
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "tests/OAuth2TokenManagerTest.mustache", "tests", "OAuth2TokenManagerTest.php");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "tests/OAuth2AuthCodeAuthenticatorTest.mustache", "tests", "OAuth2AuthorizationCodeAuthenticatorTest.php");
            filePlan.add(FileCondition.IMPLICIT, "tests/OAuth2ImplicitAuthenticatorTest.mustache", "tests", "OAuth2ImplicitAuthenticatorTest.php");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "tests/OAuth2ClientCredentialsAuthenticatorTest.mustache", "tests", "OAuth2ClientCredentialsAuthenticatorTest.php");
            filePlan.add(FileCondition.PASSWORD, "tests/OAuth2PasswordAuthenticatorTest.mustache", "tests", "OAuth2PasswordAuthenticatorTest.php");
            filePlan.add(FileCondition.OPENID_CONNECT, "tests/OpenIdConnectAuthenticatorTest.mustache", "tests", "OpenIdConnectAuthenticatorTest.php");
        });
    }

    /**
     * Registers the shared auth files, then the Bearer and API-key
     * authenticator tests. Those tests are emitted only when the spec declares
     * the scheme; the scheme flags are set in {@code processOpenAPI}, after
     * {@code processOpts}, so they cannot be read there.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.DEVICE_AUTHORIZATION, () -> {
            /* PSR-4 maps one class to one file: the device authorization value (D191). */
            filePlan.add(
                    "auth/oauth/device_authorization.mustache", getOAuthDir(), "DeviceAuthorization.php");
        });
        filePlan.when(FileCondition.TESTS, () -> {
        filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                    "tests/BearerAuthenticatorTest.mustache", "tests", "BearerAuthenticatorTest.php");
        });
        filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                    "tests/ApiKeyAuthenticatorTest.mustache", "tests", "ApiKeyAuthenticatorTest.php");
        });
        });
    }

    @Override
    protected String getAuthDir() {
        return Path.of(toSrcPath(invokerPackage), "Auth").toString();
    }

    @Override
    protected String getOAuthDir() {
        return Path.of(getAuthDir(), "OAuth").toString();
    }

    @Override
    protected String toAuthFilename(String stem) {
        return pascalAuthFilename(stem, ".php");
    }

    /**
     * Renders a per-scheme authenticator PHP source file using
     * the scheme_authenticator.mustache template.
     */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("package", spec.isOAuth()
                ? invokerPackage + "\\Auth\\OAuth"
                : invokerPackage + "\\Auth");
        ctx.put("imports", List.of());
        final List<Map<String, String>> constructorParams = new ArrayList<>();
        for (final String name : spec.paramNames()) {
            final Map<String, String> param = new HashMap<>();
            param.put("name", name);
            param.put("type", "string");
            if (SENSITIVE_PARAMS.contains(name)) {
                param.put("sensitive", "true");
            }
            if (readsEnvironment(spec, name)) {
                /* The credential may be left out and read from the environment. */
                param.put("type", "?string");
                param.put("defaultNull", "true");
                if (!spec.isOAuth() && ("password".equals(name) || "token".equals(name) || "apiKey".equals(name))) {
                    /* The credential may also be given as the secret type (D288). */
                    param.put("type", "string|\\" + invokerPackage + "\\" + SensitiveValues.TYPE_NAME + "|null");
                }
            }
            constructorParams.add(param);
        }
        final List<Map<String, Object>> credentialEnvVars = schemeCredentialEnvVars(spec, ctx);
        ctx.put("credentialEnvVars", credentialEnvVars);
        ctx.put("hasCredentialEnvVars", !credentialEnvVars.isEmpty());
        if (spec.isPrimary()) {
            recordCredentialScheme(
                spec, spec.className(), credentialEnvVars);
        }
        if (spec.isPrimary()) {
            recordOAuthScheme(spec);
        }
        ctx.put("constructorParams", constructorParams);
        final List<String> superArgs = new ArrayList<>();
        for (final String arg : PhpSchemeArguments.SUPER.of(spec)) {
            superArgs.add(resolvedOAuthCredential(spec, arg));
        }
        ctx.put("superArgs", superArgs);
        ctx.put("hasCustomConstructor", !isPassthroughConstructor(constructorParams, superArgs));
        recordOAuth2MetadataUrl(ctx, spec.isPrimary(), BetterPHPCodegen::toPhpStringLiteral,
                c -> Map.of("qualifiedClassName", "\\" + c.get("package") + "\\" + c.get("className")));
        recordRevocationUrl(ctx, spec.isPrimary(), BetterPHPCodegen::toPhpStringLiteral,
                c -> Map.of("qualifiedClassName", "\\" + c.get("package") + "\\" + c.get("className")));
        ctx.put("phpScheme", schemeAuthenticatorView(ctx));
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * What a per-scheme authenticator class prints: its metadata constant, its environment variables
     * and its constructor, each a list that is empty when the class has none, with the empty line
     * that separates it from the member after it.
     */
    static Map<String, Object> schemeAuthenticatorView(Map<String, Object> ctx) {
        final boolean environment = OptionalBlock.isSet(ctx.get("hasCredentialEnvVars"));
        final boolean constructor = OptionalBlock.isSet(ctx.get("hasCustomConstructor"))
                || OptionalBlock.isSet(ctx.get("revocationUrlLiteral"));
        final Map<String, Object> out = new HashMap<>();
        out.put("deprecations", OptionalBlock.when(OptionalBlock.isSet(ctx.get("schemeDeprecated"))));
        out.put("metadata", OptionalBlock.of(OptionalBlock.isSet(ctx.get("hasOAuth2MetadataUrl"))
                ? Map.of("literal", Objects.toString(ctx.get("oauth2MetadataUrlLiteral"), ""),
                        "gaps", OptionalBlock.when(environment || constructor))
                : null));
        out.put("environments", OptionalBlock.of(environment
                ? Map.of("variables", Objects.requireNonNull(ctx.get("credentialEnvVars")),
                        "gaps", OptionalBlock.when(constructor))
                : null));
        if (!constructor) {
            out.put("constructors", List.of());
            return out;
        }
        final List<?> declared = (List<?>) Objects.requireNonNull(ctx.get("constructorParams"));
        final List<Map<String, Object>> params = new ArrayList<>();
        for (int i = 0; i < declared.size(); i++) {
            final Map<?, ?> param = (Map<?, ?>) declared.get(i);
            params.add(Map.of(
                    "attributePrefix", param.get("sensitive") != null ? "#[\\SensitiveParameter] " : "",
                    "type", String.valueOf(param.get("type")),
                    "name", String.valueOf(param.get("name")),
                    "defaultSuffix", param.get("defaultNull") != null ? " = null" : "",
                    "separator", i + 1 < declared.size() ? "," : ""));
        }
        final List<?> values = (List<?>) Objects.requireNonNull(ctx.get("superArgs"));
        final List<Map<String, Object>> args = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            args.add(Map.of("value", String.valueOf(values.get(i)), "separator", i + 1 < values.size() ? "," : ""));
        }
        out.put("constructors", List.of(Map.of("params", params, "args", args,
                "revocations", OptionalBlock.of(ctx.get("revocationUrlLiteral")))));
        return out;
    }

    /**
     * Whether the authenticator of this scheme reads the named constructor argument from the
     * environment when it is left out: a credential the scheme takes, in a basic, bearer, API key
     * OAuth 2 or OpenID Connect scheme (D211). The host is never read from the environment.
     */
    private static boolean readsEnvironment(SchemeAuthSpec spec, String name) {
        return CREDENTIAL_FALLBACK_BASES.contains(spec.baseClass())
                && !"host".equals(name)
                && spec.paramNames().contains(name);
    }

    /**
     * The argument a scheme class passes to an OAuth 2 base class for a credential it reads from
     * the environment: the argument resolved by {@code credentialOrEnvironment}, so the explicit
     * value wins and the variable is read once, when the authenticator is built. Any other
     * argument is returned unchanged.
     */
    private static String resolvedOAuthCredential(SchemeAuthSpec spec, String arg) {
        if (!spec.isOAuth() || !arg.startsWith("$")) {
            return arg;
        }
        final String name = arg.substring(1);
        if (!readsEnvironment(spec, name)) {
            return arg;
        }
        return "static::credentialOrEnvironment($" + name + ", '" + name + "')";
    }

    /**
     * The environment variables of this scheme that its authenticator reads: the shared
     * {@code envVars} of the scheme, narrowed to the credentials the authenticator takes from the
     * environment. Each entry has {@code field} and {@code envName}.
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> schemeCredentialEnvVars(
            SchemeAuthSpec spec, Map<String, Object> ctx) {
        final List<Map<String, Object>> out = new ArrayList<>();
        final List<Map<String, Object>> shared = (List<Map<String, Object>>) ctx.get("envVars");
        if (shared == null) {
            return out;
        }
        for (final Map<String, Object> entry : shared) {
            if (readsEnvironment(spec, String.valueOf(entry.get("field")))) {
                out.add(entry);
            }
        }
        return out;
    }

    /**
     * Records the scheme for the README, the skills page and the authenticator tests:
     * {@code credentialSchemeEnvVars} lists every variable (class, field, name) and
     * {@code bearerScheme}, {@code basicScheme} and {@code apiKeyScheme} hold the first scheme of
     * each kind, whose generated class the tests build.
     */
    @SuppressWarnings("unchecked")
    private void recordCredentialScheme(
            SchemeAuthSpec spec, String className, List<Map<String, Object>> envVars) {
        if (envVars.isEmpty()) {
            return;
        }
        final List<Map<String, Object>> all =
                (List<Map<String, Object>>)
                        additionalProperties.computeIfAbsent(
                                "credentialSchemeEnvVars", k -> new ArrayList<Map<String, Object>>());
        final Map<String, Object> first = new HashMap<>();
        first.put("className", className);
        for (final Map<String, Object> entry : envVars) {
            final Map<String, Object> row = new HashMap<>();
            row.put("className", className);
            row.put("field", entry.get("field"));
            row.put("envName", entry.get("envName"));
            all.add(row);
            first.put(entry.get("field") + "Env", entry.get("envName"));
        }
        final String key;
        switch (spec.baseClass()) {
            case "BearerAuthenticator" -> key = "bearerScheme";
            case "BasicAuthenticator" -> key = "basicScheme";
            case "ApiKeyAuthenticator" -> key = "apiKeyScheme";
            default -> {
                return;
            }
        }
        additionalProperties.putIfAbsent(key, first);
    }

    /**
     * Records the first scheme of each OAuth2 grant the tests can build ({@code
     * oauthClientCredentialsScheme}, {@code oauthPasswordScheme}, {@code oauthAuthCodeScheme},
     * {@code oauthImplicitScheme}, {@code oauthDeviceAuthorizationScheme}):
     * its generated class, the token and authorization URLs of the spec as PHP literals, and the
     * spec scopes, so the scheme wrapper tests can assert what the wrapper sends.
     */
    private void recordOAuthScheme(SchemeAuthSpec spec) {
        final String key;
        switch (spec.baseClass()) {
            case "OAuth2ClientCredentialsAuthenticator" -> key = "oauthClientCredentialsScheme";
            case "OAuth2PasswordAuthenticator" -> key = "oauthPasswordScheme";
            case "OAuth2AuthorizationCodeAuthenticator" -> key = "oauthAuthCodeScheme";
            case "OAuth2ImplicitAuthenticator" -> key = "oauthImplicitScheme";
            case "OAuth2DeviceAuthorizationAuthenticator" -> key = "oauthDeviceAuthorizationScheme";
            default -> {
                return;
            }
        }
        final Map<String, Object> scheme = new HashMap<>();
        scheme.put("className", spec.className());
        scheme.put("tokenUrlLiteral", toPhpStringLiteral(java.util.Objects.toString(spec.tokenUrl(), "")));
        scheme.put("refreshUrlLiteral", toPhpStringLiteral(java.util.Objects.toString(
                spec.refreshUrl() != null ? spec.refreshUrl() : spec.tokenUrl(), "")));
        scheme.put("authorizationUrlLiteral",
                toPhpStringLiteral(java.util.Objects.toString(spec.authorizationUrl(), "")));
        scheme.put("scopesLiteral", formatPhpScopes(spec.scopes()));
        scheme.put("scopeLiteral", toPhpStringLiteral(spec.scopes() == null
                ? "" : String.join(" ", spec.scopes().keySet())));
        scheme.put("hasScopes", spec.scopes() != null && !spec.scopes().isEmpty());
        additionalProperties.putIfAbsent(key, scheme);
    }

    static String formatPhpScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                BetterPHPCodegen::toPhpStringLiteral);
    }


    private static boolean isPassthroughConstructor(
            List<Map<String, String>> constructorParams, List<String> superArgs) {
        if (constructorParams.size() != superArgs.size()) {
            return false;
        }
        for (int i = 0; i < constructorParams.size(); i++) {
            if (!superArgs.get(i).equals("$" + constructorParams.get(i).get("name"))) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final CodegenOperation op = options.operation();
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            final String fileType = multipartFileType(op, p);
            final String phpType = fileType == null ? resolvePhpType(p) : (p.isArray ? "array" : fileType);
            final String phpDocType = fileType == null
                    ? String.valueOf(p.vendorExtensions.get("docType"))
                    : (p.isArray ? fileType + "[]" : fileType);
            param.put("phpType", phpType);
            /* mixed already includes null, so a nullable mixed option is written without the ? marker. */
            param.put("untypedMixed", "mixed".equals(phpType));
            param.put("phpDocType", phpDocType);
            final List<String> exampleLines = exampleDocLines(p);
            param.put("exampleLines", exampleLines);
            /* A parameter with named examples is documented even when its docblock
             * type equals its native type, so the examples reach the options class. */
            final boolean hasDocType = !phpType.equals(phpDocType) || !exampleLines.isEmpty();
            param.put("hasDocType", hasDocType);
        }

        context.put("hasPageCursor", context.get("hasCursorCopy"));
        options.rows().forEach(row -> row.put("isPageCursor", row.get("isCursor")));
        final Map<String, Object> cursor = options.cursorRow();
        context.put("pageCursorType", cursor == null ? "string" : String.valueOf(cursor.get("phpType")));
        context.put("namespace", apiPackage + "\\Options");
        context.put("modelPackage", modelPackage);
        context.put("invokerPackage", invokerPackage);
        injectAuthFieldContext(op, context);
        context.put("authImport", invokerPackage + "\\Auth\\" + getAuthenticatorTypeName());
        context.put("phpOptions", optionsView(context, options.rows(), docText()));
        return true;
    }

    /**
     * What an options class prints: its imports, the documented fields, the required and optional
     * fields with their nullability marks, and the copy with another cursor, each as a list.
     */
    static Map<String, Object> optionsView(Map<String, Object> context, List<Map<String, Object>> rows,
            DocText text) {
        final boolean auth = OptionalBlock.isSet(context.get("hasAuthField"));
        final Map<String, Object> out = new HashMap<>();
        out.put("imports", OptionalBlock.of(OptionalBlock.isSet(context.get("hasModelImports"))
                ? Map.of("models", Objects.requireNonNull(context.get("modelImports")))
                : null));
        out.put("auth", OptionalBlock.when(auth));
        final List<Map<String, Object>> docs = new ArrayList<>();
        final List<Map<String, Object>> required = new ArrayList<>();
        final List<Map<String, Object>> optional = new ArrayList<>();
        final List<Map<String, Object>> arguments = new ArrayList<>();
        for (final Map<String, Object> row : rows) {
            final String name = Objects.toString(row.get("paramName"), "");
            final boolean requiredNullable = OptionalBlock.isSet(row.get("requiredNullable"));
            if (OptionalBlock.isSet(row.get("hasDocType"))) {
                final Object description = row.get("description");
                final Object lines = row.get("exampleLines");
                final List<String> examples = new ArrayList<>();
                if (lines instanceof List) {
                    for (final Object line : (List<?>) lines) {
                        examples.add(text.tagValue(String.valueOf(line)));
                    }
                }
                docs.add(Map.of(
                        "type", Objects.toString(row.get("phpDocType"), ""),
                        "nullSuffix", (OptionalBlock.isSet(row.get("required")) ? "" : "|null")
                                + (requiredNullable ? "|null" : ""),
                        "paramName", name,
                        "descriptions", OptionalBlock.of(description == null
                                ? null
                                : text.line(DocText.Unescape.DOUBLE_QUOTED.apply(description.toString()))),
                        "examples", examples));
            }
            final boolean mixed = OptionalBlock.isSet(row.get("untypedMixed"));
            final boolean isRequired = OptionalBlock.isSet(row.get("required"));
            final Map<String, Object> field = Map.of(
                    "deprecations", OptionalBlock.when(OptionalBlock.isSet(row.get("deprecated"))),
                    "nullMark", !mixed && (!isRequired || requiredNullable) ? "?" : "",
                    "phpType", Objects.toString(row.get("phpType"), ""),
                    "paramName", name);
            (isRequired ? required : optional).add(field);
            final boolean cursor = OptionalBlock.isSet(row.get("isPageCursor"));
            arguments.add(Map.of("paramName", name, "argumentValue", cursor ? "$cursor" : "$this->" + name));
        }
        out.put("docs", docs);
        out.put("required", required);
        out.put("optional", optional);
        out.put("cursors", OptionalBlock.of(OptionalBlock.isSet(context.get("hasPageCursor"))
                ? Map.of("arguments", arguments, "auth", OptionalBlock.when(auth))
                : null));
        return out;
    }

    @Override
    protected String errorSchemaTemplate() {
        return "errors/SchemaException.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, SRC_BASE_PATH, "Errors", className + ".php").toString();
    }

    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        return Path.of(outputFolder, SRC_BASE_PATH, "Api", "Options", optionsClassName + ".php")
                .toString();
    }

    @Override
    protected String serverEnumValueSuffix() {
        return "->value";
    }

    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .patternText(BetterPHPCodegen::phpRegex);
    }

    /**
     * The named examples of a parameter as docblock lines, each {@code value summary}, with
     * the comment terminator neutralised. Empty when the parameter declares none.
     */
    static List<String> exampleDocLines(CodegenParameter p) {
        final List<String> lines = new ArrayList<>();
        Object pluralExamples =
                p.vendorExtensions.get("pluralExamples");
        if (!(pluralExamples instanceof List) && p.examples != null && !p.examples.isEmpty()) {
            /* The options class is written before the shared pass lifts the OAS examples map into
             * pluralExamples, so read the map itself. */
            pluralExamples = io.github.mridang.codegen.generators.model.DocExamples.named(p.examples);
        }
        if (!(pluralExamples instanceof List)) {
            return lines;
        }
        final List<?> examples = (List<?>) pluralExamples;
        for (final Object example : examples) {
            if (example instanceof Map) {
                final Map<?, ?> entry = (Map<?, ?>) example;
                final Object value = entry.get("value");
                lines.add((value + " " + io.github.mridang.codegen.generators.model.DocExamples.label(entry)).replace("*/", "*_/"));
            }
        }
        return lines;
    }

    /**
     * The type of a multipart file part: a file field, or each element of a list of files, is the
     * {@code BodySource} a raw binary body takes, so every file input is one type and is streamed,
     * never read whole into memory.
     *
     * @param op the operation
     * @param p a parameter of its Options class
     * @return the fully qualified {@code BodySource}, or null when the parameter is not a file part
     */
    @Nullable
    String multipartFileType(final CodegenOperation op, final CodegenParameter p) {
        if (!op.isMultipart || !p.isFormParam) {
            return null;
        }
        final boolean file = p.isFile || p.isBinary;
        final boolean files = p.isArray && p.items != null && (p.items.isFile || p.items.isBinary);
        return file || files ? "\\" + invokerPackage + "\\" + BINARY_BODY_CLASS : null;
    }

    /**
     * Returns the PHP type string for a parameter, using
     * {@code array} for array and map types as PHP does not
     * support generic array type hints.
     */
    private static String resolvePhpType(CodegenParameter p) {
        return p.isArray || p.isMap ? "array" : p.dataType;
    }

    /**
     * Appends the default generic type arguments to a bare {@code \Ds\*}
     * container type so the PHPDoc satisfies PHPStan's {@code
     * missingType.generics} rule at the default strict level. A bare
     * {@code \Ds\Vector} / {@code \Ds\Set} becomes {@code <mixed>} and a
     * bare {@code \Ds\Map} becomes {@code <array-key, mixed>}; any type
     * that already carries a {@code <...>} argument list, and every
     * non-Ds type, is returned unchanged.
     */
    private static String withDsGenerics(String type) {
        if (type == null) {
            return type;
        }
        // Add default generic arguments to EVERY bare \Ds\* container — one not
        // already followed by '<' — at any nesting depth, so a nested type such
        // as \Ds\Vector<\Ds\Map> (whose inner \Ds\Map carries no generics)
        // still satisfies PHPStan's missingType.generics rule. The lookahead
        // skips a container that already has a <...> argument list.
        type = RAW_MAP.matcher(type).replaceAll("\\\\Ds\\\\Map<array-key, mixed>");
        type = RAW_VECTOR.matcher(type).replaceAll("\\\\Ds\\\\Vector<mixed>");
        type = RAW_SET.matcher(type).replaceAll("\\\\Ds\\\\Set<mixed>");
        return type;
    }

    /**
     * Builds the precise PHPDoc type string for a return property, descending
     * the full item tree so a nested container documents its real inner value
     * type instead of collapsing it to {@code mixed}. The outer container
     * carries no generics in {@code property.dataType} (e.g. {@code \Ds\Vector}),
     * so each level wraps its element/value type in the appropriate generic
     * argument list:
     *
     * <ul>
     *   <li>an array of {@code T} becomes {@code \Ds\Vector<T>};</li>
     *   <li>a map of {@code T} becomes {@code \Ds\Map<string, T>};</li>
     *   <li>a leaf scalar/model is its own {@code dataType}.</li>
     * </ul>
     *
     * Because the recursion uses each level's own {@code items} property, a
     * {@code list<list<int>>} is documented as
     * {@code \Ds\Vector<\Ds\Vector<int>>} rather than the lossy
     * {@code \Ds\Vector<\Ds\Vector>} (which {@link #withDsGenerics} would then
     * have widened to {@code \Ds\Vector<\Ds\Vector<mixed>>}). The final
     * {@link #withDsGenerics} pass still fills in default generics for any bare
     * leaf {@code \Ds\*} container that genuinely has no element schema.
     *
     * <p>The outer container name comes from {@code outerType} ({@code
     * op.returnType}) rather than {@code property.dataType} so any earlier
     * rewrite of the resolved return type — notably the {@code \SplFileObject ->
     * string} binary-response collapse — is preserved at the top level. Inner
     * value types are taken from the property item tree, which is left
     * unmutated by that rewrite.
     */
    @Nullable
    static String phpDocReturnType(@Nullable String outerType, @Nullable CodegenProperty property) {
        if (outerType == null) {
            return null;
        }
        if (property == null) {
            return withDsGenerics(outerType);
        }
        if (property.isArray && property.items != null) {
            return withDsGenerics(outerType + "<" + phpDocItemType(property.items) + ">");
        }
        if (property.isMap && property.items != null) {
            return withDsGenerics(outerType + "<string, " + phpDocItemType(property.items) + ">");
        }
        return withDsGenerics(outerType);
    }

    /**
     * Derives the native return type declaration from the PHPDoc return type
     * by dropping the generic argument list ({@code \Ds\Vector<Pet>} becomes
     * {@code \Ds\Vector}). Only a class name or a scalar the deserializer is
     * known to return as that exact type is declared; anything else (for
     * example {@code object}, which decodes to an array) stays docblock-only.
     */
    @Nullable
    static String phpNativeReturnType(@Nullable String phpDocType) {
        if (phpDocType == null) {
            return null;
        }
        final int generics = phpDocType.indexOf('<');
        final String base = generics < 0 ? phpDocType : phpDocType.substring(0, generics);
        if (NATIVE_TYPE.matcher(base).matches()) {
            return base;
        }
        return null;
    }

    /**
     * Recursive worker for {@link #phpDocReturnType(String, CodegenProperty)}
     * that produces the un-{@code withDsGenerics}-normalised PHPDoc string for a
     * single property, wrapping array elements and map values in their generic
     * argument lists and recursing into {@code items} for nested containers.
     */
    private static String phpDocItemType(CodegenProperty property) {
        if (property.isArray && property.items != null) {
            return property.dataType + "<" + phpDocItemType(property.items) + ">";
        }
        if (property.isMap && property.items != null) {
            return property.dataType + "<string, " + phpDocItemType(property.items) + ">";
        }
        return property.dataType;
    }

    /**
     * Rewrites binary <em>response</em> return types from
     * {@code \SplFileObject} to {@code string}.
     *
     * <p>openapi-generator special-cases {@code format: binary} response
     * bodies to the PHP file type {@code \SplFileObject}, but the transport
     * delivers the response body as an in-memory string and the deserialize
     * path hands that string back verbatim — so the declared
     * {@code \SplFileObject} return type never matched the actual returned
     * value. Returning the raw bytes as a {@code string} makes the declared
     * type honest and aligns PHP with the other byte-oriented SDKs (Go
     * {@code []byte}, Node {@code Buffer}, Python {@code bytes}, Dart
     * {@code Uint8List}).
     *
     * <p>Only the response type is rewritten; binary <em>request</em> bodies
     * and multipart file uploads continue to use {@code \SplFileObject}, the
     * idiomatic PHP type for streaming a file from disk.
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        // Model types of required enum-ref or model signature params (path/body). A
        // required param whose type is a $ref to a named enum is resolved away
        // by the parser, so getTypeDeclaration cannot FQN it and the signature
        // would emit the bare name, which php resolves against the API
        // namespace (Api\Swatch) instead of the models one. Importing the type
        // with a `use` lets the short name resolve correctly AND keeps the
        // signature line within the 120-char limit (a FQN can overflow it).
        // Optional enum params live in the Options class, which imports them
        // separately.
        final Set<String> enumParamImports = new LinkedHashSet<>();
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                for (final CodegenOperation op : ops) {
                    if (op.returnType != null && op.returnType.contains("SplFileObject")) {
                        op.returnType = "string";
                        op.returnBaseType = "string";
                    }
                    collectEnumRefParamImports(op.pathParams, enumParamImports);
                    if (op.bodyParam != null) {
                        collectEnumRefParamImports(List.of(op.bodyParam), enumParamImports);
                    }
                    // Build the PHPDoc return type once by descending the full
                    // return item tree, applying nested \Ds\* generics, so the
                    // @return / @var tags are PHPStan-valid AND precise even when
                    // the array element / map value is itself a container. A
                    // list<list<int>> is documented as
                    // \Ds\Vector<\Ds\Vector<int>>, not the lossy
                    // \Ds\Vector<\Ds\Vector<mixed>> the old single-level build
                    // produced. Kept separate from the runtime deserialize
                    // descriptor, which needs the precise value type, so dataType
                    // is not mutated here.
                    // The path and body parameters print their PHPDoc type with the same
                    // generics as the return type, so a \Ds\Vector parameter is documented
                    // as \Ds\Vector<Item> and PHPStan sees the element type.
                    final String phpDoc = phpDocReturnType(op.returnType, op.returnProperty);
                    if (phpDoc != null) {
                        op.vendorExtensions.put("phpDocReturnType", phpDoc);
                        final String nativeType = phpNativeReturnType(phpDoc);
                        if (nativeType != null) {
                            op.vendorExtensions.put("phpNativeReturnType", nativeType);
                        }
                    }
                    // H3 request-content-type selector: the api template reads
                    // vendorExtensions.op.hasMultipleConsumes, populated by the shared
                    // operation-decorator pass (AbstractBetterCodegen) alongside
                    // effectiveConsumes — no php-local flag needed.
                }
            }
        }
        final OperationsMap processed = super.postProcessOperationsWithModels(objs, allModels);
        // The shared pass computes vendorExtensions.docType for every parameter, so the PHPDoc type of a
        // path, body or all-parameters entry is copied from it once that pass has run.
        final Map<String, Object> docOperations = (Map<String, Object>) processed.get("operations");
        final List<CodegenOperation> docOps = docOperations == null
                ? null
                : (List<CodegenOperation>) docOperations.get("operation");
        for (final CodegenOperation op : docOps == null ? List.<CodegenOperation>of() : docOps) {
            final List<CodegenParameter> documented = new ArrayList<>(op.allParams);
            documented.addAll(op.pathParams);
            if (op.bodyParam != null) {
                documented.add(op.bodyParam);
            }
            for (final CodegenParameter p : documented) {
                final Object docType = p.vendorExtensions.get("docType");
                p.vendorExtensions.put("phpDocType", docType == null ? null : withDsGenerics(docType.toString()));
                /* A free-form map is no container to openapi-generator, yet its class is generic. */
                p.vendorExtensions.put("needsPhpDoc",
                        p.isContainer || String.valueOf(docType).startsWith("\\Ds\\"));
            }
            markStringTypedParams(op);
        }
        // Lift hasServerTypeDefs to the template root so the api template can
        // emit a file-level phpcs:ignoreFile directive before the namespace
        // declaration. Per-operation server overrides emit co-located
        // server-variant classes (PSR1.MultipleClasses) that are inherent to
        // the generated API group. enrichOperationServers runs inside the
        // super call above, so the flag must be read afterwards.
        // enumParamImports sits on the OperationsMap root, the same level as
        // optionsImports, since the api template renders both as file-level
        // `use` statements outside the {{#operations}} block.
        processed.put("enumParamImports", new ArrayList<>(enumParamImports));
        final Map<String, Object> processedOps =
                (Map<String, Object>) processed.get("operations");
        if (processedOps != null) {
            final List<CodegenOperation> orderedOps =
                    (List<CodegenOperation>) processedOps.get("operation");
            boolean hasBinaryStream = false;
            boolean hasStreamingResponse = false;
            boolean hasSseMethod = false;
            boolean hasStreamMethod = false;
            boolean hasPagedOperation = false;
            if (orderedOps != null) {
                for (final CodegenOperation op : orderedOps) {
                    hasBinaryStream |= printStreamReturn(op, decidedOperation(op).stream());
                    final Object streamDecorators = op.vendorExtensions.get("op");
                    if (streamDecorators instanceof Map) {
                        final Map<String, Object> sd = (Map<String, Object>) streamDecorators;
                        final boolean sse = Boolean.TRUE.equals(sd.get("streamsSse"));
                        hasSseMethod |= sse;
                        hasStreamingResponse |= Boolean.TRUE.equals(sd.get("hasStreamingResponse"));
                        hasStreamMethod |= sse || Boolean.TRUE.equals(sd.get("streamsJsonLines"));
                    }
                    printParameterText(op, invokerPackage);
                    DecidedBody.retypePrintedUpload(
                            op, "\\SplFileObject", "\\" + invokerPackage + "\\" + BINARY_BODY_CLASS);
                    copyBodyDocTypes(op);
                    final Object deco = op.vendorExtensions.get("op");
                    if (deco instanceof Map) {
                        final Map<String, Object> decoMap = (Map<String, Object>) deco;
                        markUntypedMixedBodies(decoMap);
                        printSignatureArguments(decoMap);
                        hasPagedOperation |= pagedBy(op) != null;
                    }
                }
            }
            final Object terminator = additionalProperties.get("sseTerminator");
            final List<CodegenOperation> viewed = orderedOps == null ? List.of() : orderedOps;
            for (int i = 0; i < viewed.size(); i++) {
                PhpOperationView.attach(viewed.get(i), docText(),
                        terminator == null ? null : terminator.toString(), i == viewed.size() - 1);
            }
            PhpApiFileView.attach(processed, processedOps, docText(),
                    hasBinaryStream || hasStreamingResponse, hasPagedOperation, hasSseMethod, hasStreamMethod);
            processed.put("hasPagedOperation", hasPagedOperation);
            processed.put("hasBinaryStream", hasBinaryStream);
            processed.put("hasSseStream", hasSseMethod);
            processed.put("hasStreamMethod", hasStreamMethod);
            processed.put("hasServerTypeDefs", processedOps.get("hasServerTypeDefs"));
            final List<Map<String, Object>> serverTypeDefs =
                    (List<Map<String, Object>>) processedOps.get("serverTypeDefs");
            if (serverTypeDefs != null) {
                writeServerTypeFiles(serverTypeDefs);
            }
        }
        return processed;
    }

    /**
     * A paged method needs the documented item type (fully qualified for a model), the type of the cursor the
     * request sends ({@code int} for an offset or a page number) and the cursor type of the paginator
     * ({@code null} for a list that is followed by a URL).
     */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        String item = paged.itemType();
        if (paged.itemModel() != null && !item.startsWith("\\")) {
            item = "\\" + invokerPackage + "\\Models\\" + paged.itemModel();
        }
        view.put("phpItemType", withDsGenerics(item));
        final String cursorParamType = paged.countsPages() ? "int" : String.valueOf(paged.cursorType());
        view.put("phpCursorParamType", cursorParamType);
        view.put("phpCursorType", paged.urlPaged() ? "null" : cursorParamType);
    }

    @Override
    protected String streamTextType() {
        return "string";
    }

    /**
     * A streamed success response is returned as the stream type that carries it (D119): a {@code ByteStream},
     * an {@code SseStream}, or a {@code \Generator} of items for JSON Lines.
     *
     * @param op the operation, already decorated by the shared pass
     * @return whether the operation returns a binary stream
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
            op.vendorExtensions.put("phpDocReturnType", "ByteStream");
            op.vendorExtensions.put("phpNativeReturnType", "ByteStream");
        } else if (stream.events()) {
            final Object item = d.get("streamItem");
            final String documented = withDsGenerics(
                    stream.sse() ? "SseStream<" + item + ">" : "\\Generator<int, " + item + ">");
            op.returnType = stream.sse() ? "SseStream" : "\\Generator";
            op.returnBaseType = op.returnType;
            op.vendorExtensions.put("phpDocReturnType", documented);
            op.vendorExtensions.put("phpNativeReturnType", op.returnType);
        }
        return stream.binary();
    }

    /**
     * Marks every body argument of each signature list of an operation whose PHP type is bare
     * {@code mixed}. {@code mixed} already includes null, so the templates write such a body as
     * {@code mixed $body = null}, never {@code mixed|null}, which PHP rejects as a union.
     *
     * @param decoMap the operation decorator map holding the signature lists
     */
    @SuppressWarnings("unchecked")
    static void markUntypedMixedBodies(final Map<String, Object> decoMap) {
        for (final Map.Entry<String, Object> entry : decoMap.entrySet()) {
            if (!entry.getKey().startsWith("signatureArgs") || !(entry.getValue() instanceof List)) {
                continue;
            }
            for (final Object arg : (List<Object>) entry.getValue()) {
                if (arg instanceof Map && Boolean.TRUE.equals(((Map<String, Object>) arg).get("isBody"))) {
                    final Map<String, Object> body = (Map<String, Object>) arg;
                    body.put("untypedMixed", "mixed".equals(body.get("dataType")));
                }
            }
        }
    }

    /**
     * Writes every argument of the signature lists of an operation in the forms the templates print: the
     * declaration with its default, the declaration without one, the argument of a paged method and the value
     * a paged method forwards. An argument a form leaves out is the empty text.
     *
     * @param decoMap the operation decorator map holding the signature lists, after the untyped bodies are marked
     */
    @SuppressWarnings("unchecked")
    static void printSignatureArguments(final Map<String, Object> decoMap) {
        for (final Map.Entry<String, Object> entry : decoMap.entrySet()) {
            if (!entry.getKey().startsWith("signatureArgs") || !(entry.getValue() instanceof List)) {
                continue;
            }
            for (final Object element : (List<Object>) entry.getValue()) {
                if (element instanceof Map) {
                    printSignatureArgument((Map<String, Object>) element);
                }
            }
        }
    }

    private static void printSignatureArgument(final Map<String, Object> arg) {
        final String type = Objects.toString(arg.get("dataType"), "");
        final String name = "$" + Objects.toString(arg.get("paramName"), "");
        final boolean optional = Boolean.TRUE.equals(arg.get("nullable"));
        final String defaultValue = optional ? " = null" : "";
        String plain = "";
        String declared = "";
        String paged = "";
        String page = "";
        if (Boolean.TRUE.equals(arg.get("isPath"))) {
            plain = type + " " + name;
            declared = plain;
            paged = plain;
            page = plain;
        } else if (Boolean.TRUE.equals(arg.get("isBody"))) {
            final boolean union = optional && !Boolean.TRUE.equals(arg.get("untypedMixed"));
            plain = type + (union ? "|null" : "") + " " + name;
            declared = plain + defaultValue;
        } else if (Boolean.TRUE.equals(arg.get("isOptions"))) {
            plain = (optional ? "?" : "") + type + " $options";
            declared = plain + defaultValue;
            paged = declared;
            page = "?" + type + " $options";
        } else if (Boolean.TRUE.equals(arg.get("isServer"))) {
            declared = "?" + type + " $server = null";
        }
        arg.put("phpParameter", declared);
        arg.put("phpParameterNoDefault", plain);
        arg.put("phpPagedParameter", paged);
        arg.put("phpPageParameter", page);
        final boolean options = Boolean.TRUE.equals(arg.get("isOptions"));
        arg.put("phpForwardCursor", options ? "$pageOptions->withPageCursor($pageCursor)" : name);
        arg.put("phpForwardOffset", options ? "$pageOptions->withPageCursor($pageOffset)" : name);
        arg.put("phpForwardNumber", options ? "$pageOptions->withPageCursor($pageNumber)" : name);
        arg.put("phpForwardUrl", options ? "$pageOptions" : name);
    }

    /**
     * Writes the value of each parameter as the request methods pass it on, and the other parts of a parameter's
     * code that depend on its type or on how it is declared.
     *
     * @param op the operation whose parameters are written in every list they appear in
     * @param invokerPackage the namespace of the generated runtime classes
     */
    static void printParameterText(final CodegenOperation op, final String invokerPackage) {
        final Map<?, ?> decorators = op.vendorExtensions.get("op") instanceof Map
                ? (Map<?, ?>) op.vendorExtensions.get("op")
                : Map.of();
        final String guard =
                Boolean.TRUE.equals(decorators.get("optionsParamRequired")) ? "" : "$options !== null && ";
        final List<CodegenParameter> parameters = new ArrayList<>();
        Stream.of(op.allParams, op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams)
                .forEach(parameters::addAll);
        if (op.bodyParam != null) {
            parameters.add(op.bodyParam);
        }
        for (final CodegenParameter p : parameters) {
            final Map<String, Object> ext = p.vendorExtensions;
            final String variable = (p.isPathParam ? "$" : "$options->") + p.paramName;
            final String encoded = base64Encoded(p, variable, invokerPackage);
            final boolean itemsDate = p.items != null && p.items.isDate;
            ext.put("phpStyledValue", encoded);
            ext.put("phpFormValue", p.isDate || itemsDate
                    ? repeated("ValueSerializer::formatDateOnly(" + variable + ")", p.isDate && itemsDate)
                    : encoded);
            ext.put("phpCollectionFormat", p.collectionFormat == null || p.collectionFormat.isEmpty()
                    ? "null"
                    : "'" + p.collectionFormat + "'");
            ext.put("phpOptionsGuard", guard);
            final Object param = ext.get("param");
            final Map<?, ?> paramDecorators = param instanceof Map ? (Map<?, ?>) param : Map.of();
            ext.put("phpFormGuard",
                    Boolean.TRUE.equals(paramDecorators.get("optionsNullable")) ? "$options !== null && " : "");
            ext.put("phpDocNull", p.required ? "" : "|null");
            ext.put("phpDeprecatedSuffix", p.isDeprecated ? " (deprecated)" : "");
        }
    }

    static void copyBodyDocTypes(final CodegenOperation op) {
        final List<CodegenParameter> bodies = new ArrayList<>();
        if (op.bodyParam != null) {
            bodies.add(op.bodyParam);
        }
        op.allParams.stream().filter(p -> p.isBodyParam).forEach(bodies::add);
        for (final CodegenParameter p : bodies) {
            final Object docType = p.vendorExtensions.get("docType");
            if (docType != null) {
                p.vendorExtensions.put("phpDocType", withDsGenerics(docType.toString()));
            }
        }
    }

    private static String repeated(final String text, final boolean twice) {
        return twice ? text + text : text;
    }

    private static String base64Encoded(
            final CodegenParameter p, final String variable, final String invokerPackage) {
        final String open = "\\" + invokerPackage + "\\ObjectSerializer::encodeBase64Param(";
        String value = variable;
        if (p.items != null && p.items.isByteArray) {
            value = open + value + ")";
        }
        if (p.isByteArray) {
            value = open + value + ")";
        }
        return value;
    }

    /**
     * Flags the parameters that are a PHP {@code string}. A {@code type: string} with a format the
     * PHP type maps to an object (a decimal is a BigDecimal, a time a DateTimeImmutable, a duration a
     * DateInterval) is still {@code isString} to the shared model, so the empty-string guard of a
     * required parameter is written only for a parameter whose declared PHP type is {@code string}.
     *
     * @param op the operation whose parameters are flagged in every list they appear in
     */
    static void markStringTypedParams(final CodegenOperation op) {
        final List<List<CodegenParameter>> lists = List.of(
            op.allParams, op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams);
        for (final List<CodegenParameter> list : lists) {
            for (final CodegenParameter p : list) {
                p.vendorExtensions.put("phpStringTyped", "string".equals(p.dataType));
            }
        }
    }

    /**
     * Writes each per-operation server class, server-variable enum and
     * server variant into its own file named after the class. PSR-4 loads a
     * class only from a file named after it, so a class declared inside the
     * API group's file could not be loaded before the API class itself.
     */
    @SuppressWarnings("unchecked")
    private void writeServerTypeFiles(List<Map<String, Object>> serverTypeDefs) {
        for (final Map<String, Object> typeDef : serverTypeDefs) {
            final String serverTypeName = String.valueOf(typeDef.get("serverTypeName"));
            writePhpClassFile(apiFileFolder(), serverTypeName, "api/server_type.mustache",
                    new HashMap<>(typeDef));
            final List<Map<String, Object>> variants =
                    (List<Map<String, Object>>) typeDef.get("variants");
            if (variants == null) {
                continue;
            }
            for (final Map<String, Object> variant : variants) {
                final List<Map<String, Object>> vars =
                        (List<Map<String, Object>>) variant.get("serverVariables");
                if (vars != null) {
                    for (final Map<String, Object> var : vars) {
                        if (Boolean.TRUE.equals(var.get("hasEnumValues"))) {
                            final Map<String, Object> ctx = new HashMap<>(var);
                            ctx.put("serverTypeName", serverTypeName);
                            final List<Map<String, Object>> phpCases = new ArrayList<>();
                            final List<Map<String, Object>> rawCases =
                                    Optional.ofNullable(
                                                    (List<Map<String, Object>>)
                                                            var.get("enumValues"))
                                            .orElse(List.of());
                            for (final Map<String, Object> ev : rawCases) {
                                final Map<String, Object> phpCase = new HashMap<>(ev);
                                phpCase.put("name",
                                        toPhpEnumCaseName(String.valueOf(ev.get("name"))));
                                phpCases.add(phpCase);
                            }
                            ctx.put("enumValues", phpCases);
                            writePhpClassFile(apiFileFolder(),
                                    String.valueOf(var.get("serverEnumTypeName")),
                                    "api/server_variable_enum.mustache", ctx);
                        }
                    }
                }
                final Map<String, Object> ctx = new HashMap<>(variant);
                ctx.put("serverTypeName", serverTypeName);
                ctx.put("phpVariant", serverVariantView(variant, docText()));
                writePhpClassFile(apiFileFolder(),
                        String.valueOf(variant.get("serverVariantTypeName")),
                        "api/server_variant.mustache", ctx);
            }
        }
    }

    /**
     * What a server variant class prints: its doc comment when it has a description, and either its
     * variables with the replacement that fills each into the URL (the last one returns) or its fixed URL.
     */
    static Map<String, Object> serverVariantView(Map<String, Object> variant, DocText text) {
        final Map<String, Object> out = new HashMap<>();
        out.put("docs", OptionalBlock.of(OptionalBlock.isSet(variant.get("hasDescription"))
                ? text.comment(Objects.toString(variant.get("description"), ""))
                : null));
        final boolean templated = OptionalBlock.isSet(variant.get("hasVariables"));
        final Object declared = variant.get("serverVariables");
        final List<?> variables = declared instanceof List ? (List<?>) declared : List.of();
        final int last = variables.size() - 1;
        out.put("templated", OptionalBlock.of(templated
                ? Map.of("variables", variables,
                        "replaced", variables.subList(0, Math.max(last, 0)),
                        "returned", variables.subList(Math.max(last, 0), variables.size()))
                : null));
        out.put("fixed", OptionalBlock.when(!templated));
        return out;
    }

    /**
     * What a per-schema exception class prints beyond its names: the statuses as a list with the text
     * between them, and whether its parent covers a family of statuses and so takes the status.
     */
    static Map<String, Object> schemaErrorView(Map<String, Object> schema) {
        final Object declared = schema.get("statuses");
        final List<?> statuses = declared instanceof List ? (List<?>) declared : List.of();
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < statuses.size(); i++) {
            rows.add(Map.of("status", statuses.get(i), "separator", i + 1 < statuses.size() ? ", " : ""));
        }
        return Map.of("statusRows", rows, "families", OptionalBlock.when(OptionalBlock.isSet(schema.get("parentIsFamily"))));
    }

    /** {@inheritDoc} A per-schema exception class also gets its view. */
    @Override
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        if (templateName.equals(errorSchemaTemplate())) {
            context.put("phpSchemaError", schemaErrorView(context));
        }
        return super.renderOptionsTemplate(templateName, context);
    }

    /** {@inheritDoc} Also attaches what the supporting-file templates print. */
    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        data.put("phpSupport", PhpSupportView.of(data, docText()));
        data.put("phpDocs", PhpDocsView.of(data, docText()));
        data.put("composerExtras", composerExtras(data));
        return data;
    }

    @Override
    protected String manifestDescriptionText(String description) {
        return doubleQuotedBodyOf(description);
    }

    /**
     * Renders each inline (property-level) enum into its own file named after the enum. PSR-4 loads a
     * class only from a file named after it, so an enum declared inside its model's file could not be
     * referenced before the model itself had been loaded. The enums, their names and their members are
     * the shared generator's decided ones. A model that is not generated (an inline request body)
     * declares no enum.
     *
     * @param generated the names of the generated models
     */
    private void writeInlineEnumFiles(final Set<String> generated) {
        final SharedModelGenerator.Result shared = sharedModels();
        if (shared == null) {
            return;
        }
        for (final DecidedModel view : shared.models().values()) {
            final String key = view.id().key();
            final int cut = key.lastIndexOf('#');
            if (!view.enumeration() || cut <= 0) {
                continue;
            }
            String location = key.substring(cut + 1);
            while (location.endsWith("Item") && location.length() > 4) {
                location = location.substring(0, location.length() - 4);
            }
            final DecidedModel owner = shared.models().get(ModelId.of(key.substring(0, cut)));
            if (!generated.contains(key.substring(0, cut))) {
                continue;
            }
            final Map<String, Object> ctx = new HashMap<>();
            ctx.put("modelPackage", modelPackage);
            ctx.put("modelClassname", owner == null ? key.substring(0, cut) : owner.typeName());
            ctx.put("baseName", location);
            ctx.put("phpEnum", PhpModelView.enumeration(view, docText(),
                    "Allowed values of the " + location + " property."));
            writePhpClassFile(modelFileFolder(), view.typeName(), "models/inline_enum.mustache", ctx);
        }
    }

    /** Renders {@code template} with {@code ctx} into {@code folder/className.php}. */
    private void writePhpClassFile(
            String folder, String className, String template, Map<String, Object> ctx) {
        ctx.putIfAbsent("apiPackage", apiPackage);
        ctx.putIfAbsent("modelPackage", modelPackage);
        final String filePath = Path.of(folder, className + ".php").toString();
        writeCleanFile(filePath, renderOptionsTemplate(template, ctx));
        // Files written through this side channel never enter upstream's
        // .openapi-generator/FILES manifest, so a manifest-driven prune in the
        // client's regeneration would delete them as orphans. Record them.
        registerExtraManifestFile(filePath);
    }

    /**
     * Collects the model type name of each enum-ref parameter in the given
     * signature-parameter list (path params, body param) so the API class can
     * import it with a {@code use} statement and reference it by short name.
     * Idempotent via the supplied set.
     */
    private void collectEnumRefParamImports(
            List<CodegenParameter> params, Set<String> into) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            if ((p.isEnumRef || p.isModel)
                    && p.dataType != null
                    && !p.dataType.startsWith("\\")
                    && !languageSpecificPrimitives.contains(p.dataType)) {
                into.add(p.dataType);
            }
        }
    }


    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.NONE,
                        (kind, declared) -> {
                            return switch (kind) {
                                case INTEGER, LONG ->
                                        ResponseHeaderDialect.Value.of(
                                                "int", ResponseHeaderDialect.Parser.INTEGER, null);
                                case NUMBER ->
                                        ResponseHeaderDialect.Value.of(
                                                "float", ResponseHeaderDialect.Parser.DOUBLE, null);
                                case BOOLEAN ->
                                        ResponseHeaderDialect.Value.of(
                                                "bool", ResponseHeaderDialect.Parser.BOOLEAN, null);
                                case DATE_TIME ->
                                        ResponseHeaderDialect.Value.of(
                                                "\\DateTime",
                                                ResponseHeaderDialect.Parser.DATE_TIME,
                                                null);
                                default -> ResponseHeaderDialect.Value.text("string");
                            };
                        })
                .fields((item, list) -> list ? "array" : item)
                .reads(BetterPHPCodegen::parsedHeader)
                .docTypes((item, list) -> list ? "list<" + item + ">" : item);
    }

    /**
     * What a response headers class prints: each header with the one way its value is read, and the
     * helper methods the class needs, each a list that is empty when no header uses it.
     */
    static Map<String, Object> responseHeadersView(DecidedResponseHeaders headers, DocText text) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedResponseHeaders.Header header : headers.headers()) {
            final boolean array = header.isArray();
            final boolean plain = !array && header.isString();
            final Map<String, Object> row = new HashMap<>();
            row.put("varName", header.varName());
            row.put("wireLiteral", header.wireLiteral());
            row.put("headerNameDoc", header.headerNameDoc());
            row.put("docType", header.docType());
            row.put("fieldType", header.fieldType());
            row.put("descriptions", OptionalBlock.of(header.hasDescription() ? text.comment(header.description()) : null));
            row.put("examples", OptionalBlock.of(header.hasExample() ? text.comment(header.example()) : null));
            row.put("texts", OptionalBlock.when(plain));
            row.put("scalars", OptionalBlock.of(!array && !plain ? header.read("$raw") : null));
            row.put("arrays", OptionalBlock.of(array
                    ? Map.of("itemType", header.itemType(), "itemExpression", header.read("trim($item)")) : null));
            rows.add(row);
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("headers", rows);
        out.put("parsing", OptionalBlock.when(headers.parsesValues()));
        out.put("lists", OptionalBlock.when(headers.hasArray()));
        out.put("integers", OptionalBlock.when(headers.usesInteger()));
        out.put("doubles", OptionalBlock.when(headers.usesDouble()));
        out.put("booleans", OptionalBlock.when(headers.usesBoolean()));
        out.put("dateTimes", OptionalBlock.when(headers.usesDateTime()));
        return out;
    }

    /** The call of the class's helper that parses the text of one header value. */
    private static String parsedHeader(final DecidedResponseHeaders.Header header, final String text) {
        final String wire = "'" + header.wireLiteral() + "', ";
        if (header.isNumber()) {
            return "self::parseFloat(" + wire + text + ")";
        }
        if (header.isBoolean()) {
            return "self::parseBool(" + wire + text + ")";
        }
        return header.isDateTime() ? "self::parseDateTime(" + wire + text + ")"
                : "self::parseInt(" + wire + "'" + header.kind() + "', " + text + ")";
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("namespace", apiPackage + "\\Options");
        context.put("invokerPackage", invokerPackage);
        context.put("phpHeaders", responseHeadersView(headers, docText()));
        context.putIfAbsent("apiPackage", apiPackage);
        context.putIfAbsent("modelPackage", modelPackage);
        final String path =
                Path.of(outputFolder, SRC_BASE_PATH, "Api", "Options", headers.className() + ".php").toString();
        registerExtraManifestFile(path);
        return Map.of("api/response_headers.mustache", path);
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        final Set<String> models = generatedModelNames();
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("options", "%{name}: %{value}")
                .argument("*?", "")
                .parameter("*", "%{type} $%{name}")
                .variable("$%{name}")
                .fieldType(parameter -> holdsFiles(parameter)
                        ? "BodySource" : parameter.dataType.replace("\\SplFileObject", "BodySource"))
                .fieldValue((parameter, value) -> DS_CONTAINER.matcher(value).replaceFirst("$1"))
                .fieldArgument((parameter, name) -> holdsFiles(parameter) ? "[" + name + "]" : name)
                .literals(text -> text.replace("\\" + modelPackage() + "\\", ""))
                .types(text -> text.replace("\\" + modelPackage() + "\\", "")
                        .replace("\\" + invokerPackage + "\\", ""))
                .options("new %{type}(%{fields})", "%{name}: %{value}")
                .imports((values, types) -> referenceImports(values, types, models));
    }

    /** A container of a model, whose elements an Options object takes as a plain array. */
    private static final Pattern DS_CONTAINER =
            Pattern.compile("^new \\\\Ds\\\\(?:Map|Set|Vector)\\((\\[.*\\])\\)$", Pattern.DOTALL);

    /** Whether a parameter is a list of files, which an Options object takes as an array. */
    private static boolean holdsFiles(CodegenParameter parameter) {
        return parameter.items != null && (parameter.items.isBinary || parameter.items.isFile);
    }

    /** The use lines of an example: the models and the Options classes it names. */
    private List<String> referenceImports(List<String> values, List<String> types, Set<String> models) {
        final List<String> code = new ArrayList<>(values);
        code.addAll(types);
        final List<String> lines = new ArrayList<>();
        ReferenceSyntax.namesIn(code, this::isModelOrItsEnum)
                .forEach(name -> lines.add("use " + modelPackage() + "\\" + name + ";"));
        ReferenceSyntax.namesIn(types, name -> !models.contains(name) && name.endsWith("Options"))
                .forEach(name -> lines.add("use " + apiPackage() + "\\Options\\" + name + ";"));
        ReferenceSyntax.namesIn(types, List.of("BodySource", "SecretString")::contains)
                .forEach(name -> lines.add("use " + invokerPackage + "\\" + name + ";"));
        return lines;
    }
}
