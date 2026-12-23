package io.github.mridang.codegen.generators.model;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
        return switch (t) {
            case TypeNode.Scalar scalar -> {
                String unformatted = descriptor.unformattedInteger();
                if (scalar.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null) {
                    yield unformatted;
                }
                // A number with no format is declared as the language's number, whatever it is parsed as, so
                // a variant is named after the type it holds (Float64) and not after the decimal type.
                yield scalar.origin() == TypeNode.Origin.UNFORMATTED_NUMBER
                        && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)
                                ? descriptor.operationScalarText(TypeNode.ScalarKind.NUMBER)
                                : descriptor.scalarText(scalar.kind());
            }
            case TypeNode.ListOf list -> {
                String set = descriptor.setPattern();
                yield (list.unique() && set != null ? set : descriptor.listPattern()).replace(HOLE, text(list.item()));
            }
            case TypeNode.MapOf map when map.freeForm() && descriptor.declaredFreeFormObject() != null ->
                    descriptor.declaredFreeFormObject();
            case TypeNode.MapOf map -> descriptor.mapPattern().replace(HOLE, text(map.value()));
            case TypeNode.Tuple tuple -> {
                List<TypeNode> items = tuple.items();
                String pattern = items.size() == 1 && descriptor.singleTuplePattern() != null
                        ? descriptor.singleTuplePattern() : descriptor.tuplePattern();
                if (pattern == null) {
                    throw new IllegalStateException(descriptor.language() + " declares no tuple syntax");
                }
                yield pattern.replace(HOLE, items.stream().map(this::text).collect(Collectors.joining(", ")));
            }
            case TypeNode.Ref ref -> {
                String name = typeNames.get(ref.target());
                if (name == null) {
                    throw new IllegalStateException("no type name for " + ref.target());
                }
                yield name;
            }
        };
    }
}
