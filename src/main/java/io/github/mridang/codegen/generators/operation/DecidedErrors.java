package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.CodeNames;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenResponse;

/**
 * Decides the error types of a document: the error responses each operation declares, and the list of
 * distinct error schemas with the status class each one subclasses. Operations are added as they are
 * generated, and the schema list covers the operations added so far.
 */
public final class DecidedErrors {

    private final UnaryOperator<String> statusNamer;
    private final UnaryOperator<String> modelFileName;
    private final UnaryOperator<String> schemaNamer;
    private final Map<String, List<Map<String, Object>>> rowsByOperation = new LinkedHashMap<>();
    private final Map<String, Set<String>> statuses = new LinkedHashMap<>();
    private List<Map<String, Object>> schemas = List.of();

    /**
     * Starts with no operations.
     *
     * @param statusNamer the class name of a status class, from its stem
     * @param modelFileName the file name of a model, from its class name
     * @param rootErrorName the class name of the SDK's root error
     */
    public DecidedErrors(
            UnaryOperator<String> statusNamer, UnaryOperator<String> modelFileName, String rootErrorName) {
        Set<String> taken = new LinkedHashSet<>(ErrorResponses.sdkErrorClassNames(CodeNames.ERROR_SUFFIX));
        taken.add(rootErrorName);
        this.schemaNamer = model -> CodeNames.schemaErrorClassName(model, CodeNames.ERROR_SUFFIX, taken);
        this.statusNamer = statusNamer;
        this.modelFileName = modelFileName;
    }

    /**
     * The class name of the model an error response decodes to. A language may print the type of a
     * model qualified by its namespace; an error type is named after the class alone.
     *
     * @param dataType the type of the response as the language prints it
     * @return the class name of the model
     */
    static String modelName(String dataType) {
        return dataType.substring(dataType.lastIndexOf('\\') + 1);
    }

    /**
     * Adds one operation and decides the error entries of its template data: {@code errorResponses}
     * (one row per distinct status, a default response last), {@code errorSchemaResponses} (the rows
     * that carry a schema) and the two {@code has} flags that go with them.
     *
     * @param op the operation, with the response types as the language prints them
     * @return the entries of the operation
     */
    public Map<String, Object> add(CodegenOperation op) {
        List<ErrorResponses.Declared> declared = new ArrayList<>();
        if (op.responses != null) {
            for (CodegenResponse response : op.responses) {
                if (response.code == null || !ErrorResponses.isErrorStatus(response.code)) {
                    continue;
                }
                boolean model = response.isModel && response.dataType != null;
                declared.add(new ErrorResponses.Declared(response.code, model ? modelName(response.dataType) : null));
            }
        }
        List<Map<String, Object>> rows = ErrorResponses.operationRows(declared, statusNamer, schemaNamer);
        List<Map<String, Object>> withSchema = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("hasSchema"))) {
                withSchema.add(new LinkedHashMap<>(row));
            }
        }
        for (int i = 0; i < withSchema.size(); i++) {
            withSchema.get(i).put("isFirst", i == 0);
            withSchema.get(i).put("isLast", i == withSchema.size() - 1);
        }
        refreshSchemas(op.httpMethod + " " + op.path, rows);

        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put("errorResponses", rows);
        entries.put("hasErrorResponses", !rows.isEmpty());
        entries.put("errorSchemaResponses", withSchema);
        entries.put("hasErrorSchemaResponses", !withSchema.isEmpty());
        return entries;
    }

    /**
     * Records the rows of an operation and rebuilds the schema list only when it changes: when a
     * schema or a status is new, or when an operation is added a second time with other error schemas.
     * An operation whose error schemas are all known, or that is added again as it was, leaves the list
     * as it is.
     */
    private void refreshSchemas(String key, List<Map<String, Object>> rows) {
        final List<Map<String, Object>> previous = rowsByOperation.put(key, rows);
        final boolean changed;
        if (previous != null && declaredSchemas(previous).equals(declaredSchemas(rows))) {
            changed = false;
        } else if (previous != null) {
            statuses.clear();
            statuses.putAll(ErrorResponses.statusesOf(new ArrayList<>(rowsByOperation.values())));
            changed = true;
        } else {
            changed = ErrorResponses.addStatuses(statuses, rows);
        }
        if (changed) {
            schemas = ErrorResponses.schemasOf(statuses, statusNamer, schemaNamer);
            schemas.forEach(this::addFileNames);
        }
    }

    /** The schema and the status of each row that declares a schema, which is all the schema list is built from. */
    private static List<Map.Entry<Object, Object>> declaredSchemas(List<Map<String, Object>> rows) {
        final List<Map.Entry<Object, Object>> declared = new ArrayList<>();
        for (final Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("hasSchema"))) {
                declared.add(new AbstractMap.SimpleImmutableEntry<>(row.get("schemaName"), row.get("status")));
            }
        }
        return declared;
    }

    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "the list is handed to the template engine")
    public List<Map<String, Object>> schemas() {
        return schemas;
    }

    private void addFileNames(Map<String, Object> schema) {
        String className = Objects.requireNonNull((String) schema.get("className"));
        String schemaName = Objects.requireNonNull((String) schema.get("schemaName"));
        String parentClassName = Objects.requireNonNull((String) schema.get("parentClassName"));
        schema.put("classFilename", NamingConvention.SNAKE_CASE.apply(className));
        schema.put("classKebabFilename", NamingConvention.KEBAB_CASE.apply(className));
        schema.put("schemaFilename", modelFileName.apply(schemaName));
        schema.put("parentFilename", NamingConvention.SNAKE_CASE.apply(parentClassName));
        schema.put("parentKebabFilename", NamingConvention.KEBAB_CASE.apply(parentClassName));
    }
}
