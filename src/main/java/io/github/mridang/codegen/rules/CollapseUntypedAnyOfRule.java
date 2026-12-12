package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;

/**
 * An {@code anyOf} whose every branch is untyped (an empty schema {@code {}}, or a null branch that
 * {@link NormalizeNullTypeRule} has already made an untyped nullable schema) accepts any value, so
 * it is the same schema as an untyped nullable one. Left as a composite, the generators name the
 * composite after the keyword and emit it as a type that does not exist (Node and Go print
 * {@code anyOf<>}, Java and Dart an import of it), so it is rewritten here to that untyped
 * nullable schema, which every language already maps to its any type.
 */
public class CollapseUntypedAnyOfRule extends SchemaWalkingRule {

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        final List<Schema> branches = (List<Schema>) (List) schema.getAnyOf();
        if (branches == null || branches.isEmpty() || !hasNoOwnType(schema)) {
            return;
        }
        boolean nullable = Boolean.TRUE.equals(schema.getNullable());
        for (Schema<?> branch : branches) {
            if (isNullOnly(branch)) {
                nullable = true;
                continue;
            }
            if (!isUntyped(branch)) {
                return;
            }
            nullable = nullable || Boolean.TRUE.equals(branch.getNullable());
        }
        schema.setAnyOf(null);
        schema.setNullable(nullable);
        logger.debug("Collapsed an anyOf of untyped branches to an untyped schema.");
    }

    /** The composite has no type or structure of its own, so only its branches decide. */
    @SuppressWarnings("rawtypes")
    private static boolean hasNoOwnType(Schema<?> schema) {
        return schema.getType() == null
                && schema.getTypes() == null
                && schema.get$ref() == null
                && schema.getProperties() == null
                && schema.getItems() == null
                && schema.getAdditionalProperties() == null
                && schema.getAllOf() == null
                && schema.getOneOf() == null
                && schema.getEnum() == null;
    }

    /** A branch that only admits null ({@code type: "null"}, in either the 3.0 or 3.1 form). */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean isNullOnly(Schema<?> branch) {
        if (branch == null || branch.get$ref() != null) {
            return false;
        }
        final Set<String> types = (Set<String>) (Set) branch.getTypes();
        final boolean typesNull = types != null && types.size() == 1 && types.contains("null");
        return typesNull || "null".equals(branch.getType());
    }

    /**
     * A branch that accepts any value: no type, no reference and no structure. A {@code not} branch
     * names only what it refuses, so it has no type to generate and is untyped too.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static boolean isUntyped(Schema<?> branch) {
        if (branch == null) {
            return false;
        }
        final Set<String> types = (Set<String>) (Set) branch.getTypes();
        return branch.getType() == null
                && (types == null || types.isEmpty())
                && branch.get$ref() == null
                && branch.getProperties() == null
                && branch.getItems() == null
                && branch.getAdditionalProperties() == null
                && branch.getAllOf() == null
                && branch.getAnyOf() == null
                && branch.getOneOf() == null
                && branch.getEnum() == null
                && branch.getFormat() == null;
    }
}
