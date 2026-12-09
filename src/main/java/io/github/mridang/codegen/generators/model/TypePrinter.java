package io.github.mridang.codegen.generators.model;

import java.util.Map;
import javax.annotation.Nullable;

/**
 * Prints a type node with one {@link ModelDescriptor}: scalars by their text, containers by their
 * patterns (a list of unique items by the set pattern when the language has one), a model by its
 * decided name, and an inline enum by its declared scalar when the descriptor prints it raw. The
 * decisions use it to name union variants from their type text, and the renderer to spell types.
 */
final class TypePrinter {

    private static final String HOLE = "{0}";

    private final ModelGraph graph;
    private final Map<ModelId, String> typeNames;
    private final ModelDescriptor descriptor;

    TypePrinter(ModelGraph graph, Map<ModelId, String> typeNames, ModelDescriptor descriptor) {
        this.graph = graph;
        this.typeNames = typeNames;
        this.descriptor = descriptor;
    }

    /** The printed type, without any presence cell or type annotation. */
    String text(TypeNode t) {
        return print(t, false, false);
    }

    /** The printed type of a field, with the descriptor's type annotations. */
    String fieldText(TypeNode t) {
        return print(t, false, true);
    }

    private String print(TypeNode t, boolean element, boolean annotated) {
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            String unformatted = descriptor.unformattedInteger();
            String text = s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null
                    ? unformatted : descriptor.scalarText(s.kind());
            return annotate(text, element, annotated);
        }
        if (t instanceof TypeNode.ListOf) {
            TypeNode.ListOf l = (TypeNode.ListOf) t;
            String set = descriptor.setPattern();
            String pattern = l.unique() && set != null ? set : descriptor.listPattern();
            return pattern.replace(HOLE, print(l.item(), true, annotated));
        }
        if (t instanceof TypeNode.MapOf) {
            return descriptor.mapPattern().replace(HOLE, print(((TypeNode.MapOf) t).value(), true, annotated));
        }
        ModelId target = ((TypeNode.Ref) t).target();
        TypeNode.Scalar raw = inlineEnumBase(target);
        if (raw != null) {
            return print(raw, element, annotated);
        }
        String name = typeNames.get(target);
        if (name == null) {
            throw new IllegalStateException("no type name for " + target);
        }
        return annotate(name, element, annotated);
    }

    private String annotate(String text, boolean element, boolean annotated) {
        String annotation = annotated ? descriptor.typeAnnotation(text, element) : null;
        return annotation == null ? text : annotation.replace(HOLE, text);
    }

    /** The scalar an inline enum is printed as, when the descriptor prints inline enums raw. */
    @Nullable
    private TypeNode.Scalar inlineEnumBase(ModelId target) {
        if (descriptor.inlineEnumType() != ModelDescriptor.InlineEnumType.RAW || target.key().indexOf('#') < 0) {
            return null;
        }
        Model m = graph.models().get(target);
        return m instanceof EnumModel ? ((EnumModel) m).base() : null;
    }
}
