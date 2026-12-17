package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Set;
import org.slf4j.Logger;

/**
 * Reads the items of an array as untyped when they reference a component that declares
 * {@code items} and no {@code type} (issue #412).
 *
 * <p>In JSON Schema {@code items} without {@code type} constrains a value only when it is an
 * array, so an object is valid too, but the parser and the stock generator read the component as
 * an array. An array of references to it would then be an array of arrays and fail to decode a
 * flat array of objects (Slack's {@code users.list}). Such items become the untyped schema, and
 * {@code uniqueItems} is dropped with them: an untyped value is not hashable in every language.
 */
public final class UntypedArrayItemsRule extends SchemaWalkingRule {

    private static final String[] PREFIXES = {"#/components/schemas/", "#/definitions/"};

    private final Set<String> components;

    /**
     * Constructs the rule.
     *
     * @param components the names of the components the document declares with {@code items} and no {@code type}
     */
    public UntypedArrayItemsRule(Set<String> components) {
        this.components = Set.copyOf(components);
    }

    @Override
    protected void visit(Schema<?> schema, Logger logger) {
        final Schema<?> items = schema.getItems();
        if (items == null || items.get$ref() == null || !declaresArray(schema)) {
            return;
        }
        for (final String prefix : PREFIXES) {
            if (items.get$ref().startsWith(prefix)
                    && components.contains(items.get$ref().substring(prefix.length()))) {
                schema.setItems(new Schema<>());
                schema.setUniqueItems(null);
                logger.debug("Read the items of an array of {} as untyped.", items.get$ref());
                return;
            }
        }
    }

    private static boolean declaresArray(Schema<?> schema) {
        final Set<String> types = schema.getTypes();
        return "array".equals(schema.getType()) || (types != null && types.contains("array"));
    }
}
