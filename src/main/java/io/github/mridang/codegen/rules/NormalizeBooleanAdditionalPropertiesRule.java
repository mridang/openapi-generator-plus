package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import org.slf4j.Logger;

/**
 * The OpenAPI parser reads {@code additionalProperties: false} as a boolean schema (a schema whose
 * {@code booleanSchemaValue} is {@code false}) rather than as {@code Boolean.FALSE}, so every
 * consumer that checks for the boolean would take a closed model for one with free-form extras.
 * This rule rewrites that form to {@code Boolean.FALSE}, the value the rest of the pipeline reads
 * as a closed model. {@code true} and a real schema are left as they are.
 */
public class NormalizeBooleanAdditionalPropertiesRule extends SchemaWalkingRule {

    @Override
    protected void visit(Schema<?> schema, Logger logger) {
        final Object declared = schema.getAdditionalProperties();
        if (declared instanceof Schema
                && isBooleanFalse(((Schema<?>) declared).getBooleanSchemaValue())) {
            schema.setAdditionalProperties(false);
            logger.debug("Read additionalProperties: false as the closed-model boolean.");
        }
    }

    private static boolean isBooleanFalse(final Boolean value) {
        return value != null && !value;
    }
}
