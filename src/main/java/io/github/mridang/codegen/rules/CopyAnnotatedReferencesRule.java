package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;

/**
 * Replaces a component that is a reference to an enum, a list, a map or a free-form object with text
 * of its own, such as {@code {$ref: '#/components/schemas/Colour', description: ...}}, or an
 * {@code allOf} of one such reference, with a copy of that schema which keeps the component's text.
 *
 * <p>The stock generator writes a model file for such a component but reads nothing through the
 * reference, so the model is an empty class. A component with its own text that references an object is
 * already written as a copy of the object. A copy of an enum gets the same treatment; a copy of a list,
 * a map or a free-form object is an alias, so no file is written and every reference reads through it.
 */
public class CopyAnnotatedReferencesRule implements CustomNormalizationRule {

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
            final Schema<?> copy = target == null || !isCopied(target, openAPI) ? null : copy(target, logger);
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

    /** True for an enum, and for a list, a map or a free-form object, none of which has a class of its own. */
    private static boolean isCopied(Schema<?> target, OpenAPI openAPI) {
        if (target.getEnum() != null) {
            return !target.getEnum().isEmpty();
        }
        if ((target.getProperties() != null && !target.getProperties().isEmpty()) || target.getAllOf() != null
                || target.getOneOf() != null || target.getAnyOf() != null || target.getDiscriminator() != null) {
            return false;
        }
        return ModelUtils.isArraySchema(target) || ModelUtils.isMapSchema(target)
                || ModelUtils.isFreeFormObject(target, openAPI);
    }

    /**
     * Whether the schema is a reference with text beside it, or an {@code allOf} of one reference, and
     * nothing else that shapes a value.
     */
    private static boolean isAnnotatedReference(Schema<?> schema) {
        final boolean annotated =
                schema.getDescription() != null || schema.getTitle() != null || schema.getDeprecated() != null;
        return reference(schema) != null
                && (annotated || schema.getAllOf() != null)
                && schema.getType() == null
                && (schema.getTypes() == null || schema.getTypes().isEmpty())
                && schema.getEnum() == null
                && schema.getProperties() == null
                && schema.getAnyOf() == null
                && schema.getOneOf() == null;
    }

    /**
     * The reference a schema stands for: its own {@code $ref}, or that of the only member of its
     * {@code allOf}, which is how the normaliser rewrites a reference that has text beside it.
     */
    @Nullable
    private static String reference(Schema<?> schema) {
        if (schema.getAllOf() == null) {
            return schema.get$ref();
        }
        return schema.getAllOf().size() == 1 ? ((Schema<?>) schema.getAllOf().getFirst()).get$ref() : null;
    }

    /** The component a chain of references ends at, or {@code null} when it leaves the document or loops. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static Schema<?> target(Schema<?> schema, Map<String, Schema> schemas) {
        final Set<String> seen = new HashSet<>();
        Schema<?> current = schema;
        while (current != null && reference(current) != null) {
            final String ref = Objects.requireNonNull(reference(current));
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
            logger.warn("A referenced schema could not be copied: {}", e.getClass().getName());
            return null;
        }
    }
}
