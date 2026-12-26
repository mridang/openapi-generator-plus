package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.operation.ReferenceSyntax;
import io.github.mridang.codegen.generators.model.DocExamples;
import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.operation.OperationProse;
import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.PositionalParts;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.swagger.v3.oas.models.media.Schema;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.OperationsMap;

/**
 * Generates a C# API client that uses HttpClient for transport
 * and System.Text.Json for JSON serialization. Targets .NET 9+
 * and follows PascalCase naming for variables, methods, and enum
 * members. Output is formatted with CSharpier to ensure
 * consistent style across all generated source files.
 */
@SuppressWarnings("unused")
public class BetterCSharpCodegen extends AbstractBetterCodegen {

    /** The C# models are decided by the shared model generator from this data. */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return CSharpModelDescriptor.DESCRIPTOR;
    }

    /** One entry per per-scheme authenticator, read by {@code SchemeAuthenticatorTest}. */
    private final List<Map<String, Object>> schemeAuthTests = new ArrayList<>();

    /**
     * The behaviour token of the empty-variable failure test of each named scheme authenticator:
     * authscheme003 to authscheme008 name the scheme, so one test name carries one id.
     */
    private static final Map<String, String> EMPTY_VARIABLE_BHV = Map.of(
            "PetStoreBasicAuthenticator", "authscheme003",
            "AdminBasicAuthenticator", "authscheme004",
            "ApiKeyHeaderAuthenticator", "authscheme005",
            "ApiKeyQueryAuthenticator", "authscheme006",
            "SessionCookieAuthenticator", "authscheme007",
            "SsoAuthAuthenticator", "authscheme008");

    protected String sourceFolder = "src";
    protected String packageName = "OpenApi";

    /**
     * Initializes all C#-specific type mappings, language
     * primitives, instantiation types, and template file
     * registrations. Uses standard .NET types like DateOnly,
     * DateTimeOffset, and Guid for date, time, and UUID
     * schemas.
     */
    public BetterCSharpCodegen() {
        outputFolder = "generated-code/csharp";
        embeddedTemplateDir = templateDir = "templates/csharp";

        modelTemplateFiles.put("models/model.mustache", ".cs");
        apiTemplateFiles.put("api/api.mustache", ".cs");
        apiTemplateFiles.put("api/api_interface.mustache", ".cs");

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated NuGet package (default: 1.0.0).").defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString(CodegenConstants.SOURCE_FOLDER,
                CodegenConstants.SOURCE_FOLDER_DESC));
        cliOptions.add(CliOption.newString("targetFramework",
                "Target framework moniker of the library project (default: net10.0).")
                .defaultValue(DEFAULT_TARGET_FRAMEWORK));
    }

    /** The target framework moniker written when the option is not set. */
    static final String DEFAULT_TARGET_FRAMEWORK = "net10.0";

    /**
     * Checks the {@code targetFramework} option against the supported monikers.
     *
     * @param requested the option value, or null when it is not set
     * @return the moniker to write to the library project
     * @throws IllegalArgumentException when the moniker is not supported
     */
    static String resolveTargetFramework(@Nullable final String requested) {
        if (requested == null || requested.isEmpty()) {
            return DEFAULT_TARGET_FRAMEWORK;
        }
        if (!DEFAULT_TARGET_FRAMEWORK.equals(requested)) {
            throw new IllegalArgumentException(
                    "targetFramework '" + requested + "' is not supported; the supported value is "
                            + DEFAULT_TARGET_FRAMEWORK);
        }
        return requested;
    }

    @Override
    public String getName() {
        return "csharp-plus";
    }

    @Override
    public String getHelp() {
        return "Generates a minimal C# client with System.Text.Json.";
    }

    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.C_SHARP;
    }

    @Override
    protected String getTestFixturesDir() {
        return "Test/Resources";
    }

    @Override
    protected String getSpecDir() {
        return "Spec";
    }

    @Override
    protected String getFormatterDockerImage() {
        // .NET 10 SDK has the matching dotnet-format tooling for net10.0 targets.
        return "mcr.microsoft.com/dotnet/sdk:10.0@sha256:c0790639332692a0d56cdd81ed581cfd24d040d9839764c138994866df89a3b6";
    }

    @Override
    protected String[] getFormatterCommands() {
        // csharpier is the deterministic C# formatter (and the only one the
        // formatting spec verifies). `dotnet format style/analyzers` was only
        // applying info-level Roslyn suggestions, but it aborts with
        // "NotSupportedException: Changing document properties is not supported"
        // when an analyzer such as IDE1006 cannot Fix-All — a dotnet-format bug
        // that was previously masked with `|| true`. Dropping it keeps
        // formatting deterministic; `dotnet build --warnaserror`
        // (CSharpStaticAnalysisSpec) still guards warning-level analysis.
        return new String[] {"dotnet tool restore", "dotnet csharpier format ."};
    }

    /**
     * The path from the project folder up to the README at the output root, written with forward
     * slashes as MSBuild expects (for {@code src/Pkg} it is {@code ../../README.md}).
     */
    static String readmeRelativePath(final String projectFolder) {
        final StringBuilder path = new StringBuilder();
        for (final String ignored : projectFolder.replace('\\', '/').split("/", -1)) {
            if (!ignored.isEmpty()) {
                path.append("../");
            }
        }
        return path + "README.md";
    }

    /**
     * Overrides the base class to add an {@code escapeXml} lambda that
     * makes C# {@code ///} doc-comment prose well-formed XML without
     * HTML-entity-encoding it. Schema descriptions, summaries, and
     * examples are copied verbatim into XML doc comments; an unescaped
     * {@code <} or {@code &} produces a CS1570 "XML comment has badly
     * formed XML" warning (an error under {@code -warnaserror}).
     *
     * <p>Rather than rewriting {@code <}/{@code >}/{@code &} into their
     * HTML-entity forms — which the house
     * {@code generatedCodeShouldNotContainHtmlEntities} formatting spec
     * forbids — prose that contains any XML metacharacter is wrapped in a
     * {@code <![CDATA[ ... ]]>} section. CDATA is well-formed XML the C#
     * compiler and docfx both accept, and it preserves the literal
     * characters in the output. Prose with no metacharacters is emitted
     * unchanged. A literal {@code ]]>} in the text is split across two
     * CDATA sections (the standard XML technique) so it cannot terminate
     * the section early.
     *
     * <p>The lambda is applied only at prose sites in the model, api, and
     * options templates, never to code-emitting triple-mustache (type
     * names, defaults, paths).
     */
    @Override
    protected ImmutableMap.Builder<String, Mustache.Lambda> addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "escapeXml",
                        (fragment, writer) ->
                                writer.write(continueDocCommentLines(io.github.mridang.codegen.generators.model.DocText.Escape.XML.apply(fragment.execute()))))
                .put(
                        "stringLiteral",
                        (fragment, writer) -> writer.write(CSharpModelDescriptor.DESCRIPTOR.stringBody(fragment.execute())));
    }

    /**
     * Keeps multi-line prose inside the {@code ///} doc comment: every line
     * after the first is prefixed with {@code ///}, so a description with a
     * newline never leaks a bare line of text into the source.
     */
    private static String continueDocCommentLines(String text) {
        if (text == null) {
            return text;
        }
        return text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\n/// ");
    }

    /** The adapter is built on the base class library, so csharp always ships it. */
    @Override
    protected boolean hasOpenTelemetryAdapter() {
        return true;
    }

    /**
     * Processes user-supplied codegen options after they are
     * resolved. Reads the source folder and package name, then
     * registers all supporting files for the client skeleton,
     * exceptions, auth, serialization, and optional test
     * scaffolding.
     */
    @Override
    protected void planFiles() {
        additionalProperties.put("csFileHeader",
                new CSharpFileHeader(additionalProperties, text -> docText().comment(text)));
        final String sf = Optional.ofNullable((String) additionalProperties.get(CodegenConstants.SOURCE_FOLDER))
                .orElse(sourceFolder);
        final String pkg = Optional.ofNullable((String) additionalProperties.get(CodegenConstants.PACKAGE_NAME))
                .orElse(packageName);
        final String invokerFolder = Path.of(sf, pkg.replace(".", "/")).toString();
        final String errorsFolder = Path.of(invokerFolder, "Errors").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("reference.mustache", "", "REFERENCE.md");
            filePlan.add("api_client.mustache", invokerFolder, "ApiClient.cs");
            filePlan.add("default_api_client.mustache", invokerFolder, "DefaultApiClient.cs");
            filePlan.add("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".cs");
            filePlan.add("api_exception.mustache", errorsFolder, "ApiException.cs");
            filePlan.add("errors/ErrorFactory.mustache", errorsFolder, "ErrorFactory.cs");
            filePlan.add("errors/SerializationException.mustache", errorsFolder, "SerializationException.cs");
            filePlan.add("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.cs");
            filePlan.add("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.cs");
            filePlan.add("errors/ClientException.mustache", errorsFolder, "ClientException.cs");
            filePlan.add("errors/ServerException.mustache", errorsFolder, "ServerException.cs");
            filePlan.add("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.cs");
            filePlan.add("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.cs");
            filePlan.add("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.cs");
            filePlan.add("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.cs");
            filePlan.add("errors/ConflictException.mustache", errorsFolder, "ConflictException.cs");
            filePlan.add("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.cs");
            filePlan.add("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.cs");
            filePlan.add("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.cs");
            filePlan.add("errors/GoneException.mustache", errorsFolder, "GoneException.cs");
            filePlan.add("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.cs");
            filePlan.add("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.cs");
            filePlan.add("errors/LockedException.mustache", errorsFolder, "LockedException.cs");
            filePlan.add("errors/NotImplementedStatusException.mustache", errorsFolder, "NotImplementedStatusException.cs");
            filePlan.add("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.cs");
            filePlan.add("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.cs");
            filePlan.add("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.cs");
            filePlan.add("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.cs");
            filePlan.add("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.cs");
            filePlan.add("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.cs");
            filePlan.add("errors/NetworkException.mustache", errorsFolder, "NetworkException.cs");
            filePlan.add("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.cs");
            filePlan.add("errors/StreamException.mustache", errorsFolder, "StreamException.cs");
            filePlan.add("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.cs");
            filePlan.add("errors/PaginationException.mustache", errorsFolder, "PaginationException.cs");
            filePlan.add("api_response.mustache", invokerFolder, "ApiHttpResponse.cs");
            filePlan.add("api_stream_response.mustache", invokerFolder, "ApiStreamResponse.cs");
            filePlan.add("body_source.mustache", invokerFolder, "BodySource.cs");
            filePlan.add("byte_stream.mustache", invokerFolder, "ByteStream.cs");
            filePlan.add("secret_string.mustache", invokerFolder, "SecretString.cs");
            filePlan.add(FileCondition.THREE_STATE, "patch_value.mustache", invokerFolder, "PatchValue.cs");
            filePlan.add("event_stream.mustache", invokerFolder, "EventStream.cs");
            filePlan.add("server_sent_event.mustache", invokerFolder, "ServerSentEvent.cs");
            filePlan.add("stream_options.mustache", invokerFolder, "StreamOptions.cs");
            filePlan.add("request_options.mustache", invokerFolder, "RequestOptions.cs");
            filePlan.add("json_lines_stream.mustache", invokerFolder, "JsonLinesStream.cs");
            filePlan.add("sse_stream.mustache", invokerFolder, "SseStream.cs");
            filePlan.add("paginator.mustache", invokerFolder, "Paginator.cs");
            filePlan.add("page.mustache", invokerFolder, "Page.cs");
            filePlan.add("link_header.mustache", invokerFolder, "LinkHeader.cs");
            filePlan.add("api_result.mustache", invokerFolder, "ApiResult.cs");
            filePlan.add("built_request.mustache", invokerFolder, "BuiltRequest.cs");
            filePlan.add("base_api.mustache", Path.of(invokerFolder, "Api").toString(), "BaseApi.cs");
            filePlan.add("configuration.mustache", invokerFolder, "Configuration.cs");
            filePlan.add("transport_options.mustache", invokerFolder, "TransportOptions.cs");
            filePlan.add("server_configuration.mustache", invokerFolder, "ServerConfiguration.cs");
            filePlan.add("servers.mustache", invokerFolder, "Servers.cs");
            filePlan.add("object_serializer.mustache", invokerFolder, "ObjectSerializer.cs");
            filePlan.add("model_json_context.mustache", invokerFolder, "ModelJsonContext.cs");
            filePlan.add("model_shapes.mustache", invokerFolder, "ModelShapes.cs");
            filePlan.add("value_serializer.mustache", invokerFolder, "ValueSerializer.cs");
            filePlan.add("header_selector.mustache", invokerFolder, "HeaderSelector.cs");
            filePlan.add("constraint_validator.mustache", invokerFolder, "ConstraintValidator.cs");
            filePlan.add("trace_context_util.mustache", invokerFolder, "TraceContextUtil.cs");
            filePlan.add("call_hook.mustache", invokerFolder, "ICallHook.cs");
            filePlan.add("call_observer.mustache", invokerFolder, "ICallObserver.cs");
            filePlan.add("call_info.mustache", invokerFolder, "CallInfo.cs");
            filePlan.add("operation_metadata.mustache", invokerFolder, "OperationMetadata.cs");
            filePlan.add("security_requirement.mustache", invokerFolder, "SecurityRequirement.cs");
            filePlan.add("operation_details.mustache", invokerFolder, "OperationDetailsAttribute.cs");
            filePlan.add("operation_security.mustache", invokerFolder, "OperationSecurityAttribute.cs");
            filePlan.add("operation_extension.mustache", invokerFolder, "OperationExtensionAttribute.cs");
            filePlan.add("call_outcome.mustache", invokerFolder, "CallOutcome.cs");
            filePlan.add("retry_info.mustache", invokerFolder, "RetryInfo.cs");
            filePlan.add("chained_call_hook.mustache", invokerFolder, "ChainedCallHook.cs");
            filePlan.add(
                "open_telemetry_call_hook.mustache", invokerFolder, "OpenTelemetryCallHook.cs");
            filePlan.add("logging_call_hook.mustache", invokerFolder, "LoggingCallHook.cs");
            filePlan.add("authenticator.mustache", Path.of(invokerFolder, "Auth").toString(), "IAuthenticator.cs");
            filePlan.add("csproj.mustache", invokerFolder, pkg + ".csproj");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add("gitattributes.mustache", "", ".gitattributes");
            filePlan.add("dotnet_tools.mustache", ".config", "dotnet-tools.json");
            filePlan.add("docfx.mustache", "", "docfx.json");
            filePlan.add("docfx_index.mustache", "", "index.md");
            filePlan.add("docfx_toc.mustache", "", "toc.yml");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* The quickstart is a project of its own next to the test project, which leaves
             * examples/** out of its compile items so the two entry points never meet. */
            final String quickstartFolder = Path.of("examples", "Quickstart").toString();
            filePlan.add(
                "examples/Quickstart.csproj.mustache", quickstartFolder, "Quickstart.csproj");
            filePlan.add(
                "examples/Program.cs.mustache", quickstartFolder, "Program.cs");
        });
    }

    @Override
    protected String httpInfoSuffix() {
        return "WithHttpInfoAsync";
    }

    @Override
    protected String pageFetchPattern() {
        return "%sPageAsync";
    }

    @Override
    public void processOpts() {
        super.processOpts();

        sourceFolder = getPropertyOrDefault(CodegenConstants.SOURCE_FOLDER, sourceFolder);
        packageName = getPropertyOrDefault(CodegenConstants.PACKAGE_NAME, packageName);
        additionalProperties.put("packageName", packageName);
        additionalProperties.put(
                "targetFramework",
                resolveTargetFramework((String) additionalProperties.get("targetFramework")));
        final String packageVersion =
                versionFromOptionOrSpec(
                        CodegenConstants.PACKAGE_VERSION, "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageVersion", packageVersion);
        putUserAgentDefault(packageName, packageVersion);

        modelPackage = "Models";
        apiPackage = "Api";

        final String invokerFolder =
                Path.of(sourceFolder, packageName.replace(".", "/")).toString();
        additionalProperties.put("readmeRelativePath", readmeRelativePath(invokerFolder));
        final Object repositoryUrl = additionalProperties.get("repositoryUrl");
        additionalProperties.put(
                "repositoryIsGitHub",
                repositoryUrl != null
                        && repositoryUrl.toString().toLowerCase(Locale.ROOT).contains("github.com"));

        additionalProperties.put("schemeAuthTests", schemeAuthTests);

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        filePlan.add(
                        "client.mustache", invokerFolder, clientClassName + ".cs");
        filePlan.add(
                        "client_interface.mustache", invokerFolder, clientInterfaceName() + ".cs");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            filePlan.add(
                            "test/FakeTimeProvider.mustache", "Test", "FakeTimeProvider.cs");
            filePlan.add(
                            "test/tests_csproj.mustache", "", packageName + ".Test.csproj");
            filePlan.add(
                            "test/xunit.runner.mustache", "", "xunit.runner.json");
            filePlan.add(
                            "test/DefaultApiClientUnitTest.mustache",
                            "Test",
                            "DefaultApiClientUnitTest.cs");
            filePlan.add(
                            "test/EventStreamTest.mustache",
                            "Test",
                            "EventStreamTest.cs");
            filePlan.add(
                            "test/TransportOptionsTest.mustache",
                            "Test",
                            "TransportOptionsTest.cs");
            filePlan.add(
                            "test/HeaderSelectorTest.mustache",
                            "Test",
                            "HeaderSelectorTest.cs");
            filePlan.add(
                            "test/ValueSerializerTest.mustache",
                            "Test",
                            "ValueSerializerTest.cs");
            filePlan.add(
                            "test/SerializerProbeModel.mustache",
                            "Test",
                            "SerializerProbeModel.cs");
            filePlan.add(
                            "test/TraceContextUtilTest.mustache",
                            "Test",
                            "TraceContextUtilTest.cs");
            filePlan.add(
                            "test/CallHookTest.mustache", "Test", "CallHookTest.cs");
            filePlan.add(
                            "test/OpenTelemetryCallHookTest.mustache",
                            "Test",
                            "OpenTelemetryCallHookTest.cs");
            filePlan.add(
                            "test/ConfigurationTest.mustache",
                            "Test",
                            "ConfigurationTest.cs");
            filePlan.add(
                            "test/ServerConfigurationTest.mustache",
                            "Test",
                            "ServerConfigurationTest.cs");
            filePlan.add(
                            "test/ServerVariableTest.mustache",
                            "Test",
                            "ServerVariableTest.cs");
            filePlan.add(
                            "test/ApiResultTest.mustache",
                            "Test",
                            "ApiResultTest.cs");
            filePlan.add(
                            "test/PageTest.mustache",
                            "Test",
                            "PageTest.cs");
        });
        filePlan.when(FileCondition.TESTS, () -> {
            final String testApiFolder = Path.of("Test", "Api").toString();
            filePlan.add(
                            "test/Api/PetApiTest.mustache",
                            testApiFolder,
                            "PetApiTest.cs");
            filePlan.add(
                            "test/Api/StoreApiTest.mustache",
                            testApiFolder,
                            "StoreApiTest.cs");
            filePlan.add(
                            "test/DefaultApiClientTest.mustache",
                            "Test",
                            "DefaultApiClientTest.cs");
            filePlan.add(
                            "test/ObjectSerializerTest.mustache",
                            "Test",
                            "ObjectSerializerTest.cs");
            filePlan.add(
                            "test/ChasmFixture.mustache", "Test", "ChasmFixture.cs");
            filePlan.add(
                            "test/BaseApiTest.mustache",
                            "Test",
                            "BaseApiTest.cs");
            filePlan.add("test/PaginatorTest.mustache", "Test", "PaginatorTest.cs");
            filePlan.add(
                            "test/MetadataTest.mustache",
                            "Test",
                            "MetadataTest.cs");
            filePlan.add(
                            "test/ComposedSchemaTest.mustache",
                            "Test",
                            "ComposedSchemaTest.cs");
            filePlan.add(
                            "test/ClientTest.mustache",
                            "Test",
                            "ClientTest.cs");
            filePlan.add(
                            "test/ApiExceptionTest.mustache",
                            "Test",
                            "ApiExceptionTest.cs");
        });
    }

    /**
     * Registers the Bearer and API-key authenticator tests once the spec has
     * been parsed, so each is emitted only when the spec declares that scheme.
     * The scheme flags are set in {@code processOpenAPI}, after
     * {@code processOpts}, so they cannot be read there.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {
        filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                    "test/BearerAuthenticatorTest.mustache", "Test", "BearerAuthenticatorTest.cs");
        });
        filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                    "test/ApiKeyAuthenticatorTest.mustache", "Test", "ApiKeyAuthenticatorTest.cs");
        });
        filePlan.when(FileCondition.SCHEME_ENV_VARS, () -> {
            filePlan.add(
                    "test/SchemeAuthenticatorTest.mustache", "Test", "SchemeAuthenticatorTest.cs");
        });
        });
    }

    @Override
    protected String getSourceFolder() {
        return sourceFolder;
    }

    @Override
    protected String httpAwareAuthenticatorStem() {
        return "i_http_aware_authenticator";
    }

    /**
     * The C# generic authenticator interface is named {@code IAuthenticator}
     * (the leading {@code I} follows the .NET interface convention). This name
     * is used for the optional per-operation {@code Auth} field folded into each
     * authed operation's Options object.
     */
    @Override
    protected String getAuthenticatorTypeName() {
        return "IAuthenticator";
    }

    @Override
    protected String getAuthDir() {
        return Path.of(sourceFolder, packageName.replace(".", "/"), "Auth").toString();
    }

    @Override
    protected String getOAuthDir() {
        return Path.of(getAuthDir(), "OAuth").toString();
    }

    @Override
    protected String toAuthFilename(String stem) {
        return pascalAuthFilename(stem, ".cs");
    }

    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add("test/SecretStringTest.mustache", "Test", "SecretStringTest.cs");
            filePlan.add(FileCondition.BASIC, "test/BasicAuthenticatorTest.mustache", "Test", "BasicAuthenticatorTest.cs");
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/OAuth2TokenManagerTest.mustache", "Test", "OAuth2TokenManagerTest.cs");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/OAuth2AuthCodeAuthenticatorTest.mustache", "Test", "OAuth2AuthorizationCodeAuthenticatorTest.cs");
            filePlan.add(FileCondition.IMPLICIT, "test/OAuth2ImplicitAuthenticatorTest.mustache", "Test", "OAuth2ImplicitAuthenticatorTest.cs");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/OAuth2ClientCredentialsAuthenticatorTest.mustache", "Test", "OAuth2ClientCredentialsAuthenticatorTest.cs");
            filePlan.add(FileCondition.PASSWORD, "test/OAuth2PasswordAuthenticatorTest.mustache", "Test", "OAuth2PasswordAuthenticatorTest.cs");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/OpenIdConnectAuthenticatorTest.mustache", "Test", "OpenIdConnectAuthenticatorTest.cs");
        });
    }

    /**
     * Renders the per-scheme authenticator. Every credential argument is optional: left null it
     * is read once, in the constructor, from the scheme's environment variable (F862), and a
     * credential that is neither passed nor set fails there. The variable names come from the
     * shared {@code envVars} entries of {@link #baseSchemeContext}, so all twelve languages read
     * the same names.
     */
    @Override
    @SuppressWarnings("StringConcatenationMissingWhitespace")
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        final Map<String, String> envNames = new HashMap<>();
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> envVars =
                (List<Map<String, Object>>) java.util.Objects.requireNonNull(ctx.get("envVars"));
        for (final Map<String, Object> envVar : envVars) {
            envNames.put(String.valueOf(envVar.get("field")), String.valueOf(envVar.get("envName")));
        }
        final String superCall = CSharpSchemeArguments.SUPER.joined(spec, envNames);
        if (spec.kind() == SchemeKind.BEARER) {
            ctx.put("isBearer", true);
        }

        final List<Map<String, Object>> credentialParams = new ArrayList<>();
        for (final Map<String, Object> envVar : envVars) {
            final Map<String, Object> param = new HashMap<>();
            param.put("name", envVar.get("field"));
            param.put("envName", envVar.get("envName"));
            param.put("isUri", isUriField(String.valueOf(envVar.get("field"))));
            credentialParams.add(param);
        }
        ctx.put("imports", List.of());
        ctx.put("authNamespace", authNamespace(spec));
        ctx.put("credentialParams", credentialParams);
        ctx.put("superCall", superCall);
        /* D190: the declared metadata URL becomes a const on the class and a test row. */
        final String metadataUrlLiteral = Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))
                ? CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(ctx.get("oauth2MetadataUrl")))
                : null;
        if (metadataUrlLiteral != null) {
            ctx.put("oauth2MetadataUrlLiteral", metadataUrlLiteral);
        }
        recordRevocationUrl(ctx, spec.isPrimary(), CSharpModelDescriptor.DESCRIPTOR::stringBody,
                c -> Map.of(
                        "qualifiedAuthenticator",
                        additionalProperties.get("packageName") + "." + c.get("authNamespace") + "." + c.get("className"),
                        "testArguments", "\"https://api.example.com\"" + envVars.stream()
                                .map(envVar -> String.valueOf(envVar.get("field")))
                                .map(name -> ", " + name + ": " + (isUriField(name)
                                        ? "new System.Uri(\"https://app.example.com/callback\")" : "\"value\""))
                                .collect(java.util.stream.Collectors.joining())));
        if (spec.isPrimary()) {
            recordSchemeAuthTest(spec, envVars, metadataUrlLiteral);
        }
        CSharpSupportingText.completeScheme(ctx, builtinSpelling("Uri"));
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /** The spelling the run prints for a built-in name, as {@code {{builtin.<name>}}} does. */
    private String builtinSpelling(final String name) {
        final Map<?, ?> builtin = (Map<?, ?>) Objects.requireNonNull(additionalProperties.get("builtin"));
        return String.valueOf(Objects.requireNonNull(builtin.get(name)));
    }

    /** The namespace of an authenticator, below the root namespace of the package. */
    private static String authNamespace(final SchemeAuthSpec spec) {
        return spec.isOAuth() ? "Auth.OAuth" : "Auth";
    }

    /** Whether a credential field is a {@code Uri} in C#, read from its variable as text. */
    private static boolean isUriField(final String field) {
        return "redirectUri".equals(field);
    }

    /**
     * The expression that resolves one credential field: the argument, else its environment
     * variable, else a failure. A {@code Uri} field is parsed from the variable's text.
     */
    static String credential(final Map<String, String> envNames, final String field) {
        final String variable = envNames.get(field);
        return (isUriField(field) ? "ResolveUri(" : "ResolveCredential(")
                + field + ", \"" + variable + "\")";
    }

    /**
     * Records what {@code SchemeAuthenticatorTest} needs to exercise one per-scheme authenticator:
     * its class, its base kind, its environment variables and its declared metadata URL literal.
     */
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "keyIn values are ASCII-only OpenAPI location strings (header/query/cookie)")
    private void recordSchemeAuthTest(
            final SchemeAuthSpec spec,
            final List<Map<String, Object>> envVars,
            @Nullable final String metadataUrlLiteral) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", spec.className());
        entry.put("hasOAuth2MetadataUrl", metadataUrlLiteral != null);
        if (metadataUrlLiteral != null) {
            entry.put("oauth2MetadataUrlLiteral", metadataUrlLiteral);
        }
        final String emptyVariableBhv = EMPTY_VARIABLE_BHV.getOrDefault((String) entry.get("className"), "");
        entry.put("emptyVariableBhv", emptyVariableBhv);
        entry.put("hasEmptyVariableBhv", !emptyVariableBhv.isEmpty());
        entry.put("authNamespace", authNamespace(spec));
        entry.put("isBasic", spec.kind() == SchemeKind.BASIC);
        entry.put("isBearer", spec.kind() == SchemeKind.BEARER);
        entry.put("isDigest", spec.kind() == SchemeKind.DIGEST);
        entry.put("isApiKey", spec.kind() == SchemeKind.API_KEY);
        entry.put("isOAuth", spec.isOAuth());
        final String baseClass = spec.baseClass();
        entry.put("isPasswordFlow", "OAuth2PasswordAuthenticator".equals(baseClass));
        entry.put("isClientCredentialsFlow", "OAuth2ClientCredentialsAuthenticator".equals(baseClass));
        entry.put("isAuthorizationCodeFlow", "OAuth2AuthorizationCodeAuthenticator".equals(baseClass));
        entry.put("isImplicitFlow", "OAuth2ImplicitAuthenticator".equals(baseClass));
        entry.put("tokenUrl", java.util.Objects.toString(spec.tokenUrl(), ""));
        entry.put("authorizationUrl", java.util.Objects.toString(spec.authorizationUrl(), ""));
        entry.put("scopesLiteral", formatCSharpScopes(spec.scopes()));
        final String keyIn = java.util.Objects.toString(spec.keyIn(), "header").toLowerCase(Locale.ROOT);
        entry.put("apiKeyNameLiteral", stringLiteralBody(java.util.Objects.toString(spec.keyParamName(), "")));
        entry.put("isHeaderKey", "header".equals(keyIn));
        entry.put("isQueryKey", "query".equals(keyIn));
        entry.put("isCookieKey", "cookie".equals(keyIn));
        final List<Map<String, Object>> vars = new ArrayList<>();
        for (final Map<String, Object> envVar : envVars) {
            final Map<String, Object> var = new HashMap<>();
            var.put("field", envVar.get("field"));
            var.put("envName", envVar.get("envName"));
            var.put("isUri", isUriField(String.valueOf(envVar.get("field"))));
            vars.add(var);
        }
        entry.put("envVars", vars);
        schemeAuthTests.add(entry);
    }

    /** C# reserved words that cannot name a client argument without an at-sign prefix. */
    private static final Set<String> CSHARP_KEYWORDS = Set.of(
            "abstract", "as", "base", "bool", "break", "byte", "case", "catch", "char", "checked",
            "class", "const", "continue", "decimal", "default", "delegate", "do", "double", "else",
            "enum", "event", "explicit", "extern", "false", "finally", "fixed", "float", "for",
            "foreach", "goto", "if", "implicit", "in", "int", "interface", "internal", "is", "lock",
            "long", "namespace", "new", "null", "object", "operator", "out", "override", "params",
            "private", "protected", "public", "readonly", "ref", "return", "sbyte", "sealed",
            "short", "sizeof", "stackalloc", "static", "string", "struct", "switch", "this",
            "throw", "true", "try", "typeof", "uint", "ulong", "unchecked", "unsafe", "ushort",
            "using", "virtual", "void", "volatile", "while");

    /**
     * Computes the {@code clientSchemes} property (F857): one entry per distinct security scheme
     * with the client argument named after the scheme and the class of its authenticator.
     */
    @Override
    public void processOpenAPI(final io.swagger.v3.oas.models.OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        final List<Map<String, Object>> clientSchemes = new ArrayList<>();
        if (openAPI.getComponents() != null
                && openAPI.getComponents().getSecuritySchemes() != null) {
            for (final Map.Entry<String, io.swagger.v3.oas.models.security.SecurityScheme> entry :
                    openAPI.getComponents().getSecuritySchemes().entrySet()) {
                final SchemeAuthSpec spec = buildSchemeAuthSpec(entry.getKey(), entry.getValue());
                if (spec == null) {
                    continue;
                }
                final String arg = NamingConvention.CAMEL_CASE.apply(entry.getKey());
                final Map<String, Object> scheme = new HashMap<>();
                scheme.put("schemeName", entry.getKey());
                scheme.put("paramName", arg);
                scheme.put("argName", CSHARP_KEYWORDS.contains(arg) ? "@" + arg : arg);
                scheme.put("className", spec.className());
                scheme.put("authNamespace", authNamespace(spec));
                clientSchemes.add(scheme);
            }
        }
        additionalProperties.put("clientSchemes", clientSchemes);
        additionalProperties.put("hasClientSchemes", !clientSchemes.isEmpty());
    }

    /**
     * Maps a component name to its type name. A tuple component is named by its positional type,
     * as the shared pipeline decided it, so every reference to it (a property, a parameter, a
     * response, an array item) is typed as the tuple; any other name is mapped as before.
     */
    @Override
    public String toModelName(final String name) {
        final DecidedTuple tuple = sharedTuple(name);
        return tuple == null ? super.toModelName(name) : tuple.typeText();
    }

    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    static String formatCSharpScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                CSharpModelDescriptor.DESCRIPTOR::stringLiteral);
    }

    /** The members System.Object declares, which an option property must not hide (CS0108). */
    @Override
    protected Set<String> rootObjectMemberNames() {
        return Set.of("ToString", "Equals", "GetHashCode", "GetType", "MemberwiseClone", "Finalize");
    }

    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("pascalParamName", accessorName(NamingConvention.PASCAL_CASE.apply(p.paramName)));
            completeOptionRow(param);
        }

        context.put("packageName", packageName);
        context.put("csModelUsings", OptionalBlock.when(!options.modelNames().isEmpty()));
        /* A C# Options object copies itself only to carry the next request value. */
        context.put("csCopies", OptionalBlock.when(Boolean.TRUE.equals(context.get("hasCursorCopy"))));
        if (Boolean.TRUE.equals(context.get("hasCursorCopy"))) {
            context.put("cursorType", context.get("cursorType") + "?");
        }
        return true;
    }

    /** Decides what the Options template prints for one property from the row of its parameter. */
    static void completeOptionRow(Map<String, Object> param) {
        final boolean required = Boolean.TRUE.equals(param.get("required"));
        param.put("csDescriptions", CSharpXmlText.ifPresent(param.get("description")));
        final List<CSharpXmlText> examples = new ArrayList<>();
        final Object declared = param.get("pluralExamples");
        if (declared instanceof List) {
            for (final Object example : (List<?>) declared) {
                final Map<?, ?> row = (Map<?, ?>) example;
                examples.add(CSharpXmlText.of(DocExamples.label(row), row.get("value")));
            }
        }
        param.put("csExamples", examples);
        param.put("csDeprecations", OptionalBlock.when(Boolean.TRUE.equals(param.get("deprecated"))));
        param.put("csModifier", required ? "required " : "");
        param.put("csNullableMark", !required || Boolean.TRUE.equals(param.get("requiredNullable")) ? "?" : "");
        param.put("csCopyValue", Boolean.TRUE.equals(param.get("isCursor"))
                ? "cursor" : "this." + param.get("pascalParamName"));
    }

    @Override
    protected String errorSchemaTemplate() {
        return "errors/SchemaException.mustache";
    }

    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, sourceFolder, packageName.replace(".", "/"), "Errors", className + ".cs")
                .toString();
    }

    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        return Path.of(
                        outputFolder,
                        sourceFolder,
                        packageName.replace(".", "/"),
                        "Api",
                        "Options",
                        optionsClassName + ".cs")
                .toString();
    }

    /**
     * Shapes the per-operation signature for C#: the per-operation server comes before the options
     * object (required parameters, then server, then options, then the trailing cancellation
     * token), so adding security to an operation never moves an existing argument; the trailing
     * {@code CancellationToken} needs a leading comma exactly when an argument precedes it; and
     * header, path and cookie parameters declared with a JSON {@code content} media type carry a
     * {@code contentJson} flag so the template routes them through the SDK serializer.
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> early = (Map<String, Object>) objs.get("operations");
        if (early != null && early.get("operation") instanceof List) {
            for (final CodegenOperation op : (List<CodegenOperation>) early.get("operation")) {
                DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource");
                MultipartFileParts.retype(op, MultipartFileParts.Rule.FORM_FILE_OR_BINARY, "BodySource", "List<BodySource>", "BodySource");
            }
        }
        final OperationsMap result = super.postProcessOperationsWithModels(objs, allModels);
        final Map<String, Object> operations = (Map<String, Object>) result.get("operations");
        if (operations == null) {
            return result;
        }
        final List<CodegenOperation> ops = (List<CodegenOperation>) operations.get("operation");
        if (ops == null) {
            return result;
        }
        result.put("csOperationGroups", List.of(operations));
        putTagDocs(operations, result);
        completeServerTypes(operations.get("serverTypeDefs"));
        result.put("csOptionsUsings", OptionalBlock.when(hasItems(result.get("optionsImports"))));
        for (int i = 0; i < ops.size(); i++) {
            ops.get(i).vendorExtensions.put("csFollowed", OptionalBlock.when(i < ops.size() - 1));
        }
        for (final CodegenOperation op : ops) {
            final Object existing = op.vendorExtensions.get("op");
            final Map<String, Object> deco =
                    existing instanceof Map ? (Map<String, Object>) existing : new HashMap<>();
            final Object sigArgs = deco.get("signatureArgs");
            final boolean hasArgs = sigArgs instanceof List && !((List<?>) sigArgs).isEmpty();
            final boolean multiConsume = offersRequestContentTypeSelector(op);
            deco.put("cancellationLeadComma", hasArgs || multiConsume);
            op.vendorExtensions.put("op", deco);
            printStreamReturn(op, deco, decidedOperation(op).stream());
            flagJsonContent(op.pathParams);
            applyPathNameExpressions(op.pathParams);
            flagJsonContent(op.headerParams);
            flagJsonContent(op.cookieParams);
            decideEmptyTextGuards(op);
            if (op.pathParams != null) {
                op.pathParams.forEach(BetterCSharpCodegen::decideNullGuard);
            }
            attachTemplateText(op, String.valueOf(operations.get("classname")),
                    String.valueOf(additionalProperties.getOrDefault("sseTerminator", "")));
        }
        return result;
    }

    /** A link to external documentation, as the template prints it. */
    static Map<String, Object> externalLink(@Nullable Object url, @Nullable Object description) {
        return Map.of("url", DocText.xmlAttribute(url == null ? "" : url.toString()), "linkTexts", List.of(CSharpXmlText.of(description)));
    }

    /** Puts the documentation of the tag of an API group where the template loops over it. */
    static void putTagDocs(Map<String, Object> operations, Map<String, Object> result) {
        result.put("csTagSummaries", CSharpXmlText.ifPresent(operations.get("tagSummary")));
        result.put("csTagDescriptions", CSharpXmlText.ifPresent(operations.get("tagDescription")));
        result.put("csTagParents", CSharpXmlText.ifPresent(operations.get("tagParent")));
        final Object docs = operations.get("tagExternalDocs");
        result.put("csTagLinks", docs instanceof Map
                ? List.of(externalLink(((Map<?, ?>) docs).get("url"), ((Map<?, ?>) docs).get("description")))
                : List.of());
    }

    /** Decides what the template prints for the server types of the operations of an API group. */
    @SuppressWarnings("unchecked")
    static void completeServerTypes(@Nullable Object typeDefs) {
        if (!(typeDefs instanceof List)) {
            return;
        }
        for (final Object typeDef : (List<?>) typeDefs) {
            for (final Object entry : (List<?>) Objects.requireNonNull(((Map<?, ?>) typeDef).get("variants"))) {
                final Map<String, Object> variant = (Map<String, Object>) entry;
                final boolean described = Boolean.TRUE.equals(variant.get("hasDescription"));
                final boolean variables = Boolean.TRUE.equals(variant.get("hasVariables"));
                variant.put("csDescriptions", described
                        ? CSharpXmlText.ifPresent(variant.get("description")) : List.of());
                variant.put("csUndescribed", OptionalBlock.when(!described));
                variant.put("csWithVariables", OptionalBlock.when(variables));
                variant.put("csWithoutVariables", OptionalBlock.when(!variables));
                final List<Map<String, String>> parameters = new ArrayList<>();
                final Object declared = variant.get("serverVariables");
                if (declared instanceof List) {
                    for (final Object item : (List<?>) declared) {
                        final Map<String, Object> variable = (Map<String, Object>) item;
                        parameters.add(Map.of("separator", parameters.isEmpty() ? "" : ", ",
                                "type", String.valueOf(variable.get("variableType")),
                                "name", String.valueOf(variable.get("camelName"))));
                        variable.put("csEnums", OptionalBlock.when(Boolean.TRUE.equals(variable.get("hasEnumValues"))));
                        final Object values = variable.get("enumValues");
                        if (values instanceof List) {
                            final List<Map<String, Object>> rows = new ArrayList<>();
                            for (final Object value : (List<?>) values) {
                                final Map<String, Object> row = new HashMap<>((Map<String, Object>) value);
                                row.put("csTexts", List.of(CSharpXmlText.of(row.get("value"))));
                                row.put("csLiteral", CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(row.get("value"))));
                                rows.add(row);
                            }
                            variable.put("enumValues", rows);
                        }
                    }
                }
                variant.put("csParameters", parameters);
            }
        }
    }

    /** Whether a value of the template data is a list with at least one item. */
    static boolean hasItems(@Nullable Object value) {
        return value instanceof List && !((List<?>) value).isEmpty();
    }

    /** Gives the template of a response headers type the rows it prints. */
    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        final List<CSharpResponseHeader> rows = new ArrayList<>();
        headers.headers().forEach(header -> rows.add(new CSharpResponseHeader(header)));
        context.put("csHeaders", rows);
        context.put("csParseErrors", OptionalBlock.when(headers.parsesValues()));
        return super.responseHeadersFiles(op, headers, context);
    }

    @Override
    protected String manifestDescriptionText(String description) {
        return io.github.mridang.codegen.generators.model.DocText.Escape.XML.apply(description);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final Object schemas = additionalProperties.get("errorSchemas");
        if (schemas instanceof List) {
            ((List<Map<String, Object>>) schemas).forEach(CSharpSupportingText::completeErrorSchema);
        }
        final Map<String, Object> result = super.postProcessSupportingFileData(objs);
        new CSharpSupportingText(
                        key -> result.containsKey(key) ? result.get(key) : additionalProperties.get(key),
                        CSharpModelDescriptor.DESCRIPTOR::stringBody,
                        docText()::singleLine)
                .complete(result);
        return result;
    }

    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap models : result.values()) {
            for (final ModelMap entry : models.getModels()) {
                final CodegenModel model = entry.getModel();
                entry.put("csModel", List.of(model));
                model.vendorExtensions.put("cs", new ModelText(model, docText()::singleLine));
                for (final CodegenProperty property : model.vars) {
                    property.vendorExtensions.put("cs", new PropertyText(model, property, packageName));
                }
            }
        }
        return result;
    }

    /** What the model templates print for one model, each decision as a list they loop over. */
    public static final class ModelText {
        private final CodegenModel model;
        private final UnaryOperator<String> singleLine;

        ModelText(CodegenModel model, UnaryOperator<String> singleLine) {
            this.model = model;
            this.singleLine = singleLine;
        }

        private DecidedModel decided() {
            return Objects.requireNonNull((DecidedModel) model.vendorExtensions.get("decided"));
        }

        /** The documentation of the schema, when it has a description. */
        public List<CSharpXmlText> descriptionTexts() {
            return docTexts(model.description);
        }

        /** The link to the external documentation of the schema, when it declares one. */
        public List<Map<String, Object>> externalLinks() {
            return model.getExternalDocumentation() == null ? List.of()
                    : List.of(externalLink(model.getExternalDocumentation().getUrl(),
                            model.getExternalDocumentation().getDescription()));
        }

        /** What a deprecated schema adds. */
        public boolean deprecations() {
            return decided().notedDeprecated();
        }

        /** The remark of a deprecated schema, as one line, or none. */
        public List<String> deprecationRemarkLines() {
            return OptionalBlock.of(deprecations() ? "/// <remarks>Deprecated.</remarks>" : null);
        }

        /** The attribute of a deprecated schema, as one line, or none. */
        public List<String> deprecatedAttributeLines() {
            return OptionalBlock.of(deprecations() ? "[Obsolete(\"This schema is deprecated.\")]" : null);
        }

        /** The attribute of a closed schema, which refuses members it does not declare, as one line, or none. */
        public List<String> closedLines() {
            return OptionalBlock.of(decided().closed()
                    ? "[JsonUnmappedMemberHandling(JsonUnmappedMemberHandling.Disallow)]" : null);
        }

        /** The converter attribute of a discriminated base, as one line, or none. */
        public List<String> converterLines() {
            return OptionalBlock.of(decided().discriminatedBase() ? "[JsonConverter(typeof(" + model.classname + "Converter))]" : null);
        }

        /** The parameterless constructor of an abstract base that composes no base, as one line, or none. */
        public List<String> baseConstructorLines() {
            return OptionalBlock.of(baseConstructors() ? "protected " + model.classname + "() { }" : null);
        }

        /** The words that say an equality covers the additional properties, as one line, or none. */
        public List<String> openPropertyDocLines() {
            return OptionalBlock.of(decided().openProperties() ? "(including the AdditionalProperties dictionary)" : null);
        }

        /** The call that compares the additional properties, without its namespace, as one line, or none. */
        public List<String> structuralEqualsCalls() {
            return OptionalBlock.of(decided().openProperties()
                    ? "ObjectSerializer.StructuralEquals(this.AdditionalProperties, other.AdditionalProperties)" : null);
        }

        /** Whether the additional properties are not typed, so they are declared as an untyped map. */
        public boolean untypedAdditionalProperties() {
            return !decided().typedAdditionalProperties();
        }

        /** Whether the model is not a discriminated base, so it takes the decode guard of an ordinary model. */
        public boolean ownDeserialization() {
            return !decided().discriminatedBase();
        }

        /** Whether the model composes no base, so it writes its own decode guard. */
        public boolean standaloneDeserialization() {
            return !decided().composesBase();
        }

        /** Whether the model has no required property with a note, so it is declared without the note. */
        public boolean declarationWithoutRequiredNote() {
            return !decided().hasNotedRequired();
        }


        public List<DecidedEnum> integerEnums() {
            return decided().integerEnum() ? List.of(new DecidedEnum(decided(), singleLine)) : List.of();
        }

        public List<DecidedEnum> textEnums() {
            return decided().integerEnum() ? List.of() : List.of(new DecidedEnum(decided(), singleLine));
        }

        /** The enums the properties of the model declare inline. */
        public List<DecidedEnum> nestedEnums() {
            final List<DecidedEnum> out = new ArrayList<>();
            decided().nestedEnums().forEach(nested -> out.add(new DecidedEnum(nested, singleLine)));
            return out;
        }




        public boolean discriminated() {
            return discriminator() != null;
        }

        public boolean undiscriminated() {
            return discriminator() == null;
        }

        @Nullable
        private Object discriminator() {
            return decided().discriminator();
        }

        /** The discriminator property name inside an interpolated literal, where a brace is written twice. */
        public String discriminatorInterpolated() {
            return decided().discriminatorLiteral().replace("{", "{{").replace("}", "}}");
        }

        /** The subtype a missing or unlisted discriminator value decodes as, when there is one. */
        public List<Object> discriminatorDefaults() {
            return OptionalBlock.of(model.vendorExtensions.get("discriminatorDefault"));
        }

        /** The variants of the union that derive from it. */
        public List<DecidedModel.Variant> derivedVariants() {
            final List<DecidedModel.Variant> out = new ArrayList<>(decided().variants());
            out.removeIf(variant -> !variant.derived());
            return out;
        }

        /** How a wrapping union reads its discriminator, when it declares one. */
        public List<Map<String, Object>> dispatches() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final DecidedModel.Dispatch dispatch : decided().dispatches()) {
                out.add(Map.of("property", dispatch.property(), "entries", dispatch.mapping(),
                        "fallbackTypes", OptionalBlock.of(dispatch.defaultType()),
                        "refusals", OptionalBlock.when(dispatch.defaultType() == null)));
            }
            return out;
        }

        /** One item when a wrapping union has no discriminator, so its variants are tried in order. */
        public List<Boolean> trials() {
            return OptionalBlock.when(decided().dispatches().isEmpty());
        }

        /** One row per variant of a wrapping union. */
        public List<Map<String, Object>> variantRows() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final DecidedModel.Variant variant : decided().variants()) {
                out.add(Map.of("name", variant.name(), "typeText", variant.typeText(),
                        "patternText", variant.patternText(),
                        "typeTexts", List.of(CSharpXmlText.of(variant.typeText()))));
            }
            return out;
        }

        /**
         * The {@code Match} method of a union (D1103), as a list that is empty for any other model. C#
         * keeps the element type of a list or a map at run time, so every wrapping union has one. A
         * discriminated union is the base of its variants, so only a variant that derives from it can
         * be the value, and it is tested on the union itself.
         */
        public List<Map<String, Object>> matches() {
            final boolean derived = decided().exclusiveUnion() && discriminated();
            final List<DecidedModel.Variant> variants = derived ? derivedVariants() : decided().variants();
            if (decided().kind() != DecidedModel.Kind.UNION || variants.isEmpty()) {
                return List.of();
            }
            final List<Map<String, Object>> cases = new ArrayList<>();
            for (final DecidedModel.Variant variant : variants) {
                cases.add(Map.of("name", variant.name(), "typeText", variant.typeText(),
                        "typeTexts", List.of(CSharpXmlText.of(variant.typeText())),
                        "test", derived
                                ? "this is " + variant.typeText() + " held" + variant.name()
                                : "As" + variant.name() + "() is { } held" + variant.name(),
                        "end", cases.size() == variants.size() - 1 ? ")" : ","));
            }
            return List.of(Map.of("matchCases", cases));
        }

        /** The base record, when there is one. */
        public List<String> parents() {
            final String parent = decided().parent();
            return OptionalBlock.of(parent == null || parent.isEmpty() ? null : parent);
        }

        /** What opens the decode hook in the base list, when the record implements it itself. */
        public List<String> decodeHooks() {
            final DecidedModel view = decided();
            if (view.discriminatedBase()) {
                return List.of(" : ");
            }
            if (view.composesBase() || !view.guardsAny()) {
                return List.of();
            }
            return List.of(parents().isEmpty() ? " : " : ", ");
        }

        /** The parameters of the constructor that takes every required value. */
        public List<Map<String, String>> requiredParameters() {
            final List<Map<String, String>> out = new ArrayList<>();
            for (final DecidedModel.Field field : decided().notedRequired()) {
                out.add(Map.of("separator", out.isEmpty() ? "" : ", ",
                        "type", field.typeText(), "name", field.argName()));
            }
            return out;
        }

        /** The inherited properties a constructor assigns their default. */
        public List<DecidedModel.Field> inheritedDefaults() {
            final DecidedModel view = decided();
            final List<DecidedModel.Field> out = new ArrayList<>();
            if (view.composesBase()) {
                for (final DecidedModel.Field field : view.fields()) {
                    if (field.inherited() && field.defaultText() != null) {
                        out.add(field);
                    }
                }
            }
            return out;
        }

        /** The parameterless constructor of an abstract base that composes no base itself. */
        public boolean baseConstructors() {
            return decided().discriminatedBase() && !decided().composesBase();
        }

        /** What an equality over no properties compares. */
        public boolean emptyEqualities() {
            return model.vars.isEmpty();
        }

        /** The text an equality over no properties adds before the properties: true, or nothing. */
        public String emptyEqualityText() {
            return emptyEqualities() ? "true" : "";
        }

        /** The modifier of the record that is the base of a discriminated union, or nothing. */
        public String abstractModifier() {
            return decided().discriminatedBase() ? "abstract " : "";
        }

        /** The access of the constructors: protected in a discriminated base, public otherwise. */
        public String constructorModifier() {
            return decided().discriminatedBase() ? "protected " : "public ";
        }

        /** The base the record derives from, with the separator before it, or nothing. */
        public String parentText() {
            return parents().isEmpty() ? "" : " : " + parents().getFirst();
        }

        /** The decode hook the record implements, with the separator before it, or nothing. */
        public String decodeHookText() {
            return decodeHooks().isEmpty()
                    ? ""
                    : decodeHooks().getFirst() + "global::System.Text.Json.Serialization.IJsonOnDeserialized";
        }

        /** The label of the AdditionalProperties entry in ToString, after a comma when fields come first. */
        public String additionalPropertiesPrefix() {
            return decided().hasFields() ? ", AdditionalProperties=" : "AdditionalProperties=";
        }

        /** The flags of the shared views this view reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this, decided());
        }
    }

    private static List<CSharpXmlText> docTexts(@Nullable String text) {
        return text == null ? List.of()
                : List.of(CSharpXmlText.of(DocText.Unescape.DOUBLE_QUOTED.apply(text)));
    }

    /** What the enum templates print for one enum, top-level or nested in a model. */
    public static final class DecidedEnum {
        private final DecidedModel view;
        private final UnaryOperator<String> singleLine;

        DecidedEnum(DecidedModel view, UnaryOperator<String> singleLine) {
            this.view = view;
            this.singleLine = singleLine;
        }

        public String typeName() {
            return view.typeName();
        }

        @Nullable
        public String rawType() {
            return view.rawType();
        }

        public List<DecidedEnum> integers() {
            return view.integerEnum() ? List.of(this) : List.of();
        }

        public List<DecidedEnum> texts() {
            return view.integerEnum() ? List.of() : List.of(this);
        }

        /** One row per member, with its documentation and the blank line before the next one. */
        public List<Map<String, Object>> members() {
            final List<Map<String, Object>> out = new ArrayList<>();
            final List<DecidedModel.Member> members = view.members();
            for (int i = 0; i < members.size(); i++) {
                final DecidedModel.Member member = members.get(i);
                final String doc = member.doc();
                out.add(Map.of("name", member.name(), "literal", member.literal(), "wire", member.wire(),
                        "docTexts", doc == null ? List.of() : List.of(CSharpXmlText.of(
                                singleLine.apply(DocText.Unescape.DOUBLE_QUOTED.apply(doc)))),
                        "separators", OptionalBlock.when(i < members.size() - 1)));
            }
            return out;
        }
    }

    /** What the model templates print for one property, each decision as a list they loop over. */
    public static final class PropertyText {
        private final CodegenModel model;
        private final CodegenProperty property;
        private final String rootNamespace;

        PropertyText(CodegenModel model, CodegenProperty property, String rootNamespace) {
            this.model = model;
            this.property = property;
            this.rootNamespace = rootNamespace;
        }

        private DecidedModel.Field decided() {
            return Objects.requireNonNull((DecidedModel.Field) property.vendorExtensions.get("decided"));
        }

        public String className() {
            return model.classname;
        }

        public String name() {
            return decided().name();
        }

        public String camelName() {
            return decided().camelName();
        }

        public String typeText() {
            return decided().typeText();
        }

        /** The modifier of a required property in its declaration, with its space, or nothing. */
        public String requiredModifier() {
            return decided().required() ? "required " : "";
        }

        /** The check that refuses a null this property was decoded with, when it takes none. */
        public boolean decodeGuards() {
            return !decided().inherited() && decided().guarded();
        }

        /** The flags of the shared views this view reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this, decided());
        }

        public List<CSharpXmlText> descriptionTexts() {
            return docTexts(property.description);
        }

        public List<CSharpXmlText> exampleTexts() {
            return CSharpXmlText.ifPresent(property.example);
        }

        public List<CSharpXmlText> pluralExampleTexts() {
            final List<CSharpXmlText> out = new ArrayList<>();
            final Object declared = property.vendorExtensions.get("pluralExamples");
            if (declared instanceof List) {
                for (final Object entry : (List<?>) declared) {
                    final Map<?, ?> row = (Map<?, ?>) entry;
                    out.add(CSharpXmlText.of(row.get("summary"), row.get("value")));
                }
            }
            return out;
        }



        /** The remark of a deprecated property, as one line, or none. */
        public List<String> deprecationLines() {
            return OptionalBlock.of(decided().deprecated() ? "/// <remarks>Deprecated.</remarks>" : null);
        }


        public List<String> annotationLines() {
            if (!decided().threeState()) {
                return decided().annotationLines();
            }
            /* The converter of a value is applied inside the three states of a PATCH body property (D460), by a
             * converter that names both types, because the source generator reads no attribute of ours (D470). */
            final String state = typeText();
            final String held = state.substring(state.indexOf('<') + 1, state.length() - 1);
            return decided().annotationLines().stream()
                    .map(line -> line.replace("[JsonConverter(typeof(", "[JsonConverter(typeof("
                            + ModelDescriptor.THREE_STATE_TYPE + "Converter<" + held + ", ").replace("))]", ">))]"))
                    .toList();
        }

        public boolean jsonRequireds() {
            return decided().defaultText() == null && decided().required();
        }

        /** True when absent, null and a value of the property are three states (D460). */
        private boolean threeStates() {
            return decided().threeState();
        }

        /** The attribute that keeps a null on the wire. */
        public boolean neverIgnores() {
            final DecidedModel.Field field = decided();
            if (field.defaultText() != null || field.required()) {
                return field.nullable();
            }
            return Boolean.TRUE.equals(property.vendorExtensions.get("writesNull"));
        }

        /** The default the property is initialised with, when it has one. */
        @javax.annotation.Nullable
        public String defaultValues() {
            return decided().defaultText();
        }

        /** The values of this view by name, as blocks of one item or none. */
        public java.util.Map<String, List<Object>> opt() {
            return io.github.mridang.codegen.generators.DecidedFlags.value(this);
        }

        /** The declaration of a property that checks for null through a backing field. */
        public boolean guardedBodies() {
            return decided().defaultText() == null && decided().guarded();
        }

        /** The declaration of a property with no default and no backing field. */
        public boolean plainBodies() {
            return decided().defaultText() == null && !decided().guarded();
        }


        /** The enum member an optional property takes from a default declared beside its reference. */
        public List<Map<String, Object>> enumDefaults() {
            if (decided().required() || !Boolean.TRUE.equals(property.vendorExtensions.get("siblingDefaultIsEnum"))) {
                return List.of();
            }
            return List.of(Map.of("namespace", rootNamespace,
                    "type", String.valueOf(property.vendorExtensions.get("siblingDefaultEnumType")),
                    "member", String.valueOf(property.vendorExtensions.get("siblingDefaultEnumVar"))));
        }

        /** The remark of a read-only property, as one line, or none. */
        public List<String> readOnlyLines() {
            return OptionalBlock.of(decided().notedReadOnly() ? "/// <remarks>" + ModelProse.READ_ONLY + "</remarks>" : null);
        }

        /** The remark of a write-only property, as one line, or none. */
        public List<String> writeOnlyLines() {
            return OptionalBlock.of(decided().notedWriteOnly() ? "/// <remarks>" + ModelProse.WRITE_ONLY + "</remarks>" : null);
        }

        /** The attribute of an obsolete property, as one line, or none. */
        public List<String> obsoleteLines() {
            return OptionalBlock.of(decided().obsolete() ? "[Obsolete(\"This property is deprecated.\")]" : null);
        }

        /** The attribute that makes a property required on the wire, as one line, or none. */
        public List<String> jsonRequiredLines() {
            return OptionalBlock.of(jsonRequireds() ? "[JsonRequired]" : null);
        }

        /** The attribute that keeps a null on the wire, as one line, or none. */
        public List<String> neverIgnoreLines() {
            if (threeStates()) {
                return List.of("[JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingDefault)]");
            }
            return OptionalBlock.of(neverIgnores() ? "[JsonIgnore(Condition = JsonIgnoreCondition.Never)]" : null);
        }

        /** The declaration of a property with no default and no backing field, as one line, or none. */
        public List<String> plainBodyLines() {
            if (!plainBodies()) {
                return List.of();
            }
            final StringBuilder line = new StringBuilder("public " + requiredModifier() + typeText() + " " + name()
                    + " { get; init; }");
            enumDefaults().forEach(d -> line.append(" = global::").append(d.get("namespace")).append(".Models.")
                    .append(d.get("type")).append('.').append(d.get("member")).append(';'));
            return List.of(line.toString());
        }

        /** Whether this model declares the property, rather than inheriting it from its base. */
        public boolean declaredHere() {
            return !decided().inherited();
        }

        /** One item when another property follows, so the line break after this one is printed. */
        public List<Boolean> separatorLines() {
            return OptionalBlock.when(separators());
        }

        /** What separates the property from the one after it. */
        public boolean separators() {
            return model.vars.indexOf(property) < model.vars.size() - 1;
        }

        /** The property is compared and hashed by its content. */
        public boolean contentValues() {
            return decided().equality().content();
        }

        public boolean leadingSeparators() {
            return model.vars.indexOf(property) != 0;
        }

        /** What starts the property's entry in the describe text: a comma after the first, or nothing. */
        public String describeSeparator() {
            return leadingSeparators() ? ", " : "";
        }

        /** The C# expression that describes the property's value: a mask when it is redacted. */
        public String describeValue() {
            final String name = name();
            return decided().redacted() && !decided().threeState()
                    ? "this." + name + " is null ? \"null\" : \"***\""
                    : "global::" + rootNamespace + ".ObjectSerializer.Describe(this." + name + ")";
        }

        /** The C# expression that compares the property: by its content, or as it is. */
        public String equalityTerm() {
            final String name = name();
            if (contentValues()) {
                return "global::" + rootNamespace + ".ObjectSerializer.StructuralEquals(this." + name
                        + ", other." + name + ")";
            }
            return "EqualityComparer<" + typeText() + ">.Default.Equals(this." + name + ", other." + name + ")";
        }

        /** The C# expression that hashes the property: by its content, or as it is. */
        public String hashTerm() {
            final String name = name();
            if (contentValues()) {
                return "global::" + rootNamespace + ".ObjectSerializer.StructuralHashCode(this." + name + ")";
            }
            return "this." + name;
        }

        /** One item when the and-operator and a line break join the comparison to the one after it, none otherwise. */
        public List<Boolean> equalityJoins() {
            return OptionalBlock.when(separators());
        }


    }

    @Override
    protected String serverEnumValueSuffix() {
        return ".Value";
    }

    /** Gives the operation and each of its parameters the C# text the API templates print. */
    private static void attachTemplateText(CodegenOperation op, String apiClass, String sseTerminator) {
        op.vendorExtensions.put("cs", new OperationText(op, sseTerminator));
        for (final List<CodegenParameter> params : List.of(
                op.pathParams, op.queryParams, op.headerParams, op.cookieParams, op.formParams)) {
            params.forEach(p -> p.vendorExtensions.put("cs", new ParameterText(p)));
        }
        if (op.bodyParam != null) {
            op.bodyParam.vendorExtensions.put("cs", new ParameterText(op.bodyParam));
        }
    }

    /**
     * The C# text of one operation that depends on what was decided about it. Everything is read
     * when a template asks for it, after the shared passes have completed the operation.
     */
    public static final class OperationText {
        private final CodegenOperation op;
        private final String sseTerminator;

        OperationText(CodegenOperation op) {
            this(op, "");
        }

        OperationText(CodegenOperation op, String sseTerminator) {
            this.op = op;
            this.sseTerminator = sseTerminator;
        }

        private static List<?> rows(@Nullable Object value) {
            return value instanceof List ? (List<?>) value : List.of();
        }


        /**
         * The decoder of a response with several success schemas, at most one: the branch of each
         * declared status, then the types an undeclared status is tried as.
         */
        public List<Map<String, Object>> statusDecoders() {
            if (call().callStreamsAny() || !call().callMultipleSuccesses()) {
                return List.of();
            }
            final Object union = decorators().get("successUnionType");
            final List<Map<String, Object>> branches = new ArrayList<>();
            final List<Map<String, Object>> fallbacks = new ArrayList<>();
            for (final Object entry : rows(call().callSuccessResponses())) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                final boolean range = Boolean.TRUE.equals(row.get("isRange"));
                final boolean last = Boolean.TRUE.equals(row.get("isLast"));
                final Object type = row.get("returnType");
                branches.add(Map.of("type", String.valueOf(type),
                        "condition", range
                                ? "status is >= 200 and < 300"
                                : "status == " + String.valueOf(row.get("statusCode"))));
                fallbacks.add(Map.of("type", String.valueOf(type),
                        "tries", OptionalBlock.when(!last), "lastFallbacks", OptionalBlock.when(last)));
            }
            return List.of(Map.of("union", String.valueOf(union), "branches", branches, "fallbacks", fallbacks));
        }

        /** The name of the constant that holds the metadata; methods of one operation share it. */
        public String metadataName() {
            return NamingConvention.PASCAL_CASE.apply(op.operationId) + "Metadata";
        }

        /** The lines of the metadata block of the documentation (D1140), one paragraph each. */
        public List<CSharpXmlText> metadataTexts() {
            final List<CSharpXmlText> out = new ArrayList<>();
            rows(decorators().get("metadataDocLines")).forEach(line -> out.add(CSharpXmlText.of(line)));
            return out;
        }

        /**
         * One row per security attribute: the number of the alternative and the values that follow it,
         * the scheme and then its scopes. An alternative that asks for no scheme has no values.
         */
        public List<Map<String, Object>> securityAttributes() {
            final List<Map<String, Object>> out = new ArrayList<>();
            int alternative = 0;
            for (final Object view : rows(decorators().get("metadata"))) {
                for (final Object entry : rows(((Map<?, ?>) view).get("security"))) {
                    final List<?> requirements = rows(((Map<?, ?>) entry).get("requirements"));
                    if (requirements.isEmpty()) {
                        out.add(Map.of("alternative", alternative, "values", List.of()));
                    }
                    for (final Object requirement : requirements) {
                        final Map<?, ?> row = (Map<?, ?>) requirement;
                        final List<Object> values = new ArrayList<>();
                        values.add(Map.of("value", String.valueOf(row.get("scheme"))));
                        values.addAll(rows(row.get("scopes")));
                        out.add(Map.of("alternative", alternative, "values", values));
                    }
                    alternative++;
                }
            }
            return out;
        }

        /** The literal that ends an event stream, for a stream of server-sent events. */
        public List<String> terminators() {
            return OptionalBlock.of(!call().callStreamsSse() ? null
                    : sseTerminator.isEmpty() ? "null" : "\"" + sseTerminator + "\"");
        }

        private DecidedOperationView call() {
            return Objects.requireNonNull((DecidedOperationView) op.vendorExtensions.get("decided"));
        }

        private Map<?, ?> decorators() {
            return Objects.requireNonNull((Map<?, ?>) op.vendorExtensions.get("op"));
        }

        private static String separator(List<?> before) {
            return before.isEmpty() ? "" : ", ";
        }

        private static Map<String, Object> declared(
                DecidedOperationView.Argument arg, boolean withDefault, String separator) {
            final boolean optional = Boolean.TRUE.equals(arg.get("nullable"));
            final Object type = arg.get("dataType");
            return Map.of("separator", separator,
                    "type", type == null ? "" : String.valueOf(type),
                    "name", String.valueOf(arg.get("paramName")),
                    "nullMark", optional ? "?" : "",
                    "defaultText", optional && withDefault ? " = null" : "");
        }

        /** The parameters of the method, as the caller passes them. */
        public List<Map<String, Object>> arguments() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final DecidedOperationView.Argument arg : call().callSignature()) {
                out.add(declared(arg, !arg.argBody() || !call().callOptionsRequired(), separator(out)));
            }
            return out;
        }

        /** The parameters of the method that describes the call, none of them with a default. */
        public String callParameters() {
            final List<String> out = new ArrayList<>();
            for (final DecidedOperationView.Argument arg : call().callSignature()) {
                final Map<String, Object> row = declared(arg, false, "");
                out.add(String.valueOf(row.get("type")) + row.get("nullMark") + " " + row.get("name"));
            }
            return String.join(", ", out);
        }

        /** The parameters of the private page method, none of them with a default. */
        public List<Map<String, Object>> pageArguments() {
            final List<Map<String, Object>> out = new ArrayList<>();
            call().callSignature().forEach(arg -> out.add(declared(arg, false, "")));
            return out;
        }

        /** The parameters of the paginator method; an optional body has no default. */
        public List<Map<String, Object>> paginatorArguments() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final DecidedOperationView.Argument arg : call().callSignature()) {
                out.add(declared(arg, !arg.argBody(), separator(out)));
            }
            return out;
        }

        /** The parameters of an example method, without the server selector. */
        public List<Map<String, Object>> exampleArguments() {
            final List<Map<String, Object>> out = new ArrayList<>();
            call().callSignatureNoServer().forEach(arg -> out.add(declared(arg, false, "")));
            return out;
        }


        /**
         * The arguments forwarded to another method: each by name, and the Options object marked,
         * since a page request replaces it with the one at the cursor.
         */
        public List<Map<String, Object>> forwardedArguments() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final DecidedOperationView.Argument arg : call().callSignature()) {
                final String name = String.valueOf(arg.get("paramName"));
                out.add(Map.of("separator", separator(out), "name", name,
                        "text", arg.argOptions() ? "pageOptions.WithCursor(pageCursor, firstPage)" : name));
            }
            return out;
        }

        /** One row per error response the operation declares, as its documentation names it. */
        public List<Map<String, Object>> errorDocs() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final Object entry : rows(call().callErrorResponses())) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                final boolean schema = Boolean.TRUE.equals(row.get("hasSchema"));
                out.add(Map.of(
                        "cref", String.valueOf(row.get(schema ? "schemaClassName" : "statusClassName")),
                        "status", String.valueOf(row.get("status")),
                        "schemas", OptionalBlock.of(schema ? String.valueOf(row.get("schemaName")) : null)));
            }
            return out;
        }

        /** The type argument of the {@code Task}, when the operation returns a body. */
        @javax.annotation.Nullable
        public String taskResults() {
            return call().callReturns() ? op.returnType : null;
        }

        /** The type arguments printed after the {@code Task} name: the result in brackets, or none. */
        public String taskArguments() {
            final String result = taskResults();
            return result == null ? "" : "<" + result + ">";
        }

        /** The kind of stream a summary names: server-sent events, JSON Lines items, or nothing. */
        public String streamKindText() {
            final DecidedOperationView view = call();
            return (view.callStreamsSse() ? "server-sent events" : "")
                    + (view.callStreamsJsonLines() ? "JSON Lines items" : "");
        }

        /** The summary of the method that returns the HTTP result, or the summary of the operation for a stream. */
        public List<CSharpXmlText> plainSummaryTexts() {
            return List.of(CSharpXmlText.of(call().callStreamOnly() ? op.summary
                    : OperationProse.withHttpInfo(op.summary, op.operationId)));
        }

        /**
         * The suffix of the summary of a method that returns the HTTP result, not a stream.
         *
         * @deprecated The summary is worded by {@code OperationProse} (D1065).
         */
        @Deprecated
        public String httpInfoSummarySuffix() {
            return call().callStreamOnly() ? "" : " (with HTTP info)";
        }

        /** The sentence that describes the return value of a method, as its documentation names it. */
        public String returnsDoc() {
            return call().callStreamOnly()
                    ? "The open stream; dispose it (<c>await using</c>) when you stop early."
                    : "ApiResult containing the response data, status code, raw body, and headers.";
        }

        /** The type a plain method returns inside its task: the stream's type, or the result envelope. */
        public String plainReturnType() {
            return call().callStreamOnly()
                    ? op.returnType
                    : "ApiResult<" + call().callReturnOrObject() + ">";
        }

        /** The name of the plain method of the operation: the stream method, or the method that returns the result. */
        public String plainMethodName() {
            return call().callStreamOnly() ? streamAsyncName() : httpInfoName();
        }

        /** The name of the method that returns the result with its status code, headers and body. */
        public String httpInfoName() {
            return Objects.toString(decorators().get("httpInfoName"), "");
        }

        /** The name of the method that returns the body: the operation id and the Async suffix. */
        public String asyncName() {
            return op.operationId + "Async";
        }

        /** The name of the method that streams the operation. C# names are never snake case, so no underscore rule applies. */
        public String streamAsyncName() {
            return op.operationId + "StreamAsync";
        }

        /** The name of the method that pages through the operation, with the Async suffix. */
        public String pagesAsyncName() {
            return op.operationId + "PagesAsync";
        }

        /** The stream options parameter of a plain method that streams, with its separator. */
        public String streamOptionsParam() {
            return call().callStreamOnly() ? "StreamOptions? streamOptions = null, " : "";
        }

        /** The request content-type parameter of a method, with its separator, when the caller chooses it. */
        public String contentTypeParam() {
            return call().callSelectsContentType() ? ", string? requestContentType = null" : "";
        }

        /** The request content type passed on to the call, with its separator, when the caller chooses it. */
        public String contentTypeArg() {
            return call().callSelectsContentType() ? ", requestContentType" : "";
        }

        /** The separator between the last parameter and the cancellation token, when a parameter precedes it. */
        public String cancellationLead() {
            return call().callCommaBeforeCancellation() ? ", " : "";
        }

        /**
         * The call that runs the transport of the operation, with the type its response decodes to:
         * the binary stream, the server-sent events, the JSON Lines, or the result envelope.
         */
        public String invokeHead() {
            final DecidedOperationView view = call();
            if (view.callStreamsBinary()) {
                return "InvokeForStreamAsync(";
            }
            if (view.callStreamsSse()) {
                return "InvokeForSseAsync<" + streamItem() + ">(";
            }
            if (view.callStreamsJsonLines()) {
                return "InvokeForJsonLinesAsync<" + streamItem() + ">(";
            }
            return view.callStreamsAny()
                    ? ""
                    : "InvokeForResultAsync<" + view.callReturnOrObject() + ">(";
        }

        /** The named arguments that follow the decoder of a stream, one per item, in call order. */
        public List<String> streamArguments() {
            final List<String> out = new ArrayList<>();
            for (final String terminator : terminators()) {
                out.add("terminator: " + terminator);
            }
            if (textStreams()) {
                out.add("text: true");
            }
            if (call().callStreamOnly()) {
                out.add("streamOptions: streamOptions");
            }
            if (recordSeparatedStreams()) {
                out.add("recordSeparated: true");
            }
            return out;
        }

        /**
         * The value of the rawQuery argument: the query of the page when it follows a URL, the query of the options otherwise.
         *
         * @deprecated no template reads it: the raw query is part of the call that {@link #callMethodName()} describes
         */
        @Deprecated
        @SuppressWarnings("InlineMeSuggester")
        public String rawQueryValue() {
            return (urlPagedMethods() ? "pageUrl == null ? options?.RawQuery : null" : "")
                    + (plainMethods() ? "options?.RawQuery" : "");
        }

        /** The value of the maxRetries argument: the count of the options, or 0 when the document turns retries off (D1102). */
        public String maxRetriesValue() {
            return call().callNeverRetries() ? "0" : "options?.MaxRetries";
        }

        /** The name of the private method that checks the arguments of the operation and describes its call. */
        public String callMethodName() {
            return Objects.toString(decorators().get("helperName"), "") + "Call";
        }

        /** The call of {@link #callMethodName()} with the arguments of the method around it. */
        public String describedCall() {
            final List<String> names = new ArrayList<>();
            call().callSignature().forEach(arg -> names.add(String.valueOf(arg.get("paramName"))));
            return callMethodName() + "(" + String.join(", ", names) + contentTypeArg() + ")";
        }

        /** The description a method sends: for a page of a list that follows URLs, the one at the URL of the page. */
        public String sentCall() {
            return urlPagedMethods() ? "FollowPage(" + describedCall() + ", pageUrl)" : describedCall();
        }

        /** The stream settings passed on when a request is built, which only an event stream reads. */
        public String builtStreamOptions() {
            return call().callStreamOnly() ? "streamOptions" : "null";
        }

        /** The body argument of the transport call: the form body, the body as it is, its ordered parts, or null. */
        public String bodyArgument() {
            return (formBlocks() ? "formBody" : "") + String.join("", bodyNames())
                    + String.join("", orderedNames()) + (noBodies() ? "null" : "");
        }

        /** The accept argument: the accept list of the operation, then an empty array when it declares no response type. */
        public String acceptsArgument() {
            return (acceptLists() == null ? "" : String.valueOf(decorators().get("helperName")) + "Accepts")
                    + (noAccepts() ? "[]" : "");
        }

        /** The content type argument: the one the caller chooses, or the one the operation fixes. */
        public String contentTypeArgument() {
            final StringBuilder out = new StringBuilder(
                    call().callSelectsContentType() ? "effectiveRequestContentType" : "");
            for (final String type : fixedContentTypes()) {
                out.append('"').append(type).append('"');
            }
            return out.toString();
        }

        /** The credential argument of the transport call. */
        public String authArgument() {
            final StringBuilder out = new StringBuilder();
            for (final Map<String, Object> requirement : requirementAuths()) {
                out.append("ResolveRequirementAuth(").append(scopedCallsText());
                for (final Object alternative : rows(requirement.get("alternatives"))) {
                    final Map<?, ?> row = (Map<?, ?>) alternative;
                    out.append(row.get("separator")).append("new List<string> { ")
                            .append(row.get("ids")).append(" }");
                }
                out.append(')');
            }
            for (final String names : schemeAuths()) {
                out.append("ResolveSchemeAuth(").append(scopedCallsText()).append(names).append(')');
            }
            if (anonymousAuths()) {
                out.append("NoAuth.Instance");
            }
            if (nullAuths()) {
                out.append("null");
            }
            return out.toString();
        }

        /** The member that marks a binary body, as one line, or none. */
        public List<String> rawBodyArguments() {
            return OptionalBlock.of(rawBodies() ? "RawBody = true," : null);
        }

        /** The scopes each scheme of the operation requests a token for, as the dictionaries of its calls. */
        private String scopedCallsText() {
            final StringBuilder out = new StringBuilder();
            for (final Object requested : rows(decorators().get("scopedCalls"))) {
                out.append("new Dictionary<string, string[]> { ");
                for (final Object item : rows(((Map<?, ?>) requested).get("schemes"))) {
                    final Map<?, ?> scheme = (Map<?, ?>) item;
                    out.append("[\"").append(scheme.get("schemeLiteral")).append("\"] = [");
                    for (final Object scope : rows(scheme.get("scopes"))) {
                        final Map<?, ?> entry = (Map<?, ?>) scope;
                        out.append('"').append(entry.get("literal")).append('"')
                                .append(entry.get("separator"));
                    }
                    out.append(']').append(scheme.get("separator"));
                }
                out.append(" }, ");
            }
            return out.toString();
        }

        private String streamItem() {
            return Objects.toString(decorators().get("streamItem"), "");
        }

        /** The values of this view by name, as blocks of one item or none. */
        public java.util.Map<String, List<Object>> opt() {
            return io.github.mridang.codegen.generators.DecidedFlags.value(this);
        }

        private boolean hasOptions() {
            return call().callSignature().stream().anyMatch(DecidedOperationView.Argument::argOptions);
        }

        private boolean hasFields() {
            return !op.queryParams.isEmpty() || !op.headerParams.isEmpty()
                    || !op.formParams.isEmpty() || !op.cookieParams.isEmpty();
        }

        /** The parameter line of an Options parameter that carries the parameters, as one line, or none. */
        public List<String> fieldOptionsDocLines() {
            return OptionalBlock.of(hasOptions() && hasFields()
                    ? "/// <param name=\"options\">" + OperationProse.options(true) + "</param>" : null);
        }

        /** The parameter line of an Options parameter that carries only per-call settings, or none. */
        public List<String> settingsOptionsDocLines() {
            return OptionalBlock.of(hasOptions() && !hasFields()
                    ? "/// <param name=\"options\">" + OperationProse.options(false) + "</param>"
                    : null);
        }

        /** The documentation of the content-type selector, holding the declared types. */
        @javax.annotation.Nullable
        public String selectorDocs() {
            return call().callSelectsContentType() ? mediaTypes(op.consumes, "") : null;
        }

        private static String mediaTypes(@Nullable List<Map<String, String>> types, String quote) {
            final List<String> out = new ArrayList<>();
            if (types != null) {
                types.forEach(type -> out.add(quote + type.get("mediaType") + quote));
            }
            return String.join(", ", out);
        }

        /** The declared request content types as quoted string literals. */
        public String declaredContentTypes() {
            return mediaTypes(op.consumes, "\"");
        }





        /** The name of the body argument of an operation that sends a body as it is. */
        public List<String> bodyNames() {
            return OptionalBlock.of(!op.getHasFormParams() && op.bodyParam != null
                    && !PositionalParts.isOrdered(op.bodyParam) ? op.bodyParam.paramName : null);
        }

        /** The argument of an ordered multipart body (D287): its name with the Ordered suffix. */
        public List<String> orderedNames() {
            return PositionalParts.isOrdered(op.bodyParam)
                    ? List.of(op.bodyParam.paramName + "Ordered") : List.of();
        }

        /**
         * The ordered multipart body for the prelude (D287): its argument name, the C# expression of each leading
         * position's encoding (with the separator before it) and of the later positions'. Empty when none.
         */
        public List<Map<String, Object>> orderedTable() {
            if (!PositionalParts.isOrdered(op.bodyParam)) {
                return List.of();
            }
            return List.of(io.github.mridang.codegen.generators.operation.PositionalParts.orderedRow(op.bodyParam,
                    described -> partEncodingExpression(described), "", "null"));
        }

        /** The ValueSerializer.PartEncodingOf call of one described part encoding, with its literals escaped. */
        private static String partEncodingExpression(Map<String, Object> described) {
            final Object contentType = described.get("contentType");
            final String type = contentType == null ? "null"
                    : "\"" + CSharpModelDescriptor.DESCRIPTOR.stringBody(contentType.toString()) + "\"";
            final List<String> pairs = new ArrayList<>();
            if (described.get("headers") instanceof List) {
                for (Object row : (List<?>) described.get("headers")) {
                    final Map<?, ?> header = (Map<?, ?>) row;
                    pairs.add("(\"" + CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("name"))) + "\", \""
                            + CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(header.get("value"))) + "\")");
                }
            }
            final String nested = described.get(PositionalParts.NESTED) == null ? ""
                    : ", " + nestedExpression(described.get(PositionalParts.NESTED));
            return "ValueSerializer.PartEncodingOf(" + type + ", [" + String.join(", ", pairs) + "]" + nested + ")";
        }

        /**
         * The C# expression of a described nested encoding (#69): its named parts, its leading and later positions.
         *
         * @param nested the described nested encoding, or null
         * @return the {@code ValueSerializer.NestedEncodingOf} call, or {@code "null"}
         */
        public static String nestedExpression(@Nullable final Object nested) {
            if (!(nested instanceof Map)) {
                return "null";
            }
            final Map<?, ?> described = (Map<?, ?>) nested;
            final List<String> named = new ArrayList<>();
            if (described.get(PositionalParts.NESTED_NAMED) instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) described.get(PositionalParts.NESTED_NAMED)).entrySet()) {
                    named.add("[\"" + CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.getKey())) + "\"] = "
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
            final String dictionary = named.isEmpty()
                    ? "new Dictionary<string, ValueSerializer.PartEncoding>()"
                    : "new Dictionary<string, ValueSerializer.PartEncoding> { " + String.join(", ", named) + " }";
            return "ValueSerializer.NestedEncodingOf(" + dictionary + ", [" + String.join(", ", prefix) + "], "
                    + (item == null ? "null" : partEncodingExpression(asStringMap(item))) + ")";
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> asStringMap(@Nullable final Object value) {
            return value instanceof Map ? (Map<String, Object>) value : Map.of();
        }

        /** The body argument of an operation that sends nothing. */
        public boolean noBodies() {
            return !op.getHasFormParams() && op.bodyParam == null;
        }

        /** The accept argument of an operation that declares no response types. */
        public boolean noAccepts() {
            return op.produces == null || op.produces.isEmpty();
        }

        /** The request content type of an operation that offers no choice of one. */
        public List<String> fixedContentTypes() {
            return call().callSelectsContentType()
                    ? List.of() : List.of(String.valueOf(decorators().get("effectiveConsumes")));
        }

        /** The argument line that carries the response type, as one line, or none. */
        public List<String> typedResultLines() {
            return OptionalBlock.of(!call().callStreamsAny() && call().callReturns()
                    ? "typeof(" + op.returnType + ")," : null);
        }

        /** The argument line of a whole response that has no body type, as one line, or none. */
        public List<String> untypedResultLines() {
            return OptionalBlock.of(!call().callStreamsAny() && !call().callReturns() ? "null," : null);
        }

        private boolean combines() {
            return call().callNamesSchemes() && call().callCombinesSchemes();
        }

        /** The credential of an operation whose security combines schemes, with each alternative. */
        public List<Map<String, Object>> requirementAuths() {
            if (!combines()) {
                return List.of();
            }
            final List<Map<String, String>> alternatives = new ArrayList<>();
            for (final Object alternative : rows(call().callSecurityAlternatives())) {
                final List<String> ids = new ArrayList<>();
                for (final Object scheme : rows(((Map<?, ?>) alternative).get("schemeIds"))) {
                    ids.add("\"" + ((Map<?, ?>) scheme).get("schemeId") + "\"");
                }
                alternatives.add(Map.of(
                        "separator", alternatives.isEmpty() ? "" : ", ", "ids", String.join(", ", ids)));
            }
            return List.of(Map.of("alternatives", alternatives));
        }

        /** The names of the schemes of an operation that takes the first credential it finds. */
        public List<String> schemeAuths() {
            if (!call().callNamesSchemes() || combines()) {
                return List.of();
            }
            final List<String> names = new ArrayList<>();
            for (final Object scheme : rows(call().callSchemeOrder())) {
                names.add("\"" + ((Map<?, ?>) scheme).get("schemeId") + "\"");
            }
            return List.of(String.join(", ", names));
        }

        /** The credential of an operation that is declared anonymous. */
        public boolean anonymousAuths() {
            return !call().callNamesSchemes() && call().callAnonymous();
        }

        /** The credential of an operation that declares nothing about security. */
        public boolean nullAuths() {
            return !call().callNamesSchemes() && !call().callAnonymous();
        }

        /** The argument of a binary request body, which is sent as it is. */
        public boolean rawBodies() {
            return !op.getHasFormParams() && op.bodyParam != null && op.bodyParam.isBinary;
        }

        /** The argument of a stream whose items are text. */
        public boolean textStreams() {
            return call().callStreamOnly() && !call().callStreamTyped();
        }

        /** The argument of a stream whose records are separated by the record separator. */
        public boolean recordSeparatedStreams() {
            return call().callStreamOnly() && call().callStreamRecordSeparated();
        }

        @Nullable
        private Object paging(String key) {
            final Object paged = decorators().get("pagination");
            return paged instanceof Map ? ((Map<?, ?>) paged).get(key) : null;
        }

        /** The method and the arguments of a list that follows a URL. */
        public boolean urlPagedMethods() {
            return Boolean.TRUE.equals(paging("isUrlPaged"));
        }

        /** The method and the arguments of an operation that follows no URL. */
        public boolean plainMethods() {
            return !Boolean.TRUE.equals(paging("isUrlPaged"));
        }

        /** The type of the Options object, nothing without one. */
        public String optionsType() {
            for (final DecidedOperationView.Argument arg : call().callSignature()) {
                if (arg.argOptions()) {
                    return String.valueOf(arg.get("dataType"));
                }
            }
            return "";
        }

        /** The remarks of the operation, when it has notes. */
        public List<CSharpXmlText> noteTexts() {
            return CSharpXmlText.ifPresent(op.notes);
        }

        /** The flags of the shared views this view reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(call(), this);
        }

        /** The opening tag of the remarks about the responses, as one line, when there is any. */
        public List<String> responseRemarksOpenLines() {
            return OptionalBlock.of(hasResponseRemarks() ? "/// <remarks>" : null);
        }

        /** The closing tag of the remarks about the responses, as one line, when there is any. */
        public List<String> responseRemarksCloseLines() {
            return OptionalBlock.of(hasResponseRemarks() ? "/// </remarks>" : null);
        }

        private boolean hasResponseRemarks() {
            return !rows(call().callResponseSummaries()).isEmpty();
        }

        /** The summary of the operation's scopes as a line of documentation, when the operation has one. */
        public List<String> scopeNoteLines() {
            return OptionalBlock.of(OptionalBlock.isSet(call().callScopeSummary()) ? decoText("scopesNote") : null);
        }

        private String decoText(String key) {
            return Objects.toString(decorators().get(key), "");
        }

        /** The return documentation of an operation that returns a value, as one line, or none. */
        public List<String> returnsLines() {
            return OptionalBlock.of(call().callReturns() ? "/// <returns><![CDATA[" + op.returnType + "]]></returns>" : null);
        }

        /** Whether the operation returns no value, so its method only awaits the call. */
        public boolean voidCall() {
            return !call().callReturns();
        }

        /** Whether the operation returns its body decoded, rather than a binary stream. */
        public boolean decodedBodyCall() {
            return !call().callStreamsBinary();
        }

        /** The guard of a request whose media type is not a media range, as one line, or none. */
        public List<String> exactContentTypeLines() {
            return OptionalBlock.of(!call().callMediaRanges()
                    ? "if (System.Array.IndexOf(declaredContentTypes, requestContentType) < 0)" : null);
        }

        /** The descriptions of the responses, as documentation text. */
        public List<CSharpXmlText> responseSummaryTexts() {
            final List<CSharpXmlText> out = new ArrayList<>();
            rows(call().callResponseSummaries()).forEach(text -> out.add(CSharpXmlText.of(text)));
            return out;
        }

        /** The request body parameter, as a list of one item when the operation takes one, or none. */
        public List<CodegenParameter> bodyParamList() {
            return OptionalBlock.of(op.bodyParam);
        }

        /** What an operation with servers of its own adds for the server argument. */
        public boolean serverSelectors() {
            return op.servers != null && !op.servers.isEmpty();
        }

        /** The parameter line of the server override, as one line, when the operation has servers of its own. */
        public List<String> serverSelectorDocLines() {
            return OptionalBlock.of(serverSelectors()
                    ? "/// <param name=\"server\">" + OperationProse.server("<c>null</c>") + "</param>" : null);
        }

        /** The empty comment line before the examples, as one line, when there is any. */
        public List<String> exampleMarkerLines() {
            return OptionalBlock.of(!rows(call().callExamples()).isEmpty() ? "///" : null);
        }

        /** The declared examples of the operation, as documentation text. */
        public List<Map<String, Object>> examples() {
            final List<Map<String, Object>> out = new ArrayList<>();
            for (final Object entry : rows(call().callExamples())) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                out.add(Map.of(
                        "exampleHeadings", List.of(CSharpXmlText.of(row.get("heading"), row.get("summary"))),
                        "descriptions", Boolean.TRUE.equals(row.get("hasDescription"))
                                ? List.of(CSharpXmlText.of(row.get("description"))) : List.of(),
                        "exampleValues", List.of(CSharpXmlText.of(row.get("value")))));
            }
            return out;
        }

        /** The empty comment line before the exposed extensions, as one line, when there is any. */
        public List<String> extensionMarkerLines() {
            return OptionalBlock.of(!rows(call().callExposedExtensions()).isEmpty() ? "///" : null);
        }

        /** The exposed extensions of the operation, as documentation text. */
        public List<CSharpXmlText> extensionTexts() {
            final List<CSharpXmlText> out = new ArrayList<>();
            for (final Object entry : rows(call().callExposedExtensions())) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                out.add(CSharpXmlText.of(row.get("name"), row.get("value")));
            }
            return out;
        }

        /** The link to the external documentation of the operation, when it declares one. */
        public List<Map<String, Object>> externalLinks() {
            return op.externalDocs == null ? List.of()
                    : List.of(externalLink(op.externalDocs.getUrl(), op.externalDocs.getDescription()));
        }




        /** The quoted response types the operation accepts, joined, when it declares any. */
        @javax.annotation.Nullable
        public String acceptLists() {
            return op.produces == null || op.produces.isEmpty()
                    ? null : mediaTypes(op.produces, "\"");
        }

        /** The quoted prefixes of the media ranges the operation accepts, joined, when it has any. */
        public List<String> mediaRangeLists() {
            if (!call().callMediaRanges()) {
                return List.of();
            }
            final List<String> out = new ArrayList<>();
            for (final Object row : rows(call().callMediaRangePrefixes())) {
                out.add("\"" + ((Map<?, ?>) row).get("prefix") + "\"");
            }
            return List.of(String.join(", ", out));
        }




        /** What an operation with cookie parameters adds. */
        public boolean cookieBlocks() {
            return !op.cookieParams.isEmpty();
        }

        /** What an operation with form fields adds. */
        public boolean formBlocks() {
            return !op.formParams.isEmpty();
        }


        private boolean pages(String style) {
            final Object paged = call().callPagination();
            return paged instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) paged).get(style));
        }

        /** The marker of a deprecated operation. */
        public boolean deprecations() {
            return call().callDeprecated();
        }

        /** The attribute of a deprecated operation, as one line, or none. */
        public List<String> deprecationLines() {
            return OptionalBlock.of(deprecations() ? "[Obsolete(\"" + call().opDeprecationLiteral() + "\")]" : null);
        }

        /** The names of the methods an operation adds to its API interface, one for each line the test lists. */
        public List<String> listedMethodNames() {
            final List<String> names = new ArrayList<>(
                    call().callStreamOnly() ? List.of(streamAsyncName()) : List.of(asyncName(), httpInfoName()));
            names.add(Objects.toString(decorators().get("asRequestName"), ""));
            if (OptionalBlock.isSet(decorators().get("hasStreamingResponse"))) {
                names.add(Objects.toString(decorators().get("streamingResponseName"), ""));
            }
            return names;
        }

        /** Whether the operation is a call that is not a stream only, which the method names keep apart. */
        public boolean bufferedCall() {
            return !call().callStreamOnly();
        }

        /** The parameter line of the stream settings, for a stream only operation, as one line, or none. */
        public List<String> streamOptionsDocLines() {
            return OptionalBlock.of(call().callStreamOnly()
                    ? "/// <param name=\"streamOptions\">The stream settings (idle timeout, reconnects, last event id,"
                            + " size limit), or null for the defaults.</param>"
                    : null);
        }






        /** The text of a list that pages by token. */
        public boolean tokenPages() {
            return pages("isToken");
        }

        /** The text of a list that pages by the id of an item. */
        public boolean idPages() {
            return pages("isId");
        }

        /** The text of a list that pages by offset. */
        public boolean offsetPages() {
            return pages("isOffset");
        }

        /** The text of a list that pages by page number. */
        public boolean numberedPages() {
            return pages("isPage");
        }

        /** The text of a list that follows the Link header. */
        public boolean linkPages() {
            return pages("isLink");
        }

        /** The text of a list that follows a URL in the body. */
        public boolean nextUrlPages() {
            return pages("isBody");
        }

        /** The parameter line of the Options object of a list, as one line, when the method takes one. */
        public List<String> optionsArgumentLines() {
            return OptionalBlock.of(call().callSignature().stream().anyMatch(DecidedOperationView.Argument::argOptions)
                    ? "/// <param name=\"options\">" + call().opPageOptionsDoc() + "</param>"
                    : null);
        }

        /** The null check of the Options object of a list, as one line, when the operation requires it. */
        public List<String> optionNullGuardLines() {
            return OptionalBlock.of(call().callOptionsRequired() ? "ArgumentNullException.ThrowIfNull(options);" : null);
        }



        /** The Options object of the first page, as one line, for a list that sends a cursor in it, or none. */
        public List<String> cursorPageOptionLines() {
            return OptionalBlock.of(!Boolean.TRUE.equals(paging("isUrlPaged"))
                    ? optionsType() + " pageOptions = options"
                            + (call().callOptionsRequired() ? "" : " ?? new " + optionsType() + "()") + ";"
                    : null);
        }

        /** The text for a list whose pages say whether more follow. */
        public boolean hasMoreFlags() {
            return Boolean.TRUE.equals(paging("hasHasMore"));
        }

        /** The member access to the items of a page, as the name of the property after the page, or none. */
        public String itemsMemberAccess() {
            return !Boolean.TRUE.equals(paging("itemsFromBody"))
                    ? "." + Objects.toString(paging("itemsPropertyName"), "") : "";
        }

        /** The conversion of a next URL that is declared as a Uri. */
        public boolean uriNextUrls() {
            return Boolean.TRUE.equals(paging("nextUrlIsUri"));
        }

        /** The text of the next URL's conversion to a string, when it is declared as a Uri, or nothing. */
        public String nextUrlSuffix() {
            return uriNextUrls() ? "?.ToString()" : "";
        }

        /** The has_more clause that ends the documentation of a list whose pages say whether more follow, or nothing. */
        public String listEndText() {
            return hasMoreFlags() ? " or when its has_more flag is false" : "";
        }

        /** The predicate that tells whether a page has more, or null for a list whose pages do not say. */
        public String hasMoreArgument() {
            if (!hasMoreFlags()) {
                return "null";
            }
            final Object property = paging("hasMorePropertyName");
            return "page => page." + (property == null ? "" : property) + " != false";
        }

        /** The summary as documentation text. */
        public List<CSharpXmlText> summaryTexts() {
            return List.of(CSharpXmlText.of(op.summary));
        }
    }

    /**
     * The C# text of one operation parameter that depends on what was decided about it. Everything
     * is read when a template asks for it, after the shared passes have completed the parameter.
     */
    public static final class ParameterText {
        private final CodegenParameter p;

        ParameterText(CodegenParameter p) {
            this.p = p;
        }

        /** The description as documentation text. */
        public List<CSharpXmlText> descriptionTexts() {
            return List.of(CSharpXmlText.of(p.description));
        }

        /** The marker of a deprecated parameter. */
        public boolean deprecations() {
            return p.isDeprecated;
        }

        /** The text a deprecated parameter adds to its documentation, or none. */
        public String deprecatedSuffix() {
            return OperationProse.parameterNote(p);
        }

        /** The check that reports a null Options object through this field, as one line, or none. */
        public List<String> nullOptionChecks() {
            return OptionalBlock.of(p.required
                    ? "RequireOption(null, nameof(options) + \"." + pascal() + "\", \"" + missingMessage() + "\");"
                    : null);
        }

        private String pascal() {
            return text("pascalName");
        }

        private String text(String key) {
            return Objects.toString(p.vendorExtensions.get(key), "");
        }

        private String missingMessage() {
            return text("missingMessage");
        }

        /** The flags of this view and the shared views it reads, by name, printed when they are set. */
        public java.util.Map<String, List<Boolean>> when() {
            return io.github.mridang.codegen.generators.DecidedFlags.when(this);
        }

        private boolean nullableQuery() {
            return p.isQueryParam && decided().queryRequiredNullable();
        }

        /** The check that this field of the Options object is set, as one line, or none. */
        public List<String> requiredCheck() {
            return OptionalBlock.of(p.required && !nullableQuery()
                    ? "RequireOption(options." + pascal() + ", nameof(options) + \".\" + nameof(options."
                            + pascal() + "), \"" + missingMessage() + "\");"
                    : null);
        }

        /** The check that a required query value that may be null is not the empty text. */
        public boolean emptyNullableChecks() {
            return p.required && flagged("guardsEmpty") && nullableQuery();
        }

        /** The check that a required value is not the empty text. */
        public boolean emptyTextChecks() {
            return p.required && flagged("guardsEmpty") && !nullableQuery();
        }

        private boolean flagged(String key) {
            return OptionalBlock.isSet(p.vendorExtensions.get(key));
        }

        /** The null check of a path parameter of a reference type. */
        public boolean nullGuards() {
            return flagged("guardsNull");
        }

        /** The empty-text check of a path parameter. */
        public boolean emptyGuards() {
            return flagged("guardsEmpty");
        }

        /** The examples of the parameter, as documentation text. */
        public List<CSharpXmlText> exampleTexts() {
            final List<CSharpXmlText> out = new ArrayList<>();
            final Object declared = p.vendorExtensions.get("pluralExamples");
            if (declared instanceof List) {
                for (final Object entry : (List<?>) declared) {
                    final Map<?, ?> row = (Map<?, ?>) entry;
                    out.add(CSharpXmlText.of(DocExamples.label(row), row.get("value")));
                }
            }
            return out;
        }

        /** The serialisation style of the parameter, as text. */
        public String styleText() {
            return String.valueOf(p.style);
        }

        /** The null guard of a path parameter of a reference type, as one line, or none. */
        public List<String> nullGuardLines() {
            return OptionalBlock.of(nullGuards()
                    ? "ArgumentNullException.ThrowIfNull(" + p.paramName + ", nameof(" + p.paramName + "));" : null);
        }

        /** The path value written as the JSON of its content, as one line, or none. */
        public List<String> jsonContentLines() {
            return OptionalBlock.of(jsonContents() ? "SerializeContentParameter(" + p.paramName + ", \"path\")," : null);
        }

        /** The path value written by the value serializer alone, as one line, or none. */
        public List<String> styledPathLines() {
            return OptionalBlock.of(styledPaths()
                    ? "(string)ValueSerializer.SerializeStyled(" + text("pathNameExpression") + ", " + p.paramName
                            + ", \"path\", \"" + decided().schemaTag() + "\", null, \"" + styleText() + "\", "
                            + p.isExplode + ")!," : null);
        }








        /** The constructor that opens an encoded form part, with its parenthesis, or nothing. */
        public String partOpen() {
            return decided().partEncoded() ? "new ValueSerializer.EncodedPart(" : "";
        }

        /** A form field that is always sent. */
        public boolean requiredFields() {
            return p.required;
        }

        /** A form field that is sent when it is set. */
        public boolean optionalFields() {
            return !p.required;
        }

        private DecidedParameter decided() {
            return Objects.requireNonNull((DecidedParameter) p.vendorExtensions.get("decided"));
        }

        /** The collection format argument of the value serializer. */
        public String collectionFormatArgument() {
            return OptionalBlock.isSet(decided().paramCollectionFormat()) ? "\"" + p.collectionFormat + "\"" : "null";
        }

        /** Whether reserved characters are kept, as a C# literal. */
        public String allowReservedLiteral() {
            return String.valueOf(decided().allowReserved());
        }

        private boolean contentJson() {
            return Boolean.TRUE.equals(p.vendorExtensions.get("contentJson"));
        }

        /** A value written as the JSON of its content type. */
        public boolean jsonContents() {
            return contentJson();
        }

        /** A header or cookie value written by the value serializer. */
        public boolean styledValues() {
            return !contentJson();
        }

        /** A path value that keeps reserved characters. */
        public boolean reservedPaths() {
            return !contentJson() && decided().pathAllowReserved();
        }

        /** A path value written by the value serializer alone. */
        public boolean styledPaths() {
            return !contentJson() && !decided().pathAllowReserved();
        }


        /** Whether a form field keeps reserved characters, as a C# literal. */
        public String formReservedLiteral() {
            return String.valueOf(OptionalBlock.isSet(decided().formAllowReserved()));
        }

        /** Whether a cookie parameter is written plainly, without the cookie style. */
        public boolean plainCookie() {
            return !decided().cookieStyle();
        }

        /** The value a form field writes, as one expression: styled, kept reserved, or taken as it is. */
        public String formValue() {
            final String field = "options." + pascal();
            if (OptionalBlock.isSet(decided().formStyled())) {
                return "ValueSerializer.MaybeAllowReserved(ValueSerializer.SerializeStyled(\""
                        + text("wireLiteral") + "\", " + field + ", \"query\", \"" + decided().schemaTag()
                        + "\", null, \"" + styleText() + "\", " + p.isExplode + "), "
                        + formReservedLiteral() + ")!";
            }
            return OptionalBlock.isSet(decided().formAllowReserved())
                    ? "new ValueSerializer.AllowReservedValue(" + field + ")"
                    : field;
        }


        /** The content type and headers of a multipart part that declares any. */
        public List<Map<String, Object>> partTails() {
            if (!OptionalBlock.isSet(decided().partEncoded())) {
                return List.of();
            }
            final Object contentType = decided().partContentType();
            final String contentTypeExpression = decided().partTypeOption() != null
                    ? partTypeExpression()
                    : OptionalBlock.isSet(contentType)
                            ? "\"" + CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(contentType)) + "\"" : "null";
            return List.of(Map.of(
                    "contentType", contentTypeExpression,
                    "headersExpression", partHeadersExpression(),
                    "nestedLiteral", OperationText.nestedExpression(decided().partNested())));
        }

        /** The content type of a part: the choice the caller made among those the encoding lists, or none (D297). */
        private String partTypeExpression() {
            final StringBuilder allowed = new StringBuilder();
            for (final String type : decided().partChoices()) {
                allowed.append(allowed.length() == 0 ? "" : ", ").append('"')
                        .append(CSharpModelDescriptor.DESCRIPTOR.stringBody(type)).append('"');
            }
            return "ValueSerializer.PartContentType(\"" + CSharpModelDescriptor.DESCRIPTOR.stringBody(p.baseName) + "\", options."
                    + NamingConvention.PASCAL_CASE.apply(java.util.Objects.requireNonNull(decided().partTypeOption()).getterName())
                    + ", [" + allowed + "])";
        }

        /** The headers of a part: those the document fixes, then those the caller supplies (D298). */
        private String partHeadersExpression() {
            final StringBuilder fixed = new StringBuilder("[");
            final Object declared = decided().partHeaders();
            if (declared instanceof List) {
                for (final Object header : (List<?>) declared) {
                    final Map<?, ?> entry = (Map<?, ?>) header;
                    fixed.append(fixed.length() == 1 ? "" : ", ").append("new(\"")
                            .append(CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.get("name")))).append("\", \"")
                            .append(CSharpModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(entry.get("value")))).append("\")");
                }
            }
            fixed.append(']');
            final List<DecidedParameter.PartHeaderOption> supplied = decided().partHeaderOptions();
            if (supplied.isEmpty()) {
                return fixed.toString();
            }
            final StringBuilder out = new StringBuilder("ValueSerializer.PartHeaders(\"")
                    .append(CSharpModelDescriptor.DESCRIPTOR.stringBody(p.baseName)).append("\", ").append(fixed);
            for (final DecidedParameter.PartHeaderOption header : supplied) {
                out.append(", ValueSerializer.PartHeader(\"").append(CSharpModelDescriptor.DESCRIPTOR.stringBody(header.name()))
                        .append("\", options.")
                        .append(NamingConvention.PASCAL_CASE.apply(header.option().getterName())).append(')');
            }
            return out.append(')').toString();
        }
    }

    private static final Set<String> VALUE_TYPES = Set.of("bool", "int", "long", "float", "double", "decimal",
            "System.Guid", "Guid", "System.DateTime", "System.DateTimeOffset", "System.DateOnly",
            "System.TimeOnly", "System.TimeSpan", "DateTime", "DateTimeOffset", "DateOnly", "TimeOnly",
            "TimeSpan");

    /**
     * Decides from the C# type a path parameter is printed as whether it takes a null guard, which
     * only compiles usefully on a reference type.
     */
    static void decideNullGuard(final CodegenParameter p) {
        p.vendorExtensions.put("guardsNull",
                !p.isPrimitiveType && !p.isEnum && !p.isEnumRef && !VALUE_TYPES.contains(p.dataType)
                        // A tuple is a value type too.
                        && !(p.dataType != null && p.dataType.startsWith("(")));
    }

    /**
     * A paged operation returns a {@code Paginator<Item, Cursor?>}: the cursor type argument is the
     * type of the cursor parameter made nullable, and {@code string?} for a URL-driven list, whose
     * pages carry no cursor.
     */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        final String cursor = (paged.urlPaged() ? "string" : paged.cursorType()) + "?";
        view.put("csCursorType", cursor);
        final String requestParamName = paged.requestParamName();
        if (requestParamName != null) {
            view.put("csRequestParamPascal", NamingConvention.PASCAL_CASE.apply(requestParamName));
        }
        view.put("paginatorType", "Paginator<" + paged.itemType() + ", " + cursor + ">");
    }

    @Override
    protected String streamTextType() {
        return "string";
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    static void printStreamReturn(final CodegenOperation op, final Map<String, Object> deco, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            op.returnType = stream.sse()
                    ? "SseStream<" + deco.get("streamItem") + ">"
                    : "JsonLinesStream<" + deco.get("streamItem") + ">";
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
        }
    }

    private void applyPathNameExpressions(@Nullable final List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter param : params) {
            // The wire name is a literal only where it differs from the C# name; an equal
            // literal is rejected in favour of nameof (CA1507).
            param.vendorExtensions.put("pathNameExpression",
                    Objects.equals(param.baseName, param.paramName.replace("@", ""))
                            ? "nameof(" + param.paramName + ")"
                            : "\"" + stringLiteralBody(param.baseName, '"') + "\"");
        }
    }

    /**
     * Sets {@code vendorExtensions.contentJson} on each parameter that is declared with a JSON
     * {@code content} media type instead of a {@code schema}.
     */
    private static void flagJsonContent(@Nullable final List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter param : params) {
            if (isJsonContent(param)) {
                param.vendorExtensions.put("contentJson", true);
            }
        }
    }

    /**
     * Reports whether {@code param} is declared with {@code content} holding a JSON media type
     * ({@code application/json} or any {@code +json} type).
     *
     * @param param the parameter
     * @return true for a JSON content-encoded parameter
     */
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only media type names")
    static boolean isJsonContent(final CodegenParameter param) {
        if (param.getContent() == null) {
            return false;
        }
        for (final String mediaType : param.getContent().keySet()) {
            final String lower = mediaType.toLowerCase(Locale.ROOT);
            final int semicolon = lower.indexOf(';');
            final String bare = (semicolon < 0 ? lower : lower.substring(0, semicolon)).trim();
            if ("application/json".equals(bare) || bare.endsWith("+json")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Names the group interface file with the C# {@code I} prefix ({@code IPetApi.cs}); the group
     * class file keeps the plain name.
     *
     * @param templateName the API template being rendered
     * @param tag the API group
     * @return the output path
     */
    @Override
    public String apiFilename(final String templateName, final String tag) {
        if ("api/api_interface.mustache".equals(templateName)) {
            return apiFileFolder()
                    + java.io.File.separator
                    + "I"
                    + toApiFilename(tag)
                    + apiTemplateFiles().get(templateName);
        }
        return super.apiFilename(templateName, tag);
    }


    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header read as a string is typed string, so a format the parser does not read never gives a
         * property the value cannot be assigned to. */
        return ResponseHeaderDialect.of(
                        ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS,
                        (kind, declared) -> {
                            return switch (kind) {
                                case STRING -> ResponseHeaderDialect.Value.text("string");
                                case DATE_TIME ->
                                        ResponseHeaderDialect.Value.of(
                                                "DateTimeOffset",
                                                ResponseHeaderDialect.Parser.DATE_TIME,
                                                null);
                                default ->
                                        ResponseHeaderDialect.Value.of(
                                                declared, ResponseHeaderDialect.Parser.NONE, null);
                            };
                        })
                .fields((item, list) -> list ? "List<" + item + ">" : item)
                .reads(this::parsedHeader)
                .fieldNames((wireName, varName) -> NamingConvention.PASCAL_CASE.apply(varName));
    }

    /** The expression that parses the text of one header value, or throws the error of its kind. */
    private String parsedHeader(final DecidedResponseHeaders.Header header, final String text) {
        final String invalid = "throw Invalid(\"" + header.wireLiteral() + "\", \"" + header.kind() + "\", " + text + ")";
        if (header.isBoolean()) {
            return text + " switch { \"true\" => true, \"false\" => false, _ => " + invalid + " }";
        }
        if (header.isDateTime()) {
            return packageName + ".ObjectSerializer.ParseDateTimeOrNull(" + text + ") ?? " + invalid;
        }
        final String parsed = "header" + header.index() + "Value";
        return header.itemType() + ".TryParse(" + text + ", System.Globalization.NumberStyles."
                + (header.isNumber() ? "Float" : "AllowLeadingSign")
                + ", System.Globalization.CultureInfo.InvariantCulture, out " + header.itemType() + " " + parsed + ") ? "
                + parsed + " : " + invalid;
    }

    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkOpen", "minLength", "MinLength(")
                .rule("checkOpen", "maxLength", "MaxLength(")
                .rule("checkOpen", "pattern", "Pattern(")
                .rule("checkOpen", "minimum,+integerLimit,+limitBeyondDouble", "Minimum((decimal?) ")
                .rule("checkOpen", "maximum,+integerLimit,+limitBeyondDouble", "Maximum((decimal?) ")
                .rule("checkOpen", "exclusiveMinimum,+integerLimit,+limitBeyondDouble", "ExclusiveMinimum((decimal?) ")
                .rule("checkOpen", "exclusiveMaximum,+integerLimit,+limitBeyondDouble", "ExclusiveMaximum((decimal?) ")
                .rule("checkOpen", "minimum", "Minimum((double?) ")
                .rule("checkOpen", "maximum", "Maximum((double?) ")
                .rule("checkOpen", "exclusiveMinimum", "ExclusiveMinimum((double?) ")
                .rule("checkOpen", "exclusiveMaximum", "ExclusiveMaximum((double?) ")
                .rule("checkOpen", "multipleOf", "MultipleOf((double?) ")
                .rule("checkOpen", "minItems", "MinSize(")
                .rule("checkOpen", "maxItems", "MaxSize(")
                .rule("checkOpen", "minProperties", "MinEntries(")
                .rule("checkOpen", "maxProperties", "MaxEntries(")
                .rule("checkOperand", "pattern", "%{literal}")
                .rule("checkOperand", "minimum,+integerLimit,+limitBeyondDouble", "%{integerLimit}m")
                .rule("checkOperand", "maximum,+integerLimit,+limitBeyondDouble", "%{integerLimit}m")
                .rule("checkOperand", "exclusiveMinimum,+integerLimit,+limitBeyondDouble", "%{integerLimit}m")
                .rule("checkOperand", "exclusiveMaximum,+integerLimit,+limitBeyondDouble", "%{integerLimit}m")
                .rule("checkOperand", "minimum", "%{limitDouble}")
                .rule("checkOperand", "maximum", "%{limitDouble}")
                .rule("checkOperand", "exclusiveMinimum", "%{limitDouble}")
                .rule("checkOperand", "exclusiveMaximum", "%{limitDouble}")
                .rule("checkOperand", "multipleOf", "%{limitDouble}")
                .rule("checkOperand", "", "%{limit}")
                .literal(modelDescriptor()::stringLiteral);
    }


    @Override
    protected io.github.mridang.codegen.generators.PresenceSyntax parameterSyntax() {
        return new io.github.mridang.codegen.generators.PresenceSyntax()
                .options("guard", "", "options != null && ")
                .form("optionPresent", "required", "%{guard}(object?) options.%{ext:pascalName} is not null")
                .form("optionPresent", "optional", "%{guard}options.%{ext:pascalName} is not null");
    }

    @Override
    protected String interfaceName(String className) {
        return "I" + className;
    }

    @Override
    protected ReferenceSyntax referenceSyntax() {
        return new ReferenceSyntax()
                .argument("*", "%{value}")
                .argument("options", "%{name}: %{value}")
                .argument("*?", "")
                .argument("options?", "")
                .argument("body?", "%{name}: null")
                .bodyAfterRequiredOptions()
                .parameter("*", "%{type} %{name}")
                .options("new %{type} { %{fields} }", "%{name} = %{value}")
                .fieldName(parameter -> String.valueOf(parameter.vendorExtensions.get("pascalName")))
                .literals(this::callerText)
                .types(this::callerText);
    }

    /** A name of the SDK or of a namespace every program uses, without the prefix generated code needs. */
    private String callerText(String text) {
        return ReferenceSyntax.outsideStrings(text, plain -> plain.replace("global::" + packageName + ".Models.", "").replace(" {  }", "()").replace("global::System.Net.", "System.Net.")
                .replace("global::System.Globalization.", "System.Globalization.").replace("global::System.", ""));
    }

    @Override
    protected String callerMethodName(String methodName) {
        return methodName + "Async";
    }
}
