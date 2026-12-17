package io.github.mridang.codegen.generators.csharp;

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
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.OptionalBlock;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import org.openapitools.codegen.SupportingFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a C# API client that uses HttpClient for transport
 * and System.Text.Json for JSON serialization. Targets .NET 9+
 * and follows PascalCase naming for variables, methods, and enum
 * members. Output is formatted with CSharpier to ensure
 * consistent style across all generated source files.
 */
@SuppressWarnings("unused")
public class BetterCSharpCodegen extends AbstractBetterCodegen {

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterCSharpCodegen.class);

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
        cliOptions.add(CliOption.newString("repositoryUrl",
                "Source repository URL, written to the package manifest (RepositoryUrl)."));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Project home page, written to the package manifest (PackageProjectUrl)."));
        cliOptions.add(CliOption.newString("authors",
                "Package authors, written to the package manifest (Authors)."));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Documentation URL, linked from the README."));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Issue tracker URL, linked from the README."));
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "csharp-plus";
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal C# client with System.Text.Json.";
    }

    /** {@inheritDoc} */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.C_SHARP;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "Test/Resources";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "Spec";
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        // .NET 10 SDK has the matching dotnet-format tooling for net10.0 targets.
        return "mcr.microsoft.com/dotnet/sdk:10.0@sha256:c0790639332692a0d56cdd81ed581cfd24d040d9839764c138994866df89a3b6";
    }

    /** {@inheritDoc} */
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
                        "escapeXmlText",
                        (fragment, writer) -> writer.write(io.github.mridang.codegen.generators.model.DocText.Escape.XML.apply(fragment.execute())))
                .put(
                        "stringLiteral",
                        (fragment, writer) -> writer.write(escapeStringLiteralBody(fragment.execute())));
    }

    /**
     * Escapes text for the body of a C# regular string literal so the
     * literal evaluates to exactly the spec's characters: backslash and
     * double quote are escaped, and newline, carriage return, tab and the
     * other C0 controls use their escape sequences.
     */
    static String escapeStringLiteralBody(String text) {
        return text == null ? "" : CSharpModelDescriptor.DESCRIPTOR.escapeString(text);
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
            filePlan.add("api_client.mustache", invokerFolder, "ApiClient.cs");
            filePlan.add("default_api_client.mustache", invokerFolder, "DefaultApiClient.cs");
            filePlan.add("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".cs");
            filePlan.add("api_error.mustache", errorsFolder, "ApiException.cs");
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
            filePlan.add("event_stream.mustache", invokerFolder, "EventStream.cs");
            filePlan.add("server_sent_event.mustache", invokerFolder, "ServerSentEvent.cs");
            filePlan.add("stream_options.mustache", invokerFolder, "StreamOptions.cs");
            filePlan.add("json_lines_stream.mustache", invokerFolder, "JsonLinesStream.cs");
            filePlan.add("sse_stream.mustache", invokerFolder, "SseStream.cs");
            filePlan.add("paginator.mustache", invokerFolder, "Paginator.cs");
            filePlan.add("page.mustache", invokerFolder, "Page.cs");
            filePlan.add("link_header.mustache", invokerFolder, "LinkHeader.cs");
            filePlan.add("api_result.mustache", invokerFolder, "ApiResult.cs");
            filePlan.add("base_api.mustache", Path.of(invokerFolder, "Api").toString(), "BaseApi.cs");
            filePlan.add("configuration.mustache", invokerFolder, "Configuration.cs");
            filePlan.add("transport_options.mustache", invokerFolder, "TransportOptions.cs");
            filePlan.add("server_configuration.mustache", invokerFolder, "ServerConfiguration.cs");
            filePlan.add("servers.mustache", invokerFolder, "Servers.cs");
            filePlan.add("object_serializer.mustache", invokerFolder, "ObjectSerializer.cs");
            filePlan.add("value_serializer.mustache", invokerFolder, "ValueSerializer.cs");
            filePlan.add("header_selector.mustache", invokerFolder, "HeaderSelector.cs");
            filePlan.add("constraint_validator.mustache", invokerFolder, "ConstraintValidator.cs");
            filePlan.add("trace_context_util.mustache", invokerFolder, "TraceContextUtil.cs");
            filePlan.add("call_hook.mustache", invokerFolder, "ICallHook.cs");
            filePlan.add("call_observer.mustache", invokerFolder, "ICallObserver.cs");
            filePlan.add("call_info.mustache", invokerFolder, "CallInfo.cs");
            filePlan.add("call_outcome.mustache", invokerFolder, "CallOutcome.cs");
            filePlan.add("chained_call_hook.mustache", invokerFolder, "ChainedCallHook.cs");
            filePlan.add(
                "open_telemetry_call_hook.mustache", invokerFolder, "OpenTelemetryCallHook.cs");
            filePlan.add("authenticator.mustache", Path.of(invokerFolder, "Auth").toString(), "IAuthenticator.cs");
            filePlan.add("illink_descriptors.mustache", invokerFolder, "ILLink.Descriptors.xml");
            filePlan.add("csproj.mustache", invokerFolder, pkg + ".csproj");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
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
    public void processOpts() {
        super.processOpts();

        sourceFolder = getPropertyOrDefault(CodegenConstants.SOURCE_FOLDER, sourceFolder);
        packageName = getPropertyOrDefault(CodegenConstants.PACKAGE_NAME, packageName);
        additionalProperties.put("packageName", packageName);
        final String packageVersion =
                versionFromOptionOrSpec(
                        CodegenConstants.PACKAGE_VERSION, "1.0.0", io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageVersion", packageVersion);
        additionalProperties.put(
                "userAgentDefault", packageName + "/" + packageVersion + " (csharp)");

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

        final String clientClassName = (String) additionalProperties.get("clientClassName");
        filePlan.add(
                        "client.mustache", invokerFolder, clientClassName + ".cs");
        filePlan.add(
                        "client_interface.mustache", invokerFolder, "I" + clientClassName + ".cs");

        filePlan.when(FileCondition.UNIT_TESTS, () -> {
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
                            "test/FakeTimeProvider.mustache", "Test", "FakeTimeProvider.cs");
            filePlan.add(
                            "test/BaseApiTest.mustache",
                            "Test",
                            "BaseApiTest.cs");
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

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return sourceFolder;
    }

    /** {@inheritDoc} */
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

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of(sourceFolder, packageName.replace(".", "/"), "Auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOAuthDir() {
        return Path.of(getAuthDir(), "OAuth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return pascalAuthFilename(stem, ".cs");
    }

    /* {@inheritDoc} */
    /** {@inheritDoc} */
    @Override
    protected void planOAuthTestFiles() {
        filePlan.when(FileCondition.TESTS, () -> {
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
                ? escapeStringLiteralBody(String.valueOf(ctx.get("oauth2MetadataUrl")))
                : null;
        if (metadataUrlLiteral != null) {
            ctx.put("oauth2MetadataUrlLiteral", metadataUrlLiteral);
        }
        if (spec.isPrimary()) {
            recordSchemeAuthTest(spec, envVars, metadataUrlLiteral);
        }
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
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
        entry.put("apiKeyName", java.util.Objects.toString(spec.keyParamName(), ""));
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

    /** {@inheritDoc} */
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

    /** {@inheritDoc} */
    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final List<CodegenParameter> optionsParams = options.parameters();
        final Map<String, Object> context = options.context();
        boolean hasAnyModelImports = false;
        for (int i = 0; i < optionsParams.size(); i++) {
            final CodegenParameter p = optionsParams.get(i);
            final Map<String, Object> param = options.rows().get(i);
            param.put("pascalParamName", accessorName(NamingConvention.PASCAL_CASE.apply(p.paramName)));
            completeOptionRow(param);
            hasAnyModelImports |= !decidedModels(p).isEmpty();
        }

        context.put("packageName", packageName);
        context.put("csModelUsings", OptionalBlock.when(hasAnyModelImports));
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
                examples.add(CSharpXmlText.of(row.get("summary"), row.get("value")));
            }
        }
        param.put("csExamples", examples);
        param.put("csDeprecations", OptionalBlock.when(Boolean.TRUE.equals(param.get("deprecated"))));
        param.put("csModifier", required ? "required " : "");
        param.put("csNullableMark", !required || Boolean.TRUE.equals(param.get("requiredNullable")) ? "?" : "");
        param.put("csCopyValue", Boolean.TRUE.equals(param.get("isCursor"))
                ? "cursor" : "this." + param.get("pascalParamName"));
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/SchemaException.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(outputFolder, sourceFolder, packageName.replace(".", "/"), "Errors", className + ".cs")
                .toString();
    }

    /** {@inheritDoc} */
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
        result.put("csOptionsUsings", OptionalBlock.when(hasItems(result.get("optionsImports"))));
        for (int i = 0; i < ops.size(); i++) {
            ops.get(i).vendorExtensions.put("csFollowed", OptionalBlock.when(i < ops.size() - 1));
        }
        for (final CodegenOperation op : ops) {
            if (op.vendorExtensions == null) {
                op.vendorExtensions = new HashMap<>();
            }
            final Object existing = op.vendorExtensions.get("op");
            final Map<String, Object> deco =
                    existing instanceof Map ? (Map<String, Object>) existing : new HashMap<>();
            final Object sigArgs = deco.get("signatureArgs");
            final boolean hasArgs = sigArgs instanceof List && !((List<?>) sigArgs).isEmpty();
            final boolean multiConsume = offersRequestContentTypeSelector(op);
            deco.put("cancellationLeadComma", hasArgs || multiConsume);
            op.vendorExtensions.put("op", deco);
            printStreamReturn(op, deco, decidedOperation(op).stream());
            reorderAuthMethodsToSpecOrder(op, deco);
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
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap models : result.values()) {
            for (final ModelMap entry : models.getModels()) {
                final CodegenModel model = entry.getModel();
                model.vendorExtensions.put("cs", new ModelText(model));
                for (final CodegenProperty property : model.vars) {
                    property.vendorExtensions.put("cs", new PropertyText(model, property, packageName));
                }
            }
        }
        return result;
    }

    /** The C# text of one model that depends on what was decided about it. */
    public static final class ModelText {
        private static final String DECODE_HOOK = "global::System.Text.Json.Serialization.IJsonOnDeserialized";

        private final CodegenModel model;

        ModelText(CodegenModel model) {
            this.model = model;
        }

        private DecidedModel decided() {
            return Objects.requireNonNull((DecidedModel) model.vendorExtensions.get("decided"));
        }

        /** The visibility of a constructor of the record. */
        public String constructorVisibility() {
            return decided().discriminatedBase() ? "protected " : "public ";
        }

        /** The modifier of the record declaration. */
        public String recordModifier() {
            return decided().discriminatedBase() ? "abstract " : "";
        }

        /** The base list of the record: its parent and the decode hook it implements. */
        public String recordBases() {
            final DecidedModel view = decided();
            final String parent = view.parent();
            final String inherited = parent == null || parent.isEmpty() ? "" : " : " + parent;
            if (view.discriminatedBase()) {
                return inherited + " : " + DECODE_HOOK;
            }
            if (view.composesBase() || !view.guardsAny()) {
                return inherited;
            }
            return inherited + (inherited.isEmpty() ? " : " : ", ") + DECODE_HOOK;
        }

        /** The assignments of the defaults of inherited properties, each on a line of its own. */
        public String inheritedDefaults() {
            final DecidedModel view = decided();
            if (!view.composesBase()) {
                return "";
            }
            final StringBuilder out = new StringBuilder();
            for (final DecidedModel.Field field : view.fields()) {
                if (field.inherited() && field.defaultText() != null) {
                    out.append("\n        this.").append(field.name()).append(" = ")
                            .append(field.defaultText()).append(";\n");
                }
            }
            return out.toString();
        }

        /** The parameterless constructor of an abstract base that composes no base itself. */
        public String baseConstructor() {
            final DecidedModel view = decided();
            return view.discriminatedBase() && !view.composesBase()
                    ? "\n    protected " + model.classname + "() { }\n" : "";
        }

        /** What an equality over no properties compares. */
        public String emptyEquality() {
            return model.vars.isEmpty() ? "true" : "";
        }

        /** What the equality summary adds for a record that keeps undeclared properties. */
        public String equalitySummarySuffix() {
            return decided().openProperties()
                    ? "\n    /// (including the AdditionalProperties dictionary)" : "";
        }

        /** The separator before the undeclared properties in the string form. */
        public String additionalSeparator() {
            return decided().hasFields() ? ", " : "";
        }
    }

    /** The C# text of one model property that depends on what was decided about it. */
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

        private String serializer() {
            return "global::" + rootNamespace + ".ObjectSerializer.";
        }

        /** The check that refuses a null this property was decoded with, nothing when it takes none. */
        public String decodeGuard() {
            final DecidedModel.Field field = decided();
            if (field.inherited() || !field.guarded()) {
                return "";
            }
            return "        if (_" + field.camelName() + " is null)\n        {\n"
                    + "            throw new System.Text.Json.JsonException(\"Required property '"
                    + property.vendorExtensions.get("wireLiteral") + "' on " + model.classname
                    + " was null\");\n        }\n";
        }

        private String neverIgnored() {
            return "    [JsonIgnore(Condition = JsonIgnoreCondition.Never)]\n";
        }

        /** The declaration of the property, with the attributes its presence and default call for. */
        public String declaration() {
            final DecidedModel.Field field = decided();
            final String wire = "    [JsonPropertyName(\"" + property.vendorExtensions.get("wireLiteral") + "\")]\n";
            final String type = field.typeText();
            final String name = field.name();
            if (field.defaultText() != null) {
                return (field.nullable() ? neverIgnored() : "") + wire
                        + "    public " + type + " " + name + " { get; init; } = " + field.defaultText() + ";\n";
            }
            final StringBuilder out = new StringBuilder();
            if (field.required()) {
                out.append("    [JsonRequired]\n").append(field.nullable() ? neverIgnored() : "");
            } else if (Boolean.TRUE.equals(property.vendorExtensions.get("writesNull"))) {
                out.append(neverIgnored());
            }
            out.append(wire);
            if (field.guarded()) {
                final String backing = "_" + field.camelName();
                return out.append("    public required ").append(type).append(' ').append(name)
                        .append("\n    {\n        get => ").append(backing)
                        .append(";\n        init => ").append(backing).append(" = value;\n    }\n\n")
                        .append("    private readonly ").append(type).append(' ').append(backing)
                        .append(" = null!;\n").toString();
            }
            out.append("    public ").append(field.required() ? "required " : "").append(type).append(' ')
                    .append(name).append(" { get; init; }");
            if (!field.required() && Boolean.TRUE.equals(property.vendorExtensions.get("siblingDefaultIsEnum"))) {
                out.append(" = global::").append(rootNamespace).append(".Models.")
                        .append(property.vendorExtensions.get("siblingDefaultEnumType")).append('.')
                        .append(property.vendorExtensions.get("siblingDefaultEnumVar")).append(';');
            }
            return out.append('\n').toString();
        }

        /** The comparison of this property with the other record's. */
        public String equality() {
            final DecidedModel.Field field = decided();
            final String arguments = "(this." + field.name() + ", other." + field.name() + ")";
            return field.equality().content()
                    ? serializer() + "StructuralEquals" + arguments
                    : "EqualityComparer<" + field.typeText() + ">.Default.Equals" + arguments;
        }

        /** The statement that adds this property to the hash code. */
        public String hash() {
            final DecidedModel.Field field = decided();
            final String value = "this." + field.name();
            return "hash.Add(" + (field.equality().content()
                    ? serializer() + "StructuralHashCode(" + value + ")" : value) + ");";
        }

        /** The statement that adds this property to the string form. */
        public String describe() {
            final DecidedModel.Field field = decided();
            final String value = "this." + field.name();
            return "sb.Append(\"" + (model.vars.indexOf(property) == 0 ? "" : ", ") + field.name()
                    + "=\").Append(" + (field.redacted()
                            ? value + " is null ? \"null\" : \"***\""
                            : serializer() + "Describe(" + value + ")") + ");";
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
            params.forEach(p -> p.vendorExtensions.put("cs", new ParameterText(p, apiClass + "." + op.operationId)));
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

        /** The arguments that decode a response with several success schemas or end an event stream. */
        public String decodeArguments() {
            final StringBuilder out = new StringBuilder();
            if (!call().callStreamsAny() && call().callMultipleSuccesses()) {
                out.append(statusDecoder());
            }
            if (call().callStreamsSse()) {
                out.append(",\n                terminator: ")
                        .append(sseTerminator.isEmpty() ? "null" : "\"" + sseTerminator + "\"");
            }
            return out.toString();
        }

        private String statusDecoder() {
            final List<?> rows = (List<?>) Objects.requireNonNull(call().callSuccessResponses());
            final Object union = decorators().get("successUnionType");
            final StringBuilder out = new StringBuilder(
                    ",\n                decodeByStatus: (status, body) =>\n                {\n");
            for (final Object entry : rows) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                final Object type = row.get("returnType");
                out.append("                    if (")
                        .append(Boolean.TRUE.equals(row.get("isRange"))
                                ? "status is >= 200 and < 300" : "status == " + row.get("statusCode"))
                        .append(")\n                    {\n                        ").append(type)
                        .append("? variant = Serializer.Deserialize<").append(type)
                        .append(">(body);\n                        return variant is null ? null : new ")
                        .append(union).append("(variant);\n                    }\n");
            }
            out.append("                    /* An undeclared 2xx status names no schema: it decodes as the\n")
                    .append("                       first declared success type that accepts the body, in\n")
                    .append("                       declaration order. The last type's failure is the one raised. */\n");
            for (final Object entry : rows) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                final Object type = row.get("returnType");
                if (Boolean.TRUE.equals(row.get("isLast"))) {
                    out.append("                    ").append(type)
                            .append("? lastVariant = Serializer.Deserialize<").append(type)
                            .append(">(body);\n                    return lastVariant is null ? null : new ")
                            .append(union).append("(lastVariant);\n");
                } else {
                    out.append("                    try\n                    {\n                        ").append(type)
                            .append("? tried = Serializer.Deserialize<").append(type)
                            .append(">(body);\n                        if (tried is not null)\n")
                            .append("                        {\n                            return new ").append(union)
                            .append("(tried);\n                        }\n                    }\n")
                            .append("                    catch (SerializationException) { }\n");
                }
            }
            return out.append("                }").toString();
        }

        private DecidedCall call() {
            return Objects.requireNonNull((DecidedCall) op.vendorExtensions.get("decidedCall"));
        }

        private Map<?, ?> decorators() {
            return Objects.requireNonNull((Map<?, ?>) op.vendorExtensions.get("op"));
        }

        private String declared(DecidedCall.Argument arg, boolean withDefault) {
            final boolean optional = Boolean.TRUE.equals(arg.get("nullable"));
            final Object type = arg.get("dataType");
            return (type == null ? "" : type) + (optional ? "?" : "") + " " + arg.get("paramName")
                    + (optional && withDefault ? " = null" : "");
        }

        private String declaredArguments() {
            final List<String> out = new ArrayList<>();
            for (final DecidedCall.Argument arg : call().callSignature()) {
                out.add(declared(arg, !arg.argBody() || !call().callOptionsRequired()));
            }
            return String.join(", ", out);
        }

        private String selector() {
            return call().callSelectsContentType() ? ", string? requestContentType = null" : "";
        }

        private String comma() {
            return call().callCommaBeforeCancellation() ? ", " : "";
        }

        /** The parameters before the cancellation token, with the separating comma. */
        public String parameters() {
            return declaredArguments() + selector() + comma();
        }

        /** The parameters of the method the API class declares for the response or the stream. */
        public String mainParameters() {
            return parameters() + (call().callStreamOnly() ? "StreamOptions? streamOptions = null, " : "");
        }

        /** The parameters of a URL-paged method, which takes no content-type selector. */
        public String urlPagedParameters() {
            return declaredArguments() + comma();
        }

        /** The parameters of the private page method, each followed by a comma. */
        public String pageParameters() {
            final StringBuilder out = new StringBuilder();
            call().callSignature().forEach(arg -> out.append(declared(arg, false)).append(", "));
            return out.toString();
        }

        /** The parameters of the paginator method; an optional body has no default. */
        public String paginatorParameters() {
            final List<String> out = new ArrayList<>();
            for (final DecidedCall.Argument arg : call().callSignature()) {
                out.add(declared(arg, !arg.argBody()));
            }
            return String.join(", ", out) + comma();
        }

        /** The arguments forwarded to the response method, before the cancellation token. */
        public String forwarded() {
            final List<String> out = new ArrayList<>();
            call().callSignature().forEach(arg -> out.add(String.valueOf(arg.get("paramName"))));
            return String.join(", ", out)
                    + (call().callSelectsContentType() ? ", requestContentType" : "") + comma();
        }

        /** The arguments of one page request, the Options object replaced by the one at the cursor. */
        public String cursorArguments() {
            final List<String> out = new ArrayList<>();
            call().callSignature().forEach(arg -> out.add(arg.argOptions()
                    ? "pageOptions.WithCursor(pageCursor)" : String.valueOf(arg.get("paramName"))));
            return String.join(", ", out) + comma();
        }

        /** The declared parameters of an example method, each after a comma, without the server selector. */
        public String exampleParameters() {
            final StringBuilder out = new StringBuilder();
            call().callSignatureNoServer().forEach(arg -> out.append(", ").append(declared(arg, false)));
            return out.toString();
        }

        /** The documentation lines of the error responses the operation declares, each after a line break. */
        public String errorDocLines() {
            final Object rows = call().callErrorResponses();
            if (!(rows instanceof List)) {
                return "";
            }
            final StringBuilder out = new StringBuilder();
            for (final Object entry : (List<?>) rows) {
                final Map<?, ?> row = (Map<?, ?>) entry;
                final boolean schema = Boolean.TRUE.equals(row.get("hasSchema"));
                out.append("\n    /// <exception cref=\"")
                        .append(row.get(schema ? "schemaClassName" : "statusClassName"))
                        .append("\">Thrown on HTTP ").append(row.get("status"))
                        .append(schema ? " with a <see cref=\"" + row.get("schemaName") + "\"/> body" : "")
                        .append(".</exception>");
            }
            return out.toString();
        }

        /** The {@code <T>} after {@code Task}, nothing for an operation without a body. */
        public String taskResult() {
            return call().callReturns() ? "<" + op.returnType + ">" : "";
        }

        /** The documentation line of the Options parameter, nothing without one. */
        public String optionsDocLine() {
            if (call().callSignature().stream().noneMatch(DecidedCall.Argument::argOptions)) {
                return "";
            }
            final boolean fields = !op.queryParams.isEmpty() || !op.headerParams.isEmpty()
                    || !op.formParams.isEmpty() || !op.cookieParams.isEmpty();
            return "\n    /// <param name=\"options\">"
                    + (fields ? "Options for query, header, form, and cookie parameters."
                            : "Options carrying the per-call timeout, headers and retry budget.")
                    + "</param>\n\n";
        }

        /** The documentation line of the content-type selector, nothing without one. */
        public String selectorDocLine() {
            if (!call().callSelectsContentType()) {
                return "";
            }
            return "    /// <param name=\"requestContentType\">Optional request Content-Type, chosen from the"
                    + " operation's declared content-types (" + mediaTypes(op.consumes, "")
                    + "). Defaults to the first declared type when null.</param>\n";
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

        /** The documentation line of the stream settings, nothing for a buffered operation. */
        public String streamOptionsDocLine() {
            return call().callStreamOnly()
                    ? "    /// <param name=\"streamOptions\">The stream settings (idle timeout, reconnects,"
                            + " last event id, size limit), or null for the defaults.</param>\n"
                    : "";
        }

        /** What the summary of the response method adds. */
        public String summarySuffix() {
            return call().callStreamOnly() ? "" : " (with HTTP info)";
        }

        /** The description of what the response method returns. */
        public String returnsText() {
            return call().callStreamOnly()
                    ? "The open stream; dispose it (<c>await using</c>) when you stop early."
                    : "ApiResult containing the response data, status code, raw body, and headers.";
        }

        /** The return type and name of the response or stream method. */
        public String mainResult() {
            return call().callStreamOnly() ? String.valueOf(op.returnType)
                    : "ApiResult<" + call().callReturnOrObject() + ">";
        }

        /** The name suffix of the response or stream method. */
        public String mainSuffix() {
            return call().callStreamOnly() ? "StreamAsync" : "WithHttpInfoAsync";
        }

        /** The dispatch call the method makes, up to its opening parenthesis. */
        public String invoker() {
            final Object item = decorators().get("streamItem");
            final StringBuilder out = new StringBuilder();
            if (call().callStreamsBinary()) {
                out.append("InvokeApiForStreamAsync(");
            }
            if (call().callStreamsSse()) {
                out.append("InvokeApiForSseAsync<").append(item).append(">(");
            }
            if (call().callStreamsJsonLines()) {
                out.append("InvokeApiForJsonLinesAsync<").append(item).append(">(");
            }
            if (!call().callStreamsAny()) {
                out.append("InvokeApiForResultAsync<").append(call().callReturnOrObject()).append(">(");
            }
            return out.toString();
        }

        /** The argument that carries the request body. */
        public String bodyArgument() {
            if (op.getHasFormParams()) {
                return "formBody";
            }
            return op.bodyParam == null ? "null" : op.bodyParam.paramName;
        }

        /** The argument that carries the accepted response types. */
        public String acceptArgument() {
            return op.produces == null || op.produces.isEmpty() ? "[]" : op.operationId + "Accepts";
        }

        /** The argument that carries the request content type. */
        public String contentTypeArgument() {
            if (call().callSelectsContentType()) {
                return "effectiveRequestContentType";
            }
            return "\"" + decorators().get("effectiveConsumes") + "\"";
        }

        /** The line that carries the response type, nothing for a streamed response. */
        public String resultTypeLine() {
            if (call().callStreamsAny()) {
                return "";
            }
            return "                " + (call().callReturns() ? "typeof(" + op.returnType + ")" : "null") + ",\n";
        }

        /** The authenticator argument, with the raw-body flag of a binary body. */
        public String authArguments() {
            final StringBuilder out = new StringBuilder();
            if (op.hasAuthMethods && call().callCombinesSchemes()) {
                final List<String> alternatives = new ArrayList<>();
                for (final Object alternative : (List<?>) Objects.requireNonNull(call().callSecurityAlternatives())) {
                    final List<String> ids = new ArrayList<>();
                    for (final Object scheme : (List<?>) Objects.requireNonNull(((Map<?, ?>) alternative).get("schemeIds"))) {
                        ids.add("\"" + ((Map<?, ?>) scheme).get("schemeId") + "\"");
                    }
                    alternatives.add("new List<string> { " + String.join(", ", ids) + " }");
                }
                out.append("ResolveRequirementAuth(").append(String.join(", ", alternatives)).append(')');
            } else if (op.hasAuthMethods) {
                final List<String> names = new ArrayList<>();
                op.authMethods.forEach(method -> names.add("\"" + method.name + "\""));
                out.append("ResolveSchemeAuth(").append(String.join(", ", names)).append(')');
            } else {
                out.append(call().callAnonymous() ? "NoAuth.Instance" : "null");
            }
            if (!op.getHasFormParams() && op.bodyParam != null && op.bodyParam.isBinary) {
                out.append(",\n                rawBody: true");
            }
            return out.toString();
        }

        /** The arguments only a streamed response takes. */
        public String streamArguments() {
            if (!call().callStreamOnly()) {
                return "";
            }
            return (call().callStreamTyped() ? "" : ",\n                text: true")
                    + ",\n                streamOptions: streamOptions"
                    + (call().callStreamRecordSeparated() ? ",\n                recordSeparated: true" : "");
        }

        @Nullable
        private Object paging(String key) {
            final Object paged = decorators().get("pagination");
            return paged instanceof Map ? ((Map<?, ?>) paged).get(key) : null;
        }

        /** The raw query argument; a page that follows a URL drops it. */
        public String rawQueryArgument() {
            return Boolean.TRUE.equals(paging("isUrlPaged"))
                    ? "pageUrl == null ? options?.RawQuery : null"
                    : "options?.RawQuery";
        }

        /** The type of the Options object, nothing without one. */
        public String optionsType() {
            for (final DecidedCall.Argument arg : call().callSignature()) {
                if (arg.argOptions()) {
                    return String.valueOf(arg.get("dataType"));
                }
            }
            return "";
        }

        private static List<Boolean> when(boolean printed) {
            return OptionalBlock.when(printed);
        }

        private boolean pages(String style) {
            final Object paged = call().callPagination();
            return paged instanceof Map && Boolean.TRUE.equals(((Map<?, ?>) paged).get(style));
        }

        /** The marker of a deprecated operation. */
        public List<Boolean> deprecations() {
            return when(call().callDeprecated());
        }

        /** The members of an operation that is only offered as a stream. */
        public List<Boolean> streamOnlyMethods() {
            return when(call().callStreamOnly());
        }

        /** The members of an operation that answers with a whole response. */
        public List<Boolean> bufferedMethods() {
            return when(!call().callStreamOnly());
        }

        /** The words for a stream of server-sent events. */
        public List<Boolean> sseStreams() {
            return when(call().callStreamsSse());
        }

        /** The words for a stream of JSON Lines. */
        public List<Boolean> jsonLinesStreams() {
            return when(call().callStreamsJsonLines());
        }

        /** The paginator members of a paged operation. */
        public List<Boolean> pagedMethods() {
            return when(call().callPaged());
        }

        /** The text of a list that pages by token. */
        public List<Boolean> tokenPages() {
            return when(pages("isToken"));
        }

        /** The text of a list that pages by the id of an item. */
        public List<Boolean> idPages() {
            return when(pages("isId"));
        }

        /** The text of a list that pages by offset. */
        public List<Boolean> offsetPages() {
            return when(pages("isOffset"));
        }

        /** The text of a list that pages by page number. */
        public List<Boolean> numberedPages() {
            return when(pages("isPage"));
        }

        /** The text of a list that follows the Link header. */
        public List<Boolean> linkPages() {
            return when(pages("isLink"));
        }

        /** The text of a list that follows a URL in the body. */
        public List<Boolean> nextUrlPages() {
            return when(pages("isBody"));
        }

        /** The text for a method that takes an Options object. */
        public List<Boolean> optionsArguments() {
            return when(call().callSignature().stream().anyMatch(DecidedCall.Argument::argOptions));
        }

        /** The check of an Options object that must be passed. */
        public List<Boolean> requiredOptions() {
            return when(call().callOptionsRequired());
        }

        /** The default of an Options object that may be left out. */
        public List<Boolean> optionalOptions() {
            return when(!call().callOptionsRequired());
        }

        /** The Options object of the first page, for a list that sends a cursor in it. */
        public List<Boolean> cursorOptions() {
            return when(!Boolean.TRUE.equals(paging("isUrlPaged")));
        }

        /** The text for a list whose pages say whether more follow. */
        public List<Boolean> hasMoreFlags() {
            return when(Boolean.TRUE.equals(paging("hasHasMore")));
        }

        /** The text for a counted list whose pages do not say whether more follow. */
        public List<Boolean> noHasMoreFlags() {
            return when(!Boolean.TRUE.equals(paging("hasHasMore")));
        }

        /** The member access of a page whose items are a property of it. */
        public List<Boolean> itemsMembers() {
            return when(!Boolean.TRUE.equals(paging("itemsFromBody")));
        }

        /** The conversion of a next URL that is declared as a Uri. */
        public List<Boolean> uriNextUrls() {
            return when(Boolean.TRUE.equals(paging("nextUrlIsUri")));
        }

        /** The summary as documentation text. */
        public List<CSharpXmlText> summaryTexts() {
            return List.of(CSharpXmlText.of(op.summary));
        }

        /** The path template as the body of a string literal. */
        public String pathLiteral() {
            return escapeStringLiteralBody(op.path);
        }
    }

    /**
     * The C# text of one operation parameter that depends on what was decided about it. Everything
     * is read when a template asks for it, after the shared passes have completed the parameter.
     */
    public static final class ParameterText {
        private final CodegenParameter p;
        private final String call;

        ParameterText(CodegenParameter p) {
            this(p, "");
        }

        ParameterText(CodegenParameter p, String call) {
            this.p = p;
            this.call = call;
        }

        /** The description as documentation text. */
        public List<CSharpXmlText> descriptionTexts() {
            return List.of(CSharpXmlText.of(p.description));
        }

        /** The marker of a deprecated parameter. */
        public List<Boolean> deprecations() {
            return OptionalBlock.when(p.isDeprecated);
        }

        private String missing() {
            return "\"Missing the required parameter '" + p.paramName + "' when calling " + call + "\"";
        }

        /** The check that reports a null Options object through this field, nothing for an optional one. */
        public String nullOptionsGuard() {
            return p.required
                    ? "            RequireOption(null, nameof(options) + \"." + p.vendorExtensions.get("pascalName")
                            + "\", " + missing() + ");\n"
                    : "";
        }

        /** The checks that this field of the Options object is set and not empty, nothing for an optional one. */
        public String requiredGuard() {
            if (!p.required) {
                return "";
            }
            final boolean nullableQuery = p.isQueryParam && decided().queryRequiredNullable();
            final String field = "options." + p.vendorExtensions.get("pascalName");
            final String name = "nameof(options) + \".\" + nameof(" + field + ")";
            final StringBuilder out = new StringBuilder();
            if (!nullableQuery) {
                out.append("        RequireOption(").append(field).append(", ").append(name).append(", ")
                        .append(missing()).append(");\n");
            }
            if (truthy(p.vendorExtensions.get("guardsEmpty"))) {
                out.append("        if (").append(field)
                        .append(nullableQuery ? " is { Length: 0 }" : ".ToString().Length == 0")
                        .append(")\n        {\n            throw new ArgumentException(").append(missing())
                        .append(", ").append(name).append(");\n        }\n");
            }
            return out.toString();
        }

        private DecidedParameter decided() {
            return Objects.requireNonNull((DecidedParameter) p.vendorExtensions.get("decided"));
        }

        private static boolean truthy(@Nullable Object value) {
            return value != null && !Boolean.FALSE.equals(value) && !"".equals(value);
        }

        /** The collection format argument of the value serializer. */
        public String collectionFormatArgument() {
            return truthy(decided().valueCollectionFormat()) ? "\"" + p.collectionFormat + "\"" : "null";
        }

        /** Whether reserved characters are kept, as a C# literal. */
        public String allowReservedLiteral() {
            return String.valueOf(decided().allowReserved());
        }

        private boolean contentJson() {
            return Boolean.TRUE.equals(p.vendorExtensions.get("contentJson"));
        }

        private String styled(String name, String location, String indent) {
            return indent + "ValueSerializer.SerializeStyled(\n"
                    + indent + "    " + name + ",\n"
                    + indent + "    " + ("header".equals(location) || "cookie".equals(location)
                            ? "options." + p.vendorExtensions.get("pascalName") : p.paramName) + ",\n"
                    + indent + "    \"" + location + "\",\n"
                    + indent + "    \"" + p.dataType + "\",\n"
                    + indent + "    null,\n"
                    + indent + "    \"" + p.style + "\",\n"
                    + indent + "    " + p.isExplode + "\n"
                    + indent + ")!";
        }

        /** The value that replaces the placeholder of a path parameter, as an argument line. */
        public String pathValue() {
            if (contentJson()) {
                return "            SerializeContentParameter(" + p.paramName + ", \"path\"),";
            }
            final String call = "(string)ValueSerializer.SerializeStyled("
                    + p.vendorExtensions.get("pathNameExpression") + ", " + p.paramName
                    + ", \"path\", \"" + p.dataType + "\", null, \"" + p.style + "\", " + p.isExplode + ")!";
            return decided().pathAllowReserved()
                    ? "            ValueSerializer.AllowReservedInPath(\n                " + call
                            + "\n            ),"
                    : "            " + call + ",";
        }

        /** The text a header parameter is assigned. */
        public String headerValue() {
            if (contentJson()) {
                return "SerializeContentParameter(\n                options."
                        + p.vendorExtensions.get("pascalName") + ",\n                \"header\"\n            );";
            }
            return "(string)\n"
                    + styled("\"" + p.vendorExtensions.get("wireLiteral") + "\"", "header", "                ") + ";";
        }

        /** The text the value of a cookie parameter is assigned. */
        public String cookieValue() {
            if (contentJson()) {
                return "SerializeContentParameter(\n                options."
                        + p.vendorExtensions.get("pascalName") + ",\n                \"cookie\"\n            );";
            }
            return "(string)\n"
                    + styled("\"" + p.vendorExtensions.get("wireLiteral") + "\"", "cookie", "                ") + ";";
        }

        /** The fields of a deep-object query parameter, as an argument. */
        public String deepObjectFields() {
            final String value = "options." + p.vendorExtensions.get("pascalName");
            return p.isMap
                    ? value + ".ToDictionary(\n                    entry => entry.Key,\n"
                            + "                    entry => (object?)entry.Value\n                )"
                    : "ToDeepObjectFields(" + value + ")";
        }

        /** The value this form field puts in the form body. */
        public String formValue() {
            final DecidedParameter d = decided();
            final String wire = String.valueOf(p.vendorExtensions.get("wireLiteral"));
            final String field = "options." + p.vendorExtensions.get("pascalName");
            final boolean reserved = truthy(d.valueFormAllowReserved());
            final String value;
            if (truthy(d.valueFormStyled())) {
                value = "ValueSerializer.MaybeAllowReserved(ValueSerializer.SerializeStyled(\"" + wire + "\", "
                        + field + ", \"query\", \"" + p.dataType + "\", null, \"" + p.style + "\", "
                        + p.isExplode + "), " + reserved + ")!";
            } else {
                value = reserved ? "new ValueSerializer.AllowReservedValue(" + field + ")" : field;
            }
            if (!truthy(d.valuePartEncoded())) {
                return value;
            }
            final Object contentType = d.valuePartContentType();
            final List<String> headers = new ArrayList<>();
            final Object declared = d.valuePartHeaders();
            if (declared instanceof List) {
                for (final Object header : (List<?>) declared) {
                    final Map<?, ?> entry = (Map<?, ?>) header;
                    headers.add("new(\"" + escapeStringLiteralBody(String.valueOf(entry.get("name"))) + "\", \""
                            + escapeStringLiteralBody(String.valueOf(entry.get("value"))) + "\")");
                }
            }
            return "new ValueSerializer.EncodedPart(" + value + ", "
                    + (truthy(contentType) ? "\"" + escapeStringLiteralBody(String.valueOf(contentType)) + "\"" : "null")
                    + ", [" + String.join(", ", headers) + "])";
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

    /**
     * Puts the operation's auth methods in the order its own security block lists them (F857).
     * Core lists them in component declaration order; the first scheme an operation names that
     * the client holds supplies its credential, so the list follows the shared
     * {@code securitySchemeOrder}. Schemes not in that order keep their place at the end.
     */
    @SuppressWarnings("unchecked")
    private static void reorderAuthMethodsToSpecOrder(
            final CodegenOperation op, final Map<String, Object> deco) {
        final Object order = deco.get("securitySchemeOrder");
        if (op.authMethods == null || !(order instanceof List)) {
            return;
        }
        final List<String> names = new ArrayList<>();
        for (final Object entry : (List<Object>) order) {
            names.add(String.valueOf(((Map<String, Object>) entry).get("schemeId")));
        }
        final int unlisted = names.size();
        final List<org.openapitools.codegen.CodegenSecurity> sorted =
                new ArrayList<>(op.authMethods);
        sorted.sort(
                java.util.Comparator.comparingInt(
                        am -> names.contains(am.name) ? names.indexOf(am.name) : unlisted));
        op.authMethods = sorted;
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


    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header read as a string is typed string, so a format the parser does not read never gives a
         * property the value cannot be assigned to. */
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.LINES_OF_STRINGS, (kind, declared) -> {
                    switch (kind) {
                        case STRING:
                            return ResponseHeaderDialect.Value.text("string");
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of(
                                    "DateTimeOffset", ResponseHeaderDialect.Parser.DATE_TIME, null);
                        default:
                            return ResponseHeaderDialect.Value.of(declared, ResponseHeaderDialect.Parser.NONE, null);
                    }
                })
                .fields((item, list) -> list ? "List<" + item + ">" : item)
                .fieldNames((wireName, varName) -> NamingConvention.PASCAL_CASE.apply(varName));
    }


    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkOpen", "minLength", "MinLength(")
                .rule("checkOpen", "maxLength", "MaxLength(")
                .rule("checkOpen", "pattern", "Pattern(")
                .rule("checkOpen", "minimum", "Minimum((double?) ")
                .rule("checkOpen", "maximum", "Maximum((double?) ")
                .rule("checkOpen", "exclusiveMinimum", "ExclusiveMinimum((double?) ")
                .rule("checkOpen", "exclusiveMaximum", "ExclusiveMaximum((double?) ")
                .rule("checkOpen", "multipleOf", "MultipleOf(")
                .rule("checkOpen", "minItems", "MinSize(")
                .rule("checkOpen", "maxItems", "MaxSize(")
                .rule("checkOpen", "minProperties", "MinEntries(")
                .rule("checkOpen", "maxProperties", "MaxEntries(")
                .rule("checkOperand", "pattern", "%{literal}")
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
}
