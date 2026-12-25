package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/** The schema an {@code allOf} composes, as the generated model holds it: every property in one object. */
public final class MergedSchemas {

    private static final int DEEPEST = 8;

    private MergedSchemas() {
    }

    /**
     * Follows the reference of a schema and merges the members of its {@code allOf}.
     *
     * @param document the document the references are looked up in
     * @param schema the schema
     * @return the merged schema, or the referenced one when it has no {@code allOf}
     */
    public static Schema<?> of(@Nullable OpenAPI document, Schema<?> schema) {
        return merged(document, schema, 0);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema<?> merged(@Nullable OpenAPI document, Schema<?> written, int depth) {
        final Schema<?> found = ModelUtils.getReferencedSchema(document, written);
        final Schema<?> schema = found == null ? written : found;
        if (schema.getAllOf() == null || schema.getAllOf().isEmpty() || depth > DEEPEST) {
            return schema;
        }
        final Map<String, Schema> properties = new LinkedHashMap<>();
        final List<String> required = new ArrayList<>();
        for (final Object part : schema.getAllOf()) {
            final Schema<?> each = merged(document, (Schema<?>) part, depth + 1);
            if (schema.getAllOf().size() == 1 && each.getProperties() == null && schema.getProperties() == null) {
                return each;
            }
            add(each, properties, required);
        }
        add(schema, properties, required);
        final Schema<Object> merged = new Schema<>();
        merged.setType("object");
        merged.setProperties(properties);
        merged.setRequired(required.stream().distinct().toList());
        return merged;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void add(Schema<?> from, Map<String, Schema> properties, List<String> required) {
        if (from.getProperties() != null) {
            properties.putAll((Map<String, Schema>) (Map<?, ?>) from.getProperties());
        }
        if (from.getRequired() != null) {
            required.addAll(from.getRequired());
        }
    }
}
