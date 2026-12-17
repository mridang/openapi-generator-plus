package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.auth.ScopeLiterals;
import io.github.mridang.codegen.generators.operation.MultipartFileParts;
import io.github.mridang.codegen.generators.operation.DecidedBody;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.files.FileCondition;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.operation.DecidedOptions;
import io.github.mridang.codegen.generators.operation.ResponseHeaderDialect;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.servers.Server;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.openapitools.codegen.CliOption;
import org.openapitools.codegen.CodegenConstants;
import io.github.mridang.codegen.generators.operation.DecidedPagination;
import io.github.mridang.codegen.generators.operation.DecidedStream;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.GeneratorLanguage;
import org.openapitools.codegen.SupportingFile;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;
import org.openapitools.codegen.model.OperationsMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Generates a Swift API client that uses URLSession for transport
 * and Codable for JSON serialization. All type names use PascalCase,
 * variable and method names use camelCase per Swift convention.
 * The formatter pass invokes swift-format inside Docker to enforce
 * consistent style across all generated source files.
 */
@SuppressWarnings("unused")
public class BetterSwiftCodegen extends AbstractBetterCodegen {

    /** Every Swift model decision is read from {@link SwiftModelDescriptor}. */
    @Override
    protected ModelDescriptor modelDescriptor() {
        return SwiftModelDescriptor.DESCRIPTOR;
    }

    private static final Logger LOGGER = LoggerFactory.getLogger(BetterSwiftCodegen.class);

    /** An import line: {@code import Module} or {@code import Module.Sub}, nothing else on the line. */
    private static final Pattern IMPORT_LINE =
            Pattern.compile("import\\s+([A-Za-z_][A-Za-z0-9_.]*)\\s*");

    protected String packageName = "OpenApiClient";
    protected String packageVersion = "1.0.0";

    /**
     * Sets the template paths and output layout for the Swift SDK. The type
     * mappings, reserved words and every other model decision come from
     * {@link SwiftModelDescriptor}, which the base class reads.
     */
    public BetterSwiftCodegen() {
        outputFolder = Path.of("generated-code", "swift").toString();
        embeddedTemplateDir = templateDir = "templates/swift";

        modelTemplateFiles.put("models/model.mustache", ".swift");
        apiTemplateFiles.put("api/api.mustache", ".swift");
        apiTemplateFiles.put("api/api_protocol.mustache", "Protocol.swift");

        modelPackage = "Models";
        apiPackage = "";

        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_NAME,
                CodegenConstants.PACKAGE_NAME_DESC));
        cliOptions.add(CliOption.newString(CodegenConstants.PACKAGE_VERSION,
                "Version of the generated Swift package (default: 1.0.0).").defaultValue("1.0.0"));
        cliOptions.add(CliOption.newString("repositoryUrl",
                "Source repository URL, listed in the README Package section."));
        cliOptions.add(CliOption.newString("homepageUrl",
                "Project home page, listed in the README Package section."));
        cliOptions.add(CliOption.newString("authors",
                "Package authors, listed in the README Package section."));
        cliOptions.add(CliOption.newString("documentationUrl",
                "Documentation URL, listed in the README Package section."));
        cliOptions.add(CliOption.newString("issueTrackerUrl",
                "Issue tracker URL, listed in the README Package section."));
    }

    /**
     * Adds {@code argName} to every shared {@code clientSchemes} entry (F857): the scheme's
     * camel-case parameter name, wrapped in backticks when it is a Swift reserved word, so the
     * client can take a credential named after any scheme.
     *
     * @param openAPI the parsed document
     */
    @Override
    public void processOpenAPI(final OpenAPI openAPI) {
        super.processOpenAPI(openAPI);
        final Object schemes = additionalProperties.get("clientSchemes");
        if (!(schemes instanceof List)) {
            return;
        }
        for (final Object entry : (List<?>) schemes) {
            @SuppressWarnings("unchecked")
            final Map<String, Object> scheme = (Map<String, Object>) entry;
            scheme.put("argName", clientArgumentName(String.valueOf(scheme.get("paramName"))));
        }
    }

    /**
     * The identifier a client argument is declared and used by: the name itself, or the name in
     * backticks when it is a Swift reserved word.
     *
     * @param name the camel-case scheme name
     * @return the declarable identifier
     */
    String clientArgumentName(final String name) {
        return reservedWords.contains(name) ? "`" + name + "`" : name;
    }

    /**
     * Every operation gets an options struct, even one with no query, header, form or cookie
     * parameter and no security, so each call has a slot for the per-call timeout, headers and
     * retry limit (F827).
     */
    @Override
    protected boolean mintsOptionsForEveryOperation() {
        return true;
    }

    /**
     * Records the security requirement alternatives of the operation as
     * {@code vendorExtensions.swiftSecurity} (F857): one entry per alternative, each a list of
     * the scheme names that must all be configured together. An operation without its own
     * {@code security} inherits the document's.
     */
    @Override
    public CodegenOperation fromOperation(
            String path, String httpMethod, Operation operation, List<Server> servers) {
        final CodegenOperation op = super.fromOperation(path, httpMethod, operation, servers);
        if (op.vendorExtensions == null) {
            op.vendorExtensions = new HashMap<>();
        }
        final List<SecurityRequirement> requirements =
                operation.getSecurity() != null
                        ? operation.getSecurity()
                        : openAPI == null ? null : openAPI.getSecurity();
        op.vendorExtensions.put("swiftSecurity", securityAlternatives(requirements));
        return op;
    }

    /**
     * Turns security requirements into the template's alternatives: a requirement that names
     * no scheme (anonymous access) is dropped, the others keep their order.
     *
     * @param requirements the requirements in effect for an operation; may be null
     * @return one map per alternative holding its scheme names as Swift string literals
     */
    static List<Map<String, Object>> securityAlternatives(
            @Nullable List<SecurityRequirement> requirements) {
        final List<Map<String, Object>> alternatives = new ArrayList<>();
        if (requirements == null) {
            return alternatives;
        }
        for (final SecurityRequirement requirement : requirements) {
            if (requirement.isEmpty()) {
                continue;
            }
            final List<Map<String, Object>> schemes = new ArrayList<>();
            for (final String name : requirement.keySet()) {
                final Map<String, Object> scheme = new HashMap<>();
                scheme.put("literal", "\"" + escapeSwiftString(name) + "\"");
                schemes.add(scheme);
            }
            final Map<String, Object> alternative = new HashMap<>();
            alternative.put("schemes", schemes);
            alternatives.add(alternative);
        }
        return alternatives;
    }

    /** Returns the generator name used to select this codegen via the {@code -g} flag. */
    @Override
    public String getName() {
        return "swift-plus";
    }

    /**
     * Marks the raw binary request bodies before the shared pass copies the body type into the
     * signature arguments, so every signature of such an operation takes a {@code BodySource}.
     */
    @Override
    @SuppressWarnings("unchecked")
    public OperationsMap postProcessOperationsWithModels(
            OperationsMap objs, List<ModelMap> allModels) {
        final Map<String, Object> operations = (Map<String, Object>) objs.get("operations");
        if (operations != null && operations.get("operation") instanceof List) {
            for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
                DecidedBody.retypeStreamedUpload(op, "BodySource", "BodySource");
                MultipartFileParts.retype(op, MultipartFileParts.Rule.FILE, "BodySource", "[BodySource]", null);
            }
        }
        final OperationsMap result = super.postProcessOperationsWithModels(objs, allModels);
        if (operations != null && operations.get("operation") instanceof List) {
            for (final CodegenOperation op : (List<CodegenOperation>) operations.get("operation")) {
                decideEmptyTextGuards(op, "String");
                markTupleResponses(op);
                RequestText.decide(op, String.valueOf(operations.get("classname")));
                OperationText.decide(op);
                op.vendorExtensions.put("swiftView", new SwiftOperationView(op));
            }
        }
        return result;
    }

    /**
     * How the parameters of one operation are written into its request, as the texts
     * {@code operation_prelude.mustache} prints. Each parameter carries {@code swiftGuard} (the
     * check that refuses a missing required value, empty when there is none) and, outside the
     * path, {@code swiftWrite} (the statements that add it to the request); a path parameter
     * carries {@code swiftPathValue}, the expression that replaces its placeholder.
     */
    static final class RequestText {
        private static final String BODY = "        ";
        private static final String NESTED = "            ";
        private static final String CLOSE = BODY + "}\n";

        private RequestText() {}

        static void decide(CodegenOperation op, String classname) {
            final Object decorator = op.vendorExtensions.get("op");
            final boolean optionsRequired = decorator instanceof Map
                    && Boolean.TRUE.equals(((Map<?, ?>) decorator).get("optionsParamRequired"));
            final String operation = classname + "." + op.operationId;
            for (final CodegenParameter p : op.pathParams) {
                p.vendorExtensions.put("swiftGuard", pathGuard(p, operation));
                p.vendorExtensions.put("swiftPathValue", pathValue(p));
            }
            for (final CodegenParameter p : op.queryParams) {
                p.vendorExtensions.put("swiftGuard", guard(p, optionsRequired, operation));
                p.vendorExtensions.put("swiftWrite", query(p));
            }
            for (final CodegenParameter p : op.headerParams) {
                p.vendorExtensions.put("swiftGuard", guard(p, optionsRequired, operation));
                p.vendorExtensions.put("swiftWrite", leading(header(p)));
            }
            for (final CodegenParameter p : op.formParams) {
                p.vendorExtensions.put("swiftGuard", guard(p, optionsRequired, operation));
                p.vendorExtensions.put("swiftWrite", leading(form(p)));
            }
            for (final CodegenParameter p : op.cookieParams) {
                p.vendorExtensions.put("swiftGuard", guard(p, optionsRequired, operation));
                p.vendorExtensions.put("swiftWrite", leading(cookie(p)));
            }
        }

        /* A text appended to the end of a template line starts on a new line instead of ending one. */
        private static String leading(String lines) {
            return "\n" + lines.substring(0, lines.length() - 1);
        }

        private static DecidedParameter decided(CodegenParameter p) {
            return (DecidedParameter) Objects.requireNonNull(p.vendorExtensions.get("decided"));
        }

        private static String wire(CodegenParameter p) {
            return Objects.toString(p.vendorExtensions.get("wireLiteral"), "");
        }

        private static boolean content(CodegenParameter p) {
            return Boolean.TRUE.equals(p.vendorExtensions.get("swiftContent"));
        }

        private static String schemaType(CodegenParameter p) {
            return p.isDate ? "date" : p.dataType;
        }

        private static String styled(
                CodegenParameter p, String value, String location, String type, boolean joined) {
            return "ValueSerializer.serializeStyled(\"" + wire(p) + "\", value: " + value
                    + ", location: \"" + location + "\", schemaType: \"" + type
                    + "\", collectionFormat: \"" + (joined ? Objects.toString(p.collectionFormat, "") : "")
                    + "\", style: \"" + Objects.toString(p.style, "") + "\", explode: " + p.isExplode + ")";
        }

        static String pathGuard(CodegenParameter p, String operation) {
            if (!p.required) {
                return "";
            }
            final String head = BODY + "try ValueSerializer.requirePathParam(\"" + p.paramName + "\", "
                    + p.paramName;
            final String tail = ", operation: \"" + operation + "\")\n";
            return (p.isString ? head + ", style: \"" + Objects.toString(p.style, "") + "\"" + tail : "")
                    + (p.isDate ? head + tail : "");
        }

        static String guard(CodegenParameter p, boolean optionsRequired, String operation) {
            if (!optionsRequired || !p.required) {
                return "";
            }
            final String condition = decided(p).queryRequiredNullable()
                    ? "options." + p.paramName + "?.isEmpty != true"
                    : "!options." + p.paramName + ".isEmpty";
            final String text = BODY + "guard " + condition + " else {\n" + NESTED
                    + "throw ConfigurationException.invalidArgument(\"Missing the required parameter '"
                    + p.paramName + "' when calling " + operation + "\")\n" + CLOSE;
            return (Boolean.TRUE.equals(decided(p).emptyTextGuard()) ? text : "") + (p.isDate ? text : "");
        }

        static String pathValue(CodegenParameter p) {
            final String value = content(p)
                    ? "ValueSerializer.encodeStyledPathValue(try ObjectSerializer.serialize(" + p.paramName + "))"
                    : "\"\\(" + styled(p, p.paramName, "path", schemaType(p), true) + " ?? \"\")\"";
            return decided(p).pathAllowReserved() ? "ValueSerializer.allowReservedInPath(" + value + ")" : value;
        }

        static String query(CodegenParameter p) {
            final DecidedParameter d = decided(p);
            final String key = "queryParams[\"" + wire(p) + "\"] = ";
            final String reserved = ", allowReserved: " + d.allowReserved() + ")";
            if (d.queryRequiredNullable()) {
                return BODY + "if let val = options." + p.paramName + " {\n"
                        + NESTED + key + "ValueSerializer.maybeAllowReserved("
                        + styled(p, "val", "query", p.dataType, true) + reserved + "\n"
                        + BODY + "} else {\n"
                        + NESTED + key + "ValueSerializer.allowEmptyQuery(\"\")\n" + CLOSE;
            }
            final String open;
            if (!Boolean.TRUE.equals(d.paramOptionsRequired())) {
                open = BODY + "if let options = options, let val = options." + p.paramName + " {\n";
            } else if (p.required) {
                open = BODY + "do {\n" + NESTED + "let val = options." + p.paramName + "\n";
            } else {
                open = BODY + "if let val = options." + p.paramName + " {\n";
            }
            final String styledValue =
                    "ValueSerializer.maybeAllowReserved(" + styled(p, "val", "query", schemaType(p), true) + reserved;
            final String statement;
            if (p.isAllowEmptyValue) {
                statement = NESTED + key + "ValueSerializer.allowEmptyQuery(" + styledValue + ")\n";
            } else if (d.queryDeepObject()) {
                statement = NESTED + "for (k, v) in try ValueSerializer.serializeDeepObjectValue(\"" + wire(p)
                        + "\", value: val) {\n" + NESTED + "    queryParams[k] = v\n" + NESTED + "}\n";
            } else if (d.queryContent()) {
                statement = NESTED + "/* Serialize through ObjectSerializer so a Date-bearing content param\n"
                        + NESTED + " * emits RFC 3339 via the shared date-strategy encoder, matching every\n"
                        + NESTED + " * other serialization path (a bare JSONEncoder would default to\n"
                        + NESTED + " * .deferredToDate and emit epoch-seconds doubles instead). */\n"
                        + NESTED + key + "try ObjectSerializer.serialize(val)\n";
            } else {
                statement = NESTED + key + styledValue + "\n";
            }
            return open + statement + CLOSE;
        }

        static String header(CodegenParameter p) {
            final boolean optionsRequired = Boolean.TRUE.equals(decided(p).paramOptionsRequired());
            final boolean direct = optionsRequired && p.required;
            final String value = direct ? "options." + p.paramName : "val";
            final String expression = content(p)
                    ? "try ObjectSerializer.serialize(" + value + ")"
                    : "try ValueSerializer.headerValue(" + styled(p, value, "header", schemaType(p), false) + ")";
            final String statement = "headerParams[\"" + wire(p) + "\"] = " + expression + "\n";
            if (direct) {
                return BODY + statement;
            }
            return open(p, optionsRequired) + NESTED + statement + CLOSE;
        }

        private static String open(CodegenParameter p, boolean optionsRequired) {
            return BODY + "if let " + (optionsRequired ? "" : "options = options, let ")
                    + "val = options." + p.paramName + " {\n";
        }

        static String cookie(CodegenParameter p) {
            final boolean optionsRequired = Boolean.TRUE.equals(decided(p).paramOptionsRequired());
            final boolean direct = optionsRequired && p.required;
            final String value = direct ? "options." + p.paramName : "val";
            final String indent = direct ? BODY : NESTED;
            final String statements;
            if (decided(p).cookieStyle()) {
                final String pairs = p.paramName + "CookiePairs";
                statements = indent + "let " + pairs + " = try ValueSerializer.cookiePairs(\"" + wire(p)
                        + "\", value: " + value + ", explode: " + p.isExplode + ")\n"
                        + indent + "if !" + pairs + ".isEmpty {\n"
                        + indent + "    cookieParts.append(" + pairs + ")\n"
                        + indent + "}\n";
            } else {
                final String name = p.paramName + "CookieValue";
                final String expression = content(p)
                        ? "ValueSerializer.encodeCookieValue(try ObjectSerializer.serialize(" + value + "))"
                        : "\"\\(" + styled(p, value, "cookie", schemaType(p), false) + " ?? \"\")\"";
                statements = indent + "let " + name + " = " + expression + "\n"
                        + indent + "if !BaseApi.isValidCookieValue(" + name + ") {\n"
                        + indent + "    throw ConfigurationException.invalidArgument(\n"
                        + indent + "        \"Cookie value for '" + wire(p)
                        + "' contains characters outside the RFC 6265 cookie-octet set; percent-encode the value"
                        + " before passing it\"\n"
                        + indent + "    )\n"
                        + indent + "}\n"
                        + indent + "cookieParts.append(\"" + wire(p) + "=\\(" + name + ")\")\n";
            }
            return direct ? statements : open(p, optionsRequired) + statements + CLOSE;
        }

        static String form(CodegenParameter p) {
            final boolean mayBeAbsent = Boolean.TRUE.equals(decided(p).optionsMayBeAbsent());
            final String value = p.required ? "options." + p.paramName : "val";
            final String statement =
                    "formBody[\"" + wire(p) + "\"] = " + formValue(p, value) + "\n";
            if (p.required && !mayBeAbsent) {
                return BODY + statement;
            }
            if (p.required) {
                return BODY + "if let options = options {\n" + NESTED + statement + CLOSE;
            }
            return open(p, !mayBeAbsent) + NESTED + statement + CLOSE;
        }

        private static String formValue(CodegenParameter p, String value) {
            final DecidedParameter d = decided(p);
            String expression;
            if (d.formStyled()) {
                expression = styled(p, value, "query", schemaType(p), false);
            } else if (p.isDate) {
                expression = "ValueSerializer.calendarDateValue(" + value + ", schemaType: \"date\")";
            } else {
                expression = value;
            }
            if (d.formAllowReserved()) {
                expression = "ValueSerializer.maybeAllowReserved(" + expression + ", allowReserved: true)";
            }
            if (!d.partEncoded()) {
                return expression;
            }
            final Object contentType = d.partContentType();
            final Object headers = d.partHeaders();
            final String headerList = headers instanceof List
                    ? ((List<?>) headers).stream()
                            .map(header -> (Map<?, ?>) header)
                            .map(header -> "(name: \"" + header.get("name") + "\", value: \"" + header.get("value")
                                    + "\")")
                            .collect(Collectors.joining(", "))
                    : "";
            return "ValueSerializer.encodedPart(" + expression + ", contentType: "
                    + (contentType == null || Boolean.FALSE.equals(contentType) || "".equals(contentType)
                            ? "nil"
                            : "\"" + contentType + "\"")
                    + ", headers: [" + headerList + "])";
        }
    }

    /**
     * The texts of one operation that depend on how it was decided, under the {@code swift*} keys
     * the API, README and SKILLS templates print.
     */
    static final class OperationText {
        private OperationText() {}

        @SuppressWarnings("unchecked")
        static void decide(CodegenOperation op) {
            final Map<String, Object> ext = op.vendorExtensions;
            final Object decorator = ext.get("op");
            final Map<String, Object> d =
                    decorator instanceof Map ? (Map<String, Object>) decorator : Map.of();
            ext.put("swiftDeprecation", op.isDeprecated
                    ? "    @available(*, deprecated, message: \"This operation is deprecated.\")\n"
                    : "");
            final boolean selects = truthy(d.get("hasMultipleConsumes"));
            ext.put("swiftContentTypeParameter", selects ? ", requestContentType: String?" : "");
            ext.put("swiftContentTypeParameterWithDefault", selects ? ", requestContentType: String? = nil" : "");
            ext.put("swiftContentTypeArgument", selects ? ", requestContentType: requestContentType" : "");
            ext.put("swiftContentTypeNil", selects ? ", requestContentType: nil" : "");
            ext.put("swiftContentType", selects
                    ? "effectiveRequestContentType"
                    : "\"" + Objects.toString(d.get("effectiveConsumes"), "") + "\"");

            final Object required = d.get("signatureArgsRequired");
            final List<Map<String, Object>> arguments =
                    required instanceof List ? (List<Map<String, Object>>) required : List.of();
            ext.put("swiftRequiredParameters", arguments.stream()
                    .map(a -> a.get("paramName") + ": " + Objects.toString(a.get("dataType"), ""))
                    .collect(Collectors.joining(", ")));
            ext.put("swiftRequiredParametersTrailing", arguments.stream()
                    .map(a -> ", " + a.get("paramName") + ": " + Objects.toString(a.get("dataType"), ""))
                    .collect(Collectors.joining()));
            ext.put("swiftRequiredArguments", arguments.stream()
                    .map(a -> a.get("paramName") + ": " + a.get("paramName"))
                    .collect(Collectors.joining(", ")));

            final boolean optionsRequired = truthy(d.get("optionsParamRequired"));
            ext.put("swiftOptionsMember", optionsRequired ? "options." : "options?.");
            ext.put("swiftOptionsOrEmpty", optionsRequired
                    ? "options"
                    : "options ?? " + Objects.toString(d.get("optionsClassName"), "") + "()");

            final Object pagination = d.get("pagination");
            final boolean urlPaged =
                    pagination instanceof Map && truthy(((Map<?, ?>) pagination).get("isUrlPaged"));
            ext.put("swiftRequestPath", urlPaged ? "pageURL ?? path" : "path");
            ext.put("swiftRequestQuery", urlPaged ? "pageURL == nil ? queryParams : [:]" : "queryParams");
            ext.put("swiftRawQueryGuard", urlPaged ? "pageURL != nil ? nil : " : "");

            ext.put("swiftOperationId",
                    op.operationIdOriginal == null || op.operationIdOriginal.isEmpty()
                            ? op.operationId
                            : op.operationIdOriginal);
            ext.put("swiftAuth", auth(d));
            ext.put("swiftRawBody", op.bodyParam != null && op.bodyParam.isBinary
                    ? ",\n            rawBody: true"
                    : "");

            final boolean hasServers = op.servers != null && !op.servers.isEmpty();
            ext.put("swiftPathKeyword", op.pathParams.isEmpty() && !hasServers ? "let" : "var");
            ext.put("swiftServerOverride", hasServers
                    ? "        if let server = server {\n"
                            + "            let serverUrl = server.getUrl()\n"
                            + "            if serverUrl.hasPrefix(\"http://\") || serverUrl.hasPrefix(\"https://\") {\n"
                            + "                path = serverUrl + path\n"
                            + "            }\n"
                            + "        }\n"
                    : "");
            ext.put("swiftQueryKeyword", op.queryParams.isEmpty() ? "let" : "var");
            ext.put("swiftHeaderKeyword", op.headerParams.isEmpty() && op.cookieParams.isEmpty() ? "let" : "var");
            ext.put("swiftRequestBody", requestBody(op, d, selects, optionsRequired));
            ext.put("swiftLinkItems",
                    pagination instanceof Map && truthy(((Map<?, ?>) pagination).get("itemsFromBody"))
                            ? "{ $0 }"
                            : "{ $0." + (pagination instanceof Map
                                    ? Objects.toString(((Map<?, ?>) pagination).get("itemsPropertyName"), "")
                                    : "") + " }");
            ext.put("swiftStreamDecoder", streamDecoder(
                    truthy(d.get("streamTyped")), Objects.toString(d.get("streamItem"), ""), truthy(d.get("streamsTuple"))));
        }

        static String streamDecoder(boolean typed, String item, boolean tuple) {
            if (!typed) {
                return "{ (text: String) -> String in text }";
            }
            return "{ try BaseApi.decodeStreamItem($0, as: " + item + (tuple ? "TupleBox" : "") + ".self)"
                    + (tuple ? ".value" : "") + " }";
        }

        private static boolean truthy(@Nullable Object value) {
            return value != null
                    && !Boolean.FALSE.equals(value)
                    && !"".equals(value)
                    && !(value instanceof List && ((List<?>) value).isEmpty());
        }

        static String auth(Map<String, Object> d) {
            if (!truthy(d.get("hasSecuritySchemes"))) {
                return truthy(d.get("securityNone")) ? "BaseApi.noAuthSentinel" : "nil";
            }
            if (truthy(d.get("hasAllOfGroup"))) {
                return "requirementAuthenticator([" + rows(d.get("securityAlternatives")).stream()
                        .map(alternative -> "[" + schemeIds(alternative.get("schemeIds")) + "]")
                        .collect(Collectors.joining(", ")) + "])";
            }
            return "schemeAuthenticator([" + schemeIds(d.get("securitySchemeOrder")) + "])";
        }

        @SuppressWarnings("unchecked")
        private static List<Map<String, Object>> rows(@Nullable Object value) {
            return value instanceof List ? (List<Map<String, Object>>) value : List.of();
        }

        private static String schemeIds(@Nullable Object value) {
            return rows(value).stream()
                    .map(row -> "\"" + row.get("schemeId") + "\"")
                    .collect(Collectors.joining(", "));
        }

        static String requestBody(CodegenOperation op, Map<String, Object> d, boolean selects, boolean optionsRequired) {
            if (!op.getHasFormParams()) {
                return "        let requestBody: Any? = " + (op.bodyParam == null ? "nil" : op.bodyParam.paramName);
            }
            if (!selects) {
                return "        let requestBody: Any? = formBody";
            }
            final String binary = op.formParams.stream()
                    .filter(p -> p.isBinary)
                    .map(p -> (Boolean.TRUE.equals(((DecidedParameter) Objects.requireNonNull(
                                    p.vendorExtensions.get("decided"))).optionsMayBeAbsent())
                            ? "options?." : "options.") + p.paramName)
                    .collect(Collectors.joining());
            return "        /* This operation accepts multipart/form-data alongside a raw binary\n"
                    + "         * content-type (e.g. application/octet-stream). When the caller\n"
                    + "         * selects multipart, send the assembled form fields as a multipart\n"
                    + "         * envelope; otherwise the selected content-type carries the single\n"
                    + "         * binary part's bytes directly, with no multipart framing. */\n"
                    + "        let requestBody: Any?\n"
                    + "        if effectiveRequestContentType == \"multipart/form-data\" {\n"
                    + "            requestBody = formBody\n"
                    + "        } else {\n"
                    + "            requestBody = " + binary + "\n"
                    + "        }";
        }
    }

    @Override
    public Map<String, ModelsMap> postProcessAllModels(Map<String, ModelsMap> objs) {
        final Map<String, ModelsMap> result = super.postProcessAllModels(objs);
        for (final ModelsMap models : result.values()) {
            for (final ModelMap entry : models.getModels()) {
                final Map<String, Object> ext = entry.getModel().vendorExtensions;
                final Object decided = ext.get("decided");
                if (decided instanceof DecidedModel) {
                    final DecidedModel model = (DecidedModel) decided;
                    final var shape = model.additionalShape();
                    decideAdditionalProperties(ext, model.openProperties(), model.hasFields(),
                            shape == null ? null : shape.typeText() + (model.additionalNullable() ? "?" : ""));
                }
            }
        }
        return result;
    }

    /**
     * Puts the texts of a model's additional properties under the {@code swiftAdditional*} keys the
     * model template prints, each empty for a closed model.
     *
     * @param ext the model's vendor extensions
     * @param open whether the model holds additional properties
     * @param hasFields whether the model declares properties of its own
     * @param valueType the printed type of an additional value, or null when it is untyped
     */
    static void decideAdditionalProperties(
            Map<String, Object> ext, boolean open, boolean hasFields, @Nullable String valueType) {
        final String type = valueType == null ? "AnyCodable" : valueType;
        final String lead = (hasFields ? ", " : "") + "additionalProperties: ";
        ext.put("swiftAdditionalType", type);
        ext.put("swiftAdditionalParameter", open ? lead + "[String: " + type + "] = [:]" : "");
        ext.put("swiftAdditionalCopyParameter", open ? lead + "[String: " + type + "]? = nil" : "");
        ext.put("swiftAdditionalCopyArgument", open ? lead + "additionalProperties ?? self.additionalProperties" : "");
        ext.put("swiftDeclaredKeys", hasFields ? "Set(CodingKeys.allCases.map { $0.rawValue })" : "Set<String>()");
    }

    /** Adds the statements that read each declared header, which depend on the header's type. */
    @Override
    protected Map<String, String> responseHeadersFiles(
            CodegenOperation op, DecidedResponseHeaders headers, Map<String, Object> context) {
        context.put("swiftHeaderReads", headerReads(headers.headers()));
        return super.responseHeadersFiles(op, headers, context);
    }

    /**
     * The initialiser arguments that read the declared headers, one per header, each on its own
     * lines.
     *
     * @param headers the declared headers, in order
     * @return the arguments, empty when there is none
     */
    static String headerReads(List<DecidedResponseHeaders.Header> headers) {
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < headers.size(); i++) {
            out.append(headerRead(headers.get(i))).append(i == headers.size() - 1 ? "\n" : ",\n");
        }
        return out.toString();
    }

    private static String headerRead(DecidedResponseHeaders.Header header) {
        final String head = "            " + header.varName() + ": ";
        final String name = "\"" + header.wireName() + "\"";
        final String values = "headers.values(forName: " + name + ")";
        if (header.isSetCookie()) {
            return head + values + ".isEmpty ? nil : " + values;
        }
        if (header.isString()) {
            return header.isArray()
                    ? head + values + ".isEmpty ? nil : " + values + ".flatMap(items)"
                    : head + "headers.value(forName: " + name + ")";
        }
        final String item = header.itemDataType();
        final StringBuilder convert = new StringBuilder();
        if (header.isBoolean()) {
            convert.append("Bool($0)");
        }
        if (header.isInteger()) {
            convert.append(item).append("($0)");
        }
        if (header.isLong()) {
            convert.append(item).append("($0)");
        }
        if (header.isNumber()) {
            convert.append(header.isDecimal()
                    ? "ExactDecimal(string: $0)"
                    : item + "($0).flatMap { $0.isFinite ? $0 : nil }");
        }
        if (header.isDateTime()) {
            convert.append("ObjectSerializer.parseDate($0)");
        }
        final String parsed = ", " + name + ", \"" + header.kind() + "\") { " + convert + " }\n            }";
        return header.isArray()
                ? head + "try typedList(" + values + ") { item in\n                try parse(item" + parsed
                : head + "try headers.value(forName: " + name + ").map { raw in\n                try parse(raw" + parsed;
    }

    /** Marks each response type that is a tuple, which is decoded through its box. */
    @SuppressWarnings("unchecked")
    private void markTupleResponses(final CodegenOperation op) {
        final SharedModelGenerator.Result generated = sharedModels();
        final Map<String, Object> opDeco = (Map<String, Object>) op.vendorExtensions.get("op");
        if (generated == null || opDeco == null) {
            return;
        }
        final Set<String> tuples = generated.models().values().stream()
                .filter(DecidedModel::positional)
                .map(DecidedModel::typeName)
                .collect(Collectors.toSet());
        opDeco.put("returnsTuple", op.returnType != null && tuples.contains(op.returnType));
        final Object streamItem = opDeco.get("streamItem");
        opDeco.put("streamsTuple", streamItem != null && tuples.contains(streamItem.toString()));
        final Object rows = opDeco.get("successResponses");
        if (rows instanceof List) {
            for (final Map<String, Object> row : (List<Map<String, Object>>) rows) {
                final boolean tuple = tuples.contains((String) row.get("returnType"));
                row.put("swiftDecodedType", row.get("returnType") + (tuple ? "TupleBox" : ""));
                row.put("swiftUnboxMap", tuple ? "{ $0.value }.map " : "");
                row.put("swiftUnboxValue", tuple ? "?.value" : "");
            }
        }
    }

    /**
     * Builds the operation decorators, then puts the per-operation server
     * ahead of the options object in every signature-argument list. The order
     * of an operation's arguments is required parameters, server, options, so
     * adding security (which mints an options argument) never moves an
     * existing argument.
     */
    @Override
    @SuppressWarnings("unchecked")
    protected void populateOperationDecorators(CodegenOperation op) {
        super.populateOperationDecorators(op);
        if (op == null || op.vendorExtensions == null) {
            return;
        }
        markContentParameters(op.pathParams);
        markContentParameters(op.headerParams);
        markContentParameters(op.cookieParams);
        markRawCookieParameters(op.cookieParams);
        final Object decorator = op.vendorExtensions.get("op");
        if (!(decorator instanceof Map)) {
            return;
        }
        final Map<String, Object> d = (Map<String, Object>) decorator;
        boolean hasOptionsObject = false;
        final Object signature = d.get("signatureArgs");
        if (signature instanceof List) {
            for (final Map<String, Object> arg : (List<Map<String, Object>>) signature) {
                if (Boolean.TRUE.equals(arg.get("isOptions"))) {
                    hasOptionsObject = true;
                }
            }
        }
        d.put("hasOptionsObject", hasOptionsObject);
        printStreamReturn(op, d, decidedOperation(op).stream());
    }

    /** A paged operation returns a paginator of its items and cursor. */
    @Override
    protected void printPagination(DecidedPagination paged, CodegenOperation op, Map<String, Object> view) {
        view.put("paginatorType", "Paginator<" + paged.itemType() + ", "
                + (paged.urlPaged() ? "Void" : paged.cursorType()) + ">");
    }

    /** A streamed success response is returned as the stream type that carries it (D119). */
    static void printStreamReturn(final CodegenOperation op, final Map<String, Object> d, @Nullable final DecidedStream stream) {
        if (stream == null) {
            return;
        }
        if (stream.binary()) {
            op.returnType = "ByteStream";
            op.returnBaseType = "ByteStream";
        } else if (stream.events()) {
            op.returnBaseType = stream.sse() ? "SseStream" : "JsonLinesStream";
            op.returnType = op.returnBaseType + "<" + d.get("streamItem") + ">";
        }
    }

    @Override
    public Map<String, Object> postProcessSupportingFileData(Map<String, Object> objs) {
        putGroupOperations(objs, "PetApi", "petGroup");
        return super.postProcessSupportingFileData(objs);
    }

    /**
     * Flags every parameter declared with a JSON {@code content} entry (rather
     * than a {@code schema}) as {@code vendorExtensions.swiftContent}, so the
     * template encodes it through the SDK's own object serializer.
     *
     * @param params the parameters of one location; may be null
     */
    private static void markContentParameters(@Nullable List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            final Map<String, ?> content = p.getContent();
            if (content == null) {
                continue;
            }
            for (final String mediaType : content.keySet()) {
                if (mediaType.toLowerCase(Locale.ROOT).contains("json")) {
                    p.vendorExtensions.put("swiftContent", true);
                    break;
                }
            }
        }
    }

    /**
     * Flags every cookie parameter declared with {@code style: cookie} as
     * {@code vendorExtensions.swiftCookieRaw} (F840): its value is sent as it is when every
     * character is a legal RFC 6265 cookie-octet and refused otherwise, because the caller
     * pre-encodes it. A cookie of the default {@code style: form} is percent-encoded.
     *
     * @param params the cookie parameters; may be null
     */
    private static void markRawCookieParameters(@Nullable List<CodegenParameter> params) {
        if (params == null) {
            return;
        }
        for (final CodegenParameter p : params) {
            if ("cookie".equals(p.style)) {
                p.vendorExtensions.put("swiftCookieRaw", true);
            }
        }
    }


    /** Arguments are labelled, so the server selector leads a required Options object too. */
    @Override
    protected ServerPlacement serverPlacement() {
        return ServerPlacement.MOVED_BEFORE_OPTIONS;
    }

    /** Returns a short description shown in the help output. */
    @Override
    public String getHelp() {
        return "Generates a minimal Swift client with URLSession and Codable.";
    }

    /**
     * Declares Swift as the target language so that the framework
     * can apply language-specific post-processing steps.
     */
    @Override
    public GeneratorLanguage generatorLanguage() {
        return GeneratorLanguage.SWIFT;
    }

    /** {@inheritDoc} */
    @Override
    protected String getTestFixturesDir() {
        return "Tests/Fixtures";
    }

    /** {@inheritDoc} */
    @Override
    protected String getSpecDir() {
        return "Tests/Spec";
    }

    /** {@inheritDoc} */
    @Override
    protected String getFormatterDockerImage() {
        // swift:6.2 (matches the build/lint specs). 6.0's swift-format cannot
        // parse the Swift 6.1+ trailing-comma syntax the templates emit, so it
        // errored and — under the old `|| true` — silently left Swift sources
        // unformatted. 6.2 parses and formats them deterministically.
        return "swift:6.2@sha256:4e50a9e711e8682a8c42bacfeed204568adfd6985a63b3789a165f28d296a28a";
    }

    /**
     * {@inheritDoc}
     *
     * <p>swift-format requires a git repository in the working directory to function,
     * so we initialize one before formatting and remove it afterwards to avoid polluting
     * the generated output.
     */
    @Override
    protected String[] getFormatterCommands() {
        return new String[] {
            "apt-get update -qq && apt-get install -qq -y git > /dev/null 2>&1",
            "git init -q .",
            "swift format --in-place --parallel --recursive Sources/ Tests/"
                + (generateExamples ? " examples/" : ""),
            "rm -rf .git"
        };
    }

    /**
     * Resolves user-supplied options and registers all supporting
     * files for the Swift package structure. Sets up the source
     * layout with Models, API, Errors, Auth, and supporting
     * infrastructure in the Sources/ directory.
     */
    @Override
    protected void planFiles() {
        final String pkg = Optional.ofNullable((String) additionalProperties.get("packageName"))
                .orElse(packageName);
        final String srcDir = Path.of("Sources", pkg).toString();
        final String errorsDir = Path.of(srcDir, "Errors").toString();
        
            filePlan.add("readme.mustache", "", "README.md");
            filePlan.add("skills.mustache", "", "SKILLS.md");
            filePlan.add("configuration.mustache", srcDir, "Configuration.swift");
            filePlan.add("transport_options.mustache", srcDir, "TransportOptions.swift");
            filePlan.add("server_configuration.mustache", srcDir, "ServerConfiguration.swift");
            filePlan.add("servers.mustache", srcDir, "Servers.swift");
            filePlan.add("indirect.mustache", srcDir, "Indirect.swift");
            filePlan.add("errors/root_error.mustache", errorsDir, rootErrorName(errorSuffix()) + ".swift");
            filePlan.add("errors/api_error.mustache", errorsDir, "ApiException.swift");
            filePlan.add("errors/error_factory.mustache", errorsDir, "ErrorFactory.swift");
            filePlan.add("errors/client_error.mustache", errorsDir, "ClientException.swift");
            filePlan.add("errors/server_error.mustache", errorsDir, "ServerException.swift");
            filePlan.add("errors/bad_request_error.mustache", errorsDir, "BadRequestException.swift");
            filePlan.add("errors/unauthorized_error.mustache", errorsDir, "UnauthorizedException.swift");
            filePlan.add("errors/forbidden_error.mustache", errorsDir, "ForbiddenException.swift");
            filePlan.add("errors/not_found_error.mustache", errorsDir, "NotFoundException.swift");
            filePlan.add("errors/conflict_error.mustache", errorsDir, "ConflictException.swift");
            filePlan.add("errors/payment_required_error.mustache", errorsDir, "PaymentRequiredException.swift");
            filePlan.add("errors/method_not_allowed_error.mustache", errorsDir, "MethodNotAllowedException.swift");
            filePlan.add("errors/request_timeout_error.mustache", errorsDir, "RequestTimeoutException.swift");
            filePlan.add("errors/gone_error.mustache", errorsDir, "GoneException.swift");
            filePlan.add("errors/payload_too_large_error.mustache", errorsDir, "PayloadTooLargeException.swift");
            filePlan.add("errors/unsupported_media_type_error.mustache", errorsDir, "UnsupportedMediaTypeException.swift");
            filePlan.add("errors/locked_error.mustache", errorsDir, "LockedException.swift");
            filePlan.add("errors/not_implemented_error.mustache", errorsDir, "NotImplementedException.swift");
            filePlan.add("errors/bad_gateway_error.mustache", errorsDir, "BadGatewayException.swift");
            filePlan.add("errors/service_unavailable_error.mustache", errorsDir, "ServiceUnavailableException.swift");
            filePlan.add("errors/gateway_timeout_error.mustache", errorsDir, "GatewayTimeoutException.swift");
            filePlan.add("errors/unprocessable_entity_error.mustache", errorsDir, "UnprocessableEntityException.swift");
            filePlan.add("errors/too_many_requests_error.mustache", errorsDir, "TooManyRequestsException.swift");
            filePlan.add("errors/internal_server_error.mustache", errorsDir, "InternalServerErrorException.swift");
            filePlan.add("errors/network_error.mustache", errorsDir, "NetworkException.swift");
            filePlan.add("errors/network_timeout_error.mustache", errorsDir, "NetworkTimeoutException.swift");
            filePlan.add("errors/stream_error.mustache", errorsDir, "StreamException.swift");
            filePlan.add("errors/response_too_large_error.mustache", errorsDir, "ResponseTooLargeException.swift");
            filePlan.add("errors/serialization_error.mustache", errorsDir, "SerializationException.swift");
            filePlan.add("errors/oauth2_server_error.mustache", errorsDir, "OAuth2ServerException.swift");
            filePlan.add("errors/oauth2_token_error.mustache", errorsDir, "OAuth2TokenException.swift");
            filePlan.add("errors/oauth2_authorization_code_error.mustache", errorsDir, "OAuth2AuthorizationCodeException.swift");
            filePlan.add("errors/configuration_error.mustache", errorsDir, "ConfigurationException.swift");
            filePlan.add("header_selector.mustache", srcDir, "HeaderSelector.swift");
            filePlan.add("iso8601_duration.mustache", srcDir, "ISO8601Duration.swift");
            filePlan.add("object_serializer.mustache", srcDir, "ObjectSerializer.swift");
            filePlan.add("value_serializer.mustache", srcDir, "ValueSerializer.swift");
            filePlan.add("trace_context_util.mustache", srcDir, "TraceContextUtil.swift");
            filePlan.add("call_hook.mustache", srcDir, "CallHook.swift");
            filePlan.add("call_info.mustache", srcDir, "CallInfo.swift");
            filePlan.add("call_outcome.mustache", srcDir, "CallOutcome.swift");
            filePlan.add("api_response.mustache", srcDir, "ApiHttpResponse.swift");
            filePlan.add("api_result.mustache", srcDir, "ApiResult.swift");
            filePlan.add("api_stream_response.mustache", srcDir, "ApiStreamResponse.swift");
            filePlan.add("body_source.mustache", srcDir, "BodySource.swift");
            filePlan.add("cancellation_token.mustache", srcDir, "CancellationToken.swift");
            filePlan.add("paginator.mustache", srcDir, "Paginator.swift");
            filePlan.add("page.mustache", srcDir, "Page.swift");
            filePlan.add("link_header.mustache", srcDir, "LinkHeader.swift");
            filePlan.add("errors/pagination_error.mustache", errorsDir, "PaginationException.swift");
            filePlan.add("byte_stream.mustache", srcDir, "ByteStream.swift");
            filePlan.add("stream_transfer.mustache", srcDir, "StreamTransfer.swift");
            filePlan.add("event_stream.mustache", srcDir, "EventStream.swift");
            filePlan.add("server_sent_event.mustache", srcDir, "ServerSentEvent.swift");
            filePlan.add("stream_options.mustache", srcDir, "StreamOptions.swift");
            filePlan.add("json_lines_stream.mustache", srcDir, "JsonLinesStream.swift");
            filePlan.add("sse_stream.mustache", srcDir, "SseStream.swift");
            filePlan.add("api_client.mustache", srcDir, "ApiClient.swift");
            filePlan.add("default_api_client.mustache", srcDir, "DefaultApiClient.swift");
            filePlan.add("base_api.mustache", Path.of(srcDir, "Api").toString(), "BaseApi.swift");
            filePlan.add(
                    "constraint_validator.mustache", Path.of(srcDir, "Api").toString(), "ConstraintValidator.swift");
            filePlan.add("authenticator.mustache", Path.of(srcDir, "Auth").toString(), "Authenticator.swift");
            filePlan.add("any_codable.mustache", srcDir, "AnyCodable.swift");
            filePlan.add("exact_decimal.mustache", srcDir, "ExactDecimal.swift");
            filePlan.add("clock.mustache", srcDir, "SDKClock.swift");
            filePlan.add("package_swift.mustache", "", "Package.swift");
            filePlan.add("makefile.mustache", "", "Makefile");
            filePlan.add("editorconfig.mustache", "", ".editorconfig");
            filePlan.add("gitignore.mustache", "", ".gitignore");
            filePlan.add(
                "dev_dependencies.mustache", ".openapi-generator", "DEV-DEPENDENCIES");
            filePlan.add("swiftlint_yml.mustache", "", ".swiftlint.yml");
            filePlan.add("swift_format_json.mustache", "", ".swift-format");
        
        filePlan.when(FileCondition.EXAMPLES, () -> {
            /* The package declares examples/ as the executable target Quickstart. */
            filePlan.add("examples/quickstart.mustache", "examples", "quickstart.swift");
        });
    }

    @Override
    public void processOpts() {
        super.processOpts();

        packageName = getPropertyOrDefault("packageName", packageName);
        packageVersion = versionFromOptionOrSpec("packageVersion", packageVersion, io.github.mridang.codegen.generators.files.PackageVersions::isSemver);
        additionalProperties.put("packageName", packageName);
        additionalProperties.put(
                "swiftHeader", new SwiftFileHeader(additionalProperties, text -> docText().comment(text)));
        additionalProperties.put(
                "userAgentDefault", packageName + "/" + packageVersion + " (swift)");

        final String srcDir = Path.of("Sources", packageName).toString();

        final String clientClassName =
                Objects.requireNonNull((String) additionalProperties.get("clientClassName"));
        filePlan.add("client.mustache", srcDir, clientClassName + ".swift");
        filePlan.add(
                        "client_protocol.mustache", srcDir, clientClassName + "Protocol.swift");

        final String testDir = Path.of("Tests", packageName + "Tests").toString();
        filePlan.when(FileCondition.UNIT_TESTS, () -> {
            filePlan.add(
                            "test/DefaultApiClientUnitTests.mustache",
                            testDir,
                            "DefaultApiClientUnitTests.swift");
            filePlan.add(
                            "test/EventStreamTests.mustache", testDir, "EventStreamTests.swift");
            filePlan.add(
                            "test/TransportOptionsTests.mustache",
                            testDir,
                            "TransportOptionsTests.swift");
            filePlan.add(
                            "test/HeaderSelectorTests.mustache",
                            testDir,
                            "HeaderSelectorTests.swift");
            filePlan.add(
                            "test/ValueSerializerTests.mustache",
                            testDir,
                            "ValueSerializerTests.swift");
            filePlan.add(
                            "test/TraceContextUtilTests.mustache",
                            testDir,
                            "TraceContextUtilTests.swift");
            filePlan.add(
                            "test/CallHookTests.mustache", testDir, "CallHookTests.swift");
            filePlan.add(
                            "test/CallHookRecipeTests.mustache",
                            testDir,
                            "CallHookRecipeTests.swift");
            filePlan.add(
                            "test/ConfigurationTests.mustache",
                            testDir,
                            "ConfigurationTests.swift");
        });
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(
                            "test/TestContainersHelper.mustache",
                            testDir,
                            "TestContainersHelper.swift");
            filePlan.add(
                            "test/api/PetApiTests.mustache", testDir, "PetApiTests.swift");
            filePlan.add(
                            "test/api/StoreApiTests.mustache", testDir, "StoreApiTests.swift");
            filePlan.add(
                            "test/DefaultApiClientTests.mustache",
                            testDir,
                            "DefaultApiClientTests.swift");
            filePlan.add(
                            "test/ObjectSerializerTests.mustache",
                            testDir,
                            "ObjectSerializerTests.swift");
            filePlan.add(
                            "test/BaseApiTests.mustache", testDir, "BaseApiTests.swift");
            filePlan.add(
                            "test/ClientTests.mustache",
                            testDir,
                            "ClientTests.swift");
            filePlan.add(
                            "test/ApiErrorTests.mustache",
                            testDir,
                            "ApiErrorTests.swift");
            filePlan.add(
                            "test/MetadataTests.mustache", testDir, "MetadataTests.swift");
            filePlan.add(
                            "test/ComposedSchemaTests.mustache",
                            testDir,
                            "ComposedSchemaTests.swift");
            filePlan.add(
                            "test/ServerConfigurationTests.mustache",
                            testDir,
                            "ServerConfigurationTests.swift");
            filePlan.add(
                            "test/ServerVariableTests.mustache",
                            testDir,
                            "ServerVariableTests.swift");
            filePlan.add(
                            "test/ApiResultTests.mustache",
                            testDir,
                            "ApiResultTests.swift");
        });
    }

    /** {@inheritDoc} */
    @Override
    protected String getSourceFolder() {
        return "Sources";
    }

    /** {@inheritDoc} */
    @Override
    protected String getAuthDir() {
        return Path.of("Sources", packageName, "Auth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOAuthDir() {
        return Path.of(getAuthDir(), "OAuth").toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String toAuthFilename(String stem) {
        return pascalAuthFilename(stem, ".swift");
    }

    /**
     * Registers the Basic authenticator test. It must be added here rather than
     * in processOpts: the security-scheme flags are only set once the spec has
     * been read, so a check in processOpts always saw them false and the test
     * was never generated.
     */
    @Override
    protected void planAuthFiles() {
        super.planAuthFiles();
        filePlan.when(FileCondition.TESTS, () -> {
        final String testDir = Path.of("Tests", packageName + "Tests").toString();
        filePlan.when(FileCondition.BASIC, () -> {
            filePlan.add(
                            "test/BasicAuthenticatorTests.mustache",
                            testDir,
                            "BasicAuthenticatorTests.swift");
        });
        filePlan.when(FileCondition.BEARER, () -> {
            filePlan.add(
                            "test/BearerAuthenticatorTests.mustache",
                            testDir,
                            "BearerAuthenticatorTests.swift");
        });
        filePlan.when(FileCondition.API_KEY, () -> {
            filePlan.add(
                            "test/ApiKeyAuthenticatorTests.mustache",
                            testDir,
                            "ApiKeyAuthenticatorTests.swift");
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
        final String testDir = Path.of("Tests", packageName + "Tests").toString();
        filePlan.when(FileCondition.TESTS, () -> {
            filePlan.add(FileCondition.ANY_OAUTH_OR_OPENID, "test/OAuth2TokenManagerTests.mustache", testDir, "OAuth2TokenManagerTests.swift");
            filePlan.add(FileCondition.AUTHORIZATION_CODE, "test/OAuth2AuthCodeAuthenticatorTests.mustache", testDir, "OAuth2AuthorizationCodeAuthenticatorTests.swift");
            filePlan.add(FileCondition.IMPLICIT, "test/OAuth2ImplicitAuthenticatorTests.mustache", testDir, "OAuth2ImplicitAuthenticatorTests.swift");
            filePlan.add(FileCondition.CLIENT_CREDENTIALS, "test/OAuth2ClientCredentialsAuthenticatorTests.mustache", testDir, "OAuth2ClientCredentialsAuthenticatorTests.swift");
            filePlan.add(FileCondition.PASSWORD, "test/OAuth2PasswordAuthenticatorTests.mustache", testDir, "OAuth2PasswordAuthenticatorTests.swift");
            filePlan.add(FileCondition.OPENID_CONNECT, "test/OpenIdConnectAuthenticatorTests.mustache", testDir, "OpenIdConnectAuthenticatorTests.swift");
        });
    }

    /**
     * The per-scheme authenticators, one entry each (class name, base class, the scheme kind and
     * the environment variable of every credential), for the generated tests. It is the live
     * list behind the {@code perSchemeAuthEntries} additional property.
     */
    private final List<Map<String, Object>> perSchemeAuthEntries = new ArrayList<>();

    /**
     * The behaviour token of the empty-variable failure test, one per scheme class: the catalogue
     * ids authscheme003 to authscheme016. A scheme the table does not name keeps an unnumbered
     * test name. Each scheme gets exactly one such test, so no two tests share a name.
     */
    private static final java.util.Map<String, String> EMPTY_VARIABLE_BHV =
            java.util.Map.ofEntries(
                    java.util.Map.entry("PetStoreBasicAuthenticator", "authscheme003"),
                    java.util.Map.entry("AdminBasicAuthenticator", "authscheme004"),
                    java.util.Map.entry("ApiKeyHeaderAuthenticator", "authscheme005"),
                    java.util.Map.entry("ApiKeyQueryAuthenticator", "authscheme006"),
                    java.util.Map.entry("SessionCookieAuthenticator", "authscheme007"),
                    java.util.Map.entry("SsoAuthAuthenticator", "authscheme008"),
                    java.util.Map.entry("PetStoreBearerAuthenticator", "authscheme010"),
                    java.util.Map.entry("ServiceTokenAuthenticator", "authscheme011"),
                    java.util.Map.entry("InternalApiKeyAuthenticator", "authscheme012"),
                    java.util.Map.entry(
                            "MachineAuthClientCredentialsAuthenticator", "authscheme013"),
                    java.util.Map.entry("LegacyAuthPasswordAuthenticator", "authscheme014"),
                    java.util.Map.entry(
                            "UserAuthAuthorizationCodeAuthenticator", "authscheme015"),
                    java.util.Map.entry("BrowserAuthImplicitAuthenticator", "authscheme016"));

    /** {@inheritDoc} */
    @Override
    protected String renderSchemeAuthenticator(SchemeAuthSpec spec) {
        final Map<String, Object> ctx = baseSchemeContext(spec);
        ctx.put("imports", List.of());
        final boolean hasEnvVars = Boolean.TRUE.equals(ctx.get("hasEnvVars"));
        /* Basic, Bearer and Digest take the same argument labels as their base class, so the
           initializer of the scheme class overrides the base one. */
        final boolean needsOverride =
                spec.kind() == SchemeKind.BASIC
                        || spec.kind() == SchemeKind.BEARER
                        || spec.kind() == SchemeKind.DIGEST;
        ctx.put("needsOverride", needsOverride);
        ctx.put("isBearer", spec.kind() == SchemeKind.BEARER);
        ctx.put("constructorSignature", buildSwiftConstructorSignature(spec, hasEnvVars, true));
        ctx.put("environmentSignature", buildSwiftConstructorSignature(spec, hasEnvVars, false));
        ctx.put("forwardArguments", buildSwiftForwardArguments(spec));
        ctx.put("superCall", SwiftSchemeArguments.SUPER.joined(spec));
        // Basic, Bearer, API-key and Digest initializers validate their credentials and
        // throw ConfigurationException; the scheme subclass rethrows.
        final boolean superThrows = spec.kind().validatesCredentials();
        ctx.put("fallible", superThrows);
        // A credential that can come from the environment can be missing, which throws.
        ctx.put("throwing", superThrows || hasEnvVars);
        if (spec.isPrimary()) {
            recordSchemeAuthenticator(spec, ctx);
        }
        return renderOptionsTemplate("auth/scheme_authenticator.mustache", ctx);
    }

    /**
     * Remembers a generated per-scheme authenticator so the generated tests can exercise the
     * credentials it reads from the environment.
     */
    private void recordSchemeAuthenticator(SchemeAuthSpec spec, Map<String, Object> ctx) {
        final String className = String.valueOf(ctx.get("className"));
        if (className.equals(spec.baseClass()) || !Boolean.TRUE.equals(ctx.get("hasEnvVars"))) {
            return;
        }
        final Map<String, Object> entry = new HashMap<>();
        entry.put("className", className);
        entry.put("baseClass", spec.baseClass());
        entry.put("isBearerScheme", spec.kind() == SchemeKind.BEARER);
        /* Only the first bearer-kind scheme carries the bearer catalogue id, so the id stays unique. */
        entry.put("isFirstBearerScheme", spec.kind() == SchemeKind.BEARER
                && perSchemeAuthEntries.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("isBearerScheme"))));
        entry.put("isBasicScheme", spec.kind() == SchemeKind.BASIC);
        final boolean apiKey = spec.kind() == SchemeKind.API_KEY;
        entry.put("isApiKeyScheme", apiKey);
        /* One catalogue id per behaviour: the id-carrying tests name only the first scheme of
         * their kind, and the empty-variable failure carries the id of the scheme it is named for. */
        /* D190: authscheme700 reads the metadata URL of the first scheme that declares one. */
        entry.put("metadataUrlTest", Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))
                && perSchemeAuthEntries.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("metadataUrlTest"))));
        entry.put("oauth2MetadataUrl", ctx.get("oauth2MetadataUrl"));
        entry.put("isFirstApiKeyScheme", apiKey && perSchemeAuthEntries.stream()
                .noneMatch(e -> Boolean.TRUE.equals(e.get("isApiKeyScheme"))));
        entry.put("isFirstBearerScheme", spec.kind() == SchemeKind.BEARER
                && perSchemeAuthEntries.stream().noneMatch(e -> Boolean.TRUE.equals(e.get("isBearerScheme"))));
        entry.put("emptyVariableBhv", EMPTY_VARIABLE_BHV.getOrDefault(className, ""));
        /* A scheme without its own empty-variable id (the device flow) gets no such test: a
         * test without a catalogue id fails the parity check. */
        entry.put("hasEmptyVariableBhv", EMPTY_VARIABLE_BHV.containsKey(className));
        entry.put("envVars", ctx.get("envVars"));
        perSchemeAuthEntries.add(entry);
        additionalProperties.put("perSchemeAuthEntries", perSchemeAuthEntries);
        additionalProperties.put("hasPerSchemeAuthEntries", true);
    }

    /**
     * The parameter list of a scheme authenticator's initializer. A credential that has an
     * environment variable is optional, so the variable can supply it; the host never is.
     *
     * @param spec the scheme
     * @param optionalCredentials whether every credential is an optional {@code String?}
     * @param withDefaults whether an optional credential defaults to {@code nil}
     * @return the parameter list, such as {@code host: String, token: String? = nil}
     */
    static String buildSwiftConstructorSignature(
            SchemeAuthSpec spec, boolean optionalCredentials, boolean withDefaults) {
        return spec.paramNames().stream()
                .map(
                        name ->
                                optionalCredentials && !"host".equals(name)
                                        ? name + ": String?" + (withDefaults ? " = nil" : "")
                                        : name + ": String")
                .collect(Collectors.joining(", "));
    }

    /**
     * The argument list that forwards a scheme authenticator's own parameters to another
     * initializer of the same class.
     *
     * @param spec the scheme
     * @return the arguments, such as {@code host: host, token: token}
     */
    static String buildSwiftForwardArguments(SchemeAuthSpec spec) {
        return spec.paramNames().stream()
                .map(name -> name + ": " + name)
                .collect(Collectors.joining(", "));
    }

    static String formatSwiftScopes(@Nullable Map<String, String> scopes) {
        return ScopeLiterals.list(scopes, "[]", "[", "]",
                SwiftModelDescriptor.DESCRIPTOR::stringLiteral);
    }

    /** How the constraint validator of the language is written. */
    @Override
    protected io.github.mridang.codegen.generators.ConstraintSyntax constraintSyntax() {
        return io.github.mridang.codegen.generators.ConstraintSyntax.declare()
                .rule("checkKind", "", "%{keyword}")
                .rule("checkArgument", "pattern", "pattern: %{literal}")
                .rule("checkArgument", "+integerLimit", "integerLimit: %{integerLimit}")
                .rule("checkArgument", "+limitDouble", "limit: %{limitDouble}")
                .rule("checkArgument", "", "limit: %{limit}")
                .literal(pattern -> "\"" + escapeSwiftString(pattern) + "\"");
    }


    /**
     * Registers the {@code swiftString} lambda, which escapes raw text for the
     * body of a Swift string literal (an apiKey header name such as
     * {@code X-"Key"} must not end the literal).
     */
    @Override
    protected com.google.common.collect.ImmutableMap.Builder<
                    String, com.samskivert.mustache.Mustache.Lambda>
            addMustacheLambdas() {
        return super.addMustacheLambdas()
                .put(
                        "swiftString",
                        (fragment, writer) ->
                                writer.write(escapeSwiftString(fragment.execute())));
    }

    /**
     * Escapes raw text for the body of a Swift string literal: backslash and
     * double quote, and every control character (as a Swift unicode escape).
     *
     * @param text raw text, possibly null
     * @return the text safe to place between the quotes of a literal
     */
    static String escapeSwiftString(@Nullable String text) {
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
            } else if (c < 0x20 || c == 0x7F) {
                out.append("\\u{").append(Integer.toHexString(c)).append('}');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }


    /** {@inheritDoc} */
    @Override
    protected boolean completeOptions(DecidedOptions options) {
        final Map<String, Object> context = options.context();
        context.put("packageName", packageName);
        return true;
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaTemplate() {
        return "errors/schema_error.mustache";
    }

    /** {@inheritDoc} */
    @Override
    protected String errorSchemaFilePath(String className) {
        return Path.of(getOutputDir(), "Sources", packageName, "Errors", className + ".swift")
                .toString();
    }

    /** {@inheritDoc} */
    @Override
    protected String getOptionsFilePath(String operationId, String optionsClassName) {
        return Path.of(
                        getOutputDir(),
                        "Sources",
                        packageName,
                        "Api",
                        "Options",
                        optionsClassName + ".swift")
                .toString();
    }


    /** {@inheritDoc} */
    @Override
    protected ResponseHeaderDialect responseHeaderDialect() {
        /* A header read as a string is a String whatever its format (a uuid, a date), so the value is
         * assignable; a date-time is a Date. The description arrives escaped for a string literal; a doc
         * comment wants it as written, one `///` line per line. */
        return ResponseHeaderDialect.of(ResponseHeaderDialect.SetCookie.LINES, (kind, declared) -> {
                    switch (kind) {
                        case STRING:
                            return ResponseHeaderDialect.Value.text("String");
                        case DATE_TIME:
                            return ResponseHeaderDialect.Value.of("Date", ResponseHeaderDialect.Parser.DATE_TIME, null);
                        default:
                            return ResponseHeaderDialect.Value.of(
                                    declared,
                                    "ExactDecimal".equals(declared)
                                            ? ResponseHeaderDialect.Parser.DECIMAL
                                            : ResponseHeaderDialect.Parser.NONE,
                                    null);
                    }
                })
                .fields((item, list) -> list ? "[" + item + "]" : item)
                .descriptions(text -> text.replace("\\\"", "\"").replace("\r", "").replace("\n", "\n    /// "));
    }


    @Override
    protected String serverEnumValueSuffix() {
        return ".rawValue";
    }

    /** How this language writes the arguments of an operation's signature. */
    @Override
    protected io.github.mridang.codegen.generators.operation.ArgumentSyntax argumentSyntax() {
        return new io.github.mridang.codegen.generators.operation.ArgumentSyntax()
                .form("parameter", "*", "%{name}: %{type}")
                .form("parameter", "*?", "%{name}: %{type}?")
                .form("parameter", "server", "%{name}: (any %{type})?")
                .form("parameterWithDefault", "*", "%{name}: %{type}")
                .form("parameterWithDefault", "*?", "%{name}: %{type}? = nil")
                .form("parameterWithDefault", "server", "%{name}: (any %{type})? = nil")
                .form("argumentOrNil", "*", "%{name}: %{name}")
                .form("argumentOrNil", "*?", "%{name}: nil")
                .form("pageArgument", "*", "%{name}: %{name}")
                .form("pageArgument", "options", "%{name}: pageOptions")
                .form("recordedPath", "*", "")
                .form("recordedPath", "path", "            String(describing: %{name}),\n")
                .form("recordedOptions", "*", "")
                .form("recordedOptions", "options", "        call += \" options=set\"\n")
                .form("recordedOptions", "options?",
                        "        call += options == nil ? \" options=none\" : \" options=set\"\n");
    }

    @Override
    protected io.github.mridang.codegen.generators.PresenceSyntax fieldSyntax() {
        return new io.github.mridang.codegen.generators.PresenceSyntax()
                .form("decodeSuffix", "required", "")
                .form("decodeSuffix", "requiredNullable", "Nullable")
                .form("decodeSuffix", "optional", "IfPresent")
                .form("tupleSuffix", "required", "")
                .form("tupleSuffix", "*", "IfPresent")
                .form("tupleSuffix", "nullable", "IfPresent")
                .form("chain", "required", "")
                .form("chain", "*", "?")
                .form("chain", "nullable", "?")
                .form("copyType", "required", "%{type}? = nil")
                .form("copyType", "optional", "%{type}? = .none")
                .form("decimalText", "*", "self.%{name}.description")
                .form("decimalText", "nullable", "self.%{name}.map { $0.description }")
                .form("lowercaseUuids", "*", "ObjectSerializer.lowercaseUuids(self.%{name})")
                .form("lowercaseUuids", "nullable", "self.%{name}.map { ObjectSerializer.lowercaseUuids($0) }")
                .form("encodeOpen", "*", "ObjectSerializer.encode")
                .form("encodeOpen", "nullable", "self.%{name}.map { try ObjectSerializer.encode")
                .form("encodeClose", "*", "(self.%{name})")
                .form("encodeClose", "nullable", "($0) }")
                .form("decodeOpen", "*", "try ObjectSerializer.decode")
                .form("decodeOpen", "nullable",
                        "try container.decode(String?.self, forKey: .%{name}).map { try ObjectSerializer.decode")
                .form("decodeClose", "*", "(try container.decode(String.self, forKey: .%{name}))")
                .form("decodeClose", "nullable", "($0) }");
    }
}
