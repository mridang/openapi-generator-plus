package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Replaces a component that is a reference to an enum with text of its own, such as
 * {@code {$ref: '#/components/schemas/Colour', description: ...}}, with a copy of that enum which keeps
 * the component's text.
 *
 * <p>The stock generator writes a model file for such a component but reads nothing through the
 * reference, so the model is an empty class. A component with its own text that references an object is
 * already written as a copy of the object; this gives an enum the same treatment.
 */
public class CopyAnnotatedEnumReferencesRule implements CustomNormalizationRule {

    private static final String PREFIX = "#/components/schemas/";

    @Override
    @SuppressWarnings("rawtypes")
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        final Map<String, Schema> copies = new LinkedHashMap<>();
        for (Map.Entry<String, Schema> entry : schemas.entrySet()) {
            final Schema<?> schema = entry.getValue();
            if (schema == null || !isAnnotatedReference(schema)) {
                continue;
            }
            final Schema<?> target = target(schema, schemas);
            final Schema<?> copy = target == null || target.getEnum() == null || target.getEnum().isEmpty()
                    ? null : copy(target, logger);
            if (copy == null) {
                continue;
            }
            if (schema.getDescription() != null) {
                copy.setDescription(schema.getDescription());
            }
            if (schema.getTitle() != null) {
                copy.setTitle(schema.getTitle());
            }
            if (schema.getDeprecated() != null) {
                copy.setDeprecated(schema.getDeprecated());
            }
            copies.put(entry.getKey(), copy);
        }
        schemas.putAll(copies);
    }

    /** Whether the schema is a reference with text beside it and nothing that shapes a value. */
    private static boolean isAnnotatedReference(Schema<?> schema) {
        return schema.get$ref() != null
                && (schema.getDescription() != null || schema.getTitle() != null || schema.getDeprecated() != null)
                && schema.getType() == null
                && (schema.getTypes() == null || schema.getTypes().isEmpty())
                && schema.getEnum() == null
                && schema.getProperties() == null
                && schema.getAllOf() == null
                && schema.getAnyOf() == null
                && schema.getOneOf() == null;
    }

    /** The component a chain of references ends at, or {@code null} when it leaves the document or loops. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static Schema<?> target(Schema<?> schema, Map<String, Schema> schemas) {
        final Set<String> seen = new HashSet<>();
        Schema<?> current = schema;
        while (current != null && current.get$ref() != null) {
            final String ref = current.get$ref();
            if (!ref.startsWith(PREFIX) || !seen.add(ref)) {
                return null;
            }
            current = schemas.get(ref.substring(PREFIX.length()).replace("~1", "/").replace("~0", "~"));
        }
        return current;
    }

    @Nullable
    private static Schema<?> copy(Schema<?> source, Logger logger) {
        try {
            final ObjectMapper mapper = Json31.mapper();
            return mapper.readValue(mapper.writeValueAsString(source), Schema.class);
        } catch (IOException e) {
            logger.warn("A referenced enum could not be copied: {}", e.getClass().getName());
            return null;
        }
    }
}
