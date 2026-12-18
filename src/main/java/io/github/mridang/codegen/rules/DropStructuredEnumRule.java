package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;

/**
 * Removes the {@code enum} of a schema whose values are objects or arrays (issue #414).
 *
 * <p>An enum type is generated from scalar constants in all twelve SDKs. An enum of objects or
 * arrays (Docker writes {@code enum: [{}]} for a set spelled as a map of empty objects) would
 * otherwise become a string enum that cannot decode its own values, or, as the value of a map, a
 * reference to an enum type that is never generated. Without the keyword the schema keeps its
 * declared type.
 */
public final class DropStructuredEnumRule extends SchemaWalkingRule {

    @Override
    protected void visit(Schema<?> schema, Logger logger) {
        final List<?> values = schema.getEnum();
        if (values == null || values.isEmpty()) {
            return;
        }
        if (declaresStructure(schema) || values.stream().anyMatch(DropStructuredEnumRule::isStructured)) {
            schema.setEnum(null);
            logger.debug("Dropped an enum of object or array values.");
        }
    }

    private static boolean declaresStructure(Schema<?> schema) {
        if ("object".equals(schema.getType()) || "array".equals(schema.getType())) {
            return true;
        }
        final Set<String> types = schema.getTypes();
        return types != null
                && (types.contains("object") || types.contains("array"))
                && types.stream().allMatch(t -> "object".equals(t) || "array".equals(t) || "null".equals(t));
    }

    private static boolean isStructured(Object value) {
        return value instanceof Map
                || value instanceof Collection
                || (value instanceof JsonNode && ((JsonNode) value).isContainerNode());
    }
}
