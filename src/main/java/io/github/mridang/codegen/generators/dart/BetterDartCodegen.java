package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import java.util.StringJoiner;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.PresenceSyntax;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.github.mridang.codegen.generators.operation.SuccessResponses;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.CodeNames;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.BarrelFileEmitter;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Dart API client that uses the http package for
 * transport and dart:convert for JSON serialization. All type
 * names use PascalCase, variable and method names use camelCase
 * per Dart convention. Filenames use snake_case. The formatter
 * pass invokes dart format inside Docker to enforce canonical
 * Dart formatting.
 */
@SuppressWarnings("unused")
public class BetterDartCodegen extends AbstractBetterCodegen implements BarrelFileEmitter {

    /** The underscores at the end of a name. */
    private static final Pattern TRAILING_UNDERSCORES = Pattern.compile("_+$");

    /** The name of a class. */
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Z][A-Za-z0-9_]*");

    /** Dart's model naming, casing, layout and type text, as data for the shared model generator. */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return DartModelDescriptor.DESCRIPTOR;
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterDartCodegen.class);

    /** D168: the ResponseHeaders classes written so far, exported from the package barrel. */
    private final List<String> responseHeadersClasses = new ArrayList<>();

    protected String packageName = "openapi_client";
    protected String packageVersion = "1.0.0";

    /**
     * Initializes type mappings, template paths, and reserved
     * words for the Dart language. Type mappings convert OpenAPI
     * types to their Dart equivalents (e.g. integer to int,
     * DateTime to DateTime). Reserved words are loaded from a
     * bundled word-list.
     */
    public BetterDartCodegen() {
        outputFolder = Path.of("generated-code", "dart").toString();
        embeddedTemplateDir = templateDir = "templates/dart";

        modelTemplateFiles.put("models/model.mustache", ".dart");
        apiTemplateFiles.put("api/api.mustache", ".dart");

        modelPackage = "models";
        apiPackage = "api";

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated Dart package (default: 1.0.0).").defaultValue("1.0.0"));
    }

    @Override
    public String getName() {
        return "dart-plus";
    }

    /**
     * The header names the client always treats as sensitive. The client's set literal already
     * holds them, so a spec apiKey header with one of these names is left out of the extension.
     */
    private static final Set<String> STRIP_SET_STANDARD_HEADERS =
            Set.of("authorization", "cookie", "proxy-authorization");

    /**
     * Drops the spec apiKey header names the client's cross-origin strip set already holds. Dart
     * declares that set as a constant, which the analyzer rejects when an element repeats, and a
     * spec naming {@code Authorization} as an apiKey header would repeat {@code authorization}.
     */
    private void dropStandardHeaderNames() {
        final Object raw = additionalProperties.get("apiKeyHeaderNames");
        if (raw instanceof List) {
            final List<Map<String, Object>> kept = withoutStandardHeaderNames((List<?>) raw);
            additionalProperties.put("apiKeyHeaderNames", kept);
            additionalProperties.put("hasApiKeyHeaderNames", !kept.isEmpty());
        }
    }

    /** The entries of {@code headers} whose lowercase name is not one the client already lists. */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> withoutStandardHeaderNames(final List<?> headers) {
        final List<Map<String, Object>> kept = new ArrayList<>();
        for (final Object header : headers) {
            final Map<String, Object> entry = (Map<String, Object>) header;
            if (!STRIP_SET_STANDARD_HEADERS.contains(DartOperationView.field(entry, "name").toLowerCase(Locale.ROOT))) {
                kept.add(entry);
            }
        }
        return kept;
    }


    /** A required Options object follows the server selector. */
    @Override
    protected ServerPlacement serverPlacement() {
        return ServerPlacement.OPTIONS_MOVED_AFTER;
    }

    @Override
    public String getHelp() {
        return "Generates a minimal Dart client with http and dart:convert.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.DART;
    }

    @Override
    protected String getTestFixturesDir() {
        return "test/fixtures";
    }

    @Override
    protected String getSpecDir() {
        return "test/spec";
    }

    @Override
    protected String getFormatterDockerImage() {
        return "dart:stable@sha256:6440c7d5fd8713b0706d0b6190eb2be7ad896101e225fc9d7657034b23ab0592";
    }

    @Override
    protected String[] getFormatterCommands() {
        // No generated file carries an '// ignore_for_file:' directive, so the
        // findings a fixed template block inevitably produces are fixed here
        // rather than silenced. A Mustache template cannot know which imports a
        // given schema or operation ends up using, so the import block is
        // emitted wide and 'unused_import' deletes exactly the ones nothing in
        // the rendered file references; the other five codes are shapes the
        // templates emit uniformly (an explicit super call, a '+'-joined
        // literal) that the analyzer wants written another way.
        //
        // The code list is an allowlist on purpose. An unrestricted 'dart fix
        // --apply' runs every fix producer in the SDK and several of them
        // cascade — 'prefer_final_locals' rewrites 'var x' to an illegal 'final
        // var x', 'unnecessary_null_checks' drops a needed '!' — so only
        // producers verified to leave the tree clean are named.
        return new String[] {
            "dart pub get",
            "dart fix --apply"
                    + " --code=unused_import"
                    + " --code=prefer_adjacent_string_concatenation"
                    + " --code=use_super_parameters"
                    + " --code=unnecessary_nullable_for_final_variable_declarations"
                    + " --code=no_leading_underscores_for_local_identifiers",
            "dart format ."
        };
    }

    @Override
    protected String getSourceFolder() {
        return "lib";
    }

    /**
     * Resolves user-supplied options and registers all supporting
     * files for the Dart package structure. Sets up the source
     * layout with models, api, errors, auth, and supporting
     * infrastructure in the lib/src/ directory.
     */
    @Override
    protected void planFiles() {
        final String srcDir = Path.of("lib", "src").toString();
        final String errorsDir = Path.of(srcDir, "errors").toString();
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reference.mustache", "", "REFERENCE.md");
            filePlan.add("configuration.mustache", srcDir, "configuration.dart");
            filePlan.add("transport_options.mustache", srcDir, "transport_options.dart");
            filePlan.add("server_configuration.mustache", srcDir, "server_configuration.dart");
            filePlan.add("servers.mustache", srcDir, "servers.dart");
            filePlan.add("errors/root_exception.mustache", errorsDir, errorPrefixSnake() + "_exception.dart");
            filePlan.add("errors/api_exception.mustache", errorsDir, "api_exception.dart");
            filePlan.add("errors/client_exception.mustache", errorsDir, "client_exception.dart");
            filePlan.add("errors/server_exception.mustache", errorsDir, "server_exception.dart");
            filePlan.add("errors/bad_request_exception.mustache", errorsDir, "bad_request_exception.dart");
            filePlan.add("errors/unauthorized_exception.mustache", errorsDir, "unauthorized_exception.dart");
            filePlan.add("errors/forbidden_exception.mustache", errorsDir, "forbidden_exception.dart");
            filePlan.add("errors/not_found_exception.mustache", errorsDir, "not_found_exception.dart");
            filePlan.add("errors/conflict_exception.mustache", errorsDir, "conflict_exception.dart");
            filePlan.add("errors/payment_required_exception.mustache", errorsDir, "payment_required_exception.dart");
            filePlan.add("errors/method_not_allowed_exception.mustache", errorsDir, "method_not_allowed_exception.dart");
            filePlan.add("errors/request_timeout_exception.mustache", errorsDir, "request_timeout_exception.dart");
            filePlan.add("errors/gone_exception.mustache", errorsDir, "gone_exception.dart");
            filePlan.add("errors/payload_too_large_exception.mustache", errorsDir, "payload_too_large_exception.dart");
            filePlan.add("errors/unsupported_media_type_exception.mustache", errorsDir, "unsupported_media_type_exception.dart");
            filePlan.add("errors/locked_exception.mustache", errorsDir, "locked_exception.dart");
            filePlan.add("errors/not_implemented_exception.mustache", errorsDir, "not_implemented_exception.dart");
            filePlan.add("errors/bad_gateway_exception.mustache", errorsDir, "bad_gateway_exception.dart");
            filePlan.add("errors/service_unavailable_exception.mustache", errorsDir, "service_unavailable_exception.dart");
            filePlan.add("errors/gateway_timeout_exception.mustache", errorsDir, "gateway_timeout_exception.dart");
            filePlan.add("errors/unprocessable_entity_exception.mustache", errorsDir, "unprocessable_entity_exception.dart");
            filePlan.add("errors/too_many_requests_exception.mustache", errorsDir, "too_many_requests_exception.dart");
            filePlan.add("errors/internal_server_error_exception.mustache", errorsDir, "internal_server_error_exception.dart");
            filePlan.add("errors/network_exception.mustache", errorsDir, "network_exception.dart");
            filePlan.add("errors/network_timeout_exception.mustache", errorsDir, "network_timeout_exception.dart");
            filePlan.add("errors/stream_exception.mustache", errorsDir, "stream_exception.dart");
            filePlan.add("errors/response_too_large_exception.mustache", errorsDir, "response_too_large_exception.dart");
            filePlan.add("errors/serialization_exception.mustache", errorsDir, "serialization_exception.dart");
            filePlan.add("errors/oauth2_server_exception.mustache", errorsDir, "oauth2_server_exception.dart");
            filePlan.add("errors/oauth2_token_exception.mustache", errorsDir, "oauth2_token_exception.dart");
            filePlan.add("header_selector.mustache", srcDir, "header_selector.dart");
            filePlan.add("object_serializer.mustache", srcDir, "object_serializer.dart");
            filePlan.add("iso8601_duration.mustache", srcDir, "iso8601_duration.dart");
            filePlan.add("value_serializer.mustache", srcDir, "value_serializer.dart");
            filePlan.add("constraint_validator.mustache", srcDir, "constraint_validator.dart");
            filePlan.add("trace_context_util.mustache", srcDir, "trace_context_util.dart");
            filePlan.add("call_hook.mustache", srcDir, "call_hook.dart");
            filePlan.add("logging_call_hook.mustache", srcDir, "logging_call_hook.dart");
            filePlan.add("security_requirement.mustache", srcDir, "security_requirement.dart");
            filePlan.add("operation_metadata.mustache", srcDir, "operation_metadata.dart");
            filePlan.add("call_info.mustache", srcDir, "call_info.dart");
            filePlan.add("call_outcome.mustache", srcDir, "call_outcome.dart");
            filePlan.add("retry_info.mustache", srcDir, "retry_info.dart");
            filePlan.add("api_response.mustache", srcDir, "api_http_response.dart");
            filePlan.add("api_result.mustache", srcDir, "api_result.dart");
            filePlan.add("built_request.mustache", srcDir, "built_request.dart");
            filePlan.add("api_stream_response.mustache", srcDir, "api_stream_response.dart");
            filePlan.add("body_source.mustache", srcDir, "body_source.dart");
            filePlan.add("body_source_files_io.mustache", srcDir, "body_source_files_io.dart");
            filePlan.add("body_source_files_web.mustache", srcDir, "body_source_files_web.dart");
            filePlan.add("byte_stream.mustache", srcDir, "byte_stream.dart");
            filePlan.add("secret_string.mustache", srcDir, "secret_string.dart");
            filePlan.add(FileCondition.THREE_STATE, "patch_value.mustache", srcDir, "patch_value.dart");
            filePlan.add("paginator.mustache", srcDir, "paginator.dart");
            filePlan.add("page.mustache", srcDir, "page.dart");
            filePlan.add("link_header.mustache", srcDir, "link_header.dart");
            filePlan.add("errors/pagination_exception.mustache", errorsDir, "pagination_exception.dart");
            filePlan.add("errors/cancelled_exception.mustache", errorsDir, "cancelled_exception.dart");
            filePlan.add("event_stream.mustache", srcDir, "event_stream.dart");
            filePlan.add("server_sent_event.mustache", srcDir, "server_sent_event.dart");
            filePlan.add("stream_options.mustache", srcDir, "stream_options.dart");
            filePlan.add("request_options.mustache", srcDir, "request_options.dart");
            filePlan.add("cancellation_token.mustache", srcDir, "cancellation_token.dart");
            filePlan.add("clock.mustache", srcDir, "clock.dart");
            filePlan.add("json_lines_stream.mustache", srcDir, "json_lines_stream.dart");
            filePlan.add("sse_stream.mustache", srcDir, "sse_stream.dart");
            filePlan.add("retry_after.mustache", srcDir, "retry_after.dart");
            filePlan.add("api_client.mustache", srcDir, "api_client.dart");
            filePlan.add("abstract_api_client.mustache", srcDir, "abstract_api_client.dart");
            filePlan.add("default_api_client.mustache", srcDir, "default_api_client.dart");
            filePlan.add("default_api_client_io.mustache", srcDir, "default_api_client_io.dart");
            filePlan.add("default_api_client_web.mustache", srcDir, "default_api_client_web.dart");
            filePlan.add("environment.mustache", srcDir, "environment.dart");
            filePlan.add("environment_io.mustache", srcDir, "environment_io.dart");
            filePlan.add("environment_web.mustache", srcDir, "environment_web.dart");
            filePlan.add("base_api.mustache", Path.of(srcDir, "api").toString(), "base_api.dart");
            filePlan.add("authenticator.mustache", Path.of(srcDir, "auth").toString(), "authenticator.dart");
            filePlan.add("barrel.mustache", "lib", pkg + ".dart");
            filePlan.add("pubspec.mustache", "", "pubspec.yaml");
            filePlan.add("analysis_options.mustache", "", "analysis_options.yaml");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add("gitattributes.mustache", "", ".gitattributes");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* Outside lib/, so it never ships as package API; it imports the package by
             * its own name, and dart analyze covers the directory with the package rules. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.dart");
        });
    }

    /** Without the underscore that escapes a reserved word: {@code enum_} is asked as {@code enumWithHttpInfo}. */
    @Override
    protected String httpInfoMethod(CodegenOperation op) {
        return TRAILING_UNDERSCORES.matcher(op.operationId).replaceAll("");
    }

    @Override
    protected String pageFetchPattern() {
        return "_%sPage";
    }

    @Override
    public void processOpts() {
        super.processOpts();

        additionalProperties.put("dartTests", OptionalBlock.when(generateTests));
        additionalProperties.put("dartTestsScope", testsScope(generateTests));
        additionalProperties.put("dartExamples", OptionalBlock.when(generateExamples));
        additionalProperties.put("dartExamplePhonyTargets", generateExamples ? " examples examples-run" : "");
        additionalProperties.put("dartHeader", new DartHeaderView(additionalProperties, docText()));
        packageName = getPropertyOrDefault("packageName", packageName);
        packageVersion = versionFromOptionOrSpec("packageVersion", packageVersion, io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageName", packageName);
        putUserAgentDefault(packageName, packageVersion);

        final String srcDir = Path.of("lib", "src").toString();

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        final String clientClassFile = NamingConvention.SNAKE_CASE.apply(clientClassName);
        additionalProperties.put("clientClassFile", clientClassFile);
        filePlan.add("client.mustache", srcDir, clientClassFile + ".dart");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            // The dev-dependency manifest: one line per dependency an emitted test
            // imports. Every client keep-lists its own package manifest, so this
            // generator-owned file is the only thing keeping the two in step.
            filePlan.add(
                            "dev_dependencies.mustache",
                            ".openapi-generator",
                            "DEV-DEPENDENCIES");
            // Declares every behaviour id the tests carry as a tag, so the runner does not
            // warn about undeclared tags.
            filePlan.add("dart_test.mustache", "", "dart_test.yaml");
            filePlan.add(
                            "test/default_api_client_unit_test.mustache",
                            "test",
                            "default_api_client_unit_test.dart");
            filePlan.add(
                            "test/transport_options_test.mustache",
                            "test",
                            "transport_options_test.dart");
            filePlan.add(
                            "test/header_selector_test.mustache",
                            "test",
                            "header_selector_test.dart");
            filePlan.add(
                            "test/value_serializer_test.mustache",
                            "test",
                            "value_serializer_test.dart");
            filePlan.add(
                            "test/trace_context_util_test.mustache",
                            "test",
                            "trace_context_util_test.dart");
            filePlan.add(
                            "test/call_hook_test.mustache", "test", "call_hook_test.dart");
            filePlan.add(
                            "test/call_hook_recipe_test.mustache",
                            "test",
                            "call_hook_recipe_test.dart");
            filePlan.add(
                            "test/configuration_test.mustache",
                            "test",
                            "configuration_test.dart");
        });
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(
                            "test/testcontainers_helper.mustache",
                            "test",
                            "testcontainers_helper.dart");
            filePlan.add(
                            "test/fake_clock.mustache",
                            "test",
                            "fake_clock.dart");
            filePlan.add(
                            "test/api/pet_api_test.mustache", "test", "pet_api_test.dart");
            filePlan.add(
                            "test/api/store_api_test.mustache",
                            "test",
                            "store_api_test.dart");
            filePlan.add(
                            "test/default_api_client_test.mustache",
                            "test",
                            "default_api_client_test.dart");
            filePlan.add("test/secret_string_test.mustache", "test", "secret_string_test.dart");
            filePlan.add(
                            "test/object_serializer_test.mustache",
                            "test",
                            "object_serializer_test.dart");
            filePlan.add(
                            "test/base_api_test.mustache", "test", "base_api_test.dart");
            filePlan.add(
                            "test/paginator_test.mustache", "test", "paginator_test.dart");
            filePlan.add(
                            "test/client_test.mustache",
                            "test",
                            "client_test.dart");
            filePlan.add(
                            "test/readme_test.mustache",
                            "test",
                            "readme_test.dart");
            filePlan.add(
                            "test/api_error_test.mustache",
                            "test",
                            "api_exception_test.dart");
            filePlan.add(
                            "test/metadata_test.mustache", "test", "metadata_test.dart");
            filePlan.add(
                            "test/composed_schema_test.mustache",
                            "test",
                            "composed_schema_test.dart");
            filePlan.add(
                            "test/server_configuration_test.mustache",
                            "test",
                            "server_configuration_test.dart");
            filePlan.add(
                            "test/server_variable_test.mustache",
                            "test",
                            "server_variable_test.dart");
            filePlan.add(
                            "test/api_result_test.mustache",
                            "test",
                            "api_result_test.dart");
            filePlan.add(
                            "test/event_stream_test.mustache",
                            "test",
                            "event_stream_test.dart");
            filePlan.add(
                            "test/default_api_client_web_test.mustache",
                            "test",
                            "default_api_client_web_test.dart");
        });
    }

    /**
     * Registers the authenticator tests, each only when the spec's security
     * schemes produce the authenticator it exercises. Registered here, not in
     * processOpts: the scheme flags are only set once the spec is parsed.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {
        addTestIf(FileCondition.BASIC, "basic_authenticator_test");
        addTestIf(FileCondition.BEARER, "bearer_authenticator_test");
        addTestIf(FileCondition.API_KEY, "api_key_authenticator_test");
        addTestIf(FileCondition.ANY_OAUTH_OR_OPENID, "oauth2_token_manager_test");
        addTestIf(FileCondition.AUTHORIZATION_CODE,
                "oauth2_auth_code_authenticator_test",
                "oauth2_authorization_code_authenticator_test");
        addTestIf(FileCondition.IMPLICIT, "oauth2_implicit_authenticator_test");
        addTestIf(FileCondition.CLIENT_CREDENTIALS, "oauth2_client_credentials_authenticator_test");
        addTestIf(FileCondition.PASSWORD, "oauth2_password_authenticator_test");
        addTestIf(FileCondition.OPENID_CONNECT, "openid_connect_authenticator_test");
        });
    }

    private void addTestIf(FileCondition condition, String template) {
        addTestIf(condition, template, template);
    }

    private void addTestIf(FileCondition condition, String template, String file) {
        filePlan.when(condition, () -> {
            filePlan.add("test/" + template + ".mustache", "test", file + ".dart");
        });
    }

    /**
     * Which private helpers and imports the constraint validator file needs.
     *
     * @param constraintModels the {@code constraintModels} additional property, a list of models
     * @return whether a pattern, a multipleOf, a minLength/minItems/minProperties and a
     *     maxLength/maxItems/maxProperties check exists, and a bound on a decimal, in that order
     */
    @SuppressWarnings("unchecked")
    static boolean[] constraintKinds(@Nullable final Object constraintModels) {
        final boolean[] kinds = new boolean[5];
        if (!(constraintModels instanceof List)) {
            return kinds;
        }
        for (final Object item : (List<Object>) constraintModels) {
            final Object props = ((CodegenModel) item).vendorExtensions.get("constraintProps");
            if (!(props instanceof List)) {
                continue;
            }
            for (final Object entry : (List<Object>) props) {
                final Map<String, Object> view = (Map<String, Object>) entry;
                final Object checks = view.get("checks");
                if (!(checks instanceof List)) {
                    continue;
                }
                for (final Object check : (List<Object>) checks) {
                    final Map<String, Object> c = (Map<String, Object>) check;
                    kinds[0] |= Boolean.TRUE.equals(c.get("isPattern"));
                    kinds[1] |= Boolean.TRUE.equals(c.get("isMultipleOf"));
                    kinds[2] |= Boolean.TRUE.equals(c.get("isMinLength"))
                            || Boolean.TRUE.equals(c.get("isMinItems"))
                            || Boolean.TRUE.equals(c.get("isMinProperties"));
                    kinds[3] |= Boolean.TRUE.equals(c.get("isMaxLength"))
                            || Boolean.TRUE.equals(c.get("isMaxItems"))
                            || Boolean.TRUE.equals(c.get("isMaxProperties"));
                    kinds[4] |= Boolean.TRUE.equals(view.get("decimalNumber"))
                            && (Boolean.TRUE.equals(c.get("isMinimum"))
                                    || Boolean.TRUE.equals(c.get("isMaximum"))
                                    || Boolean.TRUE.equals(c.get("isExclusiveMinimum"))
                                    || Boolean.TRUE.equals(c.get("isExclusiveMaximum")));
                }
            }
        }
        return kinds;
    }

    /**
     * Sets the {@code isDecimal}, {@code isDecimalNumber} and {@code isDecimalString} flags on
     * the property and on every nested container leaf ({@code items}). A {@code Decimal} is read
     * and written through its own helpers: the number-shaped form from the source text of the
     * JSON number and back as a bare number, the string-shaped form from and to a JSON string.
     *
     * @param property the property to tag
     */
    static void tagDecimal(@Nullable final CodegenProperty property) {
        if (property == null) {
            return;
        }
        final boolean decimal = "Decimal".equals(property.dataType);
        final boolean string = decimal && "string".equals(property.openApiType);
        property.vendorExtensions.put("isDecimal", decimal);
        property.vendorExtensions.put("isDecimalNumber", decimal && !string);
        property.vendorExtensions.put("isDecimalString", string);
        tagDecimal(property.items);
    }

    /** Records how to decode each response type that has no {@code fromJson(Map)} of its own. */
    @SuppressWarnings("unchecked")
    private void markResponseDecoders(final CodegenOperation op, final Map<String, Object> opDeco) {
        final SharedModelGenerator.Result generated = sharedModels();
        final Map<String, DecidedModel> models = generated == null ? Map.of() : generated.modelsByTypeName();
        final String returnDecode = responseDecoder(models, op.returnType, "body");
        final String deserialize = returnDeserializer(op, returnDecode);
        opDeco.put("returnDeserialize",
                deserialize == null ? "" : "deserialize: (body) => " + deserialize + ",");
        final Object item = opDeco.get("streamItem");
        opDeco.put("streamItemDecode", item == null ? null : responseDecoder(models, item.toString(), "data"));
        final Object rows = opDeco.get("successResponses");
        if (rows instanceof List) {
            for (final Map<String, Object> row : (List<Map<String, Object>>) rows) {
                final SuccessResponses.Member member = (SuccessResponses.Member) Objects.requireNonNull(row.get("member"));
                row.put("decode", member.isModel()
                        ? responseDecoder(models, (String) row.get("returnType"), "body")
                        : memberDecoder(member.node(), generated, member.text()));
                row.put("decodeText", row.get("decode") != null
                        ? row.get("decode")
                        : "deserialize(body, " + row.get("returnType") + ".fromJson) as " + row.get("returnType"));
            }
        }
    }

    /**
     * The expression that decodes the response text {@code body} as what the operation returns, or null when
     * the operation has no return property to read it by.
     */
    @Nullable
    static String returnDeserializer(final CodegenOperation op, @Nullable final String returnDecode) {
        final CodegenProperty returned = op.returnProperty;
        final CodegenProperty items = returned == null ? null : returned.items;
        final String as = ") as " + op.returnType;
        if (op.returnTypeIsPrimitive) {
            if (op.isMap) {
                return items == null ? null : "deserializeMapFromJson(body, " + itemDecoder(items) + as;
            }
            if (op.isArray) {
                return items == null ? null : "deserializeArrayFromJson(body, " + itemDecoder(items) + as;
            }
            if (returned == null) {
                return null;
            }
            if (flagged(returned, "isDecimalNumber")) {
                return "readDecimalBody(body)";
            }
            if (flagged(returned, "isDecimalString")) {
                return "parseDecimalString(deserializeRaw(body))";
            }
            return "deserializeRaw(body" + as;
        }
        if (op.isArray) {
            if (items == null) {
                return null;
            }
            return items.isArray || items.isMap
                    ? "deserializeArrayFromJson(body, " + itemDecoder(items) + as
                    : "deserializeList(body, " + op.returnBaseType + ".fromJson" + as;
        }
        if (op.isMap) {
            if (items == null) {
                return null;
            }
            return "deserializeMapFromJson(body, " + itemDecoder(items) + as;
        }
        return returnDecode != null
                ? returnDecode
                : "deserialize(body, " + op.returnBaseType + ".fromJson" + as;
    }

    private static boolean flagged(final CodegenProperty property, final String key) {
        return Boolean.TRUE.equals(property.vendorExtensions.get(key));
    }

    /**
     * The function that decodes one element of a list or one value of a map. A nested container re-enters
     * here, so the innermost values are decoded into their own types.
     */
    static String itemDecoder(final CodegenProperty item) {
        final String lambda = "(Object? e) => ";
        if (item.isArray || item.isMap) {
            final String inner = item.items == null ? "" : itemDecoder(item.items);
            return lambda + (item.isArray ? "deserializeArray(e, " : "deserializeMap(e, ") + inner + ")";
        }
        if (item.isByteArray) {
            return lambda + "decodeBase64(e as String)";
        }
        if (item.isEnum || item.isEnumRef) {
            return lambda + item.dataType + ".fromJson(e as " + (item.isInteger || item.isLong ? "int" : "String") + ")";
        }
        if (item.isDateTime) {
            return lambda + "parseDateTime(e as String)";
        }
        if (item.isDate) {
            return lambda + "parseDate(e as String)";
        }
        if (item.isUuid) {
            return lambda + "UuidValue.fromString(e as String)";
        }
        if (flagged(item, "isDuration")) {
            return lambda + "parseProtobufDuration(e as String)";
        }
        if (item.isPrimitiveType) {
            return lambda + primitiveDecoder(item);
        }
        final Object tuple = item.vendorExtensions.get("dartTupleCodec");
        if (tuple != null) {
            return lambda + tuple + "FromJson(e)";
        }
        return lambda + item.dataType
                + (flagged(item, "isUnionItem") ? ".fromJson(e)" : ".fromJson(e as Map<String, dynamic>)");
    }

    private static String primitiveDecoder(final CodegenProperty item) {
        if (flagged(item, "isDecimalNumber")) {
            return "readDecimalValue(e)";
        }
        if (flagged(item, "isDecimalString")) {
            return "parseDecimalString(e)";
        }
        if (flagged(item, "isDecimal")) {
            return "";
        }
        if (item.isNumber || item.isFloat || item.isDouble) {
            return "readDouble(e)";
        }
        if (item.isInteger) {
            return "readInt32(e)";
        }
        if (item.isLong) {
            return "readInt64(e)";
        }
        return "e as " + item.dataType;
    }

    /**
     * The expression that decodes the response text {@code body} as a member of a success union that is no
     * model itself: a list, a map, a scalar or a free-form value, read element by element from its decided type.
     */
    static String memberDecoder(
            @Nullable final TypeNode node,
            @Nullable final SharedModelGenerator.Result generated,
            final String type) {
        if (node instanceof TypeNode.ListOf listOf && generated != null) {
            return "deserializeArrayFromJson(body, " + elementDecoder(listOf.item(), generated)
                    + ") as " + type;
        }
        if (node instanceof TypeNode.MapOf mapOf && generated != null) {
            return "deserializeMapFromJson(body, " + elementDecoder(mapOf.value(), generated)
                    + ") as " + type;
        }
        if (node instanceof TypeNode.Scalar scalar && scalar.kind() == TypeNode.ScalarKind.BYTES) {
            return "decodeBody(body, (e) => decodeBase64(e as String))";
        }
        return "deserializeRaw(body) as " + type;
    }

    private static String elementDecoder(final TypeNode node, final SharedModelGenerator.Result generated) {
        if (node instanceof TypeNode.ListOf listOf) {
            return "(Object? e) => deserializeArray(e, " + elementDecoder(listOf.item(), generated) + ")";
        }
        if (node instanceof TypeNode.MapOf mapOf) {
            return "(Object? e) => deserializeMap(e, " + elementDecoder(mapOf.value(), generated) + ")";
        }
        if (node instanceof TypeNode.Ref ref) {
            final DecidedModel model = generated.models().get(ref.target());
            if (model != null) {
                final String name = model.typeName();
                if (model.positional()) {
                    return "(Object? e) => " + Character.toLowerCase(name.charAt(0)) + name.substring(1) + "FromJson(e)";
                }
                if (model.kind() == DecidedModel.Kind.ENUM) {
                    return "(Object? e) => " + name + ".fromJson(e as " + model.rawType() + ")";
                }
                return model.object()
                        ? "(Object? e) => " + name + ".fromJson(e as Map<String, dynamic>)"
                        : "(Object? e) => " + name + ".fromJson(e)";
            }
        }
        final String text = generated.printOperationType(node, false).text();
        if (node instanceof TypeNode.Scalar scalar) {
            switch (scalar.kind()) {
                case INT32 -> {
                    return "(Object? e) => readInt32(e)";
                }
                case INT64 -> {
                    return "(Object? e) => readInt64(e)";
                }
                case FLOAT32, FLOAT64, NUMBER -> {
                    return "(Object? e) => readDouble(e)";
                }
                case DATE_TIME -> {
                    return "(Object? e) => parseDateTime(e as String)";
                }
                case DATE -> {
                    return "(Object? e) => parseDate(e as String)";
                }
                case UUID -> {
                    return "(Object? e) => UuidValue.fromString(e as String)";
                }
                case DECIMAL -> {
                    return "(Object? e) => readDecimalValue(e)";
                }
                case BYTES, BINARY -> {
                    return "(Object? e) => decodeBase64(e as String)";
                }
                default -> {}
            }
        }
        return "(Object? e) => e as " + text;
    }

    /**
     * The expression that decodes the text {@code source} as {@code type}, when the type is an enum, a
     * tuple or an exact decimal; null for every other type, which the call site decodes itself.
     */
    @Nullable
    static String responseDecoder(
            final Map<String, DecidedModel> models, @Nullable final String type, final String source) {
        if (type == null) {
            return null;
        }
        if ("Decimal".equals(type)) {
            return "readDecimalBody(" + source + ")";
        }
        final DecidedModel model = models.get(type);
        if (model == null) {
            return null;
        }
        if (model.positional()) {
            return "decodeBody(" + source + ", " + Character.toLowerCase(type.charAt(0)) + type.substring(1)
                    + "FromJson)";
        }
        if (model.kind() == DecidedModel.Kind.ENUM) {
            return type + ".fromJson(deserializeRaw(" + source + ") as " + model.rawType() + ")";
        }
        return null;
    }

    /**
     * Publishes {@code credentialEnvVars}, the environment variables the generated
     * authenticators really read (F862), for the README and SKILLS templates. The shared
     * {@code securitySchemeEnvVars} also names variables for the OAuth schemes, which read none,
     * so documenting that list would promise variables that do nothing.
     */
    @Override
    public void processOpenAPI(final OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        dropStandardHeaderNames();
        // The barrel exports a file only when the registration above emits it. Two of those
        // files are shared by several schemes, so the barrel needs the disjunction as one flag.
        additionalProperties.put(
                "hasClientAuthMethod", hasOAuth2ClientCredentials || hasOAuth2Password);
        additionalProperties.put("hasOAuth2TokenManager", hasAnyOAuth2 || hasOpenIdConnect);
        final List<Map<String, Object>> read = new ArrayList<>();
        final Object shared = additionalProperties.get("securitySchemeEnvVars");
        if (shared instanceof List && openAPI.getComponents() != null
                && openAPI.getComponents().getSecuritySchemes() != null) {
            for (final Object item : (List<?>) shared) {
                @SuppressWarnings("unchecked")
                final Map<String, Object> entry = (Map<String, Object>) item;
                final SecurityScheme scheme =
                        openAPI.getComponents().getSecuritySchemes().get(entry.get("schemeId"));
                if (scheme != null && readsEnvironment(scheme, String.valueOf(entry.get("field")))) {
                    final SchemeAuthSpec spec =
                            buildSchemeAuthSpec(String.valueOf(entry.get("schemeId")), scheme);
                    if (spec != null) {
                        final Map<String, Object> mapped = new HashMap<>(entry);
                        mapped.put("baseClass", spec.baseClass());
                        read.add(mapped);
                    }
                }
            }
        }
        additionalProperties.put("credentialEnvVars", read);
        additionalProperties.put("hasCredentialEnvVars", !read.isEmpty());
        additionalProperties.put("credentialSchemes", credentialSchemes(read));
        additionalProperties.put("clientSchemes", clientSchemes(openAPI));
        additionalProperties.put("metadataUrlSchemes", metadataUrlSchemes);
        additionalProperties.put("deviceSchemes", deviceSchemes);
    }

    /** The first per-scheme device authorization authenticator, for authoauthtwodevice706 (D191). */
    private final List<Map<String, Object>> deviceSchemes = new ArrayList<>();

    /** The first per-scheme authenticator that declares an oauth2MetadataUrl, for authscheme700. */
    private final List<Map<String, Object>> metadataUrlSchemes = new ArrayList<>();

    /**
     * Lists the credentials the client accepts (F857): one per distinct security scheme, named
     * after the scheme, as {@code schemeName} (the key in the spec) and {@code paramName} (the
     * Dart argument).
     *
     * @param openAPI the parsed document
     * @return the schemes the generator builds an authenticator for, in declaration order
     */
    static List<Map<String, Object>> clientSchemes(final OpenAPI openAPI) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (openAPI.getComponents() == null
                || openAPI.getComponents().getSecuritySchemes() == null) {
            return out;
        }
        for (final String name : openAPI.getComponents().getSecuritySchemes().keySet()) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("schemeName", name);
            entry.put("paramName", NamingConvention.CAMEL_CASE.apply(name));
            out.add(entry);
        }
        return out;
    }

    /**
     * Groups the variables the authenticators read by security scheme, for the generated test
     * of the per-scheme authenticators: the class name, a Dart map literal that sets every
     * variable of the scheme, and the first variable name.
     *
     * @param read the entries of {@code credentialEnvVars}, in scheme order
     * @return one entry per scheme with {@code className}, {@code environment} and
     *     {@code firstVariable}
     */
    static List<Map<String, Object>> credentialSchemes(final List<Map<String, Object>> read) {
        final Map<String, List<Map<String, Object>>> bySchemeId = new LinkedHashMap<>();
        for (final Map<String, Object> entry : read) {
            bySchemeId
                    .computeIfAbsent(String.valueOf(entry.get("schemeId")), k -> new ArrayList<>())
                    .add(entry);
        }
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map.Entry<String, List<Map<String, Object>>> scheme : bySchemeId.entrySet()) {
            final String className = wrapperClassName(scheme.getKey(),
                    String.valueOf(scheme.getValue().getFirst().get("baseClass")));
            final Map<String, Object> entry = new HashMap<>();
            entry.put("className", className);
            entry.put("environment", environmentLiteral(scheme.getValue(), null));
            entry.put("firstVariable", String.valueOf(scheme.getValue().getFirst().get("envName")));
            final Map<String, Object> catalogue = authSchemeTest(className, scheme.getValue());
            entry.put("hasAuthSchemeTest", catalogue != null);
            if (catalogue != null) {
                entry.putAll(catalogue);
            }
            out.add(entry);
        }
        return out;
    }

    /**
     * The name of the generated authenticator class of a scheme. An OAuth2 scheme's wrapper names
     * its flow after the scheme (MachineAuthClientCredentialsAuthenticator); the others take the
     * plain scheme name.
     */
    static String wrapperClassName(final String schemeId, final String baseClass) {

        final String flow =
                switch (baseClass) {
                    case "OAuth2ClientCredentialsAuthenticator" -> "ClientCredentials";
                    case "OAuth2PasswordAuthenticator" -> "Password";
                    case "OAuth2AuthorizationCodeAuthenticator" -> "AuthorizationCode";
                    case "OAuth2ImplicitAuthenticator" -> "Implicit";
                    case "OAuth2DeviceAuthorizationAuthenticator" -> "DeviceAuthorization";
                    default -> "";
                };
        return CodeNames.authenticatorClassName(schemeId, flow);
    }

    /** A Dart map literal that sets each variable of a scheme; {@code emptyName} is set to ''. */
    private static String environmentLiteral(
            final List<Map<String, Object>> fields, @Nullable final String emptyName) {
        final StringBuilder literal = new StringBuilder("{");
        for (final Map<String, Object> field : fields) {
            final String name = String.valueOf(field.get("envName"));
            literal.append(literal.length() > 1 ? ", " : "")
                    .append('\'').append(name).append("': '")
                    .append(name.equals(emptyName) ? "" : "value").append('\'');
        }
        return literal.append('}').toString();
    }

    /**
     * The catalogue case an OAuth or OpenID Connect scheme carries (authscheme 008, 013 to 016):
     * the test name, the variable that is set to an empty value, and the map literal that sets
     * the other variables. A scheme of another kind carries none.
     *
     * @return the three entries to merge into the scheme, or {@code null} when it has no case
     */
    @Nullable
    static Map<String, Object> authSchemeTest(
            final String className, final List<Map<String, Object>> fields) {
        final String baseClass = String.valueOf(fields.getFirst().get("baseClass"));
        final String id;
        final String emptyField;
        final String description;
        switch (baseClass) {
            case "OpenIdConnectAuthenticator" -> {
                id = "008";
                emptyField = "clientId";
                description = "the " + className
                        + " treats an empty environment variable as unset and names it";
            }
            case "OAuth2ClientCredentialsAuthenticator" -> {
                id = "013";
                emptyField = "clientSecret";
                description = "an empty environment variable for the client credentials scheme"
                        + " credential is treated as unset and fails naming the variable";
            }
            case "OAuth2PasswordAuthenticator" -> {
                id = "014";
                emptyField = "username";
                description = "an empty environment variable for the password scheme credential"
                        + " is treated as unset and fails naming the variable";
            }
            case "OAuth2AuthorizationCodeAuthenticator" -> {
                id = "015";
                emptyField = "clientId";
                description = "an empty environment variable for the authorization code scheme"
                        + " credential is treated as unset and fails naming the variable";
            }
            case "OAuth2ImplicitAuthenticator" -> {
                id = "016";
                emptyField = "clientId";
                description = "an empty environment variable for the implicit scheme credential"
                        + " is treated as unset and fails naming the variable";
            }
            default -> {
                return null;
            }
        }
        String emptyName = null;
        for (final Map<String, Object> field : fields) {
            if (emptyField.equals(field.get("field"))) {
                emptyName = String.valueOf(field.get("envName"));
            }
        }
        if (emptyName == null) {
            return null;
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("authSchemeTestName", description);
        out.put("authSchemeTestId", "authscheme" + id);
        out.put("emptyVariable", emptyName);
        out.put("emptyEnvironment", environmentLiteral(fields, emptyName));
        return out;
    }

    /** Reports whether the authenticator of {@code scheme} reads {@code field} from the environment. */
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only HTTP scheme constants (basic/digest/bearer)")
    static boolean readsEnvironment(final SecurityScheme scheme, final String field) {
        if (scheme.getType() == SecurityScheme.Type.APIKEY) {
            return "apiKey".equals(field);
        }
        if (scheme.getType() == SecurityScheme.Type.OAUTH2
                || scheme.getType() == SecurityScheme.Type.OPENIDCONNECT) {
            return "clientId".equals(field) || "clientSecret".equals(field)
                    || "username".equals(field) || "password".equals(field)
                    || "redirectUri".equals(field);
        }
        if (scheme.getType() != SecurityScheme.Type.HTTP || scheme.getScheme() == null) {
            return false;
        }
        final String kind = scheme.getScheme().toLowerCase(Locale.ROOT);
        return (("basic".equals(kind) || "digest".equals(kind))
                        && ("username".equals(field) || "password".equals(field)))
                || ("bearer".equals(kind) && "token".equals(field));
    }

    @Override
    protected boolean filtersOperationImports() {
        return true;
    }

    /**
     * Every operation takes an Options object (F827), so the per-call timeout, headers and
     * retry budget have a slot on an operation that has no parameters of its own, and adding a
     * parameter later never changes the signature.
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> uploads = (Map<String, Object>) objs.get("operations");
        if (uploads != null && uploads.get("operation") instanceof List) {
            for (final CodegenOperation op : (List<CodegenOperation>) uploads.get("operation")) {
                DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource");
                MultipartFileParts.retypeFileOrBinary(op, true, "BodySource", "List<BodySource>", null);
                /* A List<Decimal> or Map<String, Decimal> response decodes through the same
                 * container leaf as a model field, so its items carry the same flags. */
                tagDecimal(op.returnProperty);
            }
        }
        objs = super.postProcessOperationsWithModels(objs, allModels);

        // Optional request-content-type selector (decision H3). An operation
        // that declares MORE THAN ONE request Content-Type (e.g. setPetAvatar:
        // image/jpeg, image/png, application/json) otherwise collapses to the
        // first declared type (`effectiveConsumes`), leaving the others
        // unreachable. We surface a Dart-scoped `hasMultipleConsumes` flag on
        // the existing `op` decorator map so the api template can emit an
        // OPTIONAL trailing `requestContentType` parameter for exactly those
        // operations. When the caller leaves it null the call defaults to the
        // first declared type (`effectiveConsumes`), so existing call sites
        // keep compiling and sending the first type unchanged. This is a
        // language-scoped, non-x-* decorator flag (it lives in the same `op`
        // namespace as `effectiveConsumes`) and touches no shared codegen.
        final Map<String, Object> operations =
                (Map<String, Object>) objs.get("operations");
        if (operations != null) {
            final List<CodegenOperation> ops =
                    (List<CodegenOperation>) operations.get("operation");
            if (ops != null) {
                final Map<String, Map<String, String>> errorImports = new java.util.LinkedHashMap<>();
                for (final CodegenOperation op : ops) {
                    // The `op` decorator map (populated by the shared
                    // populateOperationDecorators) already holds
                    // effectiveConsumes; extend it in place so the api template
                    // can read both keys from the same namespace.
                    final Object existing = op.vendorExtensions.get("op");
                    final Map<String, Object> opDeco =
                            existing instanceof Map
                                    ? (Map<String, Object>) existing
                                    : new HashMap<>();
                    final boolean hasMultipleConsumes = offersRequestContentTypeSelector(op);
                    opDeco.put("hasMultipleConsumes", hasMultipleConsumes);
                    printStreamReturn(op, opDeco, decidedOperation(op).stream());
                    markResponseDecoders(op, opDeco);
                    decideEmptyTextGuards(op, "String");
                    decideParameterValues(op);
                    decideRequiredChecks(op);
                    opDeco.put("optionsSafeAccess",
                            Boolean.TRUE.equals(opDeco.get("optionsParamRequired")) ? "" : "?");
                    op.vendorExtensions.put("op", opDeco);
                    final Object declared = opDeco.get("errorSchemaResponses");
                    if (declared instanceof List) {
                        for (final Object row : (List<Object>) declared) {
                            final String className = (String) ((Map<String, Object>) row).get("schemaClassName");
                            errorImports.computeIfAbsent(className, name -> {
                                final Map<String, String> entry = new HashMap<>();
                                entry.put("className", name);
                                entry.put("classFilename", NamingConvention.SNAKE_CASE.apply(name));
                                return entry;
                            });
                        }
                    }
                }
                objs.put("errorImports", new ArrayList<>(errorImports.values()));
                for (final CodegenOperation op : ops) {
                    op.vendorExtensions.put("dartOp", new DartOperationView(op, additionalProperties));
                    DartOperationView.decideQueryParameters(op);
                }
                objs.put("dartOperationGroups", List.of(operations));
                DartApiGroupText.decorate(operations, objs);
            }
        }

        final List<Map<String, String>> imports =
                (List<Map<String, String>>) objs.get("imports");
        if (imports != null) {
            // Drop synthetic SDK imports (e.g. `dart:typed_data` for `Uint8List`) — the
            // template emits these statically at the top of the file, not via `{{#imports}}`.
            imports.removeIf(
                    imp -> {
                        final String value = imp.get("import");
                        return value != null && value.startsWith("dart:");
                    });
            for (final Map<String, String> imp : imports) {
                if (!imp.containsKey("className") && imp.containsKey("import")) {
                    String className = imp.get("import");
                    if (className.contains(".")) {
                        className = className.substring(className.lastIndexOf('.') + 1);
                    }
                    imp.put("className", className);
                    imp.put("filename", modelFileOfClass(className));
                }
            }
            if (operations != null) {
                addSuccessVariantImports(imports, operations);
            }
        }
        return objs;
    }

    /** Spells the expressions each parameter is written with, for the forms of {@link #parameterSyntax()}. */
    static void decideParameterValues(final CodegenOperation op) {
        for (final List<CodegenParameter> params : List.of(
                op.pathParams, op.queryParams, op.headerParams, op.formParams, op.cookieParams)) {
            for (final CodegenParameter p : params) {
                decideParameterValue(p, Objects.requireNonNull((DecidedParameter) p.vendorExtensions.get("decided")));
            }
        }
    }

    /**
     * Spells the check that refuses a call without a required parameter, or without text for a required string.
     * A path parameter is an argument of its own; every other one is read from the Options object, which may
     * itself be absent.
     *
     * @param op the operation
     */
    static void decideRequiredChecks(final CodegenOperation op) {
        for (final CodegenParameter p : op.pathParams) {
            p.vendorExtensions.put("dartRequiredChecks", p.required && guardsEmpty(p)
                    ? List.of(requiredCheck(p, List.of(), List.of(), List.of(p.paramName)))
                    : List.of());
        }
        for (final List<CodegenParameter> params : List.of(op.queryParams, op.headerParams, op.cookieParams)) {
            for (final CodegenParameter p : params) {
                final DecidedParameter decided = decided(p);
                final boolean nullChecked = !(p.isQueryParam && decided.queryRequiredNullable());
                p.vendorExtensions.put("dartRequiredChecks", requiredChecks(p,
                        !Boolean.TRUE.equals(decided.paramOptionsRequired()), nullChecked));
            }
        }
        for (final CodegenParameter p : op.formParams) {
            p.vendorExtensions.put("dartRequiredChecks", requiredChecks(p,
                    Boolean.TRUE.equals(decided(p).optionsMayBeAbsent()), true));
        }
    }

    /**
     * The checks of a parameter read from the Options object: a refusal when the object may be absent,
     * a null check when it may not, and a refusal of empty text for a required string.
     */
    private static List<Map<String, Object>> requiredChecks(final CodegenParameter p,
            final boolean optionsAbsent, final boolean nullChecked) {
        if (!p.required) {
            return List.of();
        }
        final String field = (optionsAbsent ? "options?." : "options.") + p.paramName;
        return List.of(requiredCheck(p,
                optionsAbsent ? List.of(field) : List.of(),
                !optionsAbsent && nullChecked ? List.of(field) : List.of(),
                guardsEmpty(p) ? List.of(field) : List.of()));
    }

    private static Map<String, Object> requiredCheck(final CodegenParameter p,
            final List<String> missing, final List<String> nulls, final List<String> empties) {
        return Map.of("name", p.paramName, "missingMessage",
                Objects.toString(p.vendorExtensions.get("missingMessage"), ""), "missing", missing, "nulls", nulls, "empties", empties);
    }

    private static boolean guardsEmpty(final CodegenParameter p) {
        return Boolean.TRUE.equals(p.vendorExtensions.get("guardsEmpty"));
    }

    private static DecidedParameter decided(final CodegenParameter p) {
        return Objects.requireNonNull((DecidedParameter) p.vendorExtensions.get("decided"));
    }

    private static void decideParameterValue(final CodegenParameter p, final DecidedParameter decided) {
        final Map<String, Object> out = p.vendorExtensions;
        final String wire = "'" + out.get("wireLiteral") + "'";
        final String field = "options." + p.paramName;
        final String guardedDate = "(" + field + " == null ? null : stringifyDate(" + field + "!))";
        final String plainDate = "stringifyDate(" + field + ")";
        final String path = parameterValue(p, p.paramName, "stringifyDate(" + p.paramName + ")");
        final String plain = parameterValue(p, field, plainDate);
        final String guarded = parameterValue(p, field, guardedDate);
        final String forced = parameterValue(p, field, "stringifyDate(" + field + "!)");
        final String requiredHeader = parameterValue(p, field, p.isNullable ? guardedDate : plainDate);
        final String content = "serialize(" + field + ")";
        final String plainStyled = styledQuery(p, decided, wire, plain);
        final String guardedStyled = styledQuery(p, decided, wire, guarded);
        out.put("dartPlainStyledQuery", plainStyled);
        out.put("dartGuardedStyledQuery", guardedStyled);
        out.put("dartPlainQueryValue", decided.queryContent() ? content : plainStyled);
        out.put("dartGuardedQueryValue", decided.queryContent() ? content : guardedStyled);
        final boolean unguarded = Boolean.TRUE.equals(decided.paramOptionsRequired()) && p.required;
        final boolean optionsAbsent = !Boolean.TRUE.equals(decided.paramOptionsRequired());
        out.put("dartUnguarded", OptionalBlock.when(unguarded));
        out.put("dartGuarded", OptionalBlock.when(!unguarded));
        out.put("dartOptionsGuard", optionsGuard(!unguarded && optionsAbsent));
        out.put("dartQueryLeads", OptionalBlock.when(!decided.queryContent()));
        final boolean formAbsent = Boolean.TRUE.equals(decided.optionsMayBeAbsent());
        out.put("dartFormUnguarded", OptionalBlock.when(p.required && !formAbsent));
        out.put("dartFormPresence", OptionalBlock.when(p.required && formAbsent));
        out.put("dartFormGuarded", OptionalBlock.when(!p.required));
        out.put("dartFormOptionsGuard", optionsGuard(!p.required && formAbsent));
        out.put("dartFormAssignment", formValue(p, decided, wire, p.required ? plain : forced));
        out.put("dartDeepObjectReader", p.isArray ? "indexedObject" : "parameterObject");
        final String styledPath = decided.queryContent()
                ? "encodePathSegment(serialize(" + p.paramName + "))"
                : "serializeStyled(" + wire + ", " + path + ", 'path','" + DecidedParameter.schemaTagOf(p)
                        + "', '', '" + Objects.toString(p.style, "") + "', " + p.isExplode + ").toString()";
        out.put("dartPathExpression",
                decided.pathAllowReserved() ? "allowReservedInPath(" + styledPath + ")" : styledPath);
        out.put("dartHeaderValue", decided.queryContent()
                ? content
                : "'${" + styled(p, wire, unguarded ? requiredHeader : guarded, "header") + "}'");
        final String cookieValue = decided.queryContent()
                ? "encodeContentCookie(" + content + ")"
                : "'${" + styled(p, wire, guarded, "cookie") + "}'";
        out.put("dartStyledCookies", OptionalBlock.when(decided.cookieStyle()));
        out.put("dartPlainCookies", OptionalBlock.when(!decided.cookieStyle()));
        out.put("dartCookieValue", decided.cookieStyle() ? guarded : cookieValue);
        out.put("dartExplode", String.valueOf(p.isExplode));
        out.put("dartWire", wire);
    }

    private static String parameterValue(final CodegenParameter p, final String value, final String date) {
        if (p.isDate) {
            return date;
        }
        if (p.isArray && p.items != null && p.items.isDate) {
            return "stringifyDates(" + value + ")";
        }
        return value;
    }

    private static String styled(final CodegenParameter p, final String wire, final String value, final String in) {
        return "serializeStyled(" + wire + ", " + value + ",'" + in + "', '" + DecidedParameter.schemaTagOf(p)
                + "', '', '" + Objects.toString(p.style, "") + "', " + p.isExplode + ")";
    }

    private static String styledQuery(final CodegenParameter p, final DecidedParameter decided, final String wire,
            final String value) {
        return "maybeAllowReserved(serializeStyled(" + wire + ", " + value + ",'query', '"
                + DecidedParameter.schemaTagOf(p) + "', '" + Objects.toString(p.collectionFormat, "") + "', '"
                + Objects.toString(p.style, "") + "', " + p.isExplode + "), " + decided.allowReserved() + ")";
    }

    private static String formValue(final CodegenParameter p, final DecidedParameter decided, final String wire,
            final String value) {
        String written = value;
        if (decided.formStyled()) {
            written = "maybeAllowReserved(serializeStyled(" + wire + ", " + value + ", 'query', '"
                    + DecidedParameter.schemaTagOf(p) + "', '', '" + Objects.toString(p.style, "") + "', "
                    + p.isExplode + "), " + decided.formAllowReserved() + ")";
        } else if (decided.formAllowReserved()) {
            written = "maybeAllowReserved(" + value + ", true)";
        }
        if (!decided.partEncoded()) {
            return written;
        }
        final Object nested = decided.partNested();
        return "encodedPart(" + written + ", " + partContentTypeExpression(p, decided) + ", "
                + partHeadersExpression(p, decided)
                + (nested == null ? "" : ", " + DartOperationView.nestedExpression(nested)) + ")";
    }

    /**
     * The Content-Type of a multipart part: the type the caller chose among those its Encoding Object lists
     * (D297), checked against them, or the declared one, or null for the SDK's default.
     */
    private static String partContentTypeExpression(final CodegenParameter p, final DecidedParameter decided) {
        final DecidedParameter option = decided.partTypeOption();
        if (option != null) {
            final StringJoiner allowed = new StringJoiner(", ");
            for (final String type : decided.partChoices()) {
                allowed.add("r'" + type + "'");
            }
            return "checkedPartContentType(r'" + p.baseName + "', options." + option.getterName()
                    + ", const <String>[" + allowed + "])";
        }
        final Object declared = decided.partContentType();
        return declared == null ? "null" : "r'" + declared + "'";
    }

    /**
     * The headers of a multipart part: those its encoding fixes, then those the caller supplies (D298). The
     * supplied ones are only written when the part has any, so other parts keep the plain constant map.
     */
    private static String partHeadersExpression(final CodegenParameter p, final DecidedParameter decided) {
        final StringJoiner headers = new StringJoiner(", ");
        if (decided.partHeaders() instanceof List) {
            for (final Object header : (List<?>) decided.partHeaders()) {
                final Map<?, ?> entry = (Map<?, ?>) header;
                headers.add("r'" + entry.get("name") + "': r'" + entry.get("value") + "'");
            }
        }
        final String fixed = "const <String, String>{ " + headers + " }";
        final List<DecidedParameter.PartHeaderOption> supplied = decided.partHeaderOptions();
        if (supplied.isEmpty()) {
            return fixed;
        }
        final StringJoiner values = new StringJoiner(", ");
        for (final DecidedParameter.PartHeaderOption header : supplied) {
            values.add("r'" + header.name() + "': options." + header.option().getterName());
        }
        return "withSuppliedPartHeaders(r'" + p.baseName + "', " + fixed + ", <String, String?>{ " + values + " })";
    }

    @Override
    protected PresenceSyntax parameterSyntax() {
        final PresenceSyntax syntax = new PresenceSyntax();
        for (final String form : List.of(
                "guardedStyledQuery", "plainStyledQuery", "plainQueryValue", "guardedQueryValue", "deepObjectReader",
                "pathExpression", "headerValue", "cookieValue", "formAssignment")) {
            syntax.form(form, "*", "%{ext:dart" + Character.toUpperCase(form.charAt(0)) + form.substring(1) + "}");
        }
        return syntax;
    }

    /** A paged operation returns a paginator of its items and cursor. */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        view.put("paginatorType", "Paginator<" + paged.itemType() + ", "
                + (paged.urlPaged() ? "void" : paged.cursorType()) + ">");
    }

    /**
     * A streamed success response is returned as the stream type that carries it (D119), and the template is
     * told whether the item of an event or line is a model, which decodes through its own factory.
     */
    static void printStreamReturn(final CodegenOperation op, final Map<String, Object> decorators, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            final String item = String.valueOf(decorators.get("streamItem"));
            decorators.put("streamItemIsModel", CLASS_NAME.matcher(item).matches()
                    && !Set.of("String", "Object", "DateTime", "Duration", "Uint8List", "UuidValue").contains(item));
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
            op.returnType = op.returnBaseType + "<" + item + ">";
        }
    }

    @Override
    protected String manifestDescriptionText(String description) {
        return doubleQuotedBodyOf(description);
    }

    /**
     * Tells the constraint validator templates which kinds of constraint the models carry.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final Object constraintModels = additionalProperties.get("constraintModels");
        final boolean[] constraintKinds = constraintKinds(constraintModels);
        final String[] kindFlags = {"dartConstraintHasPattern", "dartConstraintHasMultipleOf",
            "dartConstraintHasMinSize", "dartConstraintHasMaxSize", "dartConstraintHasDecimal"};
        for (int kind = 0; kind < kindFlags.length; kind++) {
            objs.put(kindFlags[kind], constraintKinds[kind]);
        }
        final Map<String, Object> data = super.postProcessSupportingFileData(objs);
        final Map<String, Object> lambdas = new HashMap<>();
        addMustacheLambdas().build().forEach(lambdas::put);
        DartSupportViews.decide(data, docText(), text -> applyLambda(lambdas, "doubleQuotedBody", text),
                text -> applyLambda(lambdas, "singleLine", text));
        return data;
    }

    @Override
    protected String renderOptionsTemplate(String templateName, Map<String, Object> context) {
        context.putIfAbsent("dartHeader", new DartHeaderView(additionalProperties, docText()));
        if (templateName.equals(errorSchemaTemplate())) {
            DartSupportViews.decideErrorSchema(context);
        }
        return super.renderOptionsTemplate(templateName, context);
    }


    /**
     * Adds an import for every schema of an operation with several 2xx responses: the API
     * class decodes each body as the schema of its status code, so it names the variant
     * models itself and not only their union. A model that is already imported is skipped.
     */
    @SuppressWarnings("unchecked")
    private void addSuccessVariantImports(
            final List<Map<String, String>> imports, final Map<String, Object> operations) {
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return;
        }
        final Set<String> known = new HashSet<>();
        for (final Map<String, String> imp : imports) {
            known.add(imp.get("filename"));
        }
        for (final CodegenOperation op : ops) {
            final Object deco = op.vendorExtensions.get("op");
            if (!(deco instanceof Map)) {
                continue;
            }
            final Object pagination = ((Map<String, Object>) deco).get("pagination");
            if (pagination instanceof Map) {
                final Object model = ((Map<String, Object>) pagination).get("itemModel");
                if (model != null) {
                    final String className = model.toString();
                    final String filename = modelFileOfClass(className);
                    if (known.add(filename)) {
                        final Map<String, String> imp = new HashMap<>();
                        imp.put("import", className);
                        imp.put("className", className);
                        imp.put("filename", filename);
                        imports.add(imp);
                    }
                }
            }
            final Object variants = ((Map<String, Object>) deco).get("successVariants");
            if (!(variants instanceof List)) {
                continue;
            }
            for (final Object variant : (List<Object>) variants) {
                final Object type = ((Map<String, Object>) variant).get("returnType");
                /* The models a container member names are imported with the operation's models. */
                if (type == null || !Boolean.TRUE.equals(((Map<String, Object>) variant).get("isModel"))) {
                    continue;
                }
                final String className = type.toString();
                final String filename = modelFileOfClass(className);
                if (known.add(filename)) {
                    final Map<String, String> imp = new HashMap<>();
                    imp.put("import", className);
                    imp.put("className", className);
                    imp.put("filename", filename);
                    imports.add(imp);
                }
            }
        }
    }

    @Override
    protected String getAuthDir() {
        return Path.of("lib", "src", "auth").toString();
    }

    @Override
    protected String toAuthFilename(String stem) {
        return stem + ".dart";
    }

    @Override
    @SuppressWarnings("StringConcatenationMissingWhitespace")
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final List<String> imports = DartSchemeArguments.IMPORTS.of(spec);
        final String constructorSig = DartSchemeArguments.SIGNATURE.joined(spec);
        /* D191: authoauthtwodevice706 builds the first device authorization wrapper. */
        if (spec.kind() == SchemeKind.DEVICE_AUTHORIZATION && claimFirstScheme("device", spec)) {
            final Map<String, Object> entry = new HashMap<>();
            entry.put("className", baseSchemeContext(spec).get("className"));
            entry.put("deviceAuthorizationUrlLiteral", "'" + DartModelDescriptor.DESCRIPTOR.stringBody(java.util.Objects.toString(spec.authorizationUrl(), "")) + "'");
            entry.put("tokenUrlLiteral", "'" + DartModelDescriptor.DESCRIPTOR.stringBody(java.util.Objects.toString(spec.tokenUrl(), "")) + "'");
            entry.put("scopesLiteral", formatDartScopes(spec.scopes()));
            deviceSchemes.add(entry);
        }

        final Map<String, Object> ctx = baseSchemeContext(spec);
        final Object metadataUrl = ctx.get("oauth2MetadataUrl");
        if (metadataUrl != null) {
            final String literal = "'" + DartModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(metadataUrl)) + "'";
            ctx.put("metadataUrlLiteral", literal);
            /* D190: authscheme700 reads the metadata URL of the first scheme that declares one. */
            if (claimFirstScheme("metadata_url", spec)) {
                final Map<String, Object> entry = new HashMap<>();
                entry.put("className", ctx.get("className"));
                entry.put("metadataUrlLiteral", literal);
                metadataUrlSchemes.add(entry);
            }
        }
        recordRevocationUrl(ctx, spec.isPrimary(),
                url -> "'" + DartModelDescriptor.DESCRIPTOR.stringBody(url) + "'",
                c -> Map.of("className", c.get("className"), "argumentsText", spec.paramNames().stream()
                        .map(name -> name + ": " + ("host".equals(name) ? "'https://api.example.com'" : "'id'"))
                        .collect(java.util.stream.Collectors.joining(", "))));
        final String superCall = DartSchemeArguments.SUPER.joined(spec, environmentNames(ctx.get("envVars")));
        ctx.put("envVars", environmentArguments(spec.baseClass(), ctx.get("envVars")));
        ctx.put("imports", imports);
        ctx.put("constructorSignature", constructorSig);
        ctx.put("superCall", superCall);
        DartSupportViews.decideScheme(ctx);
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * Names, for each environment variable a scheme's credential field reads (F862), the
     * constructor argument of the base authenticator that takes the variable name, so the
     * per-scheme template can pass {@code usernameVariable: 'NAME'}. Only the basic, digest,
     * bearer and API key authenticators read the environment; the wrapper of an OAuth 2 or OpenID
     * Connect scheme reads it itself, in {@link DartSchemeArguments#SUPER} (D422).
     *
     * @param baseClass the base authenticator class of the scheme
     * @param shared the scheme's entries from the shared generator ({@code field}, {@code envName})
     * @return one {@code argName} and {@code envName} entry per variable the scheme reads
     */
    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> environmentArguments(
            final String baseClass, @Nullable final Object shared) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (!(shared instanceof List)) {
            return out;
        }
        for (final Object item : (List<Object>) shared) {
            final Map<String, Object> entry = (Map<String, Object>) item;
            final String field = String.valueOf(entry.get("field"));
            final String arg;
            final boolean credentialPair =
                    "BasicAuthenticator".equals(baseClass) || "DigestAuthenticator".equals(baseClass);
            if (credentialPair && "username".equals(field)) {
                arg = "usernameVariable";
            } else if (credentialPair && "password".equals(field)) {
                arg = "passwordVariable";
            } else if (("BearerAuthenticator".equals(baseClass) && "token".equals(field))
                    || ("ApiKeyAuthenticator".equals(baseClass) && "apiKey".equals(field))) {
                arg = "environmentVariable";
            } else {
                continue;
            }
            final Map<String, Object> mapped = new HashMap<>(entry);
            mapped.put("argName", arg);
            out.add(mapped);
        }
        return out;
    }

    /**
     * The environment variable of each credential field of a scheme.
     *
     * @param shared the scheme's entries from the shared generator ({@code field}, {@code envName})
     * @return the variable by field name; empty for a scheme that reads none
     */
    static Map<String, String> environmentNames(@Nullable final Object shared) {
        final Map<String, String> names = new HashMap<>();
        if (shared instanceof final List<?> entries) {
            for (final Object item : entries) {
                if (item instanceof final Map<?, ?> entry) {
                    names.put(String.valueOf(entry.get("field")), String.valueOf(entry.get("envName")));
                }
            }
        }
        return names;
    }

    static String formatDartScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                DartModelDescriptor.DESCRIPTOR::stringLiteral);
    }

    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final CodegenOperation op = options.operation();
        final Map<String, Object> context = options.context();
        final List<Map<String, String>> optionsImports = new ArrayList<>();
        // Every model the parameters name, whatever container holds it, each imported once.
        final Set<String> named = new TreeSet<>(options.modelNames());
        named.retainAll(generatedModelNames());
        for (final String model : named) {
            final Map<String, String> imp = new HashMap<>();
            imp.put("classname", model);
            imp.put("filename", modelFileOfClass(model));
            optionsImports.add(imp);
        }

        context.put("packageName", packageName);
        /* A file part of a multipart body is a BodySource, imported from the body_source library. */
        context.put(
                "hasBodySourceImport",
                op.allParams != null
                        && op.allParams.stream()
                                .anyMatch(p -> p.dataType != null && p.dataType.contains("BodySource")));
        context.put("dartImports", optionsImports);
        context.put("hasDartImports", !optionsImports.isEmpty());
        injectAuthFieldContext(op, context);
        /* F857: an operation uses the credential of the scheme its spec names, set on the
         * client; there is no per-call authenticator. */
        context.put("hasAuthField", false);
        context.put(
                "authImport",
                "../../auth/" + NamingConvention.SNAKE_CASE.apply(getAuthenticatorTypeName()) + ".dart");
        DartFileViews.options(context);
        return true;
    }

    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op,
            io.github.mridang.codegen.generators.operation.DecidedResponseHeaders headers,
            Map<String, Object> context) {
        DartFileViews.responseHeaders(headers, context);
        return super.responseHeadersFiles(op, headers, context);
    }

    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_exception.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(getOutputDir(), "lib", "src", "errors", NamingConvention.SNAKE_CASE.apply(className) + ".dart")
                .toString();
    }

    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        final String fileName = NamingConvention.SNAKE_CASE.apply(optionsClassName);
        return Path.of(
                        getOutputDir(), "lib", "src", "api", "options", fileName + ".dart")
                .toString();
    }

    /**
     * The barrel exports, one per file name in first-seen order: an operation with two tags is
     * registered once per tag, and a duplicate export is an analyzer warning.
     */
    static List<Map<String, String>> distinctExports(List<String> fileNames) {
        final List<Map<String, String>> exports = new ArrayList<>();
        for (final String fileName : new java.util.LinkedHashSet<>(fileNames)) {
            final Map<String, String> e = new HashMap<>();
            e.put("fileName", fileName);
            exports.add(e);
        }
        return exports;
    }

    @Override
    public void emitBarrelFiles(List<Map<String, String>> optionsFiles) {
        if (optionsFiles.isEmpty()) {
            return;
        }
        final List<String> fileNames = new ArrayList<>();
        for (final Map<String, String> meta : optionsFiles) {
            final String className = Objects.requireNonNull(meta.get("optionsClassName"));
            fileNames.add(NamingConvention.SNAKE_CASE.apply(className));
        }
        for (final String className : responseHeadersClasses) {
            fileNames.add(NamingConvention.SNAKE_CASE.apply(className));
        }
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put("exports", distinctExports(fileNames));
        final String content = renderOptionsTemplate("api/options_barrel.mustache", ctx);
        final Path barrelPath = outputPath(getOutputDir(), "lib", packageName + ".dart");
        try {
            Files.writeString(
                    barrelPath,
                    Files.readString(barrelPath, StandardCharsets.UTF_8) + content,
                    StandardCharsets.UTF_8);
        } catch (IOException ex) {
            LOGGER.warn("Failed to append options exports to barrel: {}", ex.getMessage());
        }
    }

    /**
     * Registers the {@code dartString} Mustache lambda, which escapes raw spec
     * text for the inside of a single-quoted Dart string literal: a backslash,
     * a single quote and the {@code $} interpolation sigil are backslash
     * escaped and line breaks become escape sequences, so a description such as
     * {@code Bob's $5} cannot terminate the literal or start an interpolation.
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "dartString",
                        (fragment, writer) -> writer.write(DartModelDescriptor.DESCRIPTOR.stringBody(fragment.execute())))
                .put(
                        "dartDocLines",
                        (fragment, writer) -> writer.write(toDartDocLines(fragment.execute())));
    }

    @Override
    protected String serverEnumValueSuffix() {
        return ".value";
    }

    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .patternName((model, property) -> org.openapitools.codegen.utils.StringUtils.camelize(
                                model, org.openapitools.codegen.utils.CamelizeOption.LOWERCASE_FIRST_LETTER)
                        + org.openapitools.codegen.utils.StringUtils.camelize(property));
    }

    /**
     * Continues a multi-line description inside a {@code ///} doc comment: every
     * line break is followed by the {@code ///} prefix, so the second line of a
     * block-scalar description cannot fall out of the comment into code.
     */
    static String toDartDocLines(final String text) {
        return text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\n/// ");
    }

    /**
     * Spec prose inside a {@code ///} doc comment: the lines are continued as in
     * {@link #toDartDocLines} and each is escaped for dartdoc, which reads
     * {@code [name]} as a reference to a declaration. Text inside a code fence or
     * a code span is not prose and goes through {@link #toDartDocLines}.
     */
    static String toDartDocProse(final String text) {
        final String lines = text.replace("\r\n", "\n").replace("\r", "\n");
        return toDartDocLines(lines.lines()
                .map(DocText.Escape.DARTDOC::apply)
                .collect(Collectors.joining("\n"))
                + (lines.endsWith("\n") ? "\n" : ""));
    }

    /** The null check that opens a parameter's guard in the operation prelude, empty when the check is not needed. */
    static String optionsGuard(final boolean guarded) {
        return guarded ? "options != null && " : "";
    }

    /** The words that name the test directory in the analysis options comment, empty when there are no tests. */
    static String testsScope(final boolean tests) {
        return tests ? " and test/" : "";
    }

    @Override
    protected boolean plansModelImports() {
        return true;
    }

    @Override
    protected List<String> templateUses(
            final DecidedModel view, final Map<ModelId, DecidedModel> all) {
        return DartModelDescriptor.fixedUses(view, all);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Lays the planned imports of each model file out in the groups Dart files use, one blank line apart:
     * the SDK libraries, the packages, the support library, then the sibling model files.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(final Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final Map<String, Object> extensions = modelMap.getModel().vendorExtensions;
                if (extensions.containsKey("decided")) {
                    extensions.put("dartModel", modelView(modelMap.getModel()));
                }
                modelMap.put("dartModels", List.of(modelMap.getModel()));
                if (!extensions.containsKey("libraryImportLines")) {
                    continue;
                }
                final List<String> sdk = new ArrayList<>();
                final List<String> packages = new ArrayList<>();
                final List<String> support = new ArrayList<>();
                for (final Object line : (List<?>) extensions.get("libraryImportLines")) {
                    final String text = line.toString();
                    (text.startsWith("import 'dart:") ? sdk : text.startsWith("import 'package:") ? packages : support)
                            .add(text);
                }
                extensions.put("importGroups",
                        importGroups(List.of(sdk, packages, support, (List<?>) extensions.get("modelImportLines"))));
            }
        }
        return result;
    }

    /**
     * The groups of imports that have a line, each with its lines and with a block that a template prints
     * between two groups.
     */
    static List<Map<String, Object>> importGroups(final List<? extends List<?>> groups) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final List<?> group : groups) {
            if (group.isEmpty()) {
                continue;
            }
            out.add(Map.of("spaced", OptionalBlock.when(!out.isEmpty()), "lines", group));
        }
        return out;
    }

    private DartModelView modelView(CodegenModel model) {
        final Map<String, Object> lambdas = new HashMap<>();
        addMustacheLambdas().build().forEach(lambdas::put);
        return new DartModelView(model, docText(),
                text -> applyLambda(lambdas, "camelcase", text),
                text -> applyLambda(lambdas, "pascalcase", text));
    }

    /** Compiled once, because the views run a transform for every name; a compiled template is safe to share. */
    private static final Template TRANSFORM =
            Mustache.compiler().escapeHTML(false).compile("{{#transform}}{{{text}}}{{/transform}}");

    /** Runs one of the generator's registered text transforms over a value. */
    static String applyLambda(Map<String, Object> lambdas, String name, String text) {
        return TRANSFORM.execute(Map.of("transform", Objects.requireNonNull(lambdas.get(name)), "text", text));
    }

    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS,
                        (kind, declared) -> {
                            return switch (kind) {
                                case INTEGER, LONG ->
                                        ResponseHeaderDialect.Value.of(
                                                "int",
                                                ResponseHeaderDialect.Parser.INTEGER,
                                                "_integer");
                                case NUMBER ->
                                        ResponseHeaderDialect.Value.of(
                                                "double",
                                                ResponseHeaderDialect.Parser.DOUBLE,
                                                "_number");
                                case BOOLEAN ->
                                        ResponseHeaderDialect.Value.of(
                                                "bool",
                                                ResponseHeaderDialect.Parser.BOOLEAN,
                                                "_boolean");
                                case DATE_TIME ->
                                        ResponseHeaderDialect.Value.of(
                                                "DateTime",
                                                ResponseHeaderDialect.Parser.DATE_TIME,
                                                "_dateTime");
                                default ->
                                        ResponseHeaderDialect.Value.of(
                                                "String", ResponseHeaderDialect.Parser.NONE, "");
                            };
                        })
                .fields((item, list) -> list ? "List<" + item + ">" : item);
    }

    @Override
    protected void responseHeadersWritten(String className) {
        responseHeadersClasses.add(className);
    }


    @Override
    protected io.github.mridang.codegen.generators.operation.ArgumentSyntax argumentSyntax() {
        return new io.github.mridang.codegen.generators.operation.ArgumentSyntax()
                .form("parameter", "*", "%{type} %{name}")
                .form("parameter", "*?", "%{type}? %{name}")
                .form("pageArgument", "*", "%{name}")
                .form("pageArgument", "options", "pageOptions");
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("*?", "null")
                .everyArgument()
                .parameter("*", "%{type} %{name}")
                .options("%{type}(%{fields})", "%{name}: %{value}")
                .imports(BetterDartCodegen::referenceImports);
    }

    /** The library import of an example that names a byte list. */
    private static List<String> referenceImports(List<String> values, List<String> types) {
        final List<String> code = new ArrayList<>(values);
        code.addAll(types);
        return ReferenceSyntax.namesIn(code, "Uint8List"::equals).isEmpty()
                ? List.of() : List.of("import 'dart:typed_data';");
    }
}
