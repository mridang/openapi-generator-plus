package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * What the Go templates of the files written once per client print, as prepared lists. The templates
 * read it as {@code goClient} and only loop.
 */
public final class GoClientView {

    private final Map<String, Object> data;
    private final DecidedClient decided;
    private final DocText doc;
    private final UnaryOperator<String> literal;

    GoClientView(Map<String, Object> data, DocText doc, UnaryOperator<String> literal) {
        this.data = data;
        this.decided = DecidedClient.of(data);
        this.doc = doc;
        this.literal = literal;
    }

    /** The API groups of the client: the field name and the class of each. */
    public List<Map<String, Object>> apiGroups() {
        final List<Map<String, Object>> groups = new ArrayList<>();
        final Object apiInfo = data.get("apiInfo");
        final Object apis = apiInfo instanceof Map ? ((Map<?, ?>) apiInfo).get("apis") : null;
        for (final Object api : apis instanceof List ? (List<?>) apis : List.of()) {
            final Map<?, ?> file = (Map<?, ?>) api;
            final Object operations = file.get("operations");
            if (!(operations instanceof Map)) {
                continue;
            }
            final Map<?, ?> group = (Map<?, ?>) operations;
            final Map<String, Object> row = new HashMap<>();
            row.put("baseName", group.get("baseName") == null ? file.get("baseName") : group.get("baseName"));
            row.put("classname", group.get("classname"));
            row.put("operation", group.get("operation") == null ? List.of() : group.get("operation"));
            groups.add(row);
        }
        return groups;
    }

    /** The first API group, when the client has one. */
    public List<Map<String, Object>> firstApiGroups() {
        final List<Map<String, Object>> groups = apiGroups();
        return groups.isEmpty() ? List.of() : List.of(groups.get(0));
    }

    /** The error schema tests: the first schema, which the single-schema tests use, and all of them. */
    public List<Map<String, Object>> errorSchemaTests() {
        final Object declared = decided.clientErrorSchemas();
        final List<?> schemas = declared instanceof List ? (List<?>) declared : List.of();
        if (!isSet(decided.clientHasErrorSchemas()) || schemas.isEmpty()) {
            return List.of();
        }
        return List.of(Map.of("first", List.of(schemas.get(0)), "schemas", schemas));
    }

    /** One item when the API declares a Digest scheme. */
    public List<Boolean> digest() {
        return OptionalBlock.when(isSet(decided.clientHasDigestAuth()));
    }

    /** One item when the API declares a header that carries an API key. */
    public List<Boolean> apiKeyHeaderTests() {
        return OptionalBlock.when(isSet(decided.clientHasApiKeyHeaderNames()));
    }

    /** One item when the API declares the OAuth2 device authorization flow. */
    public List<Boolean> deviceFlows() {
        return OptionalBlock.when(isSet(decided.clientHasOAuth2DeviceAuthorization()));
    }

    /** The models the round trip test covers, each with the way its values are compared. */
    public List<Map<String, Object>> roundTripModels() {
        final List<Map<String, Object>> models = new ArrayList<>();
        final Object declared = decided.clientRoundTripModels();
        for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> row = (Map<?, ?>) item;
            final DecidedClient.Row view = (DecidedClient.Row) Objects.requireNonNull(row.get("decided"));
            final boolean operator = view.rowComparesByOperator();
            models.add(Map.of("classname", Objects.requireNonNull(row.get("classname")),
                    "operatorComparisons", OptionalBlock.when(operator),
                    "equalComparisons", OptionalBlock.when(!operator)));
        }
        return models;
    }

    /** One item when some model declares a validation keyword. */
    public List<Boolean> constrained() {
        return OptionalBlock.when(isSet(decided.clientHasConstraintModels()));
    }

    /** One item when no model declares a validation keyword. */
    public List<Boolean> unconstrained() {
        return OptionalBlock.when(!isSet(decided.clientHasConstraintModels()));
    }

    /**
     * The models the request body validator knows, each with the checks of its properties and the
     * values it descends into.
     */
    public List<Map<String, Object>> constraintModels() {
        final List<Map<String, Object>> models = new ArrayList<>();
        final Object declared = decided.clientConstraintModels();
        for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
            final CodegenModel model = (CodegenModel) item;
            final List<Map<String, Object>> checked = new ArrayList<>();
            final List<Map<String, Object>> properties = new ArrayList<>();
            final Object props = model.vendorExtensions.get("constraintProps");
            for (final Object entry : props instanceof List ? (List<?>) props : List.of()) {
                final Map<?, ?> prop = (Map<?, ?>) entry;
                final Object name = prop.get("name");
                final Map<?, ?> extensions = (Map<?, ?>) Objects.requireNonNull(prop.get("vendorExtensions"));
                final String wire = literal.apply(Objects.toString(extensions.get("wireLiteral"), ""));
                final List<Object> nested = new ArrayList<>();
                if (isSet(prop.get("hasNestedModel"))) {
                    nested.add(true);
                }
                if (isSet(prop.get("hasNestedItemsModel"))) {
                    nested.add(true);
                }
                final boolean hasChecks = isSet(prop.get("hasChecks"));
                if (hasChecks) {
                    checked.add(Map.of("name", Objects.requireNonNull(name), "checks", checks(Objects.requireNonNull(prop.get("checks")))));
                }
                properties.add(Map.of("name", Objects.requireNonNull(name), "wire", wire,
                        "access", access(extensions.get("decided")),
                        "checkSteps", OptionalBlock.when(hasChecks), "nestedSteps", nested));
            }
            models.add(Map.of("classname", model.classname, "checkedProperties", checked,
                    "validatedProperties", properties));
        }
        return models;
    }

    /**
     * How a checked property's value is read from its model: a {@code Nullable[T]} holds the value behind
     * {@code Ptr()}, so a check reads the value and never the null state (D289). Other fields read as they are.
     */
    private static String access(@Nullable Object decided) {
        if (decided instanceof DecidedModel.Field) {
            return Objects.toString(((DecidedModel.Field) decided).fieldText().get("access"), "");
        }
        return "";
    }

    private List<Map<String, Object>> checks(Object declared) {
        final List<Map<String, Object>> checks = new ArrayList<>();
        for (final Object item : (List<?>) declared) {
            final Map<String, Object> check = new HashMap<>();
            ((Map<?, ?>) item).forEach((key, value) -> check.put(String.valueOf(key), value));
            check.put("messageLiteral", literal.apply(Objects.toString(check.get("message"), "")));
            checks.add(check);
        }
        return checks;
    }

    /** The names of the headers that carry an API key, each as the body of a Go string literal. */
    public List<String> apiKeyHeaders() {
        final List<String> names = new ArrayList<>();
        final Object declared = decided.clientApiKeyHeaderNames();
        for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
            names.add(literal.apply(String.valueOf(((Map<?, ?>) item).get("name"))));
        }
        return names;
    }

    /** The name of the application as a comment, when the document gives one. */
    public List<String> appNames() {
        final Object name = data.get("appName");
        return OptionalBlock.of(isSet(name) ? doc.comment(String.valueOf(name)) : null);
    }

    /** One item when the document gives the application no name. */
    public List<Boolean> unnamed() {
        return OptionalBlock.when(!isSet(data.get("appName")));
    }

    /** The description of the application as a comment, when the document gives one. */
    public List<String> descriptions() {
        final Object prose = data.get("appDescriptionProse");
        return OptionalBlock.of(isSet(prose) ? doc.comment(String.valueOf(prose)) : null);
    }

    /** One item when some operation declares an error schema. */
    public List<Boolean> errorSchemaFactories() {
        return OptionalBlock.when(isSet(decided.clientHasErrorSchemas()));
    }

    /** One item when the tests of the SDK are generated. */
    public List<Boolean> tests() {
        return OptionalBlock.when(isSet(data.get("generateTests")));
    }

    /** The licence when it is an SPDX identifier. */
    public List<Object> spdxLicences() {
        return isSet(data.get("licenseIsSpdx"))
                ? List.of(Objects.toString(data.get("licenseId"), "")) : List.of();
    }

    /** The licence when it is not an SPDX identifier. */
    public List<Object> otherLicences() {
        return isSet(data.get("licenseIsSpdx")) ? List.of() : List.of(Objects.toString(data.get("licenseId"), ""));
    }

    /** The Go template token the documentation tool replaces with the directory of a package. */
    public String dirToken() {
        return "{{.Dir}}";
    }

    /** The operation the quickstart calls, when one needs no input. */
    public List<Object> exampleOperations() {
        final Object operation = decided.clientExampleOperation();
        return isSet(decided.clientHasExampleOperation()) && operation != null ? List.of(operation) : List.of();
    }

    /** One item when the quickstart calls an operation. */
    public List<Boolean> exampleCalls() {
        return OptionalBlock.when(isSet(decided.clientHasExampleOperation()));
    }

    /**
     * The blocks of one per-schema error file.
     *
     * @param schema the data of the file
     * @return the declared statuses with the separator that follows each, and which parent it wraps
     */
    static Map<String, Object> schemaError(Map<String, Object> schema) {
        final List<Map<String, Object>> statuses = new ArrayList<>();
        final List<?> declared = (List<?>) Objects.requireNonNull(schema.get("statuses"));
        for (int i = 0; i < declared.size(); i++) {
            statuses.add(Map.of("status", declared.get(i), "separator", i + 1 < declared.size() ? ", " : ""));
        }
        final boolean family = isSet(schema.get("parentIsFamily"));
        return Map.of("statusList", statuses, "familyParents", OptionalBlock.when(family),
                "statusParents", OptionalBlock.when(!family));
    }
}
