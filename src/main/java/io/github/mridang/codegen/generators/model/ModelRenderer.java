package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * Applies one {@link ModelDescriptor} to a checked graph and its decisions, and returns the
 * {@link DecidedModel} of each model. The output is a pure function of its inputs, so every part of
 * it is an exact string a unit test can assert. The renderer decides no name and no presence; it
 * only spells what the descriptor and the decisions say.
 */
public final class ModelRenderer {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final String HOLE = "{0}";

    private final ModelGraph graph;
    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final TypePrinter printer;
    private final Map<String, String> context;

    private ModelRenderer(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor,
            Map<String, String> context) {
        this.context = context;
        this.graph = graph;
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.printer = new TypePrinter(graph, decisions.typeNames(), descriptor);
    }

    /** Renders every model of {@code graph}, in canonical id order. */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor) {
        return render(graph, decisions, descriptor, Collections.<String, String>emptyMap());
    }

    /**
     * Renders every model of {@code graph}. A name in braces in a descriptor annotation line, such as
     * {@code {invokerPackage}}, is replaced by its value in {@code context}.
     */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor, Map<String, String> context) {
        ModelRenderer r = new ModelRenderer(graph, decisions, descriptor, context);
        Map<ModelId, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            out.put(e.getKey(), r.model(e.getKey(), e.getValue()));
        }
        return out;
    }

    private DecidedModel model(ModelId id, Model m) {
        Set<String> printed = new TreeSet<>();
        List<DecidedModel.Field> fields = new ArrayList<>();
        List<DecidedModel.Member> members = new ArrayList<>();
        List<DecidedModel.Variant> variants = new ArrayList<>();
        String parent = null;
        String discriminator = null;
        String additional = null;
        String defaultText = null;
        DecidedModel.Kind kind;
        String form;
        if (m instanceof ObjectModel) {
            ObjectModel o = (ObjectModel) m;
            kind = DecidedModel.Kind.OBJECT;
            form = descriptor.objectForm().name();
            discriminator = o.discriminator();
            if (o.parent() != null) {
                parent = decisions.typeName(o.parent());
            }
            if (o.additionalProperties() != null) {
                additional = typeText(o.additionalProperties());
                printed.add(additional);
            }
            Set<String> inherited = inheritedFields(o);
            for (int i = 0; i < o.fields().size(); i++) {
                fields.add(field(id, i, o.fields().get(i), printed, inherited));
            }
        } else if (m instanceof EnumModel) {
            EnumModel en = (EnumModel) m;
            kind = DecidedModel.Kind.ENUM;
            form = descriptor.enumForm().name();
            if (en.defaultValue() != null) {
                defaultText = literal(en.defaultValue());
            }
            printed.add(literalPattern(en.rawKind()));
            for (int i = 0; i < en.members().size(); i++) {
                String wire = en.members().get(i).wireValue();
                members.add(new DecidedModel.Member(decisions.memberName(id, i),
                        literal(Literal.of(en.rawKind(), wire))));
            }
        } else {
            UnionModel u = (UnionModel) m;
            kind = DecidedModel.Kind.UNION;
            form = descriptor.unionForm().name();
            discriminator = u.discriminator();
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = boxedText(typeText(v.type()), decisions.boxedVariant(id, i), id + " variant " + i);
                printed.add(type);
                variants.add(new DecidedModel.Variant(decisions.variantName(id, i), v.wireName(),
                        v.discriminatorValue(), type));
            }
        }
        String fileName = decisions.fileName(id);
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form, m.doc(),
                parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, isInherited(id));
    }

    /** True when some object of the graph has {@code id} as its parent. */
    private boolean isInherited(ModelId id) {
        for (Model other : graph.models().values()) {
            if (other instanceof ObjectModel) {
                ModelId parent = ((ObjectModel) other).parent();
                if (parent != null && parent.equals(id)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The wire names of the fields the parent of {@code o} declares, inline enums left out. */
    private Set<String> inheritedFields(ObjectModel o) {
        Set<String> names = new TreeSet<>();
        Model parent = o.parent() == null ? null : graph.models().get(o.parent());
        if (parent instanceof ObjectModel) {
            for (Model.Field f : ((ObjectModel) parent).fields()) {
                boolean inlineEnum = f.type() instanceof TypeNode.Ref
                        && graph.models().get(((TypeNode.Ref) f.type()).target()) instanceof EnumModel
                        && ((TypeNode.Ref) f.type()).target().key().indexOf('#') >= 0;
                if (!inlineEnum) {
                    names.add(f.wireName());
                }
            }
        }
        return names;
    }

    private DecidedModel.Field field(ModelId owner, int index, Model.Field f, Set<String> printed,
            Set<String> inherited) {
        String type = fieldType(owner, index, f);
        printed.add(typeText(f.type()));
        String def = null;
        if (f.defaultValue() != null) {
            Literal typed = typedLiteral(f.type(), f.defaultValue());
            def = literal(typed);
            printed.add(literalPattern(typed.kind()));
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        String name = decisions.fieldName(owner, index);
        return new DecidedModel.Field(name, f.wireName(), type,
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc(),
                equality(name, f), annotationLines(f.type()), f.secret() && descriptor.redactsSecrets(),
                inherited.contains(f.wireName()),
                descriptor.typeWrapLength() > 0 && fieldTypeText(f.type()).length() > descriptor.typeWrapLength());
    }

    /** The descriptor's annotation of a field whose type is a scalar, as the field's annotation lines. */
    private List<String> annotationLines(TypeNode type) {
        String line = null;
        if (type instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) type;
            line = descriptor.fieldAnnotation(s.kind(), s.wire());
        } else if (type instanceof TypeNode.ListOf && !((TypeNode.ListOf) type).unique()
                && ((TypeNode.ListOf) type).item() instanceof TypeNode.Scalar) {
            line = descriptor.listAnnotation(((TypeNode.Scalar) ((TypeNode.ListOf) type).item()).kind());
        }
        if (line == null) {
            return Collections.emptyList();
        }
        for (Map.Entry<String, String> e : context.entrySet()) {
            line = line.replace("{" + e.getKey() + "}", e.getValue());
        }
        return Collections.singletonList(line);
    }

    /**
     * How a field is compared, from its type node and the descriptor's {@code contentEquality}: an
     * {@code IDENTITY} scalar, or a list or map of one, has its own mode; any other container that
     * holds one is compared by the expressions of the descriptor's equality patterns; a
     * {@code NUMERIC} scalar is compared by value; a {@code VALUE_BASED} scalar that may be null is
     * compared with {@code equals}. A set (a unique list) is compared as a whole.
     */
    private DecidedModel.Equality equality(String name, Model.Field f) {
        TypeNode t = f.type();
        ModelDescriptor.ContentEquality rule = scalarRule(t);
        if (rule == ModelDescriptor.ContentEquality.IDENTITY) {
            return mode(DecidedModel.Equality.Mode.CONTENT);
        }
        if (t instanceof TypeNode.ListOf && !((TypeNode.ListOf) t).unique()
                && scalarRule(((TypeNode.ListOf) t).item()) == ModelDescriptor.ContentEquality.IDENTITY) {
            return mode(DecidedModel.Equality.Mode.LIST_CONTENT);
        }
        if (t instanceof TypeNode.MapOf
                && scalarRule(((TypeNode.MapOf) t).value()) == ModelDescriptor.ContentEquality.IDENTITY) {
            return mode(DecidedModel.Equality.Mode.MAP_CONTENT);
        }
        if (holdsIdentity(t)) {
            String other = pattern(ModelDescriptor.EqualityRole.OTHER_FIELD).replace("{a}", name);
            String it = pattern(ModelDescriptor.EqualityRole.IMPLICIT_VALUE);
            return new DecidedModel.Equality(DecidedModel.Equality.Mode.DEEP, deepEquals(t, name, other, 1),
                    deepHash(t, name, 1), deepHash(t, it, 1));
        }
        if (rule == ModelDescriptor.ContentEquality.NUMERIC) {
            return mode(DecidedModel.Equality.Mode.NUMERIC);
        }
        if (rule == ModelDescriptor.ContentEquality.VALUE_BASED && f.presence() != Presence.REQUIRED) {
            return mode(DecidedModel.Equality.Mode.VALUE_BASED);
        }
        return DecidedModel.Equality.DEFAULT;
    }

    private static DecidedModel.Equality mode(DecidedModel.Equality.Mode mode) {
        return new DecidedModel.Equality(mode, "", "", "");
    }

    @Nullable
    private ModelDescriptor.ContentEquality scalarRule(TypeNode t) {
        return t instanceof TypeNode.Scalar ? descriptor.contentEquality(((TypeNode.Scalar) t).kind()) : null;
    }

    private boolean holdsIdentity(TypeNode t) {
        if (t instanceof TypeNode.ListOf) {
            return holdsIdentity(((TypeNode.ListOf) t).item());
        }
        if (t instanceof TypeNode.MapOf) {
            return holdsIdentity(((TypeNode.MapOf) t).value());
        }
        return scalarRule(t) == ModelDescriptor.ContentEquality.IDENTITY;
    }

    private String pattern(ModelDescriptor.EqualityRole role) {
        String p = descriptor.equalityPattern(role);
        if (p == null) {
            throw new IllegalStateException(descriptor.language() + " has no equality pattern for " + role);
        }
        return p;
    }

    private String fill(ModelDescriptor.EqualityRole role, String a, String b, int d, String inner) {
        return pattern(role).replace("{a}", a).replace("{b}", b).replace("{d}", String.valueOf(d))
                .replace(HOLE, inner);
    }

    /** Compares two values of {@code t} level by level; a set is compared as a whole. */
    private String deepEquals(TypeNode t, String a, String b, int d) {
        if (t instanceof TypeNode.ListOf && !((TypeNode.ListOf) t).unique()) {
            String x = fill(ModelDescriptor.EqualityRole.LIST_LEFT, a, b, d, "");
            String y = fill(ModelDescriptor.EqualityRole.LIST_RIGHT, a, b, d, "");
            return fill(ModelDescriptor.EqualityRole.LIST_EQUALS, a, b, d,
                    deepEquals(((TypeNode.ListOf) t).item(), x, y, d + 1));
        }
        if (t instanceof TypeNode.MapOf) {
            String x = fill(ModelDescriptor.EqualityRole.MAP_LEFT, a, b, d, "");
            String y = fill(ModelDescriptor.EqualityRole.MAP_RIGHT, a, b, d, "");
            return fill(ModelDescriptor.EqualityRole.MAP_EQUALS, a, b, d,
                    deepEquals(((TypeNode.MapOf) t).value(), x, y, d + 1));
        }
        if (scalarRule(t) == ModelDescriptor.ContentEquality.IDENTITY) {
            return fill(ModelDescriptor.EqualityRole.CONTENT_EQUALS, a, b, d, "");
        }
        return fill(ModelDescriptor.EqualityRole.PLAIN_EQUALS, a, b, d, "");
    }

    /** Hashes a value of {@code t} in the order {@link #deepEquals} compares it. */
    private String deepHash(TypeNode t, String v, int d) {
        if (t instanceof TypeNode.ListOf && !((TypeNode.ListOf) t).unique()) {
            String e = fill(ModelDescriptor.EqualityRole.LIST_HASH_ITEM, v, "", d, "");
            return fill(ModelDescriptor.EqualityRole.LIST_HASH, v, "", d,
                    deepHash(((TypeNode.ListOf) t).item(), e, d + 1));
        }
        if (t instanceof TypeNode.MapOf) {
            String e = fill(ModelDescriptor.EqualityRole.MAP_HASH_ITEM, v, "", d, "");
            return fill(ModelDescriptor.EqualityRole.MAP_HASH, v, "", d,
                    deepHash(((TypeNode.MapOf) t).value(), e, d + 1));
        }
        if (scalarRule(t) == ModelDescriptor.ContentEquality.IDENTITY) {
            return fill(ModelDescriptor.EqualityRole.CONTENT_HASH, v, "", d, "");
        }
        return fill(ModelDescriptor.EqualityRole.PLAIN_HASH, v, "", d, "");
    }

    /** Wraps a boxed recursive edge in the descriptor's boxing pattern; the language must box it. */
    private String boxedText(String base, boolean boxed, String what) {
        if (!boxed) {
            return base;
        }
        if (descriptor.boxing() != Boxing.INDIRECTION || descriptor.boxingPattern() == null) {
            throw new IllegalStateException(what + " is boxed, which the language does not box");
        }
        return descriptor.boxingPattern().replace(HOLE, base);
    }

    /**
     * The printed type of a field. The boxing is applied first, so the boxed text is innermost. A
     * nilable container uses the descriptor's container pattern; otherwise the presence cell wraps
     * the text, unless the cell skips an indirection the boxing already made.
     */
    private String fieldType(ModelId owner, int index, Model.Field f) {
        boolean boxed = decisions.boxed(owner, index);
        String base = boxedText(fieldTypeText(f.type()), boxed, owner + " field " + index);
        boolean container = f.type() instanceof TypeNode.ListOf || f.type() instanceof TypeNode.MapOf;
        if (container && descriptor.nilableContainers()) {
            return descriptor.ifNilableContainer(f.presence()).replace(HOLE, base);
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        if (boxed && cell.ifIndirect() == IfIndirect.SKIP) {
            return base;
        }
        return cell.type().replace(HOLE, base);
    }

    /** The printed type of a type node, without any presence cell or type annotation. */
    String typeText(TypeNode t) {
        return printer.text(t);
    }

    /** The printed type of a field's type node, with the descriptor's type annotations. */
    private String fieldTypeText(TypeNode t) {
        return printer.fieldText(t);
    }

    /** The pattern of a literal kind. Its identifiers are imports; its value is data and is not. */
    private String literalPattern(Literal.Kind kind) {
        return literalPattern(descriptor, kind);
    }

    private static String literalPattern(ModelDescriptor descriptor, Literal.Kind kind) {
        String pattern = descriptor.literal(kind);
        if (pattern == null) {
            throw new IllegalStateException(descriptor.language() + " has no literal pattern for " + kind);
        }
        return pattern;
    }

    /**
     * The text of a default literal of a scalar field, as {@link DecidedModel.Field#defaultText()}
     * spells it: the literal is typed as the field ({@code 1.5f} for a {@code FLOAT32}), escaped and
     * printed through the descriptor's pattern. The shared codegen spells a schema default with it.
     */
    public static String literalText(ModelDescriptor descriptor, TypeNode.Scalar type, Literal lit) {
        return literal(descriptor, typedLiteral(descriptor, type, lit));
    }

    private String literal(Literal lit) {
        return literal(descriptor, lit);
    }

    private static String literal(ModelDescriptor descriptor, Literal lit) {
        String value = lit.value();
        if (lit.kind() == Literal.Kind.STRING) {
            value = escape(value, descriptor);
        } else if (lit.kind() == Literal.Kind.BOOL) {
            value = Boolean.parseBoolean(value) ? descriptor.trueLiteral() : descriptor.falseLiteral();
        }
        if (descriptor.decimalPoint(lit.kind()) && !value.contains(".") && !value.contains("e")
                && !value.contains("E")) {
            value = value + ".0";
        }
        return literalPattern(descriptor, lit.kind()).replace(HOLE, value);
    }

    private Literal typedLiteral(TypeNode type, Literal lit) {
        return typedLiteral(descriptor, type, lit);
    }

    /**
     * A field default is a literal of the field's own type: the resolver gives every float a
     * {@code FLOAT64} literal, and a {@code FLOAT32} field of a language that spells single precision
     * differently ({@code 1.5f}) takes the {@code FLOAT32} kind.
     */
    private static Literal typedLiteral(ModelDescriptor descriptor, TypeNode type, Literal lit) {
        if (lit.kind() == Literal.Kind.FLOAT64 && type instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) type).kind() == TypeNode.ScalarKind.FLOAT32
                && descriptor.literal(Literal.Kind.FLOAT32) != null) {
            return Literal.of(Literal.Kind.FLOAT32, lit.value());
        }
        return lit;
    }

    /** Escapes a string for a double-quoted literal: a backslash and a quote are the only cases. */
    static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Escapes a string with the descriptor's escapes, character by character, or as {@link #escape}. */
    static String escape(String value, ModelDescriptor descriptor) {
        Map<String, String> escapes = descriptor.stringEscapes();
        if (escapes.isEmpty()) {
            return escape(value);
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            String c = String.valueOf(value.charAt(i));
            sb.append(escapes.getOrDefault(c, c));
        }
        return sb.toString();
    }

    private String path(String fileName) {
        String file = descriptor.file().replace("{Name}", fileName);
        return descriptor.dir().isEmpty() ? file : descriptor.dir() + "/" + file;
    }

    /** The imports are the descriptor's import for each identifier printed in the file. */
    private Set<String> imports(Set<String> printed) {
        Set<String> out = new TreeSet<>();
        for (String text : printed) {
            Matcher m = IDENTIFIER.matcher(text);
            while (m.find()) {
                String name = descriptor.importFor().get(m.group());
                if (name != null) {
                    out.add(name);
                }
            }
        }
        return out;
    }
}
