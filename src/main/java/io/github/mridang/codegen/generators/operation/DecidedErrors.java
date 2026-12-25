package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.CodeNames;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenResponse;

/**
 * Decides the error types of a document: the error responses each operation declares, and the list of
 * distinct error schemas with the status class each one subclasses. Operations are added as they are
 * generated, and the schema list covers the operations added so far.
 */
public final class DecidedErrors {

    /** A property name that needs no escape in a JSON text or in a string literal of any language. */
    private static final Pattern PLAIN_NAME = Pattern.compile("[A-Za-z0-9_-]+");

    private final UnaryOperator<String> statusNamer;
    private final UnaryOperator<String> modelFileName;
    private final UnaryOperator<String> schemaNamer;
    /** Writes a text, or no text at all, as the language spells it. */
    private final Function<String, String> literal;
    /** The property each error schema marks as its message, by the name of the schema. */
    private final Map<String, String> markedFields = new HashMap<>();
    private final Map<String, List<Map<String, Object>>> rowsByOperation = new LinkedHashMap<>();
    private final Map<String, Set<String>> statuses = new LinkedHashMap<>();
    /** The place of each schema in {@link #schemas}. */
    private final Map<String, Integer> positions = new HashMap<>();
    private List<Map<String, Object>> schemas = List.of();

    /**
     * Starts with no operations, and hands a description over as the text it is.
     *
     * @param statusNamer the class name of a status class, from its stem
     * @param modelFileName the file name of a model, from its class name
     * @param rootErrorName the class name of the SDK's root error
     */
    public DecidedErrors(
            UnaryOperator<String> statusNamer, UnaryOperator<String> modelFileName, String rootErrorName) {
        this(statusNamer, modelFileName, rootErrorName, text -> text);
    }

    /**
     * Starts with no operations.
     *
     * @param statusNamer the class name of a status class, from its stem
     * @param modelFileName the file name of a model, from its class name
     * @param rootErrorName the class name of the SDK's root error
     * @param literal writes a text as a literal of the language, and null as the language's word for no text
     */
    public DecidedErrors(
            UnaryOperator<String> statusNamer,
            UnaryOperator<String> modelFileName,
            String rootErrorName,
            Function<String, String> literal) {
        Set<String> taken = new LinkedHashSet<>(ErrorResponses.sdkErrorClassNames(CodeNames.ERROR_SUFFIX));
        taken.add(rootErrorName);
        this.schemaNamer = model -> CodeNames.schemaErrorClassName(model, CodeNames.ERROR_SUFFIX, taken);
        this.statusNamer = statusNamer;
        this.modelFileName = modelFileName;
        this.literal = literal;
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
     * that carry a schema), {@code errorBuilders} (the rows that carry a schema or a description, each
     * with the {@code builderClassName} that builds the error and the {@code descriptionLiteral} it is
     * given, D1120) and the three {@code has} flags that go with them.
     *
     * @param op the operation, with the response types as the language prints them
     * @return the entries of the operation
     */
    public Map<String, Object> add(CodegenOperation op) {
        List<ErrorResponses.Declared> declared = new ArrayList<>();
        Map<String, String> descriptions = new HashMap<>();
        if (op.responses != null) {
            for (CodegenResponse response : op.responses) {
                if (response.code == null || !ErrorResponses.isErrorStatus(response.code)) {
                    continue;
                }
                boolean model = response.isModel && response.dataType != null;
                String name = model ? modelName(response.dataType) : null;
                declared.add(new ErrorResponses.Declared(response.code, name));
                if (response.vendorExtensions.get(ErrorMessages.DESCRIPTION) instanceof String text) {
                    descriptions.putIfAbsent(ErrorResponses.normaliseStatus(response.code), text);
                }
                if (name != null && response.vendorExtensions.get(ErrorMessages.MARKED_FIELD) instanceof String field) {
                    markedFields.putIfAbsent(name, field);
                }
            }
        }
        List<Map<String, Object>> rows = ErrorResponses.operationRows(declared, statusNamer, schemaNamer);
        List<Map<String, Object>> withSchema = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("hasSchema"))) {
                withSchema.add(new LinkedHashMap<>(row));
            }
        }
        markEnds(withSchema);
        List<Map<String, Object>> builders = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String description = descriptions.get(row.get("status"));
            boolean hasSchema = Boolean.TRUE.equals(row.get("hasSchema"));
            if (hasSchema || description != null) {
                Map<String, Object> builder = new LinkedHashMap<>(row);
                builder.put("builderClassName",
                        hasSchema ? row.get("schemaClassName") : statusNamer.apply(ErrorResponses.API));
                builder.put("descriptionLiteral", literal.apply(description));
                builders.add(builder);
            }
        }
        markEnds(builders);
        refreshSchemas(op.httpMethod + " " + op.path, rows);

        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put("errorResponses", rows);
        entries.put("hasErrorResponses", !rows.isEmpty());
        entries.put("errorSchemaResponses", withSchema);
        entries.put("hasErrorSchemaResponses", !withSchema.isEmpty());
        entries.put("errorBuilders", builders);
        entries.put("hasErrorBuilders", !builders.isEmpty());
        return entries;
    }

    /** Marks the ends of a list and gives each row the comma that separates it from the next. */
    private static void markEnds(List<Map<String, Object>> rows) {
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).put("isFirst", i == 0);
            rows.get(i).put("isLast", i == rows.size() - 1);
            rows.get(i).put("comma", i == rows.size() - 1 ? "" : ",");
        }
    }

    /**
     * Records the rows of an operation and gives the schema list a new version only when it changes: when a
     * schema or a status is new, or when an operation is added a second time with other error schemas.
     * An operation whose error schemas are all known, or that is added again as it was, leaves the list
     * as it is. A list that was handed out never changes.
     */
    private void refreshSchemas(String key, List<Map<String, Object>> rows) {
        final List<Map<String, Object>> previous = rowsByOperation.put(key, rows);
        if (previous == null) {
            addSchemas(rows);
        } else if (!declaredSchemas(previous).equals(declaredSchemas(rows))) {
            statuses.clear();
            statuses.putAll(ErrorResponses.statusesOf(new ArrayList<>(rowsByOperation.values())));
            schemas = ErrorResponses.schemasOf(statuses, statusNamer, schemaNamer);
            schemas.forEach(this::addFileNames);
            positions.clear();
            statuses.keySet().forEach(name -> positions.put(name, positions.size()));
        }
    }

    /** Adds the schemas and statuses of an operation that is new; only the entries they change are built. */
    private void addSchemas(List<Map<String, Object>> rows) {
        final Set<String> changed = new LinkedHashSet<>();
        for (final Map<String, Object> row : rows) {
            final String name = (String) row.get("schemaName");
            if (Boolean.TRUE.equals(row.get("hasSchema")) && name != null
                    && ErrorResponses.addStatuses(statuses, List.of(row))) {
                changed.add(name);
            }
        }
        if (changed.isEmpty()) {
            return;
        }
        final List<Map<String, Object>> next = new ArrayList<>(schemas);
        final int before = next.size();
        for (final String name : changed) {
            final Map<String, Object> schema = ErrorResponses.schemaOf(
                    name, Objects.requireNonNull(statuses.get(name)), statusNamer, schemaNamer);
            final int position = positions.computeIfAbsent(name, k -> positions.size());
            schema.put("isFirst", position == 0);
            schema.put("isLast", position == statuses.size() - 1);
            addFileNames(schema);
            if (position == next.size()) {
                next.add(schema);
            } else {
                next.set(position, schema);
            }
        }
        if (before > 0 && next.size() > before) {
            final Map<String, Object> formerLast = new LinkedHashMap<>(next.get(before - 1));
            formerLast.put("isLast", false);
            next.set(before - 1, formerLast);
        }
        schemas = next;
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

    /**
     * The first error schema that marks a property as its message which the SDKs do not read by
     * themselves, for the generated test of the marked property.
     *
     * @return a row with {@code className}, {@code sampleStatus} and {@code messageField}, or no row
     */
    public List<Map<String, Object>> markedSchemas() {
        for (final Map<String, Object> schema : schemas) {
            final String field = markedFields.get(schema.get("schemaName"));
            if (field != null && PLAIN_NAME.matcher(field).matches() && !ErrorMessages.BODY_FIELDS.contains(field)) {
                return List.of(Map.of(
                        "className", Objects.requireNonNull(schema.get("className")),
                        "sampleStatus", Objects.requireNonNull(schema.get("sampleStatus")),
                        "messageField", field));
            }
        }
        return List.of();
    }

    private void addFileNames(Map<String, Object> schema) {
        String className = Objects.requireNonNull((String) schema.get("className"));
        String schemaName = Objects.requireNonNull((String) schema.get("schemaName"));
        String parentClassName = Objects.requireNonNull((String) schema.get("parentClassName"));
        schema.put("messageFieldLiteral", literal.apply(markedFields.get(schemaName)));
        schema.put("classFilename", NamingConvention.SNAKE_CASE.apply(className));
        schema.put("classKebabFilename", NamingConvention.KEBAB_CASE.apply(className));
        schema.put("schemaFilename", modelFileName.apply(schemaName));
        schema.put("parentFilename", NamingConvention.SNAKE_CASE.apply(parentClassName));
        schema.put("parentKebabFilename", NamingConvention.KEBAB_CASE.apply(parentClassName));
    }
}
