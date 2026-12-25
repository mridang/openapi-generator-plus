package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;

import javax.annotation.Nullable;

/**
 * What the client-wide Swift templates choose between, as lists for a logicless template. The data
 * is read when a template is rendered.
 */
public final class SwiftClientView {

    private final Map<String, Object> data;
    private final UnaryOperator<String> literal;
    private final UnaryOperator<String> line;
    private final UnaryOperator<String> singleLine;

    private static final List<String> FLAGS = List.of(
            "hasInfoBlock", "hasSecuritySchemeDescriptions", "hasBasicAuth", "hasApiKeyAuth",
            "hasOAuth2ClientCredentials", "hasOAuth2AuthorizationCode", "hasOAuth2Password", "hasOAuth2Implicit",
            "hasOpenIdConnect", "hasAnyOAuth2", "hasServers");

    private static final List<String> TEXTS = List.of(
            "appSummary", "infoContactName", "infoContactEmail", "infoContactUrl", "licenseName", "licenseUrl",
            "infoTermsOfService", "authors", "repositoryUrl", "homepageUrl", "documentationUrl", "issueTrackerUrl");

    /**
     * @param data the data the client-wide templates are rendered with
     * @param literal how text is written as a complete string literal
     * @param line how text is written as one line of a doc comment
     * @param singleLine how text is folded onto one line of a document
     */
    SwiftClientView(
            Map<String, Object> data,
            UnaryOperator<String> literal,
            UnaryOperator<String> line,
            UnaryOperator<String> singleLine) {
        this.singleLine = singleLine;
        this.data = data;
        this.literal = literal;
        this.line = line;
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(OptionalBlock.isSet(data.get(key)));
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }






    private String literalOf(@Nullable Object value) {
        return literal.apply(OptionalBlock.isSet(value) ? String.valueOf(value) : "");
    }

    /** The declared servers as the servers file prints them. */
    public List<Map<String, Object>> servers() {
        final List<?> configs = listOf(data.get("serverConfigs"));
        final List<Map<String, Object>> servers = new ArrayList<>();
        for (int i = 0; i < configs.size(); i++) {
            final Map<?, ?> server = (Map<?, ?>) configs.get(i);
            final List<?> declared = listOf(server.get("serverVariables"));
            final List<Map<String, Object>> variables = new ArrayList<>();
            for (int k = 0; k < declared.size(); k++) {
                final Map<?, ?> variable = (Map<?, ?>) declared.get(k);
                variables.add(Map.of(
                        "varNameLiteral", Objects.toString(variable.get("varNameLiteral"), ""),
                        "defaultLiteral", literalOf(variable.get("varDefault")),
                        "descriptionLiteral", literalOf(variable.get("varDescription")),
                        "varEnumValuesLiteral", Objects.toString(variable.get("varEnumValuesLiteral"), ""),
                        "separator", k == declared.size() - 1 ? "" : ","));
            }
            final boolean hasVariables = OptionalBlock.isSet(server.get("hasVariables"));
            final Object description = server.get("serverDescription");
            servers.add(Map.of(
                    "serverIndex", Objects.toString(server.get("serverIndex"), ""),
                    "serverUrl", Objects.toString(server.get("serverUrl"), ""),
                    "urlLiteral", literalOf(server.get("serverUrl")),
                    "descriptionLiteral", literalOf(description),
                    "nameLiteral", literalOf(server.get("serverName")),
                    "descriptions", OptionalBlock.of(OptionalBlock.isSet(description)
                            ? line.apply(String.valueOf(description))
                            : null),
                    "variables", variables,
                    "variableBlocks", OptionalBlock.when(hasVariables),
                    "emptyVariables", hasVariables ? "" : "[:]",
                    "separator", i == configs.size() - 1 ? "" : ","));
        }
        return servers;
    }

    /** The constraint checks of the document, when a model has any. */
    public List<Map<String, Object>> constraints() {
        if (!OptionalBlock.isSet(data.get("hasConstraintModels"))) {
            return List.of();
        }
        final List<Map<String, Object>> models = new ArrayList<>();
        for (final Object row : listOf(data.get("constraintModels"))) {
            models.add(constraintModel((CodegenModel) row));
        }
        return List.of(Map.of("models", models));
    }

    private static Map<String, Object> constraintModel(CodegenModel model) {
        final List<Map<String, Object>> checked = new ArrayList<>();
        final List<Map<String, Object>> validations = new ArrayList<>();
        for (final Object row : listOf(model.vendorExtensions.get("constraintProps"))) {
            final Function<String, Object> property = reader(row);
            final Object extensions = property.apply("vendorExtensions");
            final Object wire = extensions instanceof Map ? ((Map<?, ?>) extensions).get("wireLiteral") : null;
            final boolean hasChecks = OptionalBlock.isSet(property.apply("hasChecks"));
            if (hasChecks) {
                final List<Map<String, Object>> checks = new ArrayList<>();
                for (final Object check : listOf(property.apply("checks"))) {
                    final Function<String, Object> read = reader(check);
                    checks.add(Map.of(
                            "checkKind", Objects.toString(read.apply("checkKind"), ""),
                            "checkArgument", Objects.toString(read.apply("checkArgument"), ""),
                            "messageLiteral", SwiftModelDescriptor.DESCRIPTOR.stringBody(
                                    Objects.toString(read.apply("message"), ""))));
                }
                checked.add(Map.of("wire", Objects.toString(wire, ""), "checks", checks));
            }
            validations.add(Map.of(
                    "name", accessOf(property),
                    "wire", Objects.toString(wire, ""),
                    "checked", OptionalBlock.when(hasChecks),
                    "nestedLines", nestedLines(property, Objects.toString(wire, ""))));
        }
        return Map.of("classname", model.classname, "checkedProperties", checked,
                "checkTables", OptionalBlock.when(!checked.isEmpty()), "validations", validations);
    }

    private static String accessOf(Function<String, Object> property) {
        final Object access = property.apply("access");
        return Objects.toString(access != null ? access : property.apply("name"), "");
    }

    /** The statements that validate the model, and the list of models, a property holds. */
    private static List<String> nestedLines(Function<String, Object> property, String wire) {
        final String line = "try self." + accessOf(property) + ".validateConstraints(path: ConstraintValidator.join(path, \""
                + wire + "\"))";
        final List<String> lines = new ArrayList<>(
                OptionalBlock.of(OptionalBlock.isSet(property.apply("hasNestedModel")) ? line : null));
        lines.addAll(OptionalBlock.of(OptionalBlock.isSet(property.apply("hasNestedItemsModel")) ? line : null));
        return lines;
    }

    private static Function<String, Object> reader(Object row) {
        if (row instanceof Map) {
            return ((Map<?, ?>) row)::get;
        }
        final CodegenProperty property = (CodegenProperty) row;
        return key -> {
            if ("name".equals(key)) {
                return property.name;
            }
            return "vendorExtensions".equals(key) ? property.vendorExtensions : property.vendorExtensions.get(key);
        };
    }

    /** The call the usage examples make, when the document has an operation fit for one. */
    public List<Map<String, Object>> exampleCalls() {
        if (!OptionalBlock.isSet(data.get("hasExampleOperation"))) {
            return List.of();
        }
        final CodegenOperation operation = (CodegenOperation) Objects.requireNonNull(data.get("exampleOperation"));
        final Object group = data.get("exampleOperationGroup");
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        final boolean returns = new SwiftOperationView(operation).returns().size() > 0;
        final String name = Objects.toString(property, "");
        final Object decorator = operation.vendorExtensions.get("op");
        final String optionsClass = decorator instanceof Map
                ? Objects.toString(((Map<?, ?>) decorator).get("optionsClassName"), "")
                : "";
        return List.of(Map.of(
                "property", name,
                "operationId", operation.operationId,
                "optionsClass", optionsClass,
                "calls", List.of(Map.of(
                        "resultCalls", OptionalBlock.when(returns),
                        "discard", returns ? "_ = " : "",
                        "voidCallLines", OptionalBlock.of(returns ? null
                                : "try await client." + name + "." + operation.operationId + "()")))));
    }

    /** The line that closes the client when the usage examples make no call. */
    public List<String> closeOnlyCallLines() {
        return exampleCalls().isEmpty() ? List.of("client.close()") : List.of();
    }

    /** The paragraph about the device authorization flow, when the client declares one. */
    public List<String> deviceAuthParagraphs() {
        return OptionalBlock.isSet(data.get("hasOAuth2DeviceAuthorization"))
                ? List.of("The device authorization flow (RFC 8628) gets an OAuth2DeviceAuthorizationAuthenticator: "
                        + "call requestDeviceAuthorization() to get the user code and verification URI to show to the "
                        + "user, then pollForToken() to wait for the approval.")
                : List.of();
    }

    /** The paragraph about HTTP Digest, when the client declares a Digest scheme. */
    public List<String> digestAuthParagraphs() {
        return OptionalBlock.isSet(data.get("hasDigestAuth"))
                ? List.of("HTTP Digest schemes get a DigestAuthenticator built from a username and a password: the first "
                        + "request goes without credentials, and the SDK answers the server's 401 challenge and replays the "
                        + "request once. The Negotiate scheme is not supported, because it needs a native Kerberos library.")
                : List.of();
    }



    private List<Map<String, Object>> schemes(String flag) {
        final List<Map<String, Object>> schemes = new ArrayList<>();
        for (final Object row : listOf(data.get("perSchemeAuthEntries"))) {
            final Map<?, ?> entry = (Map<?, ?>) row;
            if (OptionalBlock.isSet(entry.get(flag))) {
                schemes.add(Map.of(
                        "className", Objects.toString(entry.get("className"), ""),
                        "envVars", SwiftOperationView.items(listOf(entry.get("envVars")), v -> ((Map<?, ?>) v)::get)));
            }
        }
        return schemes;
    }

    /** The schemes that extend the Basic authenticator. */
    public List<Map<String, Object>> basicSchemes() {
        return schemes("isBasicScheme");
    }

    /** The schemes that extend the Bearer authenticator. */
    public List<Map<String, Object>> bearerSchemes() {
        return schemes("isBearerScheme");
    }

    /** The first scheme that extends the Bearer authenticator, when there is one. */
    public List<Map<String, Object>> firstBearerSchemes() {
        return schemes("isFirstBearerScheme");
    }


    /** For each yes-or-no fact the documents print a section for, one item when it holds. */
    public Map<String, List<Boolean>> sections() {
        final Map<String, List<Boolean>> sections = new HashMap<>();
        for (final String key : FLAGS) {
            sections.put(key, when(key));
        }
        return sections;
    }

    /** For each optional line of metadata the README prints, its value when it has one. */
    public Map<String, List<Object>> text() {
        final Map<String, List<Object>> texts = new HashMap<>();
        for (final String key : TEXTS) {
            final Object value = data.get(key);
            texts.put(key, OptionalBlock.of(OptionalBlock.isSet(value) ? value : null));
        }
        return texts;
    }

    private List<Map<String, Object>> call(String flag, String key, String methodKey) {
        if (!OptionalBlock.isSet(data.get(flag))) {
            return List.of();
        }
        final CodegenOperation operation = (CodegenOperation) Objects.requireNonNull(data.get(key + "Operation"));
        final Object group = data.get(key + "Group");
        final Object decorator = operation.vendorExtensions.get("op");
        final Map<?, ?> decorators = decorator instanceof Map ? (Map<?, ?>) decorator : Map.of();
        return List.of(Map.of(
                "property", Objects.toString(group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null, ""),
                "method", methodKey.isEmpty() ? operation.operationId : Objects.toString(decorators.get(methodKey), ""),
                "parameters", SwiftOperationView.items(
                        listOf(decorators.get("signatureArgsRequired")), row -> ((Map<?, ?>) row)::get)));
    }

    /** The download the documents show, when an operation streams bytes. */
    public List<Map<String, Object>> binaryStreamCalls() {
        return call("hasBinaryStreamOperation", "binaryStream", "");
    }

    /** The feed of JSON lines the documents show, when an operation streams one. */
    public List<Map<String, Object>> jsonLinesStreamCalls() {
        return call("hasJsonLinesStreamOperation", "jsonLinesStream", "streamMethodName");
    }

    /** The event stream the documents show, when an operation streams one. */
    public List<Map<String, Object>> sseStreamCalls() {
        return call("hasSseStreamOperation", "sseStream", "streamMethodName");
    }

    /** The paged list the documents show, when an operation has one. */
    public List<Map<String, Object>> pagedCalls() {
        return call("hasPagedOperation", "paged", "pagesMethodName");
    }

    /** The operations of every group, in order. */
    public List<Object> groups() {
        final Object info = data.get("apiInfo");
        final List<Object> groups = new ArrayList<>();
        for (final Object api : listOf(info instanceof Map ? ((Map<?, ?>) info).get("apis") : null)) {
            final Object operations = ((Map<?, ?>) api).get("operations");
            if (operations != null) {
                groups.add(operations);
            }
        }
        return groups;
    }

    /**
     * The most groups one client protocol holds. The Swift requirement machine gives up on a protocol
     * with a few hundred associated types ("rule count limit exceeded"), so a client with more groups
     * spreads them over further protocols, each declaring its own.
     */
    static final int PROTOCOL_MAX_GROUPS = 200;

    /**
     * The groups in the protocols of the client: the first is the client protocol itself, which also
     * declares {@code close()}; each next one holds the following groups.
     */
    public List<Map<String, Object>> protocolParts() {
        final String prefix = Objects.toString(data.get("clientInterfaceName"), "");
        final List<Object> groups = groups();
        final List<Map<String, Object>> parts = new ArrayList<>();
        for (int start = 0; start < Math.max(groups.size(), 1); start += PROTOCOL_MAX_GROUPS) {
            final Map<String, Object> part = new HashMap<>();
            part.put("protocolName", prefix + (parts.isEmpty() ? "" : String.valueOf(parts.size() + 1)));
            part.put("groups", groups.subList(start, Math.min(groups.size(), start + PROTOCOL_MAX_GROUPS)));
            part.put("first", OptionalBlock.when(parts.isEmpty()));
            part.put("later", OptionalBlock.when(!parts.isEmpty()));
            parts.add(part);
        }
        return parts;
    }

    /** The protocols the client class conforms to, separated by commas. */
    public String protocolNames() {
        final List<String> names = new ArrayList<>();
        for (final Map<String, Object> part : protocolParts()) {
            names.add(Objects.toString(part.get("protocolName")));
        }
        return String.join(", ", names);
    }

    /** The operations of the first group, when there is one. */
    public List<Object> firstGroups() {
        final List<Object> groups = groups();
        return groups.isEmpty() ? List.of() : List.of(groups.getFirst());
    }

    /** The first operation of the first group, as the error handling example calls it. */
    public List<Map<String, Object>> firstOperations() {
        for (final Object group : firstGroups()) {
            final List<?> operations = listOf(((Map<?, ?>) group).get("operation"));
            if (!operations.isEmpty()) {
                final CodegenOperation operation = (CodegenOperation) operations.getFirst();
                final DecidedOperationView call =
                        (DecidedOperationView) Objects.requireNonNull(operation.vendorExtensions.get("decided"));
                return List.of(Map.of(
                        "property", Objects.toString(((Map<?, ?>) group).get("clientPropertyName"), ""),
                        "operationId", operation.operationId,
                        "arguments", SwiftOperationView.items(call.callSignatureNoServer(), arg -> arg::get)));
            }
        }
        return List.of();
    }

    /** The first model of the document, when there is one. */
    public List<Object> firstModels() {
        final List<?> models = listOf(data.get("models"));
        return models.isEmpty() ? List.of() : OptionalBlock.of(((Map<?, ?>) models.getFirst()).get("model"));
    }

    /** What the README says each operation needs to be called with. */
    public List<Map<String, Object>> scopeRows() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object group : groups()) {
            for (final Object row : listOf(((Map<?, ?>) group).get("operation"))) {
                final CodegenOperation operation = (CodegenOperation) row;
                final Object decorator = operation.vendorExtensions.get("op");
                final Map<?, ?> decorators = decorator instanceof Map ? (Map<?, ?>) decorator : Map.of();
                final boolean scoped = OptionalBlock.isSet(decorators.get("hasScopeSummary"));
                rows.add(Map.of(
                        "operationId", operation.operationId,
                        "httpMethod", Objects.toString(operation.httpMethod, ""),
                        "path", Objects.toString(operation.path, ""),
                        "scopeCell", scoped ? Objects.toString(decorators.get("scopeSummary"), "") : "none"));
            }
        }
        return rows;
    }

    /** The described security schemes, each description folded onto one line. */
    public List<Map<String, String>> schemeDescriptions() {
        final List<Map<String, String>> schemes = new ArrayList<>();
        for (final Object row : listOf(data.get("securitySchemeDescriptions"))) {
            final Map<?, ?> scheme = (Map<?, ?>) row;
            schemes.add(Map.of(
                    "schemeId", Objects.toString(scheme.get("schemeId"), ""),
                    "description", singleLine.apply(Objects.toString(scheme.get("description"), ""))));
        }
        return schemes;
    }

    /** The credentials the client takes, each with the separator that follows it. */
    public List<SwiftOperationView.Item> clientSchemes() {
        return SwiftOperationView.items(listOf(data.get("clientSchemes")), row -> ((Map<?, ?>) row)::get);
    }

    /** The first credential the client takes, when it takes any. */
    public List<Object> firstClientSchemes() {
        final List<?> schemes = listOf(data.get("clientSchemes"));
        return schemes.isEmpty() ? List.of() : OptionalBlock.of(schemes.getFirst());
    }

    /** The generated scheme authenticators, as the client tests exercise them. */
    public List<Map<String, Object>> schemeWrappers() {
        final List<Map<String, Object>> wrappers = new ArrayList<>();
        for (final Object row : listOf(data.get("perSchemeAuthEntries"))) {
            final Map<?, ?> entry = (Map<?, ?>) row;
            final List<?> variables = listOf(entry.get("envVars"));
            wrappers.add(Map.of(
                    "className", Objects.toString(entry.get("className"), ""),
                    "envVars", variables,
                    "firstEnvVars", variables.isEmpty() ? List.of() : OptionalBlock.of(variables.getFirst()),
                    "metadataUrlTests", OptionalBlock.of(OptionalBlock.isSet(entry.get("metadataUrlTest"))
                            ? literalOf(entry.get("oauth2MetadataUrl"))
                            : null),
                    "emptyVariableTests", OptionalBlock.of(OptionalBlock.isSet(entry.get("hasEmptyVariableBhv"))
                            ? entry.get("emptyVariableBhv")
                            : null)));
        }
        return wrappers;
    }


    /** The declared servers, each with the separator that follows it in a list. */
    public List<SwiftOperationView.Item> serverConfigs() {
        return SwiftOperationView.items(listOf(data.get("serverConfigs")), row -> ((Map<?, ?>) row)::get);
    }

    /** The first error schema of the document, when it has one. */
    public List<Map<String, Object>> firstErrorSchemas() {
        final List<?> schemas = listOf(data.get("errorSchemas"));
        if (schemas.isEmpty() || !OptionalBlock.isSet(data.get("hasErrorSchemas"))) {
            return List.of();
        }
        final Map<String, Object> schema = new HashMap<>();
        ((Map<?, ?>) schemas.getFirst()).forEach((key, value) -> schema.put(String.valueOf(key), value));
        schema.put("statusCodeArgument", OptionalBlock.isSet(schema.get("parentIsFamily"))
                ? "statusCode: " + schema.get("sampleStatus") + ", " : "");
        return List.of(schema);
    }

    /** The first scheme that sends an API key, when there is one. */
    public List<Object> firstApiKeySchemes() {
        final List<Object> schemes = new ArrayList<>();
        for (final Object row : listOf(data.get("perSchemeAuthEntries"))) {
            if (OptionalBlock.isSet(((Map<?, ?>) row).get("isFirstApiKeyScheme"))) {
                schemes.add(Objects.requireNonNull(row));
            }
        }
        return schemes;
    }

    /** The operations of the Pet group, when the document has one. */
    public List<Object> petGroups() {
        return OptionalBlock.of(data.get("petGroup"));
    }
}
