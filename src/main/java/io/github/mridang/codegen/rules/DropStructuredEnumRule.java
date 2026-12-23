package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Removes the {@code enum} of a schema whose values are objects or arrays (issue #414).
 *
 * <p>An enum type is generated from scalar constants in all twelve SDKs. An enum of objects or
 * arrays (Docker writes {@code enum: [{}]} for a set spelled as a map of empty objects) would
 * otherwise become a string enum that cannot decode its own values, or, as the value of a map, a
 * reference to an enum type that is never generated. Without the keyword the schema keeps its
 * declared type.
 *
 * <p>The same holds for an {@code enum} of scalars of different JSON types, such as
 * {@code enum: [1, a, true]}: as a string enum it would write {@code "1"} for the number and refuse
 * the number on the way in (#743). The value is then any JSON value, or the union a type array
 * declares. A schema of {@code type: string} keeps its enum, since YAML reads an unquoted
 * {@code 1.0} or {@code yes} there as a number or a boolean and the author meant the text.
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
        } else if (kinds(values) > 1 && !"string".equals(soleType(schema))) {
            schema.setEnum(null);
            if (soleType(schema) != null) {
                // One number or boolean type cannot hold the other values. The parser also infers it
                // from the first value when the schema declares none, so it says nothing here.
                schema.setType(null);
                schema.setTypes(null);
                schema.setFormat(null);
            }
            logger.warn("Spec warning: an enum of values of different types ({}) is not generated as an enum;"
                    + " the value is not checked against it.", values);
        }
    }

    /** The one type the schema declares besides null, or null when it declares none or several. */
    @Nullable
    private static String soleType(Schema<?> schema) {
        if (schema.getType() != null) {
            return schema.getType();
        }
        final Set<String> types = schema.getTypes();
        if (types == null) {
            return null;
        }
        final List<String> named = types.stream().filter(type -> !"null".equals(type)).toList();
        return named.size() == 1 ? named.get(0) : null;
    }

    /** How many of the JSON kinds string, number and boolean the values have; a null is none of them. */
    private static long kinds(List<?> values) {
        return values.stream()
                .filter(Objects::nonNull)
                .map(value -> value instanceof JsonNode node ? node.getNodeType().name()
                        : value instanceof Number ? "NUMBER"
                        : value instanceof Boolean ? "BOOLEAN"
                        : "STRING")
                .filter(kind -> !"NULL".equals(kind))
                .distinct()
                .count();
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
                || (value instanceof JsonNode jsonNode && jsonNode.isContainerNode());
    }
}
