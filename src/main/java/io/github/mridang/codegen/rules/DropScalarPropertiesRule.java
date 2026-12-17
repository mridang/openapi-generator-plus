package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Removes {@code properties}, {@code required} and {@code additionalProperties} from a schema whose
 * one type is a scalar. JSON Schema applies those keywords to objects only, so they say nothing about
 * a string, a number or a boolean; kept, they make the schema look like a model, and a property that
 * references it is typed as a class that is never written.
 */
public class DropScalarPropertiesRule extends SchemaWalkingRule {

    private static final Set<String> SCALARS = Set.of("string", "integer", "number", "boolean");

    @Override
    protected void visit(Schema<?> schema, Logger logger) {
        final String type = soleType(schema);
        if (type == null || !SCALARS.contains(type)
                || (schema.getProperties() == null && schema.getAdditionalProperties() == null)) {
            return;
        }
        logger.warn("Spec warning: a schema of type {} declares object keywords (properties,"
                + " additionalProperties), which do not apply to it and are ignored.", type);
        schema.setProperties(null);
        schema.setRequired(null);
        schema.setAdditionalProperties(null);
    }

    /** The {@code type} of a schema, or under OpenAPI 3.1 its one type that is not null. */
    @Nullable
    private static String soleType(Schema<?> schema) {
        if (schema.getType() != null || schema.getTypes() == null) {
            return schema.getType();
        }
        String only = null;
        for (String type : schema.getTypes()) {
            if ("null".equals(type)) {
                continue;
            }
            if (only != null) {
                return null;
            }
            only = type;
        }
        return only;
    }
}
