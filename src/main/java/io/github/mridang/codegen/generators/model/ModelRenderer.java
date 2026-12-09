package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.HashSet;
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
    private final Map<ModelId, Model> models;

    private ModelRenderer(ModelDecisions decisions, ModelDescriptor descriptor, Map<ModelId, Model> models) {
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.models = models;
    }

    /** Renders every model of {@code graph}, in canonical id order. */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor) {
        ModelRenderer r = new ModelRenderer(decisions, descriptor, graph.models());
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
        boolean exclusive = true;
        boolean wrapper = false;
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
            exclusive = u.exclusive();
            wrapper = isWrapper(u, new HashSet<>());
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = boxedText(typeText(v.type()), decisions.boxedVariant(id, i), id + " variant " + i);
                printed.add(type);
                variants.add(new DecidedModel.Variant(decisions.variantName(id, i), v.wireName(),
                        v.discriminatorValue(), type, isClassBacked(v.type()),
                        v.discriminatorValue() == null ? null : descriptor.stringLiteral(v.discriminatorValue())));
            }
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel ? rawTypeText(((EnumModel) m).rawKind()) : null;
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType, exclusive, wrapper,
                discriminator == null ? null : descriptor.stringLiteral(discriminator));
    }

    /** Whether a type is a reference to a class a value can be tested against: an object or a wrapper union. */
    private boolean isClassBacked(TypeNode t) {
        return isClassBacked(t, new HashSet<>());
    }

    private boolean isClassBacked(TypeNode t, Set<ModelId> visiting) {
        if (!(t instanceof TypeNode.Ref)) {
            return false;
        }
        Model target = models.get(((TypeNode.Ref) t).target());
        return target instanceof ObjectModel
                || (target instanceof UnionModel && isWrapper((UnionModel) target, visiting));
    }

    /** Whether a union is written as a wrapper class: it has a discriminator, or every variant is class-backed. */
    private boolean isWrapper(UnionModel u, Set<ModelId> visiting) {
        if (!descriptor.wrapsUnionOfModels() || !visiting.add(u.id())) {
            return false;
        }
        boolean all = !u.variants().isEmpty();
        for (Model.Variant v : u.variants()) {
            all &= isClassBacked(v.type(), visiting);
        }
        visiting.remove(u.id());
        return u.discriminator() != null || all;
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
            def = defaultText(f.type(), f.defaultValue(), printed);
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        String name = decisions.fieldName(owner, index);
        return new DecidedModel.Field(name, f.wireName(), type, fieldValueType(owner, index, f),
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc(),
                equality(name, f), annotationLines(f.type()), f.presence(), inlineEnumOf(f.type()));
    }

    /**
     * The printed default of a field of {@code type}: a scalar, an enum member, a container or the
     * null; null when the descriptor has no form to print it in.
     */
    @Nullable
    private String defaultText(TypeNode type, Literal lit, Set<String> printed) {
        switch (lit.kind()) {
            case NULL:
                return descriptor.defaultForm(ModelDescriptor.DefaultForm.NULL);
            case LIST:
            case SET: {
                TypeNode item = type instanceof TypeNode.ListOf ? ((TypeNode.ListOf) type).item() : type;
                List<String> parts = new ArrayList<>();
                for (Literal element : lit.items()) {
                    String part = defaultText(item, element, printed);
                    if (part == null) {
                        return null;
                    }
                    parts.add(part);
                }
                boolean set = lit.kind() == Literal.Kind.SET;
                String empty = set ? descriptor.defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET) : null;
                if (parts.isEmpty() && empty != null) {
                    return empty;
                }
                String form = descriptor.defaultForm(
                        set ? ModelDescriptor.DefaultForm.SET : ModelDescriptor.DefaultForm.LIST);
                return form == null ? null : ModelDescriptor.fill(form, String.join(", ", parts));
            }
            case MAP: {
                TypeNode value = type instanceof TypeNode.MapOf ? ((TypeNode.MapOf) type).value() : type;
                String empty = descriptor.defaultForm(ModelDescriptor.DefaultForm.EMPTY_MAP);
                if (lit.entries().isEmpty() && empty != null) {
                    return empty;
                }
                String entryForm = descriptor.defaultForm(ModelDescriptor.DefaultForm.MAP_ENTRY);
                String mapForm = descriptor.defaultForm(ModelDescriptor.DefaultForm.MAP);
                if (entryForm == null || mapForm == null) {
                    return null;
                }
                List<String> parts = new ArrayList<>();
                for (Map.Entry<String, Literal> entry : lit.entries().entrySet()) {
                    String part = defaultText(value, entry.getValue(), printed);
                    if (part == null) {
                        return null;
                    }
                    parts.add(ModelDescriptor.fill(entryForm, descriptor.stringLiteral(entry.getKey()), part));
                }
                return ModelDescriptor.fill(mapForm, String.join(", ", parts));
            }
            case UNION: {
                Model target = type instanceof TypeNode.Ref ? models.get(((TypeNode.Ref) type).target()) : null;
                String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.UNION);
                if (!(target instanceof UnionModel) || form == null) {
                    return null;
                }
                int branch = Integer.parseInt(lit.value());
                TypeNode branchType = ((UnionModel) target).variants().get(branch).type();
                String branchText = typeText(branchType);
                if (!descriptor.unionDefaultScalars().isEmpty()
                        && descriptor.unionDefaultScalars().stream()
                                .noneMatch(kind -> descriptor.scalarText(kind).equals(branchText))) {
                    return null;
                }
                String inner = defaultText(branchType, lit.items().get(0), printed);
                return inner == null ? null
                        : ModelDescriptor.fill(form, decisions.typeName(target.id()), inner, branchText);
            }
            case MODEL: {
                Model target = type instanceof TypeNode.Ref ? models.get(((TypeNode.Ref) type).target()) : null;
                String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL);
                String empty = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_EMPTY);
                String fieldForm = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_FIELD);
                if (!(target instanceof ObjectModel) || form == null || fieldForm == null) {
                    return null;
                }
                String typeName = decisions.typeName(target.id());
                if (lit.entries().isEmpty()) {
                    return empty == null ? null : ModelDescriptor.fill(empty, typeName);
                }
                List<String> parts = new ArrayList<>();
                List<Model.Field> fields = ((ObjectModel) target).fields();
                for (Map.Entry<String, Literal> entry : lit.entries().entrySet()) {
                    for (int i = 0; i < fields.size(); i++) {
                        if (fields.get(i).wireName().equals(entry.getKey())) {
                            String part = defaultText(fields.get(i).type(), entry.getValue(), printed);
                            if (part == null) {
                                return null;
                            }
                            parts.add(ModelDescriptor.fill(fieldForm, decisions.fieldName(target.id(), i), part));
                        }
                    }
                }
                return ModelDescriptor.fill(form, typeName, String.join(", ", parts));
            }
            default:
                break;
        }
        Literal typed = typedLiteral(type, lit);
        String member = enumMemberDefault(type, typed);
        if (member != null) {
            return member;
        }
        printed.add(literalPattern(typed.kind()));
        return literal(typed);
    }

    /**
     * The default of a field whose type is an enum: the member that carries the default's wire value,
     * spelled in the descriptor's enum member form, or null when the type is no enum, the descriptor
     * has no such form, or no member carries the value.
     */
    @Nullable
    private String enumMemberDefault(TypeNode type, Literal lit) {
        String pattern = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER);
        if (pattern == null || !(type instanceof TypeNode.Ref)) {
            return null;
        }
        ModelId target = ((TypeNode.Ref) type).target();
        Model model = models.get(target);
        if (!(model instanceof EnumModel)) {
            return null;
        }
        List<Model.Member> members = ((EnumModel) model).members();
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).wireValue().equals(lit.value())) {
                return ModelDescriptor.fill(pattern, decisions.typeName(target), decisions.memberName(target, i));
            }
        }
        return null;
    }

    /** The inline enum (an id with a {@code #}) a type is or holds, or null. */
    @Nullable
    private static ModelId inlineEnumOf(TypeNode t) {
        if (t instanceof TypeNode.Ref) {
            ModelId target = ((TypeNode.Ref) t).target();
            return target.key().indexOf('#') > 0 ? target : null;
        }
        if (t instanceof TypeNode.ListOf) {
            return inlineEnumOf(((TypeNode.ListOf) t).item());
        }
        if (t instanceof TypeNode.MapOf) {
            return inlineEnumOf(((TypeNode.MapOf) t).value());
        }
        return null;
    }

    /** The descriptor's annotation of a field whose type is a scalar, as the field's annotation lines. */
    private List<String> annotationLines(TypeNode type) {
        if (type instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) type;
            String line = descriptor.fieldAnnotation(s.kind(), s.wire());
            if (line != null) {
                return Collections.singletonList(line);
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
            if (s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null) {
                return unformatted;
            }
            if (s.origin() == TypeNode.Origin.UNFORMATTED_NUMBER && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)) {
                return descriptor.scalarText(TypeNode.ScalarKind.NUMBER);
            }
            if (s.format() != null && descriptor.formats().containsKey(s.format())) {
                return descriptor.formats().get(s.format());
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
        return decisions.typeName(((TypeNode.Ref) t).target());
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
        if (lit.kind() == Literal.Kind.STRING && type instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) type).kind() == TypeNode.ScalarKind.DATE_TIME
                && descriptor.literal(Literal.Kind.DATE_TIME) != null) {
            return Literal.of(Literal.Kind.DATE_TIME, lit.value());
        }
        if (lit.kind() == Literal.Kind.INT64 && type instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) type).origin() == TypeNode.Origin.UNFORMATTED_INTEGER
                && descriptor.unformattedInteger() != null && descriptor.literal(Literal.Kind.INT32) != null) {
            return Literal.of(Literal.Kind.INT32, lit.value());
        }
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
