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

    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final PipelineInput input;
    private final Map<ModelId, Model> models;

    private ModelRenderer(ModelDecisions decisions, ModelDescriptor descriptor, PipelineInput input,
            Map<ModelId, Model> models) {
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.input = input;
        this.models = models;
    }

    /** Renders every model of {@code graph}, in canonical id order, with the default input. */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor) {
        return render(graph, decisions, descriptor, PipelineInput.DEFAULT);
    }

    /** Renders every model of {@code graph}, in canonical id order, for one run's input. */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor, PipelineInput input) {
        ModelRenderer r = new ModelRenderer(decisions, descriptor, input, graph.models());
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
        boolean anyOf = false;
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
            addCopies(fields, o.additionalProperties() != null);
            if (o.discriminator() != null) {
                // A discriminated base names its subtypes: the models that extend it.
                for (Map.Entry<ModelId, Model> e : models.entrySet()) {
                    if (e.getValue() instanceof ObjectModel && isChildOf((ObjectModel) e.getValue(), id)) {
                        String subtype = typeText(new TypeNode.Ref(e.getKey()));
                        String value = o.discriminatorMapping().getOrDefault(e.getKey().key(), e.getKey().key());
                        variants.add(new DecidedModel.Variant(decisions.typeName(e.getKey()), e.getKey().key(),
                                value, subtype, subtype, null, false, true, false, false, false));
                    }
                }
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
            anyOf = u.anyOf();
            form = descriptor.unionForm().name();
            Set<String> accessors = new TreeSet<>();
            discriminator = u.discriminator();
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = boxedText(typeText(v.type()), decisions.boxedVariant(id, i), id + " variant " + i);
                printed.add(type);
                String check = variantCheck(v.type(), type);
                boolean accessor = check != null && accessors.add(type + "|" + check);
                variants.add(new DecidedModel.Variant(decisions.variantName(id, i), v.wireName(),
                        v.discriminatorValue(), type, typeText(v.type(), true), check, accessor,
                        v.type() instanceof TypeNode.Ref, isBytes(v.type()),
                        v.type() instanceof TypeNode.ListOf && isBytes(((TypeNode.ListOf) v.type()).item()),
                        v.type() instanceof TypeNode.ListOf && !isBytes(((TypeNode.ListOf) v.type()).item())));
            }
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel ? rawTypeText(((EnumModel) m).rawKind()) : null;
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType, anyOf);
    }

    private static boolean isChildOf(ObjectModel child, ModelId base) {
        ModelId parent = child.parent();
        return parent != null && parent.equals(base);
    }

    /** The test that a value held by a union is a variant of {@code type}, or null for no accessor. */
    @Nullable
    private String variantCheck(TypeNode type, String text) {
        String pattern = null;
        if (type instanceof TypeNode.Ref) {
            pattern = descriptor.refVariantCheck();
        } else if (type instanceof TypeNode.Scalar) {
            pattern = descriptor.variantCheck(((TypeNode.Scalar) type).kind());
        }
        return pattern == null ? null : pattern.replace(HOLE, text);
    }

    private static boolean isBytes(TypeNode type) {
        return type instanceof TypeNode.Scalar && ((TypeNode.Scalar) type).kind() == TypeNode.ScalarKind.BYTES;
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
        String def = null;
        if (input.decidesDefaults()) {
            def = enumMemberDefault(f);
            if (def == null) {
                def = input.defaultText(owner.key(), f.wireName());
            }
        } else if (f.defaultValue() != null && writesDefault(f.type(), f.defaultValue())) {
            Literal typed = typedLiteral(f.type(), f.defaultValue());
            def = literal(typed);
            printed.add(literalPattern(typed.kind()));
        }
        boolean defaulted = defaulted(def, f);
        String type = fieldType(owner, index, f, defaulted);
        printed.add(type);
        FieldCell cell = descriptor.fieldCell(f.presence(), defaulted);
        String name = decisions.fieldName(owner, index);
        String valueType = fieldValueType(owner, index, f);
        DecidedModel.Field decided = new DecidedModel.Field(name, f.wireName(), type, valueType,
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc(),
                equality(name, f), annotationLines(f.type()), docTypeText(owner, index, f, type, valueType),
                paramDocTypeText(owner, index, f, defaulted),
                boxedText(typeText(f.type(), true), decisions.boxed(owner, index), owner + " field " + index),
                byteKind(f.type()), isScalar(f.type(), TypeNode.ScalarKind.INT32),
                isScalar(f.type(), TypeNode.ScalarKind.DATE)
                        || (f.type() instanceof TypeNode.ListOf
                                && isScalar(((TypeNode.ListOf) f.type()).item(), TypeNode.ScalarKind.DATE)),
                f.type() instanceof TypeNode.ListOf
                        && isScalar(((TypeNode.ListOf) f.type()).item(), TypeNode.ScalarKind.DATE_TIME),
                f.password(), writesNull(f, def));
        boolean container = f.type() instanceof TypeNode.ListOf || f.type() instanceof TypeNode.MapOf;
        boolean optional = f.presence() == Presence.OPTIONAL || f.presence() == Presence.OPTIONAL_NULLABLE;
        if (def != null && container && descriptor.bodyContainerDefaults()) {
            // The default is built in the constructor body, so the parameter takes null.
            decided.constructor(descriptor.fieldCell(Presence.OPTIONAL_NULLABLE, false).type().replace(HOLE, valueType),
                    descriptor.absentDefault());
        } else {
            decided.constructor(type, def != null ? def : (optional ? descriptor.absentDefault() : null));
        }
        return decided;
    }

    private boolean writesNull(Model.Field f, @Nullable String def) {
        boolean nullable = f.presence() == Presence.REQUIRED_NULLABLE || f.presence() == Presence.OPTIONAL_NULLABLE;
        boolean required = f.presence() == Presence.REQUIRED_NULLABLE;
        boolean nullDefault = def != null && def.equals(descriptor.defaultForm(ModelDescriptor.DefaultForm.NULL));
        boolean any = f.type() instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) f.type()).kind() == TypeNode.ScalarKind.ANY;
        return nullable && !any && (required || (f.hasDefault() && !nullDefault));
    }

    /** Gives each field the copy method and arguments the descriptor declares. */
    private void addCopies(List<DecidedModel.Field> fields, boolean additional) {
        String prefix = descriptor.copyPrefix();
        if (prefix == null) {
            return;
        }
        for (int i = 0; i < fields.size(); i++) {
            List<String> arguments = new ArrayList<>();
            for (int j = 0; j < fields.size(); j++) {
                String name = fields.get(j).name();
                arguments.add((i == j ? descriptor.copyReplaced() : descriptor.copyCarried()).replace(HOLE, name));
            }
            if (additional) {
                arguments.add(descriptor.copyAdditional());
            }
            String name = fields.get(i).name();
            fields.get(i).copy(prefix + Character.toUpperCase(name.charAt(0)) + name.substring(1), arguments);
        }
    }

    private static boolean isScalar(TypeNode type, TypeNode.ScalarKind kind) {
        return type instanceof TypeNode.Scalar && ((TypeNode.Scalar) type).kind() == kind;
    }

    @Nullable
    private static String byteKind(TypeNode type) {
        if (isBytes(type)) {
            return "scalar";
        }
        if (type instanceof TypeNode.ListOf && isBytes(((TypeNode.ListOf) type).item())) {
            return "list";
        }
        if (type instanceof TypeNode.MapOf && isBytes(((TypeNode.MapOf) type).value())) {
            return "map";
        }
        return null;
    }

    /**
     * The default of a field typed as an enum: the member the default names, written in the
     * descriptor's enum-member form, or null when the field is no enum or has no such default.
     */
    @Nullable
    private String enumMemberDefault(Model.Field f) {
        String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER);
        if (form == null || f.defaultValue() == null || !(f.type() instanceof TypeNode.Ref)) {
            return null;
        }
        ModelId target = ((TypeNode.Ref) f.type()).target();
        Model model = models.get(target);
        if (!(model instanceof EnumModel)) {
            return null;
        }
        List<Model.Member> members = ((EnumModel) model).members();
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).wireValue().equals(f.defaultValue().value())) {
                return ModelDescriptor.fill(form, decisions.typeName(target), decisions.memberName(target, i));
            }
        }
        return null;
    }

    /**
     * True when the language can write the field's default: its literal kind has a pattern, and a
     * decimal is not one the language builds from no literal.
     */
    private boolean writesDefault(TypeNode type, Literal lit) {
        Literal typed = typedLiteral(type, lit);
        if (descriptor.literal(typed.kind()) == null) {
            return false;
        }
        return descriptor.decimalDefaults() || !(type instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) type).kind() == TypeNode.ScalarKind.DECIMAL);
    }

    /**
     * True when the field has a default in the language: the text the pipeline or the run's hooks
     * wrote, or, for a run that supplies no defaults, a default the schema declares.
     */
    private boolean defaulted(@Nullable String def, Model.Field f) {
        return def != null || (!input.decidesDefaults() && f.hasDefault());
    }

    /** The descriptor's annotation of a field whose type is a scalar, as the field's annotation lines. */
    private List<String> annotationLines(TypeNode type) {
        if (type instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) type;
            String line = descriptor.fieldAnnotation(s.kind(), s.wire());
            if (line != null) {
                return Collections.singletonList(input.expandLayout(line));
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
    private String fieldType(ModelId owner, int index, Model.Field f, boolean defaulted) {
        boolean boxed = decisions.boxed(owner, index);
        String base = fieldValueType(owner, index, f);
        boolean container = f.type() instanceof TypeNode.ListOf || f.type() instanceof TypeNode.MapOf;
        if (container && descriptor.nilableContainers()) {
            return descriptor.ifNilableContainer(f.presence()).replace(HOLE, base);
        }
        FieldCell cell = descriptor.fieldCell(f.presence(), defaulted);
        if (boxed && cell.ifIndirect() == IfIndirect.SKIP) {
            return base;
        }
        if (f.type() instanceof TypeNode.Scalar && descriptor.selfNullable(((TypeNode.Scalar) f.type()).kind())) {
            return base;
        }
        return cell.type().replace(HOLE, base);
    }

    /**
     * The documented type of a field: its type with every container item written out, and null added
     * with the descriptor's pattern when the presence cell made the printed type nullable. Without a
     * documentation pattern it is the printed type.
     */
    private String docTypeText(ModelId owner, int index, Model.Field f, String declared, String valueType) {
        if (descriptor.docNullable() == null) {
            return declared;
        }
        String doc = boxedText(typeText(f.type(), true), decisions.boxed(owner, index), owner + " field " + index);
        return declared.equals(valueType) ? doc : descriptor.docNullable().replace(HOLE, doc);
    }

    /**
     * The documented type of the parameter that takes a field: null is added unless the field is
     * required and has no default, the one case in which a caller must pass a value.
     */
    private String paramDocTypeText(ModelId owner, int index, Model.Field f, boolean defaulted) {
        String doc = boxedText(typeText(f.type(), true), decisions.boxed(owner, index), owner + " field " + index);
        if (descriptor.docNullable() == null || (f.presence() == Presence.REQUIRED && !defaulted)) {
            return doc;
        }
        return descriptor.docNullable().replace(HOLE, doc);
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
        return typeText(t, false);
    }

    /**
     * The printed type of a type node. A language that declares bare collections writes a list, set
     * or map as its collection name unless {@code documented}, which writes the items out.
     */
    private String typeText(TypeNode t, boolean documented) {
        if (!documented && descriptor.erasesContainerItems()) {
            if (t instanceof TypeNode.ListOf) {
                return ((TypeNode.ListOf) t).unique() && !descriptor.setName().isEmpty()
                        ? descriptor.setName() : descriptor.listName();
            }
            if (t instanceof TypeNode.MapOf) {
                return ((TypeNode.MapOf) t).freeForm() && descriptor.declaredFreeFormObject() != null
                        ? descriptor.declaredFreeFormObject() : descriptor.mapName();
            }
        }
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            String unformatted = descriptor.unformattedInteger();
            if (s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null) {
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
            return pattern.replace(HOLE, typeText(list.item(), documented));
        }
        if (t instanceof TypeNode.MapOf) {
            if (((TypeNode.MapOf) t).freeForm() && descriptor.declaredFreeFormObject() != null) {
                return descriptor.declaredFreeFormObject();
            }
            return descriptor.mapPattern().replace(HOLE, typeText(((TypeNode.MapOf) t).value(), documented));
        }
        String name = decisions.typeName(((TypeNode.Ref) t).target());
        if (descriptor.qualifiedFieldTypes()) {
            return descriptor.modelReference().replace("{package}", input.expandLayout("{modelPackage}"))
                    .replace(HOLE, name);
        }
        return name;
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
