package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

/**
 * Decides the Options class of one operation: its fields in order, which of them a caller has to
 * give, what documents each one, and whether the object copies itself for the next page.
 *
 * <p>The answers are the same in every language. A language adds to the rows and to the context
 * only what it prints in its own way: the type of a field, a field name, its imports.
 */
public final class DecidedOptions {

    private final CodegenOperation operation;
    private final List<CodegenParameter> parameters;
    private final String className;
    private final List<Map<String, Object>> rows = new ArrayList<>();
    private final Map<String, Object> context = new HashMap<>();

    private DecidedOptions(CodegenOperation operation, List<CodegenParameter> parameters, String className) {
        this.operation = operation;
        this.parameters = List.copyOf(parameters);
        this.className = className;
    }

    /**
     * Decides the Options class of an operation.
     *
     * @param operation the operation, with its decorator entries
     * @param parameters the parameters the Options class carries, with their named examples captured
     * @param className the name of the Options class
     * @param requiredNullable whether a parameter has to be given but may be given as null
     * @return the decided class
     */
    public static DecidedOptions of(
            CodegenOperation operation,
            List<CodegenParameter> parameters,
            String className,
            Predicate<CodegenParameter> requiredNullable) {
        DecidedOptions options = new DecidedOptions(operation, parameters, className);
        List<Map<String, Object>> required = new ArrayList<>();
        List<Map<String, Object>> optional = new ArrayList<>();
        for (CodegenParameter parameter : parameters) {
            Map<String, Object> row = rowOf(parameter, requiredNullable.test(parameter));
            options.rows.add(row);
            (parameter.required ? required : optional).add(row);
        }
        Map<String, Object> context = options.context;
        context.put("className", className);
        context.put("operationId", operation.operationId);
        context.put("params", options.rows);
        context.put("requiredParams", required);
        context.put("optionalParams", optional);
        context.put("hasRequiredParams", !required.isEmpty());
        context.put("hasOptionalParams", !optional.isEmpty());
        context.put("modelImports", new ArrayList<>(options.modelNames()));
        context.put("hasModelImports", !options.modelNames().isEmpty());

        Map<?, ?> decorators = decoratorsOf(operation);
        context.put("hasCopy", Boolean.TRUE.equals(decorators.get("hasPagesMethod")));
        Object pagination = decorators.get("pagination");
        boolean cursorCopy = pagination instanceof Map && followsRequestValue((Map<?, ?>) pagination);
        context.put("hasCursorCopy", cursorCopy);
        if (cursorCopy) {
            Map<?, ?> plan = (Map<?, ?>) Objects.requireNonNull(pagination);
            context.put("cursorType", plan.get("cursorType"));
            for (int i = 0; i < options.rows.size(); i++) {
                options.rows
                        .get(i)
                        .put("isCursor", Objects.equals(parameters.get(i).paramName, plan.get("requestParamName")));
            }
        }
        return options;
    }

    private static Map<?, ?> decoratorsOf(CodegenOperation operation) {
        Object decorators = operation.vendorExtensions == null ? null : operation.vendorExtensions.get("op");
        return decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
    }

    /** Whether the next page is asked for by changing one request value: a cursor, an offset or a page. */
    private static boolean followsRequestValue(Map<?, ?> pagination) {
        return Boolean.TRUE.equals(pagination.get("isToken"))
                || Boolean.TRUE.equals(pagination.get("isId"))
                || Boolean.TRUE.equals(pagination.get("isOffset"))
                || Boolean.TRUE.equals(pagination.get("isPage"));
    }

    private static Map<String, Object> rowOf(CodegenParameter parameter, boolean requiredNullable) {
        Map<String, Object> row = new HashMap<>();
        row.put("paramName", parameter.paramName);
        row.put("name", parameter.paramName);
        row.put("baseName", parameter.baseName);
        row.put("dataType", parameter.dataType);
        row.put("required", parameter.required);
        row.put("requiredNullable", requiredNullable);
        row.put("deprecated", parameter.isDeprecated);
        if (parameter.description != null && !parameter.description.isEmpty()) {
            row.put("description", parameter.description);
        }
        Object examples =
                parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("pluralExamples");
        boolean hasExamples = examples instanceof List && !((List<?>) examples).isEmpty();
        row.put("hasPluralExamples", hasExamples);
        if (hasExamples) {
            row.put("pluralExamples", examples);
        }
        return row;
    }

    /** The operation the class belongs to. */
    public CodegenOperation operation() {
        return operation;
    }

    /** The parameters the class carries, in field order. */
    public List<CodegenParameter> parameters() {
        return parameters;
    }

    /**
     * The generated models the fields name, through containers at any depth: the models of the first
     * field first, each field's models sorted, each model once.
     *
     * @return the class names, empty when no field names a model
     */
    public Set<String> modelNames() {
        Set<String> names = new LinkedHashSet<>();
        for (CodegenParameter parameter : parameters) {
            Object decided = parameter.vendorExtensions == null ? null : parameter.vendorExtensions.get("decidedModels");
            if (decided instanceof Collection) {
                for (Object name : (Collection<?>) decided) {
                    names.add(String.valueOf(name));
                }
            }
        }
        return names;
    }

    /** The name of the class. */
    public String className() {
        return className;
    }

    /**
     * The fields as template rows, one per parameter and in the same order. A language may add to a
     * row or replace an entry of it; {@code requiredParams} and {@code optionalParams} hold the same rows.
     *
     * @return the rows
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "a language completes the rows in place")
    public List<Map<String, Object>> rows() {
        return rows;
    }

    /**
     * The template context of the class. A language adds its own entries.
     *
     * @return the context
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "a language completes the context in place")
    public Map<String, Object> context() {
        return context;
    }

    /**
     * The row of the parameter whose value changes from page to page, or null when the class is not
     * copied with another one.
     *
     * @return the row, or null
     */
    @Nullable
    public Map<String, Object> cursorRow() {
        for (Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("isCursor"))) {
                return row;
            }
        }
        return null;
    }
}
