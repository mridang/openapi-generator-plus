package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import org.slf4j.Logger;

/**
 * Removes a property whose name is the empty string, with a warning. No language can declare a
 * member for it, and several serialisation libraries read an empty wire name as "use the member's
 * name", so a generated member would send a key the document does not have. The key is treated
 * like any other key the schema does not declare.
 */
public class DropEmptyPropertyNamesRule extends SchemaWalkingRule {

    @Override
    protected void visit(Schema<?> schema, Logger logger) {
        if (schema.getProperties() != null && schema.getProperties().containsKey("")) {
            schema.getProperties().remove("");
            logger.warn("Spec warning: a property whose name is the empty string is not supported and is ignored.");
        }
        if (schema.getRequired() != null && schema.getRequired().contains("")) {
            schema.getRequired().removeIf(String::isEmpty);
            if (schema.getRequired().isEmpty()) {
                schema.setRequired(null);
            }
        }
    }
}
