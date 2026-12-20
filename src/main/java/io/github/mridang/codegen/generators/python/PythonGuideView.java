package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the logicless readme and skills templates read, as {@code pyGuide}: which sections are
 * printed (each a list of no items or one) and the examples' operations, imports and model values.
 * It reads the supporting-file data when the template asks.
 */
public final class PythonGuideView {

    private final Map<String, Object> data;
    private final UnaryOperator<String> singleLine;

    PythonGuideView(Map<String, Object> data, UnaryOperator<String> singleLine) {
        this.data = data;
        this.singleLine = singleLine;
    }

    private boolean has(String key) {
        return PythonParameterView.present(data.get(key));
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(has(key));
    }

    private List<?> list(String key) {
        final Object value = data.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    private List<String> text(String key) {
        final Object value = data.get(key);
        return OptionalBlock.of(value != null && has(key) ? value.toString() : null);
    }

    public List<Boolean> infoBlock() {
        return when("hasInfoBlock");
    }

    public List<String> summaries() {
        return text("appSummary");
    }

    public List<String> contactNames() {
        return text("infoContactName");
    }

    public List<String> contactEmails() {
        return text("infoContactEmail");
    }

    public List<String> contactUrls() {
        return text("infoContactUrl");
    }

    public List<String> termsOfService() {
        return text("infoTermsOfService");
    }

    /** The license of the API, as no item or one, with its URL as no item or one. */
    public List<Map<String, Object>> licenses() {
        if (!has("licenseName")) {
            return List.of();
        }
        return List.of(Map.of("name", String.valueOf(data.get("licenseName")), "pyUrls", text("licenseUrl")));
    }

    public List<Boolean> binaryStream() {
        return when("hasBinaryStreamOperation");
    }

    public List<Boolean> jsonLinesStream() {
        return when("hasJsonLinesStreamOperation");
    }

    public List<Boolean> sseStream() {
        return when("hasSseStreamOperation");
    }

    public List<Boolean> paged() {
        return when("hasPagedOperation");
    }

    private List<Object> one(String key) {
        return OptionalBlock.of(data.get(key));
    }

    public List<Object> binaryStreamOperations() {
        return one("binaryStreamOperation");
    }

    public List<Object> binaryStreamGroups() {
        return one("binaryStreamGroup");
    }

    public List<?> binaryStreamImports() {
        return imports("binaryStreamExample");
    }

    public List<Object> jsonLinesStreamOperations() {
        return one("jsonLinesStreamOperation");
    }

    public List<Object> jsonLinesStreamGroups() {
        return one("jsonLinesStreamGroup");
    }

    public List<?> jsonLinesStreamImports() {
        return imports("jsonLinesStreamExample");
    }

    public List<Object> sseStreamOperations() {
        return one("sseStreamOperation");
    }

    public List<Object> sseStreamGroups() {
        return one("sseStreamGroup");
    }

    public List<?> sseStreamImports() {
        return imports("sseStreamExample");
    }

    public List<Object> pagedOperations() {
        return one("pagedOperation");
    }

    public List<Object> pagedGroups() {
        return one("pagedGroup");
    }

    public List<?> pagedImports() {
        return imports("pagedExample");
    }

    private List<?> imports(String key) {
        final Object example = data.get(key);
        final Object imports = example instanceof Map ? ((Map<?, ?>) example).get("imports") : null;
        return imports instanceof List ? (List<?>) imports : List.of();
    }

    public List<Boolean> schemeDescriptions() {
        return when("hasSecuritySchemeDescriptions");
    }

    /** The described security schemes, each description folded onto one line. */
    public List<Map<String, String>> schemeDescriptionRows() {
        final List<Map<String, String>> out = new ArrayList<>();
        for (final Object item : list("securitySchemeDescriptions")) {
            final Map<?, ?> scheme = (Map<?, ?>) item;
            final Object description = scheme.get("description");
            out.add(Map.of(
                    "schemeId", String.valueOf(scheme.get("schemeId")),
                    "description", description == null ? "" : singleLine.apply(description.toString())));
        }
        return out;
    }

    public List<Boolean> envVars() {
        return when("hasSecuritySchemeEnvVars");
    }

    public List<Boolean> noEnvVars() {
        return OptionalBlock.when(!has("hasSecuritySchemeEnvVars"));
    }

    public List<?> envVarRows() {
        return list("securitySchemeEnvVars");
    }

    public List<Boolean> servers() {
        return when("hasServers");
    }

    /** The first operation of the first API group, as no item or one, with what its example imports. */
    public List<Map<String, Object>> firstOperations() {
        final Object info = data.get("apiInfo");
        final Object apis = info instanceof Map ? ((Map<?, ?>) info).get("apis") : null;
        if (!(apis instanceof List) || ((List<?>) apis).isEmpty()) {
            return List.of();
        }
        final Object operations = ((Map<?, ?>) ((List<?>) apis).get(0)).get("operations");
        if (!(operations instanceof Map)) {
            return List.of();
        }
        final Object declared = ((Map<?, ?>) operations).get("operation");
        if (!(declared instanceof List) || ((List<?>) declared).isEmpty()) {
            return List.of();
        }
        final CodegenOperation operation = (CodegenOperation) ((List<?>) declared).get(0);
        final Map<String, Object> row = new HashMap<>();
        ((Map<?, ?>) operations).forEach((key, value) -> row.put(String.valueOf(key), value));
        row.put("pyOperation", List.of(operation));
        row.put("pyPathParams", OptionalBlock.when(operation.getHasPathParams()));
        final List<DecidedOperationView.Argument> options = new ArrayList<>();
        final Object call = operation.vendorExtensions.get("decided");
        if (call instanceof DecidedOperationView) {
            for (final DecidedOperationView.Argument argument : ((DecidedOperationView) call).callSignature()) {
                if (argument.argOptions()) {
                    options.add(argument);
                }
            }
        }
        row.put("pyOptionsArguments", options);
        row.put(
                "pyModelBodies",
                OptionalBlock.of(
                        operation.bodyParam != null && operation.bodyParam.isModel ? operation.bodyParam : null));
        return List.of(row);
    }

    /** The first model, as no item or one, with the values its construction example passes. */
    public List<Map<String, Object>> firstModels() {
        final List<?> models = list("models");
        if (models.isEmpty()) {
            return List.of();
        }
        final CodegenModel model = (CodegenModel) ((Map<?, ?>) models.get(0)).get("model");
        if (model == null) {
            return List.of();
        }
        final Map<String, Object> row = new HashMap<>();
        row.put("classFilename", model.classFilename);
        row.put("classname", model.classname);
        final List<String> imported = new ArrayList<>();
        for (final CodegenProperty property : model.requiredVars) {
            if (property.isModel) {
                imported.add(property.dataType);
            }
        }
        row.put("pyImports", imported);
        row.put("pyArguments", arguments(model.requiredVars, true));
        row.put("pyFirstArguments", OptionalBlock.of(model.requiredVars.isEmpty() ? null : model.requiredVars.get(0).name));
        return List.of(row);
    }

    /**
     * The keyword arguments of a construction example, each marked by the kind of value it is given.
     * A model argument is built with its own required arguments once, and with none below that.
     */
    static List<Map<String, Object>> arguments(@Nullable List<CodegenProperty> properties, boolean nest) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (properties == null) {
            return out;
        }
        for (int i = 0; i < properties.size(); i++) {
            final CodegenProperty property = properties.get(i);
            final Kind kind = Kind.of(property);
            final Map<String, Object> row = new HashMap<>();
            row.put("name", property.name);
            row.put("dataType", property.dataType);
            row.put("separator", i == properties.size() - 1 ? "" : ", ");
            row.put("pyStrings", OptionalBlock.when(kind == Kind.STRING));
            row.put("pyNumbers", OptionalBlock.when(kind == Kind.NUMBER));
            row.put("pyBooleans", OptionalBlock.when(kind == Kind.BOOLEAN));
            row.put("pyArrays", OptionalBlock.when(kind == Kind.ARRAY));
            row.put("pyMaps", OptionalBlock.when(kind == Kind.MAP));
            row.put("pyNested", OptionalBlock.when(kind == Kind.MODEL && nest));
            row.put("pyBare", OptionalBlock.when(kind == Kind.MODEL && !nest));
            row.put("pyNone", OptionalBlock.when(kind == Kind.OTHER));
            row.put("pyNestedArguments", nest ? arguments(property.getRequiredVars(), false) : List.of());
            out.add(row);
        }
        return out;
    }

    /** The kinds of value a construction example tells apart. */
    enum Kind {
        STRING,
        NUMBER,
        BOOLEAN,
        ARRAY,
        MAP,
        MODEL,
        OTHER;

        static Kind of(CodegenProperty property) {
            if (property.isString) {
                return STRING;
            }
            if (property.isInteger || property.isLong) {
                return NUMBER;
            }
            if (property.isBoolean) {
                return BOOLEAN;
            }
            if (property.isArray) {
                return ARRAY;
            }
            if (property.isMap) {
                return MAP;
            }
            return property.isModel ? MODEL : OTHER;
        }
    }
}
