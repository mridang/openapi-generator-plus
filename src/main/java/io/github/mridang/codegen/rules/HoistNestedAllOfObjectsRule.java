package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Names the inline objects that sit in a property of an {@code allOf} nested inside another
 * {@code allOf}. The stock inliner turns an inline object of a property, or of an array's items,
 * into a component when the property belongs to the schema or to one of its direct {@code allOf}
 * members, but it does not look into a member that is itself an {@code allOf} (a pagination
 * schema wrapped around a list, for instance). Such an object stays inline, the generators type
 * the property with a model named after the owner and the property, and that model is never
 * written, so the SDK does not compile.
 *
 * <p>The object becomes a component named after the owning component, the property and, for an
 * array item, {@code Item}, and the property refers to it.
 */
public class HoistNestedAllOfObjectsRule implements CustomNormalizationRule {

    private static final String PREFIX = "#/components/schemas/";

    /** The depth of allOf nesting from which the stock inliner leaves the properties alone. */
    private static final int NESTED = 2;

    private static final java.util.regex.Pattern NON_WORD = java.util.regex.Pattern.compile("[^A-Za-z0-9]+");

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return;
        }
        final Map<String, Schema> schemas = openAPI.getComponents().getSchemas();
        for (Map.Entry<String, Schema> entry : new ArrayList<>(schemas.entrySet())) {
            if (entry.getValue() != null) {
                visit(schemas, entry.getKey(), entry.getValue(), 0, logger);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void visit(Map<String, Schema> schemas, String owner, Schema<?> schema, int depth, Logger logger) {
        if (schema.get$ref() != null) {
            return;
        }
        if (depth >= NESTED && schema.getProperties() != null) {
            for (Map.Entry<String, Schema> property : new ArrayList<>(schema.getProperties().entrySet())) {
                hoist(schemas, owner, property.getKey(), property.getValue(), schema, logger);
            }
        }
        if (schema.getAllOf() != null) {
            for (Schema<?> member : (java.util.List<Schema<?>>) (java.util.List) schema.getAllOf()) {
                visit(schemas, owner, member, depth + 1, logger);
            }
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void hoist(Map<String, Schema> schemas, String owner, String name, @Nullable Schema<?> property,
            Schema<?> holder, Logger logger) {
        if (property == null || property.get$ref() != null) {
            return;
        }
        if (property.getItems() != null) {
            final Schema<?> items = property.getItems();
            if (isInlineObject(items)) {
                final String component = register(schemas, owner + pascal(name) + "Item", items);
                property.setItems(new Schema<>().$ref(PREFIX + component));
                logger.info("Hoisted the inline items of '{}.{}' into the component '{}'.", owner, name, component);
            }
        } else if (isInlineObject(property)) {
            final String component = register(schemas, owner + pascal(name), property);
            final Map<String, Schema> replaced = new LinkedHashMap<>(holder.getProperties());
            replaced.put(name, new Schema<>().$ref(PREFIX + component));
            holder.setProperties(replaced);
            logger.info("Hoisted the inline object of '{}.{}' into the component '{}'.", owner, name, component);
        }
    }

    private static boolean isInlineObject(Schema<?> schema) {
        return schema.get$ref() == null && schema.getEnum() == null
                && ((schema.getProperties() != null && !schema.getProperties().isEmpty())
                || (schema.getAllOf() != null && !schema.getAllOf().isEmpty())
                || (schema.getOneOf() != null && !schema.getOneOf().isEmpty())
                || (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String register(Map<String, Schema> schemas, String base, Schema<?> schema) {
        String name = base;
        for (int suffix = 2; schemas.containsKey(name); suffix++) {
            name = base + suffix;
        }
        schemas.put(name, schema);
        return name;
    }

    private static String pascal(String name) {
        final StringBuilder out = new StringBuilder();
        NON_WORD.splitAsStream(name).filter(word -> !word.isEmpty()).forEach(
                word -> out.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1)));
        return out.toString();
    }
}
