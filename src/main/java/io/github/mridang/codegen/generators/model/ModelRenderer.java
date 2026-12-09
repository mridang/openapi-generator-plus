package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final Map<String, String> tokens;
    @Nullable
    private ModelId current;

    private ModelRenderer(ModelDecisions decisions, ModelDescriptor descriptor, Map<String, String> tokens) {
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.tokens = tokens;
    }

    /** Renders every model of {@code graph}, in canonical id order. */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor) {
        return render(graph, decisions, descriptor, Collections.<String, String>emptyMap());
    }

    /**
     * Renders every model of {@code graph}, replacing each {@code {name}} token of the annotation
     * text with its value in {@code tokens}: a value only the generation knows, such as the SDK's
     * package.
     */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor, Map<String, String> tokens) {
        ModelRenderer r = new ModelRenderer(decisions, descriptor, tokens);
        Map<ModelId, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            out.put(e.getKey(), r.model(e.getKey(), e.getValue()));
        }
        for (Map.Entry<ModelId, DecidedModel> e : out.entrySet()) {
            String raw = e.getValue().rawType();
            boolean primitive = raw != null && descriptor.comparedByIdentity().contains(raw);
            // The inline enums an object declares, in the order of the fields that use them.
            List<DecidedModel> nested = new ArrayList<>();
            Model owner = graph.models().get(e.getKey());
            if (owner instanceof ObjectModel) {
                List<Model.Field> fields = ((ObjectModel) owner).fields();
                for (int i = 0; i < fields.size(); i++) {
                    for (ModelId ref : refsOf(fields.get(i).type())) {
                        DecidedModel nestedEnum = out.get(ref);
                        if (nestedEnum != null && Objects.equals(e.getKey(), decisions.nestedOwner(ref))
                                && !nested.contains(nestedEnum)) {
                            nested.add(nestedEnum.declaredBy(decisions.fieldName(e.getKey(), i)));
                        }
                    }
                }
            }
            if (owner instanceof UnionModel) {
                List<DecidedModel.Variant> variants = e.getValue().variants();
                List<Model.Variant> source = ((UnionModel) owner).variants();
                for (int i = 0; i < source.size(); i++) {
                    for (ModelId ref : refsOf(source.get(i).type())) {
                        DecidedModel nestedEnum = out.get(ref);
                        if (nestedEnum != null && Objects.equals(e.getKey(), decisions.nestedOwner(ref))
                                && !nested.contains(nestedEnum)) {
                            nested.add(nestedEnum.declaredBy(variants.get(i).name()));
                        }
                    }
                }
            }
            e.getValue().nesting(nested, primitive);
        }
        return out;
    }

    /**
     * The names of a union's variants. A descriptor that names a variant after its printed type
     * (Java's {@code ListOfString}) gets that name, with {@code Value} for an empty one and a number
     * from 2 on a name an earlier variant holds; any other descriptor gets the pipeline's names.
     */
    private List<String> variantNames(ModelId id, List<String> types) {
        List<String> names = new ArrayList<>();
        if (descriptor.variantNaming() != ModelDescriptor.VariantNaming.TYPE_TEXT) {
            for (int i = 0; i < types.size(); i++) {
                names.add(decisions.variantName(id, i));
            }
            return names;
        }
        Set<String> taken = new java.util.HashSet<>();
        for (String type : types) {
            String base = descriptor.variantBaseName(type);
            String stem = base.isEmpty() ? "Value" : base;
            String unique = stem;
            for (int n = 2; !taken.add(unique); n++) {
                unique = stem + n;
            }
            names.add(unique);
        }
        return names;
    }

    /** The models a type refers to, through its containers. */
    private static List<ModelId> refsOf(TypeNode t) {
        if (t instanceof TypeNode.Ref) {
            return Collections.singletonList(((TypeNode.Ref) t).target());
        }
        if (t instanceof TypeNode.ListOf) {
            return refsOf(((TypeNode.ListOf) t).item());
        }
        if (t instanceof TypeNode.MapOf) {
            return refsOf(((TypeNode.MapOf) t).value());
        }
        return Collections.emptyList();
    }

    private DecidedModel model(ModelId id, Model m) {
        current = id;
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
            for (int i = 0; i < o.fields().size(); i++) {
                fields.add(field(id, i, o.fields().get(i), printed));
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
                Model.Member member = en.members().get(i);
                members.add(new DecidedModel.Member(decisions.memberName(id, i),
                        literal(Literal.of(en.rawKind(), member.wireValue())), member.doc()));
            }
        } else {
            UnionModel u = (UnionModel) m;
            kind = DecidedModel.Kind.UNION;
            form = descriptor.unionForm().name();
            discriminator = u.discriminator();
            List<String> types = new ArrayList<>();
            for (int i = 0; i < u.variants().size(); i++) {
                String type = boxedText(typeText(u.variants().get(i).type()), decisions.boxedVariant(id, i),
                        id + " variant " + i);
                printed.add(type);
                types.add(type);
            }
            List<String> names = variantNames(id, types);
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                variants.add(new DecidedModel.Variant(names.get(i), v.wireName(), v.discriminatorValue(),
                        types.get(i), descriptor.isPlainVariantType(types.get(i)),
                        descriptor.isAnyVariantType(types.get(i))));
            }
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel ? rawTypeText(((EnumModel) m).rawKind()) : null;
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType);
    }

    /** The descriptor's enum raw type text for a raw kind: its own, otherwise the scalar's. */
    private String rawTypeText(Literal.Kind kind) {
        String own = descriptor.enumRawType(kind);
        if (own != null) {
            return own;
        }
        switch (kind) {
            case BOOL:
                return descriptor.scalarText(TypeNode.ScalarKind.BOOL);
            case INT32:
                return descriptor.scalarText(TypeNode.ScalarKind.INT32);
            case INT64:
                return descriptor.scalarText(TypeNode.ScalarKind.INT64);
            case FLOAT64:
                return descriptor.scalarText(TypeNode.ScalarKind.FLOAT64);
            case DECIMAL:
                return descriptor.scalarText(TypeNode.ScalarKind.DECIMAL);
            default:
                return descriptor.scalarText(TypeNode.ScalarKind.STRING);
        }
    }

    private DecidedModel.Field field(ModelId owner, int index, Model.Field f, Set<String> printed) {
        String type = fieldType(owner, index, f);
        printed.add(type);
        String def = null;
        if (f.defaultValue() != null) {
            Literal typed = typedLiteral(f.type(), f.defaultValue());
            def = literal(typed);
            printed.add(literalPattern(typed.kind()));
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        String name = decisions.fieldName(owner, index);
        return new DecidedModel.Field(name, f.wireName(), type, fieldValueType(owner, index, f),
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc(),
                equality(name, f), annotationLines(f.type())).marked(marks(owner, index, f));
    }

    /**
     * The marks of a field: its stored type, its presence flags, whether it writes an explicit null,
     * how a collection is copied and the descriptor's annotations by role.
     */
    private DecidedModel.Marks marks(ModelId owner, int index, Model.Field f) {
        boolean required = f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE;
        boolean nullable = f.presence() == Presence.REQUIRED_NULLABLE
                || f.presence() == Presence.OPTIONAL_NULLABLE;
        boolean writesNull = nullable && (required || f.defaultValue() != null);
        String bare = boxedText(typeText(f.type()), decisions.boxed(owner, index), owner + " field " + index);
        ModelDescriptor.Container kind = null;
        if (f.type() instanceof TypeNode.ListOf) {
            kind = ((TypeNode.ListOf) f.type()).unique() ? ModelDescriptor.Container.SET
                    : ModelDescriptor.Container.LIST;
        } else if (f.type() instanceof TypeNode.MapOf) {
            kind = ModelDescriptor.Container.MAP;
        }
        Map<String, String> annotations = new LinkedHashMap<>();
        String wire = descriptor.annotation(ModelDescriptor.AnnotationRole.WIRE_NAME);
        if (wire != null) {
            annotations.put("wireName", token(wire.replace(HOLE, descriptor.escapeString(f.wireName()))));
        }
        String nullMark = descriptor.annotation(ModelDescriptor.AnnotationRole.NULLABLE);
        if (nullMark != null && (!required || nullable)) {
            annotations.put("nullable", token(nullMark));
        }
        String always = descriptor.annotation(ModelDescriptor.AnnotationRole.WRITES_NULL);
        if (always != null && writesNull) {
            annotations.put("writesNull", token(always));
        }
        if (f.type() instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) f.type();
            String line = descriptor.builderAnnotation(s.kind(), s.wire());
            if (line != null) {
                annotations.put("deserializer", token(line));
            }
        } else if (f.type() instanceof TypeNode.ListOf && ((TypeNode.ListOf) f.type()).item() instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) ((TypeNode.ListOf) f.type()).item();
            String line = descriptor.itemAnnotation(s.kind(), s.wire());
            if (line != null) {
                annotations.put("itemDeserializer", token(line));
            }
        }
        return new DecidedModel.Marks(bare, required, nullable, writesNull, kind != null,
                kind == null ? null : descriptor.containerName(kind),
                kind == null ? null : descriptor.copyClass(kind), annotations);
    }

    /** Replaces the {@code {name}} tokens of an annotation text with their generation values. */
    private String token(String text) {
        String out = text;
        for (Map.Entry<String, String> e : tokens.entrySet()) {
            out = out.replace("{" + e.getKey() + "}", e.getValue());
        }
        return out;
    }

    /** The descriptor's annotation of a field whose type is a scalar, as the field's annotation lines. */
    private List<String> annotationLines(TypeNode type) {
        if (type instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) type;
            String line = descriptor.fieldAnnotation(s.kind(), s.wire());
            if (line != null) {
                return Collections.singletonList(token(line));
            }
        }
        return Collections.emptyList();
    }

    /**
     * How a field is compared, from its type node and the descriptor's {@code contentEquality}: an
     * {@code IDENTITY} scalar, or a list or map of one, has its own mode; any other container that
     * holds one is compared by the expressions of the descriptor's equality patterns; a
     * {@code NUMERIC} scalar is compared by value; a {@code VALUE_BASED} scalar that may be null is
     * compared with {@code equals}. A set (a unique list) is compared as a whole.
     */
    private DecidedModel.Equality equality(String name, Model.Field f) {
        DecidedModel.Equality decided = equalityMode(name, f);
        if (descriptor.equalityPattern(ModelDescriptor.EqualityRole.FIELD_EQUALS) == null) {
            return decided;
        }
        ModelDescriptor.EqualityRole eq = ModelDescriptor.EqualityRole.FIELD_EQUALS;
        ModelDescriptor.EqualityRole hash = ModelDescriptor.EqualityRole.FIELD_HASH;
        if (decided.mode() == DecidedModel.Equality.Mode.CONTENT) {
            eq = ModelDescriptor.EqualityRole.CONTENT_EQUALS;
            hash = ModelDescriptor.EqualityRole.CONTENT_HASH;
        } else if ((decided.mode() != DecidedModel.Equality.Mode.DEFAULT
                        && decided.mode() != DecidedModel.Equality.Mode.VALUE_BASED)
                || f.type() instanceof TypeNode.ListOf
                || f.type() instanceof TypeNode.MapOf) {
            eq = ModelDescriptor.EqualityRole.STRUCTURAL_EQUALS;
            hash = ModelDescriptor.EqualityRole.STRUCTURAL_HASH;
        }
        String other = pattern(ModelDescriptor.EqualityRole.OTHER_FIELD).replace("{a}", name);
        return decided.written(token(fill(eq, name, other, 1, "")), token(fill(hash, name, "", 1, "")));
    }

    private DecidedModel.Equality equalityMode(String name, Model.Field f) {
        TypeNode t = f.type();
        ModelDescriptor.ContentEquality rule = scalarRule(t);
        if (rule == ModelDescriptor.ContentEquality.COLLECTION
                || (descriptor.containersCompareByContent()
                        && (t instanceof TypeNode.ListOf || t instanceof TypeNode.MapOf))) {
            return mode(DecidedModel.Equality.Mode.CONTENT);
        }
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
        if (holdsIdentity(t) && descriptor.equalityPattern(ModelDescriptor.EqualityRole.FIELD_EQUALS) != null) {
            return mode(DecidedModel.Equality.Mode.DEEP);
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
        String base = fieldValueType(owner, index, f);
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

    /** The printed type of a field without its presence cell: what the field holds when it is set. */
    private String fieldValueType(ModelId owner, int index, Model.Field f) {
        String printed = typeText(f.type());
        if (f.type() instanceof TypeNode.ListOf && ((TypeNode.ListOf) f.type()).unique()
                && descriptor.uniqueItemsField() != null) {
            printed = descriptor.uniqueItemsField()
                    .replace(HOLE, typeText(((TypeNode.ListOf) f.type()).item()));
        }
        return boxedText(printed, decisions.boxed(owner, index), owner + " field " + index);
    }

    /** The printed type of a type node, without any presence cell. */
    String typeText(TypeNode t) {
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            String unformatted = descriptor.unformattedInteger();
            if (s.origin() == TypeNode.Origin.UNKNOWN_FORMAT_INTEGER && descriptor.unknownFormatInteger() != null) {
                return descriptor.unknownFormatInteger();
            }
            if ((s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER
                    || s.origin() == TypeNode.Origin.UNKNOWN_FORMAT_INTEGER) && unformatted != null) {
                return unformatted;
            }
            if (s.origin() == TypeNode.Origin.UNFORMATTED_NUMBER && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)) {
                return descriptor.scalarText(TypeNode.ScalarKind.NUMBER);
            }
            return descriptor.scalarText(s.kind());
        }
        if (t instanceof TypeNode.ListOf) {
            TypeNode.ListOf list = (TypeNode.ListOf) t;
            String pattern = list.unique() && descriptor.setPattern() != null
                    ? descriptor.setPattern() : descriptor.listPattern();
            return pattern.replace(HOLE, typeText(list.item()));
        }
        if (t instanceof TypeNode.MapOf) {
            if (((TypeNode.MapOf) t).freeForm() && descriptor.declaredFreeFormObject() != null) {
                return descriptor.declaredFreeFormObject();
            }
            return descriptor.mapPattern().replace(HOLE, typeText(((TypeNode.MapOf) t).value()));
        }
        ModelId target = ((TypeNode.Ref) t).target();
        ModelId owner = decisions.nestedOwner(target);
        if (owner != null && (!descriptor.nestedEnumsBareInOwner() || current == null || !owner.equals(current))) {
            return decisions.typeName(owner) + descriptor.nestingSeparator() + decisions.typeName(target);
        }
        return decisions.typeName(target);
    }

    /** The pattern of a literal kind. Its identifiers are imports; its value is data and is not. */
    private String literalPattern(Literal.Kind kind) {
        String pattern = descriptor.literal(kind);
        if (pattern == null) {
            throw new IllegalStateException(descriptor.language() + " has no literal pattern for " + kind);
        }
        return pattern;
    }

    private String literal(Literal lit) {
        String value = lit.value();
        if (lit.kind() == Literal.Kind.STRING) {
            literalPattern(lit.kind());
            return descriptor.stringLiteral(value);
        }
        if (lit.kind() == Literal.Kind.INT32 || lit.kind() == Literal.Kind.INT64) {
            value = descriptor.groupDigits(value);
        } else if (lit.kind() == Literal.Kind.BOOL) {
            value = Boolean.parseBoolean(value) ? descriptor.trueLiteral() : descriptor.falseLiteral();
        }
        if (descriptor.decimalPoint(lit.kind()) && !value.contains(".") && !value.contains("e")
                && !value.contains("E")) {
            value = value + ".0";
        }
        return literalPattern(lit.kind()).replace(HOLE, value);
    }

    /**
     * A field default is a literal of the field's own type: the resolver gives every float a
     * {@code FLOAT64} literal, and a {@code FLOAT32} field of a language that spells single precision
     * differently ({@code 1.5f}) takes the {@code FLOAT32} kind.
     */
    private Literal typedLiteral(TypeNode type, Literal lit) {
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
