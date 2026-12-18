package io.github.mridang.codegen.generators.model;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * Finds the unions of a document that a payload can match in more than one way. It only reports them: declaration
 * order is the decode order (D64) and is never changed.
 */
public final class AmbiguousUnions {

    private AmbiguousUnions() {
    }

    /**
     * The warnings for each component schema, and each of its direct property
     * schemas, that is a oneOf without a discriminator whose variants share a
     * JSON type: a payload of that type matches more than one variant.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static List<String> messages(final OpenAPI openAPI) {
        final List<String> messages = new ArrayList<>();
        if (openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return messages;
        }
        openAPI.getComponents().getSchemas().forEach((name, schema) -> {
            addAmbiguousOneOfMessage(openAPI, name, schema, messages);
            if (schema != null && schema.getProperties() != null) {
                schema.getProperties().forEach((property, propertySchema) ->
                        addAmbiguousOneOfMessage(openAPI, name + "." + property,
                                (Schema<?>) propertySchema, messages));
            }
        });
        return messages;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void addAmbiguousOneOfMessage(
            final OpenAPI openAPI, final String name, final Schema<?> schema,
            final List<String> messages) {
        if (schema == null || schema.get$ref() != null || schema.getDiscriminator() != null
                || schema.getOneOf() == null || schema.getOneOf().isEmpty()) {
            return;
        }
        final Map<String, List<String>> variantsByType = new LinkedHashMap<>();
        final List<Schema> variants = schema.getOneOf();
        for (int index = 0; index < variants.size(); index++) {
            final Schema<?> variant = variants.get(index);
            final String type = jsonTypeOf(openAPI, variant);
            if (type != null) {
                variantsByType.computeIfAbsent(type, key -> new ArrayList<>())
                        .add(variantLabel(variant, index));
            }
        }
        final List<String> clashes = new ArrayList<>();
        for (final Map.Entry<String, List<String>> entry : variantsByType.entrySet()) {
            if (entry.getValue().size() > 1) {
                clashes.add(joinNames(entry.getValue()) + " both accept a JSON "
                        + entry.getKey());
            }
        }
        if (!clashes.isEmpty()) {
            messages.add("Ambiguous oneOf '" + name + "' has no discriminator: "
                    + String.join("; ", clashes)
                    + ". A payload that matches several variants decodes as the first"
                    + " declared one");
        }
    }

    /** The JSON type a variant accepts, or null when it cannot be told from the spec. */
    @Nullable
    private static String jsonTypeOf(final OpenAPI openAPI, final Schema<?> schema) {
        Schema<?> resolved = schema;
        if (schema.get$ref() != null) {
            resolved = ModelUtils.getSchema(openAPI, ModelUtils.getSimpleRef(schema.get$ref()));
            if (resolved == null) {
                return null;
            }
        }
        if (resolved.getType() != null) {
            return "integer".equals(resolved.getType()) ? "number" : resolved.getType();
        }
        if (resolved.getProperties() != null || resolved.getAdditionalProperties() != null) {
            return "object";
        }
        return resolved.getItems() != null ? "array" : null;
    }

    private static String variantLabel(final Schema<?> variant, final int index) {
        return variant.get$ref() != null
                ? ModelUtils.getSimpleRef(variant.get$ref())
                : "inline variant " + (index + 1);
    }

    private static String joinNames(final List<String> names) {
        if (names.size() == 1) {
            return names.get(0);
        }
        return String.join(", ", names.subList(0, names.size() - 1))
                + " and " + names.get(names.size() - 1);
    }
}
