package io.github.mridang.codegen.generators.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Prints a type node with one {@link ModelDescriptor}: scalars by their text, containers and tuples by
 * their patterns (a list of unique items by the set pattern when the language has one) and a model
 * by its decided name. The decisions use it to name union variants from their type text.
 */
final class TypePrinter {

    private static final String HOLE = "{0}";

    private final Map<ModelId, String> typeNames;
    private final ModelDescriptor descriptor;

    TypePrinter(Map<ModelId, String> typeNames, ModelDescriptor descriptor) {
        this.typeNames = typeNames;
        this.descriptor = descriptor;
    }

    /** The printed type, without any presence cell. */
    String text(TypeNode t) {
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            String unformatted = descriptor.unformattedInteger();
            return s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null
                    ? unformatted : descriptor.scalarText(s.kind());
        }
        if (t instanceof TypeNode.ListOf) {
            TypeNode.ListOf l = (TypeNode.ListOf) t;
            String set = descriptor.setPattern();
            return (l.unique() && set != null ? set : descriptor.listPattern()).replace(HOLE, text(l.item()));
        }
        if (t instanceof TypeNode.MapOf) {
            TypeNode value = ((TypeNode.MapOf) t).value();
            if (descriptor.freeFormObjectIsAny() && ((TypeNode.MapOf) t).freeForm() && value instanceof TypeNode.Scalar
                    && ((TypeNode.Scalar) value).kind() == TypeNode.ScalarKind.ANY) {
                return descriptor.scalarText(TypeNode.ScalarKind.ANY);
            }
            return descriptor.mapPattern().replace(HOLE, text(value));
        }
        if (t instanceof TypeNode.Tuple) {
            List<TypeNode> items = ((TypeNode.Tuple) t).items();
            String pattern = items.size() == 1 && descriptor.singleTuplePattern() != null
                    ? descriptor.singleTuplePattern() : descriptor.tuplePattern();
            if (pattern == null) {
                throw new IllegalStateException(descriptor.language() + " declares no tuple syntax");
            }
            List<String> printed = new ArrayList<>();
            for (TypeNode item : items) {
                printed.add(text(item));
            }
            return pattern.replace(HOLE, String.join(", ", printed));
        }
        ModelId target = ((TypeNode.Ref) t).target();
        String name = typeNames.get(target);
        if (name == null) {
            throw new IllegalStateException("no type name for " + target);
        }
        return name;
    }
}
