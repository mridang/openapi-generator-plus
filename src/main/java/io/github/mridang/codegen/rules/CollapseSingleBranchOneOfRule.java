package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import org.slf4j.Logger;

import java.util.List;

/**
 * A {@code oneOf} or {@code allOf} with one reference branch, and possibly a null branch beside it,
 * is that reference: a union with one member names exactly the schema its reference names. The
 * OpenAPI 3.0 parser writes a nullable {@code oneOf} as an {@code allOf} of one reference, so both
 * keywords are handled. Left as a composite, a component of it is generated as an empty model (Go
 * prints {@code struct {}}). It is rewritten to the reference, nullable when the union admitted
 * null, which every language already maps to its alias or type.
 */
public class CollapseSingleBranchOneOfRule extends SchemaWalkingRule {

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        if (schema.getOneOf() != null && schema.getAllOf() == null) {
            collapse(schema, (List<Schema>) (List) schema.getOneOf(), logger, "oneOf");
        } else if (schema.getAllOf() != null && schema.getOneOf() == null) {
            collapse(schema, (List<Schema>) (List) schema.getAllOf(), logger, "allOf");
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void collapse(Schema<?> schema, List<Schema> branches, Logger logger, String keyword) {
        if (branches.isEmpty() || !ownsNoStructure(schema)) {
            return;
        }
        Schema<?> target = null;
        boolean nullable = Boolean.TRUE.equals(schema.getNullable());
        for (Schema<?> branch : branches) {
            if (CollapseUntypedAnyOfRule.isNullOnly(branch)) {
                nullable = true;
                continue;
            }
            if (target != null || branch == null || branch.get$ref() == null) {
                return;
            }
            target = branch;
            nullable = nullable || Boolean.TRUE.equals(branch.getNullable());
        }
        if (target == null) {
            return;
        }
        if ("oneOf".equals(keyword)) {
            schema.setOneOf(null);
        } else {
            schema.setAllOf(null);
        }
        schema.set$ref(target.get$ref());
        schema.setNullable(nullable);
        logger.debug("Collapsed a " + keyword + " with one reference branch to that reference.");
    }

    /** The composite has no type, reference or structure of its own, so only its branch decides. */
    @SuppressWarnings("rawtypes")
    private static boolean ownsNoStructure(Schema<?> schema) {
        return schema.getType() == null
                && schema.getTypes() == null
                && schema.get$ref() == null
                && schema.getProperties() == null
                && schema.getItems() == null
                && schema.getAdditionalProperties() == null
                && schema.getAnyOf() == null
                && schema.getEnum() == null;
    }
}
