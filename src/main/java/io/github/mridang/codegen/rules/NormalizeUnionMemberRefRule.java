package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * A {@code oneOf} or {@code anyOf} member that is a reference with sibling keywords ({@code title},
 * {@code description}), or a one-element {@code allOf} of one reference, names the same component as
 * a bare reference. OpenAPI 3.1 allows the siblings, and the stock rewrite turns the member into the
 * {@code allOf}, which has no component name of its own, so the core code asks for a model name of
 * null. The member is rewritten here to the bare reference, which every generator resolves by name.
 */
public class NormalizeUnionMemberRefRule extends SchemaWalkingRule {

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    protected void visit(Schema<?> schema, Logger logger) {
        rewrite((List<Schema>) (List) schema.getOneOf(), logger);
        rewrite((List<Schema>) (List) schema.getAnyOf(), logger);
    }

    /**
     * Follows a reference through the components that are themselves a decorated reference and
     * nothing else ({@code Alias: {$ref: Number, description: ...}}), to the component that holds
     * the type. The alias has no type of its own, so a member naming it would resolve to an
     * untyped value.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String resolve(final String start) {
        String ref = start;
        for (int hops = 0; hops < 16 && document != null && document.getComponents() != null
                && document.getComponents().getSchemas() != null; hops++) {
            final String name = ref.substring(ref.lastIndexOf('/') + 1);
            final Schema target = document.getComponents().getSchemas().get(name);
            final String next = referenceOf(target);
            if (next == null || next.equals(ref)) {
                break;
            }
            ref = next;
        }
        return ref;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void rewrite(List<Schema> members, Logger logger) {
        if (members == null) {
            return;
        }
        for (int i = 0; i < members.size(); i++) {
            final Schema<?> member = members.get(i);
            final String direct = referenceOf(member);
            final String ref = direct == null ? null : resolve(direct);
            if (ref != null
                    && (member.get$ref() == null || hasSiblings(member) || !ref.equals(direct))) {
                final Schema bare = new Schema<>();
                bare.set$ref(ref);
                members.set(i, bare);
                logger.debug("Rewrote a union member reference with sibling keywords to a bare reference.");
            }
        }
    }

    /** The reference of a bare or decorated reference, or of an {@code allOf} of exactly one. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    @Nullable
    private static String referenceOf(@Nullable Schema<?> member) {
        if (member == null) {
            return null;
        }
        if (member.get$ref() != null) {
            return member.get$ref();
        }
        final List<Schema> all = (List<Schema>) (List) member.getAllOf();
        if (all != null && all.size() == 1 && all.getFirst().get$ref() != null
                && member.getProperties() == null && member.getType() == null
                && member.getOneOf() == null && member.getAnyOf() == null
                && member.getEnum() == null && member.getItems() == null) {
            return all.getFirst().get$ref();
        }
        return null;
    }

    private static boolean hasSiblings(Schema<?> member) {
        return member.getTitle() != null || member.getDescription() != null
                || member.getDeprecated() != null || member.getReadOnly() != null
                || member.getWriteOnly() != null || member.getNullable() != null
                || member.getExample() != null || member.getDefault() != null;
    }
}
