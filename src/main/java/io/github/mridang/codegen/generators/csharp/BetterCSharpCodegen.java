package io.github.mridang.codegen.generators.csharp;

import com.google.common.collect.ImmutableMap;
import com.samskivert.mustache.Mustache;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.swagger.v3.oas.models.media.Schema;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.utils.ModelUtils;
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

    /**
     * The built-in types the SDK's own templates name that a model of the same name would shadow
     * (issue #300). Each prints as {@code {{builtin.<Name>}}}: the plain name unless a model is
     * named the same, then the qualified spelling.
     */
    @Override
    protected Map<String, String> shadowableBuiltinTypes() {
        return Map.of(
                "Task", "global::System.Threading.Tasks.Task",
                "Stream", "global::System.IO.Stream",
                "Uri", "global::System.Uri",
                "File", "global::System.IO.File",
                "Type", "global::System.Type");
    }

    /**
     * A reference to a model named like a built-in ({@code Task}, {@code Stream}, {@code Uri},
     * {@code File}) is written through the models namespace, so {@code using System.Threading.Tasks}
     * in the same file cannot make it ambiguous (CS0104). The declaration keeps the plain name.
     */
    @Override
    protected String qualifiedModelReference(final String modelName) {
        return "global::" + packageName + "." + modelPackage + "." + modelName;
    }

    /**
     * The 501 type is not named {@code NotImplementedException}: that name is
     * {@code System.NotImplementedException}, which every file importing both
     * namespaces would see as ambiguous.
     */
    @Override
    protected String statusClassName(String stem) {
        if ("NotImplemented".equals(stem)) {
            return "NotImplementedStatusException";
        }
        return super.statusClassName(stem);
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterCSharpCodegen.class);

    /** One entry per per-scheme authenticator, read by {@code SchemeAuthenticatorTest}. */
    private final List<Map<String, Object>> schemeAuthTests = new ArrayList<>();

    /**
     * The tuple components of the document (D188, #85), keyed by schema name, each with its
     * positional type. Built on first use because a property's type names the tuple.
     */
    private final Map<String, Map<String, Object>> tupleSpecs = new LinkedHashMap<>();

    /** Tuple schema names whose positional type is being built, to stop a cycle. */
    private final Set<String> tupleInProgress = new HashSet<>();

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

        typeMapping.put("integer", "int");
        typeMapping.put("long", "long");
        typeMapping.put("float", "float");
        typeMapping.put("double", "double");
        typeMapping.put("number", "decimal");
        typeMapping.put("decimal", "decimal");
        typeMapping.put("boolean", "bool");
        typeMapping.put("string", "string");
        typeMapping.put("byte", "byte[]");
        typeMapping.put("binary", "System.IO.Stream");
        typeMapping.put("ByteArray", "byte[]");
        typeMapping.put("date", "DateOnly");
        typeMapping.put("DateTime", "DateTimeOffset");
        typeMapping.put("date-time", "DateTimeOffset");
        // 4.8: format:time → TimeOnly (.NET 6+), format:duration → TimeSpan
        // (rendered/parsed as protobuf-JSON by ProtobufDurationConverter in
        // ObjectSerializer). TimeSpan's default JSON form is the .NET
        // "[d.]hh:mm:ss[.fff]" string, which protobuf/gRPC-gateway backends
        // such as Zitadel reject with 400; the converter instead emits the
        // google.protobuf.Duration string form ("3600s", "1.5s"), matching
        // the wire format every other language SDK produces.
        typeMapping.put("time", "TimeOnly");
        typeMapping.put("duration", "TimeSpan");
        typeMapping.put("UUID", "Guid");
        typeMapping.put("URI", "Uri");
        typeMapping.put("ipv4", "System.Net.IPAddress");
        typeMapping.put("ipv6", "System.Net.IPAddress");
        typeMapping.put("object", "object");
        typeMapping.put("AnyType", "object");
        typeMapping.put("array", "List");
        typeMapping.put("set", "HashSet");
        typeMapping.put("map", "Dictionary");
        typeMapping.put("File", "System.IO.Stream");
        typeMapping.put("file", "System.IO.Stream");

        languageSpecificPrimitives =
                new HashSet<>(
                        Arrays.asList(
                                "int", "long", "float", "double", "decimal", "bool", "string",
                                "byte[]", "void", "object", "DateOnly", "DateTimeOffset", "Guid",
                                "TimeOnly", "TimeSpan", "BodySource"));

        instantiationTypes.put("array", "List");
        instantiationTypes.put("set", "HashSet");
        instantiationTypes.put("map", "Dictionary");

        /*
         * Reserved words are the C# reserved keywords from the language keyword reference
         * (https://learn.microsoft.com/en-us/dotnet/csharp/language-reference/keywords/) plus the
         * compiler's {@code __arglist} family. Contextual keywords such as {@code record} are legal
         * identifiers and are not listed in {@code reserved-words/csharp.txt}.
         */
        reservedWords = loadReservedWords("/reserved-words/csharp.txt");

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
    protected NamingConvention getVarCasing() {
        return NamingConvention.PASCAL_CASE;
    }

    /**
     * Member names are PascalCased, and the PascalCase form of a C#
     * keyword (e.g. {@code Class}, {@code Return}) is itself a valid
     * identifier — C# keywords are lowercase. The inherited
     * {@code isReservedWord} check lowercases the candidate before
     * matching, so it would flag {@code Class}/{@code Return} and
     * {@link #escapeReservedWord} would prepend an underscore, producing
     * {@code _Class}/{@code _Return}, which CA1707 rejects. Returning
     * {@code false} (as Go and Node do) keeps the clean PascalCase name;
     * the original wire name is still preserved via the
     * {@code [JsonPropertyName("...")]} attribute emitted from
     * {@code baseName}.
     */
    @Override
    protected boolean shouldEscapeReservedVarName(String name) {
        return false;
    }

    /**
     * C# forbids a member with the name of its enclosing type (CS0542), so a property {@code AccessToken}
     * in the class {@code AccessToken} is renamed {@code AccessTokenValue} (issue #308). The wire name
     * stays on {@code [JsonPropertyName]}.
     */
    @Override
    protected boolean memberMayShareTypeName() {
        return false;
    }

    /** Visual Basic keywords, lowercased, that CA1716 rejects as an interface member name. */
    private static final Set<String> CA1716_KEYWORDS =
            loadReservedWords("/reserved-words/csharp-ca1716.txt");

    /**
     * Names the client property of an API group. {@code IClient} declares one property per group,
     * and CA1716 rejects an interface member named by a Visual Basic keyword ({@code Me},
     * {@code Error}, {@code Module}), which fails the build because analyzer warnings are errors.
     * Such a group takes the {@code Api} suffix of its type ({@code IMeApi MeApi}); a C# keyword
     * keeps the shared escape.
     */
    @Override
    protected String clientPropertyName(final String groupName) {
        if (!isReservedWord(groupName)
                && CA1716_KEYWORDS.contains(groupName.toLowerCase(Locale.ROOT))) {
            return groupName + "Api";
        }
        return super.clientPropertyName(groupName);
    }

    /** Returns the generated model type names of every component schema. */
    private Set<String> componentModelNames() {
        final Set<String> names = new HashSet<>();
        if (openAPI != null
                && openAPI.getComponents() != null
                && openAPI.getComponents().getSchemas() != null) {
            for (final String key : openAPI.getComponents().getSchemas().keySet()) {
                names.add(toModelName(key));
            }
        }
        return names;
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getOperationIdCasing() {
        return NamingConvention.PASCAL_CASE;
    }

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getEnumCasing() {
        return NamingConvention.PASCAL_CASE;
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

    /** {@inheritDoc} */
    @Override
    protected NamingConvention getParamCasing() {
        return NamingConvention.CAMEL_CASE;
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
     * Gives an integer-enum member the same PascalCase naming as a string
     * enum member: {@code NUMBER_1} becomes {@code Number1} and
     * {@code NUMBER_MINUS_1} becomes {@code NumberMinus1} (F308).
     */
    @Override
    public String toEnumVarName(String value, String datatype) {
        final String name = super.toEnumVarName(value, datatype);
        if (!value.isEmpty() && isNumericEnumDatatype(datatype)) {
            return getEnumCasing().apply(name.toLowerCase(Locale.ROOT));
        }
        return name;
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> getInjectedArgumentNames() {
        return Set.of(
                "options",
                "server",
                "cancellationToken",
                "requestContentType",
                "timeout",
                "headers",
                "maxRetries");
    }

    /** {@inheritDoc} */
    @Override
    protected String getUniqueItemsSetType() {
        return "HashSet<";
    }

    /** {@inheritDoc} */
    @Override
    protected String getEmptyEnumVarName() {
        return "Empty";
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
                                writer.write(continueDocCommentLines(wrapDocCommentXml(fragment.execute()))))
                .put(
                        "escapeXmlText",
                        (fragment, writer) -> writer.write(wrapDocCommentXml(fragment.execute())))
                .put(
                        "stringLiteral",
                        (fragment, writer) -> writer.write(escapeStringLiteralBody(fragment.execute())));
    }

    /** The XML doc continuation marker (see {@link #docComment}). */
    @Override
    protected String docCommentPrefix() {
        return "/// ";
    }

    /** Wraps one line of XML doc prose that carries a markup character (see {@link #wrapDocCommentXml}). */
    @Override
    protected String escapeDocCommentLine(String line) {
        return wrapDocCommentXml(line);
    }

    /**
     * Escapes text for the body of a C# regular string literal so the
     * literal evaluates to exactly the spec's characters: backslash and
     * double quote are escaped, and newline, carriage return, tab and the
     * other C0 controls use their escape sequences.
     */
    static String escapeStringLiteralBody(String text) {
        if (text == null) {
            return "";
        }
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
            } else if (c < 0x20 || c == 0x7F) {
                out.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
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

    /**
     * Wraps {@code ///} doc-comment prose in a CDATA section when it
     * contains an XML metacharacter, leaving plain prose untouched. See
     * {@link #addMustacheLambdas()} for the rationale.
     */
    private static String wrapDocCommentXml(String text) {
        if (text == null
                || (text.indexOf('<') < 0 && text.indexOf('>') < 0 && text.indexOf('&') < 0)) {
            return text;
        }
        return "<![CDATA[" + text.replace("]]>", "]]]]><![CDATA[>") + "]]>";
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
    protected List<SupportingFileSpec> getSupportingFileSpecs() {
        final String sf = Optional.ofNullable((String) additionalProperties.get(CodegenConstants.SOURCE_FOLDER))
                .orElse(sourceFolder);
        final String pkg = Optional.ofNullable((String) additionalProperties.get(CodegenConstants.PACKAGE_NAME))
                .orElse(packageName);
        final String invokerFolder = Path.of(sf, pkg.replace(".", "/")).toString();
        final String errorsFolder = Path.of(invokerFolder, "Errors").toString();
        final List<SupportingFileSpec> specs = new ArrayList<>(List.of(
            new SupportingFileSpec("readme.mustache", "", "README.md"),
            new SupportingFileSpec("skills.mustache", "", "SKILLS.md"),
            new SupportingFileSpec("api_client.mustache", invokerFolder, "ApiClient.cs"),
            new SupportingFileSpec("default_api_client.mustache", invokerFolder, "DefaultApiClient.cs"),
            new SupportingFileSpec("root_exception.mustache", errorsFolder, rootErrorName("Exception") + ".cs"),
            new SupportingFileSpec("api_error.mustache", errorsFolder, "ApiException.cs"),
            new SupportingFileSpec("errors/ErrorFactory.mustache", errorsFolder, "ErrorFactory.cs"),
            new SupportingFileSpec("errors/SerializationException.mustache", errorsFolder, "SerializationException.cs"),
            new SupportingFileSpec("errors/OAuth2ServerException.mustache", errorsFolder, "OAuth2ServerException.cs"),
            new SupportingFileSpec("errors/OAuth2TokenException.mustache", errorsFolder, "OAuth2TokenException.cs"),
            new SupportingFileSpec("errors/ClientException.mustache", errorsFolder, "ClientException.cs"),
            new SupportingFileSpec("errors/ServerException.mustache", errorsFolder, "ServerException.cs"),
            new SupportingFileSpec("errors/BadRequestException.mustache", errorsFolder, "BadRequestException.cs"),
            new SupportingFileSpec("errors/UnauthorizedException.mustache", errorsFolder, "UnauthorizedException.cs"),
            new SupportingFileSpec("errors/ForbiddenException.mustache", errorsFolder, "ForbiddenException.cs"),
            new SupportingFileSpec("errors/NotFoundException.mustache", errorsFolder, "NotFoundException.cs"),
            new SupportingFileSpec("errors/ConflictException.mustache", errorsFolder, "ConflictException.cs"),
            new SupportingFileSpec("errors/PaymentRequiredException.mustache", errorsFolder, "PaymentRequiredException.cs"),
            new SupportingFileSpec("errors/MethodNotAllowedException.mustache", errorsFolder, "MethodNotAllowedException.cs"),
            new SupportingFileSpec("errors/RequestTimeoutException.mustache", errorsFolder, "RequestTimeoutException.cs"),
            new SupportingFileSpec("errors/GoneException.mustache", errorsFolder, "GoneException.cs"),
            new SupportingFileSpec("errors/PayloadTooLargeException.mustache", errorsFolder, "PayloadTooLargeException.cs"),
            new SupportingFileSpec("errors/UnsupportedMediaTypeException.mustache", errorsFolder, "UnsupportedMediaTypeException.cs"),
            new SupportingFileSpec("errors/LockedException.mustache", errorsFolder, "LockedException.cs"),
            new SupportingFileSpec("errors/NotImplementedStatusException.mustache", errorsFolder, "NotImplementedStatusException.cs"),
            new SupportingFileSpec("errors/BadGatewayException.mustache", errorsFolder, "BadGatewayException.cs"),
            new SupportingFileSpec("errors/ServiceUnavailableException.mustache", errorsFolder, "ServiceUnavailableException.cs"),
            new SupportingFileSpec("errors/GatewayTimeoutException.mustache", errorsFolder, "GatewayTimeoutException.cs"),
            new SupportingFileSpec("errors/UnprocessableEntityException.mustache", errorsFolder, "UnprocessableEntityException.cs"),
            new SupportingFileSpec("errors/TooManyRequestsException.mustache", errorsFolder, "TooManyRequestsException.cs"),
            new SupportingFileSpec("errors/InternalServerErrorException.mustache", errorsFolder, "InternalServerErrorException.cs"),
            new SupportingFileSpec("errors/NetworkException.mustache", errorsFolder, "NetworkException.cs"),
            new SupportingFileSpec("errors/NetworkTimeoutException.mustache", errorsFolder, "NetworkTimeoutException.cs"),
            new SupportingFileSpec("errors/StreamException.mustache", errorsFolder, "StreamException.cs"),
            new SupportingFileSpec("errors/ResponseTooLargeException.mustache", errorsFolder, "ResponseTooLargeException.cs"),
            new SupportingFileSpec("errors/PaginationException.mustache", errorsFolder, "PaginationException.cs"),
            new SupportingFileSpec("api_response.mustache", invokerFolder, "ApiHttpResponse.cs"),
            new SupportingFileSpec("api_stream_response.mustache", invokerFolder, "ApiStreamResponse.cs"),
            new SupportingFileSpec("body_source.mustache", invokerFolder, "BodySource.cs"),
            new SupportingFileSpec("byte_stream.mustache", invokerFolder, "ByteStream.cs"),
            new SupportingFileSpec("event_stream.mustache", invokerFolder, "EventStream.cs"),
            new SupportingFileSpec("server_sent_event.mustache", invokerFolder, "ServerSentEvent.cs"),
            new SupportingFileSpec("stream_options.mustache", invokerFolder, "StreamOptions.cs"),
            new SupportingFileSpec("json_lines_stream.mustache", invokerFolder, "JsonLinesStream.cs"),
            new SupportingFileSpec("sse_stream.mustache", invokerFolder, "SseStream.cs"),
            new SupportingFileSpec("paginator.mustache", invokerFolder, "Paginator.cs"),
            new SupportingFileSpec("page.mustache", invokerFolder, "Page.cs"),
            new SupportingFileSpec("link_header.mustache", invokerFolder, "LinkHeader.cs"),
            new SupportingFileSpec("api_result.mustache", invokerFolder, "ApiResult.cs"),
            new SupportingFileSpec("base_api.mustache", Path.of(invokerFolder, "Api").toString(), "BaseApi.cs"),
            new SupportingFileSpec("configuration.mustache", invokerFolder, "Configuration.cs"),
            new SupportingFileSpec("transport_options.mustache", invokerFolder, "TransportOptions.cs"),
            new SupportingFileSpec("server_configuration.mustache", invokerFolder, "ServerConfiguration.cs"),
            new SupportingFileSpec("servers.mustache", invokerFolder, "Servers.cs"),
            new SupportingFileSpec("object_serializer.mustache", invokerFolder, "ObjectSerializer.cs"),
            new SupportingFileSpec("value_serializer.mustache", invokerFolder, "ValueSerializer.cs"),
            new SupportingFileSpec("header_selector.mustache", invokerFolder, "HeaderSelector.cs"),
            new SupportingFileSpec("constraint_validator.mustache", invokerFolder, "ConstraintValidator.cs"),
            new SupportingFileSpec("trace_context_util.mustache", invokerFolder, "TraceContextUtil.cs"),
            new SupportingFileSpec("call_hook.mustache", invokerFolder, "ICallHook.cs"),
            new SupportingFileSpec("call_observer.mustache", invokerFolder, "ICallObserver.cs"),
            new SupportingFileSpec("call_info.mustache", invokerFolder, "CallInfo.cs"),
            new SupportingFileSpec("call_outcome.mustache", invokerFolder, "CallOutcome.cs"),
            new SupportingFileSpec("chained_call_hook.mustache", invokerFolder, "ChainedCallHook.cs"),
            new SupportingFileSpec(
                "open_telemetry_call_hook.mustache", invokerFolder, "OpenTelemetryCallHook.cs"),
            new SupportingFileSpec("authenticator.mustache", Path.of(invokerFolder, "Auth").toString(), "IAuthenticator.cs"),
            new SupportingFileSpec("illink_descriptors.mustache", invokerFolder, "ILLink.Descriptors.xml"),
            new SupportingFileSpec("csproj.mustache", invokerFolder, pkg + ".csproj"),
            new SupportingFileSpec("editorconfig.mustache", "", ".editorconfig"),
            new SupportingFileSpec("gitignore.mustache", "", ".gitignore"),
            new SupportingFileSpec("dotnet_tools.mustache", ".config", "dotnet-tools.json"),
            new SupportingFileSpec("docfx.mustache", "", "docfx.json"),
            new SupportingFileSpec("docfx_index.mustache", "", "index.md"),
            new SupportingFileSpec("docfx_toc.mustache", "", "toc.yml"),
            new SupportingFileSpec("makefile.mustache", "", "Makefile"),
            new SupportingFileSpec(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES")
        ));
        if (generateExamples) {
            /* The quickstart is a project of its own next to the test project, which leaves
             * examples/** out of its compile items so the two entry points never meet. */
            final String quickstartFolder = Path.of("examples", "Quickstart").toString();
            specs.add(new SupportingFileSpec(
                "examples/Quickstart.csproj.mustache", quickstartFolder, "Quickstart.csproj"));
            specs.add(new SupportingFileSpec(
                "examples/Program.cs.mustache", quickstartFolder, "Program.cs"));
        }
        return specs;
    }

    @Override
    public void processOpts() {
        super.processOpts();

        sourceFolder = getPropertyOrDefault(CodegenConstants.SOURCE_FOLDER, sourceFolder);
        packageName = getPropertyOrDefault(CodegenConstants.PACKAGE_NAME, packageName);
        additionalProperties.put("packageName", packageName);
        final String packageVersion =
                versionFromOptionOrSpec(
                        CodegenConstants.PACKAGE_VERSION, "1.0.0", AbstractBetterCodegen::isSemver);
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
        supportingFiles.add(
                new SupportingFile(
                        "client.mustache", invokerFolder, clientClassName + ".cs"));
        supportingFiles.add(
                new SupportingFile(
                        "client_interface.mustache", invokerFolder, "I" + clientClassName + ".cs"));

        if (emitUnitTests()) {
            supportingFiles.add(
                    new SupportingFile(
                            "test/tests_csproj.mustache", "", packageName + ".Test.csproj"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/xunit.runner.mustache", "", "xunit.runner.json"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/DefaultApiClientUnitTest.mustache",
                            "Test",
                            "DefaultApiClientUnitTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/EventStreamTest.mustache",
                            "Test",
                            "EventStreamTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/TransportOptionsTest.mustache",
                            "Test",
                            "TransportOptionsTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/HeaderSelectorTest.mustache",
                            "Test",
                            "HeaderSelectorTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ValueSerializerTest.mustache",
                            "Test",
                            "ValueSerializerTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/SerializerProbeModel.mustache",
                            "Test",
                            "SerializerProbeModel.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/TraceContextUtilTest.mustache",
                            "Test",
                            "TraceContextUtilTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/CallHookTest.mustache", "Test", "CallHookTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/OpenTelemetryCallHookTest.mustache",
                            "Test",
                            "OpenTelemetryCallHookTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ConfigurationTest.mustache",
                            "Test",
                            "ConfigurationTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ServerConfigurationTest.mustache",
                            "Test",
                            "ServerConfigurationTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ServerVariableTest.mustache",
                            "Test",
                            "ServerVariableTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ApiResultTest.mustache",
                            "Test",
                            "ApiResultTest.cs"));
        }
        if (generateTests) {
            final String testApiFolder = Path.of("Test", "Api").toString();
            supportingFiles.add(
                    new SupportingFile(
                            "test/Api/PetApiTest.mustache",
                            testApiFolder,
                            "PetApiTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/Api/StoreApiTest.mustache",
                            testApiFolder,
                            "StoreApiTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/DefaultApiClientTest.mustache",
                            "Test",
                            "DefaultApiClientTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ObjectSerializerTest.mustache",
                            "Test",
                            "ObjectSerializerTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ChasmFixture.mustache", "Test", "ChasmFixture.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/FakeTimeProvider.mustache", "Test", "FakeTimeProvider.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/BaseApiTest.mustache",
                            "Test",
                            "BaseApiTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/MetadataTest.mustache",
                            "Test",
                            "MetadataTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ComposedSchemaTest.mustache",
                            "Test",
                            "ComposedSchemaTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ClientTest.mustache",
                            "Test",
                            "ClientTest.cs"));
            supportingFiles.add(
                    new SupportingFile(
                            "test/ApiExceptionTest.mustache",
                            "Test",
                            "ApiExceptionTest.cs"));
        }
    }

    /**
     * Registers the Bearer and API-key authenticator tests once the spec has
     * been parsed, so each is emitted only when the spec declares that scheme.
     * The scheme flags are set in {@code processOpenAPI}, after
     * {@code processOpts}, so they cannot be read there.
     */
    @Override
    protected void registerAuthSupportingFiles() {
        super.registerAuthSupportingFiles();
        if (!generateTests) {
            return;
        }
        if (hasBearerAuth) {
            supportingFiles.add(new SupportingFile(
                    "test/BearerAuthenticatorTest.mustache", "Test", "BearerAuthenticatorTest.cs"));
        }
        if (hasApiKeyAuth) {
            supportingFiles.add(new SupportingFile(
                    "test/ApiKeyAuthenticatorTest.mustache", "Test", "ApiKeyAuthenticatorTest.cs"));
        }
        if (Boolean.TRUE.equals(additionalProperties.get("hasSecuritySchemeEnvVars"))) {
            supportingFiles.add(new SupportingFile(
                    "test/SchemeAuthenticatorTest.mustache", "Test", "SchemeAuthenticatorTest.cs"));
        }
    }

    /**
     * Returns the output directory for model source files by
     * combining the output folder, source folder, package name,
     * and model package converted to a directory path.
     */
    @Override
    public String modelFileFolder() {
        return Path.of(outputFolder, sourceFolder, packageName.replace(".", "/"), modelPackage)
                .toString();
    }

    /**
     * Returns the output directory for API source files by
     * combining the output folder, source folder, package name,
     * and API package converted to a directory path.
     */
    @Override
    public String apiFileFolder() {
        return Path.of(outputFolder, sourceFolder, packageName.replace(".", "/"), apiPackage)
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getArrayTypeTemplate() {
        return "%1$s<%2$s>";
    }

    /** {@inheritDoc} */
    @Override
    protected String getMapTypeTemplate() {
        return "%1$s<%2$s, %3$s>";
    }

    /**
     * Returns {@code string} as the map key type because C#
     * dictionaries use string keys for JSON-derived schemas.
     */
    @Override
    protected String getMapKeyType() {
        return "string";
    }

    /*
     * Returns null for all schema types because C# uses
     * language-level defaults (null for reference types, zero
     * for value types) and explicit default expressions are
     * not needed in the generated models.
     */
    /**
     * Returns the C# default-value literal for a schema with a
     * declared OAS {@code default}.
     *
     * <p>String enum schemas return the raw wire value (e.g.
     * {@code medium}); this is later matched by
     * {@code updateCodegenPropertyEnum} and converted to the typed
     * enum form (e.g. {@code ModeEnum.Medium}). Non-enum integer,
     * number and boolean schemas return their string representation
     * (a valid C# numeric/boolean literal). Non-enum string schemas
     * return the value wrapped in double quotes. All other schemas,
     * and schemas with no default, return null.
     *
     * <p>Emitting the default as a property initializer makes an
     * absent JSON key fall back to the schema default while an
     * explicit JSON null is still preserved: System.Text.Json only
     * overwrites the initializer when the key is present.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    @Override
    public String toDefaultValue(Schema schema) {
        final Schema resolved = ModelUtils.getReferencedSchema(this.openAPI, schema);
        if (resolved.getDefault() == null) {
            return null;
        }
        /* `default: null` on a nullable property is the null literal, not the text "null". */
        if (resolved.getDefault() instanceof com.fasterxml.jackson.databind.JsonNode
                && ((com.fasterxml.jackson.databind.JsonNode) resolved.getDefault()).isNull()) {
            return "null";
        }
        final String dateDefault = toDateDefaultValue(resolved);
        if (dateDefault != null) {
            return dateDefault;
        }
        if (ModelUtils.isArraySchema(resolved) || ModelUtils.isMapSchema(resolved)) {
            return toContainerDefaultValue(resolved);
        }
        final boolean isEnum = resolved.getEnum() != null && !resolved.getEnum().isEmpty();
        if (ModelUtils.isStringSchema(resolved)) {
            if (isEnum) {
                return resolved.getDefault().toString();
            }
            /* A uri property is a System.Uri, so its default is one, not a string (CS0029). */
            if ("uri".equals(resolved.getFormat())) {
                return "new global::System.Uri(\""
                        + escapeStringLiteralBody(String.valueOf(resolved.getDefault())) + "\")";
            }
            return "\"" + escapeStringLiteralBody(String.valueOf(resolved.getDefault())) + "\"";
        }
        if (ModelUtils.isNumberSchema(resolved) && !isEnum) {
            /*
             * The literal must have the field's exact type: a bare
             * double literal does not convert to decimal (CS0664) or
             * float, so decimal-typed numbers get the m suffix and
             * format: float gets f. Plain text keeps the exact value.
             */
            final Object value = resolved.getDefault();
            final String literal = value instanceof java.math.BigDecimal
                    ? ((java.math.BigDecimal) value).toPlainString()
                    : value.toString();
            final String format = resolved.getFormat();
            if ("float".equals(format)) {
                return literal + "f";
            }
            if ("double".equals(format)) {
                return literal;
            }
            return literal + "m";
        }
        if (ModelUtils.isIntegerSchema(resolved)
                || ModelUtils.isNumberSchema(resolved)
                || ModelUtils.isBooleanSchema(resolved)) {
            return resolved.getDefault().toString();
        }
        return null;
    }

    /** {@inheritDoc} */
    @Override
    @Nullable
    protected String formatUnionDefault(
            final String unionType, final int branch, final String branchType, final String literal) {
        if (!branchType.matches("[a-z][a-z0-9]*")) {
            return null;
        }
        final String typed = "long".equals(branchType) && literal.matches("-?[0-9]+")
                ? literal + "L" : literal;
        return "new " + unionType + "((object)" + typed + ")";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatEnumDefault(final String enumType, final String member) {
        return "global::" + packageName + ".Models." + enumType + "." + member;
    }

    /** {@inheritDoc} */
    @Override
    protected String formatDateDefault(final java.time.LocalDate date) {
        return "global::System.DateOnly.Parse(\"" + date
                + "\", global::System.Globalization.CultureInfo.InvariantCulture)";
    }

    /** {@inheritDoc} */
    @Override
    protected String formatDateTimeDefault(final java.time.OffsetDateTime dateTime) {
        return "global::System.DateTimeOffset.Parse(\"" + dateTime
                + "\", global::System.Globalization.CultureInfo.InvariantCulture)";
    }

    /** Builds the model with an object initializer, one property per value the default sets. */
    @Override
    protected String formatModelDefault(
            final String modelType, final List<ModelDefaultField> fields) {
        final List<String> assignments = new ArrayList<>();
        for (final ModelDefaultField field : fields) {
            assignments.add(field.varName + " = " + field.literal);
        }
        return "new global::" + packageName + ".Models." + modelType
                + " { " + String.join(", ", assignments) + " }";
    }

    /** {@inheritDoc} */
    @Override
    protected String inlineEnumType(final CodegenProperty items) {
        /* The enum is nested in its model, so a default names it through the model. */
        return currentModelClassname() + "." + items.datatypeWithEnum;
    }

    /**
     * A discriminator default is rendered as a quoted string (the mapping name). On an enum-typed
     * discriminator that string is not a member of the enum, so the compile fails with CS0029. The
     * default is the enum member whose wire value matches; a value no member carries gives none.
     */
    @Nullable
    @Override
    protected String discriminatorDefaultFor(final CodegenProperty prop, final String literal) {
        if ((!prop.isEnum && !prop.isEnumRef) || !isQuotedDefault(literal)) {
            return literal;
        }
        final String member = enumMemberNameForWire(prop, literal.substring(1, literal.length() - 1));
        if (member == null) {
            return null;
        }
        /* A referenced enum is named through its model namespace by the template, so the default names the bare type. */
        final String enumType = prop.datatypeWithEnum != null ? prop.datatypeWithEnum : prop.dataType;
        return enumType + "." + member;
    }

    /** Whether a rendered default is a double-quoted string literal. */
    private static boolean isQuotedDefault(final String value) {
        return value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"");
    }

    /** The name of the enum member whose wire value is {@code wire}, or null when none carries it. */
    @Nullable
    private static String enumMemberNameForWire(final CodegenProperty prop, final String wire) {
        final Object vars = prop.allowableValues == null ? null : prop.allowableValues.get("enumVars");
        if (!(vars instanceof List)) {
            return null;
        }
        for (final Object entry : (List<?>) vars) {
            if (!(entry instanceof Map)) {
                continue;
            }
            final Map<?, ?> member = (Map<?, ?>) entry;
            final String value = String.valueOf(member.get("value"));
            final String unquoted = isQuotedDefault(value) ? value.substring(1, value.length() - 1) : value;
            if (wire.equals(unquoted)) {
                return String.valueOf(member.get("name"));
            }
        }
        return null;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean rendersInlineEnumDefaults() {
        return true;
    }

    @Override
    @SuppressWarnings("rawtypes")
    protected String formatArrayDefault(
            final Schema schema, final String itemType, final List<String> elements) {
        return "[" + String.join(", ", elements) + "]";
    }

    /** {@inheritDoc} */
    @Override
    @SuppressWarnings("rawtypes")
    protected String formatMapDefault(
            final Schema schema,
            final String valueType,
            final List<Map.Entry<String, String>> entries) {
        final List<String> pairs = new ArrayList<>();
        for (final Map.Entry<String, String> entry : entries) {
            pairs.add("[" + entry.getKey() + "] = " + entry.getValue());
        }
        return "new() { " + String.join(", ", pairs) + " }";
    }

    /**
     * Keeps the enum-reference default value (e.g.
     * {@code StatusEnum.Placed}) as produced by
     * {@code updateCodegenPropertyEnum}, rather than converting it
     * to a string literal as the base-class implementation would.
     */
    @Override
    protected void fixEnumDefaultValue(CodegenProperty prop, CodegenModel model) {
        // no-op: StatusEnum.Placed is the correct C# form
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return sourceFolder;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean setsDiscriminatorParent() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean setsDiscriminatorDefaultOnChildren() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean demotesDiscriminatorFromRequiredVars() {
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String getMapDefaultValueType() {
        return "object";
    }

    /** {@inheritDoc} */
    @Override
    protected Set<String> getNumericDataTypes() {
        return Set.of(
                "int", "uint", "long", "ulong", "short", "ushort",
                "byte", "sbyte", "float", "double", "decimal");
    }

    /** {@inheritDoc} */
    @Override
    protected String enumRawType(final EnumValueKind kind, final boolean isLong) {
        switch (kind) {
            case INTEGER:
                return isLong ? "long" : "int";
            case NUMBER:
                return "double";
            case BOOLEAN:
                return "bool";
            case STRING:
            default:
                return "string";
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>The C# converters print each literal as it stands in a pattern, so a string member carries
     * its own quotes here (the template no longer adds them).
     */
    @Override
    public String formatEnumLiteral(final EnumValueKind kind, final String value) {
        if (kind == EnumValueKind.STRING) {
            return "\"" + escapeEnumStringValue(value) + "\"";
        }
        return super.formatEnumLiteral(kind, value);
    }

    /**
     * The template supplies the quotes (see {@link #toEnumValue}), so the
     * quote is escaped here, unconditionally and after the shared backslash
     * doubling, instead of by {@code quoteEnumValue}.
     */
    @Override
    protected List<String[]> getEnumStringEscapes() {
        return List.<String[]>of(new String[]{"\"", "\\\\\""});
    }

    /** The quote is already escaped by the table, so only wrap the value. */
    @Override
    protected String toServerEnumLiteral(String value) {
        return "\"" + escapeEnumStringValue(value) + "\"";
    }

    /**
     * C# enum templates supply the surrounding double-quotes themselves
     * (e.g. {@code [JsonStringEnumMemberName("{{{value}}}")]}).
     * The base class {@code quoteEnumValue} must therefore be skipped;
     * only escape control characters.
     */
    @Override
    public String toEnumValue(String value, String datatype) {
        if (isNumericEnumDatatype(datatype)) {
            return value;
        }
        return escapeEnumStringValue(value);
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
    protected List<OAuthTestFileSpec> getOAuthTestFileSpecs() {
        return List.of(
                new OAuthTestFileSpec("test/BasicAuthenticatorTest.mustache", "Test", "BasicAuthenticatorTest.cs", OAuthTestCondition.BASIC),
                new OAuthTestFileSpec("test/OAuth2TokenManagerTest.mustache", "Test", "OAuth2TokenManagerTest.cs", OAuthTestCondition.ANY_OAUTH2_OR_OIDC),
                new OAuthTestFileSpec("test/OAuth2AuthCodeAuthenticatorTest.mustache", "Test", "OAuth2AuthorizationCodeAuthenticatorTest.cs", OAuthTestCondition.AUTH_CODE),
                new OAuthTestFileSpec("test/OAuth2ImplicitAuthenticatorTest.mustache", "Test", "OAuth2ImplicitAuthenticatorTest.cs", OAuthTestCondition.IMPLICIT),
                new OAuthTestFileSpec("test/OAuth2ClientCredentialsAuthenticatorTest.mustache", "Test", "OAuth2ClientCredentialsAuthenticatorTest.cs", OAuthTestCondition.CLIENT_CREDENTIALS),
                new OAuthTestFileSpec("test/OAuth2PasswordAuthenticatorTest.mustache", "Test", "OAuth2PasswordAuthenticatorTest.cs", OAuthTestCondition.PASSWORD),
                new OAuthTestFileSpec("test/OpenIdConnectAuthenticatorTest.mustache", "Test", "OpenIdConnectAuthenticatorTest.cs", OAuthTestCondition.OIDC));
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
    @SuppressFBWarnings(
            value = "IMPROPER_UNICODE",
            justification = "Comparing with ASCII-only scheme values")
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final String scopes = formatCSharpScopes(spec.scopes());
        final Map<String, Object> ctx = baseSchemeContext(spec);
        final Map<String, String> envNames = new HashMap<>();
        @SuppressWarnings("unchecked")
        final List<Map<String, Object>> envVars =
                (List<Map<String, Object>>) java.util.Objects.requireNonNull(ctx.get("envVars"));
        for (final Map<String, Object> envVar : envVars) {
            envNames.put(String.valueOf(envVar.get("field")), String.valueOf(envVar.get("envName")));
        }
        final String namespaceSuffix;
        final String superCall;
        final String baseClass = spec.baseClass();
        final String refreshArg =
                spec.refreshUrl() != null ? "new Uri(\"" + spec.refreshUrl() + "\")" : "null";

        if ("BasicAuthenticator".equals(baseClass) || "DigestAuthenticator".equals(baseClass)) {
            superCall = "host, " + credential(envNames, "username") + ", "
                    + credential(envNames, "password");
            namespaceSuffix = null;
        } else if ("BearerAuthenticator".equals(baseClass)) {
            superCall = "host, " + credential(envNames, "token");
            namespaceSuffix = null;
            ctx.put("isBearer", true);
        } else if ("ApiKeyAuthenticator".equals(baseClass)) {
            final String loc = NamingConvention.PASCAL_CASE.apply(
                    spec.keyIn() != null
                            ? spec.keyIn().toLowerCase(Locale.ROOT)
                            : "header");
            superCall =
                    "host, \""
                            + escapeStringLiteralBody(java.util.Objects.toString(spec.keyParamName(), ""))
                            + "\", " + credential(envNames, "apiKey") + ", ApiKeyLocation."
                            + loc;
            namespaceSuffix = null;
        } else if ("OAuth2ClientCredentialsAuthenticator".equals(baseClass)) {
            superCall =
                    "host, " + credential(envNames, "clientId") + ", "
                            + credential(envNames, "clientSecret") + ", new Uri(\""
                            + spec.tokenUrl()
                            + "\"), "
                            + scopes;
            namespaceSuffix = "OAuth";
        } else if ("OAuth2PasswordAuthenticator".equals(baseClass)) {
            superCall =
                    "host, " + credential(envNames, "clientId") + ", "
                            + credential(envNames, "clientSecret") + ", new Uri(\""
                            + spec.tokenUrl()
                            + "\"), " + credential(envNames, "username") + ", "
                            + credential(envNames, "password") + ", "
                            + scopes
                            + ", "
                            + refreshArg;
            namespaceSuffix = "OAuth";
        } else if ("OAuth2AuthorizationCodeAuthenticator".equals(baseClass)) {
            superCall =
                    "host, " + credential(envNames, "clientId") + ", "
                            + credential(envNames, "clientSecret") + ", new Uri(\""
                            + spec.authorizationUrl()
                            + "\"), new Uri(\""
                            + spec.tokenUrl()
                            + "\"), " + credential(envNames, "redirectUri") + ", "
                            + scopes
                            + ", "
                            + refreshArg;
            namespaceSuffix = "OAuth";
        } else if ("OAuth2ImplicitAuthenticator".equals(baseClass)) {
            superCall =
                    "host, " + credential(envNames, "clientId") + ", new Uri(\""
                            + spec.authorizationUrl()
                            + "\"), "
                            + scopes;
            namespaceSuffix = "OAuth";
        } else if ("OAuth2DeviceAuthorizationAuthenticator".equals(baseClass)) {
            superCall =
                    "host, " + credential(envNames, "clientId") + ", new Uri(\""
                            + spec.authorizationUrl()
                            + "\"), new Uri(\""
                            + spec.tokenUrl()
                            + "\"), "
                            + scopes
                            + ", "
                            + refreshArg;
            namespaceSuffix = "OAuth";
        } else if ("OpenIdConnectAuthenticator".equals(baseClass)) {
            superCall =
                    "host, new Uri(\""
                            + spec.openIdConnectUrl()
                            + "\"), " + credential(envNames, "clientId") + ", "
                            + credential(envNames, "clientSecret") + ", "
                            + credential(envNames, "redirectUri") + ", []";
            namespaceSuffix = "OAuth";
        } else {
            LOGGER.warn("Unsupported scheme base class: {}", baseClass);
            return "";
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
        ctx.put("credentialParams", credentialParams);
        ctx.put("superCall", superCall);
        if (namespaceSuffix != null) {
            ctx.put("namespaceSuffix", namespaceSuffix);
        }
        /* D190: the declared metadata URL becomes a const on the class and a test row. */
        final String metadataUrlLiteral = Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))
                ? escapeStringLiteralBody(String.valueOf(ctx.get("oauth2MetadataUrl")))
                : null;
        if (metadataUrlLiteral != null) {
            ctx.put("oauth2MetadataUrlLiteral", metadataUrlLiteral);
        }
        if (spec.isPrimary()) {
            recordSchemeAuthTest(spec, namespaceSuffix, envVars, metadataUrlLiteral);
        }
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /** Whether a credential field is a {@code Uri} in C#, read from its variable as text. */
    private static boolean isUriField(final String field) {
        return "redirectUri".equals(field);
    }

    /**
     * The expression that resolves one credential field: the argument, else its environment
     * variable, else a failure. A {@code Uri} field is parsed from the variable's text.
     */
    private static String credential(final Map<String, String> envNames, final String field) {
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
            @Nullable final String namespaceSuffix,
            final List<Map<String, Object>> envVars,
            @Nullable final String metadataUrlLiteral) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", spec.schemeClass() + spec.oauthSuffix() + "Authenticator");
        entry.put("hasOAuth2MetadataUrl", metadataUrlLiteral != null);
        if (metadataUrlLiteral != null) {
            entry.put("oauth2MetadataUrlLiteral", metadataUrlLiteral);
        }
        final String emptyVariableBhv = EMPTY_VARIABLE_BHV.getOrDefault((String) entry.get("className"), "");
        entry.put("emptyVariableBhv", emptyVariableBhv);
        entry.put("hasEmptyVariableBhv", !emptyVariableBhv.isEmpty());
        if (namespaceSuffix != null) {
            entry.put("namespaceSuffix", namespaceSuffix);
        }
        entry.put("isBasic", "BasicAuthenticator".equals(spec.baseClass()));
        entry.put("isBearer", "BearerAuthenticator".equals(spec.baseClass()));
        entry.put("isDigest", "DigestAuthenticator".equals(spec.baseClass()));
        entry.put("isApiKey", "ApiKeyAuthenticator".equals(spec.baseClass()));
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
                scheme.put("className", spec.schemeClass() + spec.oauthSuffix() + "Authenticator");
                if (spec.isOAuth()) {
                    scheme.put("namespaceSuffix", "OAuth");
                }
                clientSchemes.add(scheme);
            }
        }
        additionalProperties.put("clientSchemes", clientSchemes);
        additionalProperties.put("hasClientSchemes", !clientSchemes.isEmpty());
        additionalProperties.put("tupleTypes", tupleTypes());
    }

    /**
     * The tuple components of the document, in component order (D188, #85). A tuple has no named
     * type in C#: every property and parameter that refers to it is typed by its positional type,
     * and the object serializer registers one converter per tuple in its default options.
     */
    private List<Map<String, Object>> tupleTypes() {
        final List<Map<String, Object>> tuples = new ArrayList<>();
        if (openAPI == null
                || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return tuples;
        }
        for (final String name : openAPI.getComponents().getSchemas().keySet()) {
            final Map<String, Object> tuple = tupleSpec(name);
            if (tuple != null) {
                tuples.add(tuple);
            }
        }
        return tuples;
    }

    /**
     * Maps a component name to its type name. A tuple component is named by its positional type,
     * so every reference to it (a property, a parameter, a response, an array item) is typed as the
     * tuple; any other name is mapped as before.
     */
    @Override
    public String toModelName(final String name) {
        final Map<String, Object> tuple = tupleSpec(name);
        final Object type = tuple == null ? null : tuple.get("tupleType");
        return type instanceof String ? (String) type : super.toModelName(name);
    }

    /** The positional type of the tuple component {@code name}, or null when it is not a tuple. */
    @Nullable private Map<String, Object> tupleSpec(final String name) {
        if (name == null) {
            return null;
        }
        if (tupleSpecs.containsKey(name)) {
            return tupleSpecs.get(name);
        }
        if (openAPI == null
                || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null
                || tupleInProgress.contains(name)) {
            return null;
        }
        final Schema<?> schema = openAPI.getComponents().getSchemas().get(name);
        if (schema == null
                || schema.getExtensions() == null
                || !Boolean.TRUE.equals(schema.getExtensions().get(NormalizePrefixItemsRule.X_TUPLE))) {
            return null;
        }
        tupleInProgress.add(name);
        final Map<String, Object> spec;
        try {
            spec = buildTupleSpec(name, schema);
        } finally {
            tupleInProgress.remove(name);
        }
        if (spec != null) {
            tupleSpecs.put(name, spec);
        }
        return spec;
    }

    /**
     * Builds the positional type, the element list and the snippets the converter and the test
     * template need. The slots keep the order of the prefixItems, and each slot's type is the
     * normal mapping of its item schema. A tuple of one element is ValueTuple of T, because (T)
     * is not a tuple in C#.
     */
    @SuppressWarnings("rawtypes")
    @Nullable private Map<String, Object> buildTupleSpec(final String name, final Schema<?> schema) {
        final Map<String, Schema> items = schema.getProperties();
        if (items == null || items.isEmpty()) {
            return null;
        }
        final List<Map<String, Object>> elements = new ArrayList<>();
        final List<String> types = new ArrayList<>();
        final List<String> locals = new ArrayList<>();
        final List<String> samples = new ArrayList<>();
        for (final Schema item : items.values()) {
            final String dataType =
                    item.get$ref() != null
                            ? toModelName(ModelUtils.getSimpleRef(item.get$ref()))
                            : getTypeDeclaration(item);
            final int index = types.size();
            final String sample = tupleSampleLiteral(dataType);
            elements.add(
                    Map.of(
                            "number", index + 1,
                            "index", index,
                            "dataType", dataType,
                            "sample", sample));
            types.add(dataType);
            locals.add("item" + (index + 1));
            samples.add(sample);
        }
        final int arity = types.size();
        final String localList = String.join(", ", locals);
        final String tupleType =
                arity == 1
                        ? "ValueTuple<" + types.get(0) + ">"
                        : "(" + String.join(", ", types) + ")";
        final String bindings =
                arity == 1 ? "var item1 = value.Item1;" : "var (" + localList + ") = value;";
        final String construct =
                arity == 1 ? "new ValueTuple<" + types.get(0) + ">(item1)" : "(" + localList + ")";
        final String sampleExpr =
                arity == 1
                        ? "new ValueTuple<" + types.get(0) + ">(" + samples.get(0) + ")"
                        : "(" + String.join(", ", samples) + ")";
        final Map<String, Object> spec = new HashMap<>();
        spec.put("classname", super.toModelName(name));
        spec.put("converterName", super.toModelName(name) + "TupleConverter");
        spec.put("tupleType", tupleType);
        spec.put("arity", arity);
        spec.put("elements", elements);
        spec.put("bindings", bindings);
        spec.put("construct", construct);
        spec.put("sampleExpr", sampleExpr);
        spec.put("wrongLengthJson", "[" + "null,".repeat(arity) + "null]");
        return spec;
    }

    /** A C# literal of a neutral sample value for a tuple element of the given type. */
    private static String tupleSampleLiteral(final String dataType) {
        switch (dataType) {
            case "decimal":
                return "1.5m";
            case "double":
                return "1.5d";
            case "float":
                return "1.5f";
            case "int":
                return "7";
            case "long":
                return "7L";
            case "bool":
                return "true";
            case "string":
                return "\"sample\"";
            default:
                return "default(" + dataType + ")";
        }
    }

    /** The positional types of every tuple component, for the property marking. */
    private Set<String> tupleTypeStrings() {
        final Set<String> types = new HashSet<>();
        for (final Map<String, Object> spec : tupleSpecs.values()) {
            types.add((String) spec.get("tupleType"));
        }
        return types;
    }

    /** {@inheritDoc} */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    private static String formatCSharpScopes(@Nullable Map<String, String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return "[]";
        }
        return "[\"" + String.join("\", \"", scopes.keySet()) + "\"]";
    }

    /** The members System.Object declares, which an option property must not hide (CS0108). */
    @Override
    protected Set<String> rootObjectMemberNames() {
        return Set.of("ToString", "Equals", "GetHashCode", "GetType", "MemberwiseClone", "Finalize");
    }

    /**
     * The members a generated model may not declare as a property: the ones System.Object declares
     * (a property of the same name hides them, CS0108), and {@code Clone}, which a record may not
     * declare (CS8859), and {@code HashCode}, which reads as a property of {@code GetHashCode}
     * (CA1721). A model property of such a name takes a numeric suffix.
     */
    @Override
    protected Set<String> reservedMemberNames() {
        return Set.of(
                "ToString",
                "Equals",
                "GetHashCode",
                "GetType",
                "MemberwiseClone",
                "Finalize",
                "Clone",
                "HashCode");
    }

    /** {@inheritDoc} */
    @Override
    protected String generateOptionsFileContent(
            CodegenOperation op, List<CodegenParameter> optionsParams, String className) {
        /* The shared pass that attaches the named examples runs after the
         * options files are written, so attach them to these parameters first. */
        capturePluralExamplesForParameters(optionsParams);
        final List<Map<String, Object>> params = new ArrayList<>();
        boolean hasAnyModelImports = false;
        for (final CodegenParameter p : optionsParams) {
            final Map<String, Object> param = new HashMap<>();
            param.put("paramName", p.paramName);
            param.put("baseName", p.baseName);
            param.put("pascalParamName", accessorName(NamingConvention.PASCAL_CASE.apply(p.paramName)));
            param.put("dataType", p.dataType);
            param.put("required", p.required);
            param.put("requiredNullable", isRequiredNullableQuery(p));
            param.put("deprecated", p.isDeprecated);
            if (p.description != null && !p.description.isEmpty()) {
                param.put("description", p.description);
            }
            final Object pluralExamples =
                    p.vendorExtensions == null ? null : p.vendorExtensions.get("pluralExamples");
            if (pluralExamples != null) {
                param.put("pluralExamples", pluralExamples);
            }
            params.add(param);
            /* A content-based parameter (content: application/json) carries
             * the model type in dataType only; baseType stays null. */
            if (p.dataType != null && componentModelNames().contains(p.dataType)) {
                hasAnyModelImports = true;
            }
            if (!p.isPrimitiveType
                    && !p.isArray
                    && !p.isMap
                    && p.baseType != null
                    && !languageSpecificPrimitives.contains(p.baseType)) {
                hasAnyModelImports = true;
            }
            // A $ref to a top-level enum carries its enum type name in dataType
            // (baseType is null) and the generated enum lives in the Models
            // namespace, so the Options class still needs the Models import.
            if (p.isEnumRef
                    && p.dataType != null
                    && !languageSpecificPrimitives.contains(p.dataType)) {
                hasAnyModelImports = true;
            }
            if ((p.isArray || p.isMap)
                    && p.items != null
                    && p.items.baseType != null
                    && !p.items.isPrimitiveType
                    && !languageSpecificPrimitives.contains(p.items.baseType)) {
                hasAnyModelImports = true;
            }
        }

        final Map<String, Object> context = new HashMap<>();
        context.put("packageName", packageName);
        context.put("className", className);
        context.put("operationId", op.operationId);
        /* A paged operation's Options object can copy itself with another cursor, so every page is
         * sent with its own cursor. */
        final Object opDecorators = op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
        final Object pagination =
                opDecorators instanceof Map ? ((Map<?, ?>) opDecorators).get("pagination") : null;
        if (pagination instanceof Map && cursorOptionStyle((Map<?, ?>) pagination)) {
            final Object cursor = ((Map<?, ?>) pagination).get("requestParam");
            context.put("hasCopy", true);
            context.put("cursorType", ((Map<?, ?>) pagination).get("cursorType") + "?");
            for (final Map<String, Object> param : params) {
                param.put("isCursor", java.util.Objects.equals(param.get("baseName"), cursor));
            }
        }
        context.put("params", params);
        context.put("hasModelImports", hasAnyModelImports);
        return renderOptionsTemplate("api/options.mustache", context);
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
     * URI subformat discrimination: only {@code format: uri} maps to
     * {@code System.Uri}. The {@code uri-reference} format may be relative
     * and {@code uri-template} contains RFC 6570 placeholders, so both stay
     * as plain {@code string}. See
     * {@link AbstractBetterCodegen#keepStringForUriSubformats}.
     */
    @Override
    public void postProcessModelProperty(
            org.openapitools.codegen.CodegenModel model,
            org.openapitools.codegen.CodegenProperty property) {
        super.postProcessModelProperty(model, property);
        keepStringForUriSubformats(property, "string");
        routeFreeFormObjectThroughStructuralEquality(property);
    }

    /**
     * A free-form {@code type: object} property (no declared properties) decodes to a JSON element,
     * which {@code EqualityComparer<object>} compares by its document and position, so two decodes
     * of the same JSON are never equal. Flagging it as an any-type makes the model compare and hash
     * it by content through {@code ObjectSerializer.StructuralEquals}, like the any-type properties.
     * A free-form container already compares structurally, so only a bare value is flagged.
     */
    static void routeFreeFormObjectThroughStructuralEquality(
            final org.openapitools.codegen.CodegenProperty property) {
        if (property.isFreeFormObject && !property.isContainer) {
            property.isAnyType = true;
        }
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
                markBinaryUpload(op);
                markMultipartFiles(op);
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
        for (final CodegenOperation op : ops) {
            if (op.vendorExtensions == null) {
                op.vendorExtensions = new HashMap<>();
            }
            final Object existing = op.vendorExtensions.get("op");
            final Map<String, Object> deco =
                    existing instanceof Map ? (Map<String, Object>) existing : new HashMap<>();
            final Object sigArgs = deco.get("signatureArgs");
            boolean hasArgs = false;
            if (sigArgs instanceof List) {
                final List<Map<String, Object>> reordered =
                        serverBeforeOptions((List<Map<String, Object>>) sigArgs);
                deco.put("signatureArgs", reordered);
                hasArgs = !reordered.isEmpty();
            }
            final boolean multiConsume = offersRequestContentTypeSelector(op);
            deco.put("cancellationLeadComma", hasArgs || multiConsume);
            op.vendorExtensions.put("op", deco);
            markBinaryStream(op, deco);
            markPaginator(deco);
            reorderAuthMethodsToSpecOrder(op, deco);
            flagJsonContent(op.pathParams);
            flagJsonContent(op.headerParams);
            flagJsonContent(op.cookieParams);
            writeResponseHeadersFile(op, deco);
        }
        return result;
    }

    /**
     * D168: writes the {@code <OperationId>ResponseHeaders} class of an operation whose success
     * responses declare headers, next to its Options class. A header read as a string (any schema
     * that is not a number or a boolean) is typed {@code string}, so a format the parser does not
     * read never gives a property the value cannot be assigned to.
     */
    @SuppressWarnings("unchecked")
    private void writeResponseHeadersFile(final CodegenOperation op, final Map<String, Object> deco) {
        final Object declared = deco.get("responseHeaders");
        if (!Boolean.TRUE.equals(deco.get("hasResponseHeaders")) || !(declared instanceof List)) {
            return;
        }
        final String className = String.valueOf(deco.get("responseHeadersClassName"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        boolean hasParsed = false;
        int index = 0;
        for (final Map<String, Object> source : (List<Map<String, Object>>) declared) {
            final Map<String, Object> row = new HashMap<>(source);
            final boolean isString = Boolean.TRUE.equals(source.get("isString"));
            final boolean isArray = Boolean.TRUE.equals(source.get("isArray"));
            final boolean setCookie = isSetCookie(String.valueOf(source.get("wireName")));
            final String itemType = isString
                    ? "string"
                    : Boolean.TRUE.equals(source.get("isDateTime"))
                            ? "DateTimeOffset" : String.valueOf(source.get("itemDataType"));
            row.put("itemType", itemType);
            row.put("isSetCookie", setCookie);
            row.put("fieldType", setCookie ? "List<string>" : isArray ? "List<" + itemType + ">" : itemType);
            row.put("propertyName", NamingConvention.PASCAL_CASE.apply(String.valueOf(source.get("varName"))));
            row.put("localName", "header" + index);
            hasParsed |= !isString && !setCookie;
            rows.add(row);
            index++;
        }
        final Map<String, Object> context = new HashMap<>();
        context.put("packageName", packageName);
        context.put("className", className);
        context.put("operationId", op.operationId);
        context.put("rows", rows);
        context.put("hasParsed", hasParsed);
        final String filePath = getOptionsFilePath(op.operationId, className);
        writeFile(filePath, renderOptionsTemplate("api/response_headers.mustache", context));
        postProcessFile(Path.of(filePath).toFile(), "source");
    }

    /**
     * Whether a header name is {@code Set-Cookie}, in any case. It is compared without a case mapping,
     * which SpotBugs rejects in the generator (IMPROPER_UNICODE).
     */
    private static boolean isSetCookie(final String name) {
        return name.length() == "set-cookie".length() && name.regionMatches(true, 0, "set-cookie", 0, name.length());
    }

    /**
     * A style whose request carries a cursor option that the next page copies: a token or id cursor,
     * or an offset or page number. The Options object gets {@code WithCursor} for these.
     */
    private static boolean cursorOptionStyle(final Map<?, ?> pagination) {
        return Boolean.TRUE.equals(pagination.get("isToken"))
                || Boolean.TRUE.equals(pagination.get("isId"))
                || Boolean.TRUE.equals(pagination.get("isOffset"))
                || Boolean.TRUE.equals(pagination.get("isPage"));
    }

    /**
     * A paged operation returns a {@code Paginator<Item, Cursor?>}: the cursor type argument is the
     * type of the cursor parameter made nullable (an int for an offset or page number), and
     * {@code string?} for a URL-driven list (a {@code Link} header or a next URL in the body), whose
     * pages carry no cursor. The shared detector computes the rest.
     */
    @SuppressWarnings("unchecked")
    static void markPaginator(final Map<String, Object> deco) {
        final Object pagination = deco.get("pagination");
        if (!(pagination instanceof Map)) {
            return;
        }
        final Map<String, Object> p = (Map<String, Object>) pagination;
        final String cursor = Boolean.TRUE.equals(p.get("isUrlPaged")) ? "string" : String.valueOf(p.get("cursorType"));
        p.put("csCursorType", cursor + "?");
        if (p.get("requestParamName") != null) {
            p.put("csRequestParamPascal", NamingConvention.PASCAL_CASE.apply(String.valueOf(p.get("requestParamName"))));
        }
        p.put("csPaginatorType", "Paginator<" + p.get("itemType") + ", " + cursor + "?>");
    }

    /**
     * A multipart file parameter of an operation is a {@code BodySource} (a list of them for a
     * multi-file field), in every signature, so a file is streamed rather than read whole. Only the
     * operation's parameters change: a model keeps {@code System.IO.Stream} for the same property.
     *
     * @param op the operation to mark
     */
    static void markMultipartFiles(final CodegenOperation op) {
        if (!op.isMultipart) {
            return;
        }
        retypeFileParams(op.formParams);
        retypeFileParams(op.allParams);
    }

    private static void retypeFileParams(@Nullable final List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            final boolean file =
                    p.isFormParam
                            && (p.isFile
                                    || p.isBinary
                                    || (p.isArray
                                            && p.items != null
                                            && (p.items.isFile || p.items.isBinary)));
            if (!file) {
                continue;
            }
            final String type = p.isArray ? "List<BodySource>" : "BodySource";
            p.dataType = type;
            p.baseType = "BodySource";
            p.datatypeWithEnum = type;
        }
    }

    /**
     * A raw binary request body is a {@code BodySource}: the operation takes it, in every signature,
     * instead of a {@code Stream}. It runs before the shared pass, which copies the body type into
     * the signature arguments. Multipart and every other body kind keep the type the spec maps.
     */
    static void markBinaryUpload(final CodegenOperation op) {
        final CodegenParameter body = op.bodyParam;
        if (body == null
                || !body.isBinary
                || op.isMultipart
                || (op.formParams != null && !op.formParams.isEmpty())) {
            return;
        }
        body.dataType = "BodySource";
        body.baseType = "BodySource";
        body.datatypeWithEnum = "BodySource";
        if (op.allParams != null) {
            for (final CodegenParameter p : op.allParams) {
                if (p.isBodyParam) {
                    p.dataType = "BodySource";
                    p.baseType = "BodySource";
                    p.datatypeWithEnum = "BodySource";
                }
            }
        }
    }

    /**
     * A binary success response is returned as a {@code ByteStream} by the one operation method
     * (D119), so the return type becomes {@code ByteStream} and the decorator
     * {@code streamsBinary} tells the template to call {@code InvokeApiForStreamAsync}.
     */
    static void markBinaryStream(final CodegenOperation op, final Map<String, Object> deco) {
        final Object kind = deco.get("streamKind");
        final boolean binary = "binary".equals(kind);
        final boolean streamOnly = Boolean.TRUE.equals(deco.get("streamOnly"));
        final boolean sse = "sse".equals(kind) && streamOnly;
        final boolean jsonLines = "jsonlines".equals(kind) && streamOnly;
        deco.put("streamsBinary", binary);
        deco.put("streamsSse", sse);
        deco.put("streamsJsonLines", jsonLines);
        deco.put("isStreamCall", binary || sse || jsonLines);
        if (binary) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        }
        if (sse || jsonLines) {
            final boolean text = sse && Boolean.TRUE.equals(deco.get("streamEventIsText"));
            final Object declared = deco.get("streamItemType");
            final String item = !text && declared != null ? declared.toString() : "string";
            deco.put("streamTyped", !"string".equals(item));
            deco.put("streamItemCs", item);
            op.returnType = (sse ? "SseStream<" : "JsonLinesStream<") + item + ">";
            op.returnBaseType = sse ? "SseStream" : "JsonLinesStream";
        }
    }

    /**
     * Hands the README and SKILLS the first operation that returns a {@code ByteStream}, as
     * {@code binaryStreamOperation} (with {@code binaryStreamGroup}, its operations map, and
     * {@code hasBinaryStreamOperation}), so the Streaming example calls a real operation of the
     * spec under generation. Nothing is rendered when the spec has none.
     */
    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        final String[] flags = {"streamsBinary", "streamsSse", "streamsJsonLines", "hasPagesMethod"};
        final String[] names = {"binaryStream", "sseStream", "jsonLinesStream", "paged"};
        for (int kind = 0; kind < flags.length; kind++) {
            CodegenOperation found = null;
            Object group = null;
            final Object apiInfo = objs.get("apiInfo");
            if (apiInfo instanceof Map) {
                final Object apis = ((Map<String, Object>) apiInfo).get("apis");
                if (apis instanceof List) {
                    for (final Object api : (List<Object>) apis) {
                        final Object operations = ((Map<String, Object>) api).get("operations");
                        if (!(operations instanceof Map)) {
                            continue;
                        }
                        final Object list = ((Map<String, Object>) operations).get("operation");
                        if (!(list instanceof List)) {
                            continue;
                        }
                        for (final Object candidate : (List<Object>) list) {
                            final CodegenOperation op = (CodegenOperation) candidate;
                            final Object decorators =
                                    op.vendorExtensions == null ? null : op.vendorExtensions.get("op");
                            if (found == null
                                    && decorators instanceof Map
                                    && Boolean.TRUE.equals(
                                            ((Map<String, Object>) decorators).get(flags[kind]))) {
                                found = op;
                                group = operations;
                            }
                        }
                    }
                }
            }
            final String name = names[kind];
            objs.put(
                    "has" + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Operation",
                    found != null);
            if (found != null) {
                objs.put(name + "Operation", found);
                objs.put(name + "Group", group);
            }
        }
        return super.postProcessSupportingFileData(objs);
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

    /**
     * Returns the operation signature arguments with the per-operation server placed before the
     * optional-parameters object: required parameters, then server, then options. A required
     * options object stays before the server, because C# optional arguments must come last.
     *
     * @param args the shared signature arguments (path, body, options, server)
     * @return a new list with the server entry directly before the options entry
     */
    static List<Map<String, Object>> serverBeforeOptions(final List<Map<String, Object>> args) {
        for (final Map<String, Object> arg : args) {
            if (Boolean.TRUE.equals(arg.get("isOptions"))
                    && !Boolean.TRUE.equals(arg.get("nullable"))) {
                /* A required options object (it holds a required parameter) is a required
                 * argument, and C# requires every optional argument to come after it. */
                return new ArrayList<>(args);
            }
        }
        final List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Object> options = null;
        for (final Map<String, Object> arg : args) {
            if (Boolean.TRUE.equals(arg.get("isOptions"))) {
                options = arg;
            } else if (Boolean.TRUE.equals(arg.get("isServer"))) {
                result.add(arg);
                if (options != null) {
                    result.add(options);
                    options = null;
                }
            } else {
                result.add(arg);
            }
        }
        if (options != null) {
            result.add(options);
        }
        return result;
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
     * Marks each model file that references an {@code [Obsolete]} member so the
     * template can emit a single file-level {@code #pragma warning disable
     * CS0618} on exactly those files.
     *
     * <p>Generated models must still initialize, compare, hash, and serialize
     * their own deprecated properties — and properties whose element type is a
     * deprecated schema — which the C# compiler flags as CS0618. The
     * {@code // <auto-generated/>} header does not silence CS0618 (it is a
     * core compiler diagnostic, not an analyzer), so a file-scoped pragma is
     * the correct file-level directive. It is emitted only where the finding
     * genuinely occurs; clean model files carry no pragma.
     */
    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);

        /* A tuple has no named type, so its component produces no model file; every reference
         * to it already carries the positional type (see toModelName). */
        for (final ModelsMap modelsMap : result.values()) {
            modelsMap.getModels()
                    .removeIf(
                            modelMap ->
                                    Boolean.TRUE.equals(
                                            modelMap.getModel().vendorExtensions.get("isTuple")));
        }
        result.values().removeIf(modelsMap -> modelsMap.getModels().isEmpty());
        final Set<String> tupleTypes = tupleTypeStrings();

        final Set<String> deprecatedModels = new HashSet<>();
        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (model.isDeprecated) {
                    deprecatedModels.add(model.classname);
                }
            }
        }

        for (final ModelsMap modelsMap : result.values()) {
            for (final ModelMap modelMap : modelsMap.getModels()) {
                final CodegenModel model = modelMap.getModel();
                if (referencesDeprecatedMember(model, deprecatedModels)) {
                    modelMap.put("referencesDeprecated", true);
                }
                markValueTypeReferences(model, tupleTypes);
                markGuardedRequiredProperties(model);
                markObsoleteAttribute(model);
            }
        }
        return result;
    }

    /**
     * Decides which deprecated properties carry {@code [Obsolete]}. C# rejects the attribute on a
     * {@code required} member (CS9042, an error that {@code --warnaserror} does not change), so a
     * deprecated property written with the {@code required} keyword keeps its deprecation in the
     * doc remark only, as a deprecated Options parameter does (T2-3). A defaulted required
     * property has no {@code required} keyword, so it keeps the attribute.
     */
    static void markObsoleteAttribute(final CodegenModel model) {
        for (final CodegenProperty property : model.vars) {
            property.vendorExtensions.put("obsoleteAttribute", carriesObsoleteAttribute(property));
        }
    }

    /**
     * Returns {@code true} when a property's generated member carries {@code [Obsolete]}: it is
     * deprecated and is not a {@code required} member (see {@link #markObsoleteAttribute}).
     */
    static boolean carriesObsoleteAttribute(final CodegenProperty property) {
        final boolean hasDefault = property.defaultValue != null && !property.defaultValue.isEmpty();
        final boolean requiredMember = property.required && !hasDefault;
        return property.deprecated && !requiredMember;
    }

    /** The C# value types a string format maps to: {@code uuid} is Guid, {@code date-time} is DateTimeOffset. */
    private static final Set<String> VALUE_TYPE_SCALARS =
            Set.of("Guid", "DateTimeOffset", "DateOnly", "TimeOnly", "TimeSpan");

    /**
     * Whether a data type is one of the {@link #VALUE_TYPE_SCALARS}. A required property of such a
     * type cannot be null, so it takes no null guard.
     */
    static boolean isValueTypeScalar(@Nullable final String dataType) {
        return dataType != null && VALUE_TYPE_SCALARS.contains(dataType);
    }

    /**
     * Flags the properties whose type is a value type named by reference: an enum, a tuple
     * (ValueTuple), or a value type a format maps to (a uuid or a date-time). The model template
     * gives such a required property no null guard, because a value type cannot be null, and the
     * guarded-property check skips it.
     */
    private static void markValueTypeReferences(
            final CodegenModel model, final Set<String> tupleTypes) {
        for (final CodegenProperty property : model.vars) {
            final boolean tuple = !property.isContainer && tupleTypes.contains(property.dataType);
            final boolean scalar = !property.isContainer && isValueTypeScalar(property.dataType);
            if (property.isEnumRef || tuple || scalar) {
                property.vendorExtensions.put("valueTypeRef", true);
            }
        }
    }

    /**
     * Flags the required, non-null reference properties whose null is refused at decode
     * (F316). The model keeps no check in its constructors or init accessors; the flag makes
     * the template emit one {@code OnDeserialized} check per flagged property, so a wrong
     * value fails loudly only when a payload is decoded. The conditions mirror the template's
     * choice of a guarded backing field.
     */
    private static void markGuardedRequiredProperties(final CodegenModel model) {
        boolean any = false;
        for (final CodegenProperty property : model.vars) {
            if (Boolean.TRUE.equals(property.vendorExtensions.get("x-inherited"))) {
                // A classic allOf child reads an inherited property through its base,
                // whose OnDeserialized owns the check (the backing field is private to it).
                continue;
            }
            final boolean hasDefault =
                    property.defaultValue != null && !property.defaultValue.isEmpty();
            final boolean referenceTyped =
                    property.isContainer
                            || !property.isPrimitiveType
                            || property.isString
                            || property.isByteArray
                            || property.isBinary;
            if (property.required
                    && !hasDefault
                    && !property.isNullable
                    && !property.isEnum
                    && !Boolean.TRUE.equals(property.vendorExtensions.get("valueTypeRef"))
                    && referenceTyped) {
                property.vendorExtensions.put("guardedRequired", true);
                any = true;
            }
        }
        if (any) {
            model.vendorExtensions.put("hasGuardedRequired", true);
        }
    }

    /**
     * Returns {@code true} when generating {@code model} produces a reference
     * to an {@code [Obsolete]} member: the model itself is deprecated, it has a
     * deprecated property, or a property's (element) type is a deprecated
     * schema.
     */
    private static boolean referencesDeprecatedMember(
            CodegenModel model, Set<String> deprecatedModels) {
        if (model.isDeprecated) {
            return true;
        }
        for (final CodegenProperty prop : model.allVars) {
            if (carriesObsoleteAttribute(prop)
                    || deprecatedModels.contains(prop.complexType)
                    || (prop.items != null && deprecatedModels.contains(prop.items.complexType))) {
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

    // =========================================================================
    // Import derivation (issue #297, theme 1). Only the model and enum source files, which
    // models/model.mustache renders, derive their using directives. The generated project
    // has ImplicitUsings on, so System, System.Collections.Generic, System.IO, System.Linq,
    // System.Net.Http, System.Threading and System.Threading.Tasks are never written as usings.
    // GenerateDocumentationFile turns IDE0005 on in the build, so an unused using fails the build
    // as much as a missing one does; the derived list has to be exact.
    // =========================================================================

    private static final String JSON_NAMESPACE = "System.Text.Json";
    private static final String JSON_SERIALIZATION_NAMESPACE = "System.Text.Json.Serialization";

    /** A top-level using directive: a plain dotted namespace, with no alias and no static. */
    private static final Pattern USING_DIRECTIVE =
            Pattern.compile("^using ([A-Za-z_][A-Za-z0-9_.]*);$");

    /** C# comments are line comments, block comments and quoted literals; see the delimiters. */
    private static final ImportDeriver.Delimiters CSHARP_DELIMITERS =
            new ImportDeriver.Delimiters("//", "/*", "*/", "\"'");

    /**
     * The library types the model and enum templates name without a qualifier, each with the
     * namespace that declares it. The qualified uses ({@code global::System.*}) need no import.
     */
    @Override
    protected Map<String, String> libraryTypeImports() {
        final Map<String, String> types = new LinkedHashMap<>();
        for (String name : List.of(
                "JsonDocument",
                "JsonElement",
                "JsonException",
                "JsonProperty",
                "JsonSerializer",
                "JsonSerializerOptions",
                "JsonTokenType",
                "JsonValueKind",
                "Utf8JsonReader",
                "Utf8JsonWriter")) {
            types.put(name, JSON_NAMESPACE);
        }
        for (String name : List.of(
                "IJsonOnDeserialized",
                "JsonConstructor",
                "JsonConverter",
                "JsonExtensionData",
                "JsonIgnore",
                "JsonIgnoreCondition",
                "JsonInclude",
                "JsonNumberHandling",
                "JsonPropertyName",
                "JsonPropertyOrder",
                "JsonRequired",
                "JsonStringEnumMemberName")) {
            types.put(name, JSON_SERIALIZATION_NAMESPACE);
        }
        return types;
    }

    /**
     * Nothing is kept beyond the identifiers a file uses: the model and enum templates write only
     * the usings they need, and an unused one is a build error (see above).
     */
    @Override
    protected Set<String> neverDropImports() {
        return Set.of();
    }

    /** Claims the model and enum source files and no other file. */
    @Override
    @Nullable
    protected ImportDeriver.Delimiters importDelimiters(final String relativePath) {
        return isModelSourceFile(relativePath) ? CSHARP_DELIMITERS : null;
    }

    /** The C# import syntax: {@code using Namespace;}. */
    @Override
    protected String formatImportLine(final String importPath) {
        return "using " + importPath + ";";
    }

    /** The namespaces named by the top-level using directives above the file's namespace line. */
    @Override
    protected Set<String> presentImports(final String relativePath, final String fileText) {
        final Set<String> present = new TreeSet<>();
        for (String line : fileText.split("\n", -1)) {
            if (line.startsWith("namespace ")) {
                break;
            }
            final Matcher using = USING_DIRECTIVE.matcher(line);
            if (using.matches()) {
                present.add(using.group(1));
            }
        }
        return present;
    }

    /**
     * Replaces the top-level using directives with the derived ones, in the place of the first
     * existing one, or before the namespace line when there is none. Every other line is kept as it
     * is. System namespaces come first, as the generated code's style does. A model import (a
     * sibling type in the file's own namespace) is never written, since it needs no using.
     */
    @Override
    protected String rewriteImportBlock(
            final String relativePath, final String fileText, final SortedSet<String> imports) {
        final String[] lines = fileText.split("\n", -1);
        int namespaceLine = -1;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].startsWith("namespace ")) {
                namespaceLine = i;
                break;
            }
        }
        if (namespaceLine < 0) {
            return fileText;
        }
        final List<String> block = new ArrayList<>();
        for (String path : orderedUsings(imports)) {
            block.add(formatImportLine(path));
        }
        final List<String> out = new ArrayList<>();
        boolean written = false;
        boolean afterUsing = false;
        for (int i = 0; i < namespaceLine; i++) {
            final String line = lines[i];
            if (USING_DIRECTIVE.matcher(line).matches()) {
                if (!written) {
                    out.addAll(block);
                    written = true;
                }
                afterUsing = true;
                continue;
            }
            if (afterUsing && block.isEmpty() && line.isEmpty()) {
                afterUsing = false;
                continue;
            }
            afterUsing = false;
            out.add(line);
        }
        if (!written && !block.isEmpty()) {
            out.addAll(block);
            out.add("");
        }
        for (int i = namespaceLine; i < lines.length; i++) {
            out.add(lines[i]);
        }
        return String.join("\n", out);
    }

    /** System namespaces first, then the rest, each in the order the deriver gave. */
    private List<String> orderedUsings(final SortedSet<String> imports) {
        final String modelPrefix = modelPackage + ".";
        final List<String> ordered = new ArrayList<>();
        for (String path : imports) {
            if (path.startsWith("System.") && !path.startsWith(modelPrefix)) {
                ordered.add(path);
            }
        }
        for (String path : imports) {
            if (!path.startsWith("System.") && !path.startsWith(modelPrefix)) {
                ordered.add(path);
            }
        }
        return ordered;
    }

    /**
     * Whether {@code relativePath} is a file directly in the models folder, that is
     * {@code <source>/<package>/Models/<Name>.cs}. The folders come from the configured names.
     */
    private boolean isModelSourceFile(final String relativePath) {
        final String folder =
                Path.of(sourceFolder, packageName.replace(".", "/"), modelPackage)
                                .toString()
                                .replace('\\', '/')
                        + "/";
        final String padded = "/" + relativePath.replace('\\', '/');
        final int at = padded.lastIndexOf("/" + folder);
        if (at < 0) {
            return false;
        }
        final String name = padded.substring(at + folder.length() + 1);
        return name.endsWith(".cs") && !name.contains("/");
    }
}
