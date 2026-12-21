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
        return OptionalBlock.isSet(data.get(key));
    }


    private List<?> list(String key) {
        final Object value = data.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    private List<String> text(String key) {
        final Object value = data.get(key);
        return OptionalBlock.of(value != null && has(key) ? value.toString() : null);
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


    public boolean noEnvVars() {
        return !has("hasSecuritySchemeEnvVars");
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    public List<?> envVarRows() {
        return list("securitySchemeEnvVars");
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
     * The keyword arguments of a construction example, each with the text it is given. A model
     * argument is built with its own required arguments once, and with none below that.
     */
    static List<Map<String, Object>> arguments(@Nullable List<CodegenProperty> properties, boolean nest) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (properties == null) {
            return out;
        }
        for (int i = 0; i < properties.size(); i++) {
            final CodegenProperty property = properties.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("name", property.name);
            row.put("separator", i == properties.size() - 1 ? "" : ", ");
            row.put("exampleValue", exampleValue(property, nest));
            out.add(row);
        }
        return out;
    }

    /** The text a construction example passes for one argument, chosen by the kind of its value. */
    static String exampleValue(CodegenProperty property, boolean nest) {
        final Kind kind = Kind.of(property);
        if (kind == Kind.STRING) {
            return "\"example\"";
        }
        if (kind == Kind.NUMBER) {
            return "1";
        }
        if (kind == Kind.BOOLEAN) {
            return "True";
        }
        if (kind == Kind.ARRAY) {
            return "[]";
        }
        if (kind == Kind.MAP) {
            return "{}";
        }
        return kind == Kind.MODEL ? modelExample(property, nest) : "None";
    }

    private static String modelExample(CodegenProperty property, boolean nest) {
        if (!nest) {
            return property.dataType + "()";
        }
        final List<String> parts = new ArrayList<>();
        final List<CodegenProperty> children = property.getRequiredVars();
        if (children != null) {
            for (final CodegenProperty child : children) {
                parts.add(child.name + "=" + exampleValue(child, false));
            }
        }
        return property.dataType + "(" + String.join(", ", parts) + ")";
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
