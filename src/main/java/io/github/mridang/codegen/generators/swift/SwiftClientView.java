package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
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

    /**
     * @param data the data the client-wide templates are rendered with
     * @param literal how text is written as a complete string literal
     * @param line how text is written as one line of a doc comment
     */
    SwiftClientView(Map<String, Object> data, UnaryOperator<String> literal, UnaryOperator<String> line) {
        this.data = data;
        this.literal = literal;
        this.line = line;
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(SwiftOperationView.truthy(data.get(key)));
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    /** One item when a scheme uses the OAuth2 device authorization grant. */
    public List<Boolean> deviceAuthorization() {
        return when("hasOAuth2DeviceAuthorization");
    }

    /** One item when a scheme uses the OAuth2 authorization code grant. */
    public List<Boolean> authorizationCode() {
        return when("hasOAuth2AuthorizationCode");
    }

    /** One item when a scheme is HTTP Digest. */
    public List<Boolean> digestAuth() {
        return when("hasDigestAuth");
    }

    /** One item when the client takes a credential per security scheme. */
    public List<Boolean> schemeBlocks() {
        return when("hasClientSchemes");
    }


    private String literalOf(@Nullable Object value) {
        return literal.apply(SwiftOperationView.truthy(value) ? String.valueOf(value) : "");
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
                        "varName", Objects.toString(variable.get("varName"), ""),
                        "defaultLiteral", literalOf(variable.get("varDefault")),
                        "descriptionLiteral", literalOf(variable.get("varDescription")),
                        "varEnumValuesLiteral", Objects.toString(variable.get("varEnumValuesLiteral"), ""),
                        "separator", k == declared.size() - 1 ? "" : ","));
            }
            final boolean hasVariables = SwiftOperationView.truthy(server.get("hasVariables"));
            final Object description = server.get("serverDescription");
            servers.add(Map.of(
                    "serverIndex", Objects.toString(server.get("serverIndex"), ""),
                    "serverUrl", Objects.toString(server.get("serverUrl"), ""),
                    "urlLiteral", literalOf(server.get("serverUrl")),
                    "descriptionLiteral", literalOf(description),
                    "nameLiteral", literalOf(server.get("serverName")),
                    "descriptions", OptionalBlock.of(SwiftOperationView.truthy(description)
                            ? line.apply(String.valueOf(description))
                            : null),
                    "variables", variables,
                    "variableBlocks", OptionalBlock.when(hasVariables),
                    "noVariables", OptionalBlock.when(!hasVariables),
                    "separator", i == configs.size() - 1 ? "" : ","));
        }
        return servers;
    }

    /** The constraint checks of the document, when a model has any. */
    public List<Map<String, Object>> constraints() {
        if (!SwiftOperationView.truthy(data.get("hasConstraintModels"))) {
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
            final boolean hasChecks = SwiftOperationView.truthy(property.apply("hasChecks"));
            if (hasChecks) {
                final List<Map<String, Object>> checks = new ArrayList<>();
                for (final Object check : listOf(property.apply("checks"))) {
                    final Function<String, Object> read = reader(check);
                    checks.add(Map.of(
                            "checkKind", Objects.toString(read.apply("checkKind"), ""),
                            "checkArgument", Objects.toString(read.apply("checkArgument"), ""),
                            "messageLiteral", BetterSwiftCodegen.escapeSwiftString(
                                    Objects.toString(read.apply("message"), ""))));
                }
                checked.add(Map.of("wire", Objects.toString(wire, ""), "checks", checks));
            }
            validations.add(Map.of(
                    "name", Objects.toString(property.apply("name"), ""),
                    "wire", Objects.toString(wire, ""),
                    "checked", OptionalBlock.when(hasChecks),
                    "nested", OptionalBlock.when(SwiftOperationView.truthy(property.apply("hasNestedModel"))),
                    "nestedItems", OptionalBlock.when(SwiftOperationView.truthy(property.apply("hasNestedItemsModel")))));
        }
        return Map.of("classname", model.classname, "checkedProperties", checked, "validations", validations);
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
        if (!SwiftOperationView.truthy(data.get("hasExampleOperation"))) {
            return List.of();
        }
        final CodegenOperation operation = (CodegenOperation) Objects.requireNonNull(data.get("exampleOperation"));
        final Object group = data.get("exampleOperationGroup");
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        final boolean returns = new SwiftOperationView(operation).returns().size() > 0;
        final String name = Objects.toString(property, "");
        return List.of(Map.of(
                "property", name,
                "operationId", operation.operationId,
                "calls", List.of(Map.of(
                        "returns", OptionalBlock.when(returns),
                        "voids", OptionalBlock.when(!returns)))));
    }

    /** One item when the usage examples make no call. */
    public List<Boolean> noExampleCalls() {
        return OptionalBlock.when(exampleCalls().isEmpty());
    }

    /** One item when a security scheme reads a credential from the environment. */
    public List<Boolean> environmentVariableBlocks() {
        return when("hasSecuritySchemeEnvVars");
    }

    private List<Map<String, Object>> schemes(String flag) {
        final List<Map<String, Object>> schemes = new ArrayList<>();
        for (final Object row : listOf(data.get("perSchemeAuthEntries"))) {
            final Map<?, ?> entry = (Map<?, ?>) row;
            if (SwiftOperationView.truthy(entry.get(flag))) {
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

    /** One item when a scheme sends an API key in a header. */
    public List<Boolean> apiKeyHeaderBlocks() {
        return when("hasApiKeyHeaderNames");
    }

    /** The headers that carry an API key, each name as the inside of a string literal. */
    public List<Map<String, String>> apiKeyHeaders() {
        final List<Map<String, String>> headers = new ArrayList<>();
        for (final Object row : listOf(data.get("apiKeyHeaderNames"))) {
            final Map<?, ?> header = (Map<?, ?>) row;
            headers.add(Map.of(
                    "literal", BetterSwiftCodegen.escapeSwiftString(Objects.toString(header.get("name"), "")),
                    "lowerLiteral", BetterSwiftCodegen.escapeSwiftString(Objects.toString(header.get("nameLower"), ""))));
        }
        return headers;
    }

    /** The declared servers, each with the separator that follows it in a list. */
    public List<SwiftOperationView.Item> serverConfigs() {
        return SwiftOperationView.items(listOf(data.get("serverConfigs")), row -> ((Map<?, ?>) row)::get);
    }

    /** The first error schema of the document, when it has one. */
    public List<Map<String, Object>> firstErrorSchemas() {
        final List<?> schemas = listOf(data.get("errorSchemas"));
        if (schemas.isEmpty() || !SwiftOperationView.truthy(data.get("hasErrorSchemas"))) {
            return List.of();
        }
        final Map<String, Object> schema = new java.util.HashMap<>();
        ((Map<?, ?>) schemas.get(0)).forEach((key, value) -> schema.put(String.valueOf(key), value));
        schema.put("familyParents", OptionalBlock.when(SwiftOperationView.truthy(schema.get("parentIsFamily"))));
        return List.of(schema);
    }

    /** The first scheme that sends an API key, when there is one. */
    public List<Object> firstApiKeySchemes() {
        final List<Object> schemes = new ArrayList<>();
        for (final Object row : listOf(data.get("perSchemeAuthEntries"))) {
            if (SwiftOperationView.truthy(((Map<?, ?>) row).get("isFirstApiKeyScheme"))) {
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
