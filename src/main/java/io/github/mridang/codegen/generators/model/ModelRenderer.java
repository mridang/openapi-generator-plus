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
                if (o.additionalPropertiesNullable()) {
                    additional = descriptor.fieldCell(Presence.REQUIRED_NULLABLE).type().replace(HOLE, additional);
                }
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
            List<String> texts = variantTexts(u);
            List<String> names = variantNames(id, u);
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = boxedText(texts.get(i), decisions.boxedVariant(id, i), id + " variant " + i);
                printed.add(type);
                variants.add(new DecidedModel.Variant(names.get(i), v.wireName(), v.discriminatorValue(), type));
            }
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel ? rawTypeText(((EnumModel) m).rawKind()) : null;
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType,
                m instanceof UnionModel && ((UnionModel) m).anyOf(),
                m instanceof ObjectModel && ((ObjectModel) m).tuple());
    }

    private List<String> variantTexts(UnionModel u) {
        List<String> texts = new ArrayList<>();
        for (Model.Variant v : u.variants()) {
            texts.add(typeText(v.type()));
        }
        return texts;
    }

    /** The names of a union's variants: from their printed types when the language names them so. */
    private List<String> variantNames(ModelId id, UnionModel u) {
        if (descriptor.variantNamesFromTypes()) {
            return variantNamesOf(variantTexts(u));
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < u.variants().size(); i++) {
            names.add(decisions.variantName(id, i));
        }
        return names;
    }

    /**
     * The variant names of a union whose variants are named from their types: the letters and digits
     * of the printed type with each word capitalised, the container suffix of a list or a map, and a
     * number from 2 on a name an earlier variant holds.
     */
    private List<String> variantNamesOf(List<String> texts) {
        Set<String> taken = new java.util.HashSet<>();
        List<String> names = new ArrayList<>();
        for (String text : texts) {
            StringBuilder name = new StringBuilder();
            boolean startOfWord = true;
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isLetterOrDigit(c)) {
                    name.append(startOfWord ? Character.toUpperCase(c) : c);
                    startOfWord = false;
                } else {
                    startOfWord = true;
                }
            }
            if (text.contains(prefixOf(descriptor.mapPattern()))) {
                name.append(descriptor.variantMapSuffix());
            } else if (text.startsWith(prefixOf(descriptor.listPattern()))) {
                name.append(descriptor.variantListSuffix());
            }
            String stem = name.length() == 0 ? "Value" : name.toString();
            String unique = stem;
            for (int n = 2; !taken.add(unique); n++) {
                unique = stem + n;
            }
            names.add(unique);
        }
        return names;
    }

    private static String prefixOf(String pattern) {
        int hole = pattern.indexOf(HOLE);
        return hole < 0 ? pattern : pattern.substring(0, hole);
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
        Literal given = f.defaultValue() != null ? f.defaultValue() : tagLiteral(f);
        if (given != null) {
            Literal typed = typedLiteral(f.type(), given);
            def = fieldDefault(f, typed);
            if (descriptor.literal(typed.kind()) != null) {
                printed.add(literalPattern(typed.kind()));
            }
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        String name = decisions.fieldName(owner, index);
        return new DecidedModel.Field(name, f.wireName(), type, fieldValueType(owner, index, f),
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc(),
                equality(name, f), annotationLines(f.type()), writesNull(f), codec(f), literalBody(f.wireName()), f.secret(), tupleArity(f),
                f.presence() != Presence.REQUIRED);
    }

    /** The containers from the type down to its leaf, outermost first: true for a list, false for a map. */
    private static List<Boolean> containerLevels(TypeNode type) {
        List<Boolean> levels = new ArrayList<>();
        TypeNode current = type;
        while (current instanceof TypeNode.ListOf || current instanceof TypeNode.MapOf) {
            levels.add(current instanceof TypeNode.ListOf);
            current = current instanceof TypeNode.ListOf
                    ? ((TypeNode.ListOf) current).item() : ((TypeNode.MapOf) current).value();
        }
        return levels;
    }

    private static TypeNode leafOf(TypeNode type) {
        TypeNode current = type;
        while (current instanceof TypeNode.ListOf || current instanceof TypeNode.MapOf) {
            current = current instanceof TypeNode.ListOf
                    ? ((TypeNode.ListOf) current).item() : ((TypeNode.MapOf) current).value();
        }
        return current;
    }

    private static String wireTypeOf(List<Boolean> levels) {
        String wire = "String";
        for (int i = levels.size() - 1; i >= 0; i--) {
            wire = levels.get(i) ? "[" + wire + "]" : "[String: " + wire + "]";
        }
        return wire;
    }

    /** The expression applying {@code fn} to {@code $0}, walking the containers from {@code from} inwards. */
    private static String transformOf(List<Boolean> levels, int from, String fn) {
        if (from >= levels.size()) {
            return "try ObjectSerializer." + fn + "($0)";
        }
        return "try $0." + (levels.get(from) ? "map" : "mapValues") + " { "
                + transformOf(levels, from + 1, fn) + " }";
    }

    /** The scalar a type is, or the scalar of a list or map one level up; null for any other type. */
    @Nullable
    private static TypeNode.Scalar scalarOrItem(TypeNode type) {
        TypeNode t = type instanceof TypeNode.ListOf ? ((TypeNode.ListOf) type).item()
                : type instanceof TypeNode.MapOf ? ((TypeNode.MapOf) type).value() : type;
        return t instanceof TypeNode.Scalar ? (TypeNode.Scalar) t : null;
    }

    /** How the field is read from and written to the wire where its type's own coding is not it. */
    private DecidedModel.WireCodec codec(Model.Field f) {
        if (!descriptor.hasWireCodecs()) {
            return DecidedModel.WireCodec.NONE;
        }
        TypeNode type = f.type();
        TypeNode.Scalar scalar = type instanceof TypeNode.Scalar ? (TypeNode.Scalar) type : null;
        String scalarCodec = scalar == null ? null : descriptor.textCodec(scalar.kind());
        List<Boolean> levels = containerLevels(type);
        TypeNode leaf = leafOf(type);
        String itemCodec = levels.isEmpty() || !(leaf instanceof TypeNode.Scalar) ? null
                : descriptor.textCodec(((TypeNode.Scalar) leaf).kind());
        boolean unique = type instanceof TypeNode.ListOf && ((TypeNode.ListOf) type).unique();
        boolean items = itemCodec != null && !unique;
        String codec = scalarCodec != null ? scalarCodec : itemCodec;
        boolean text = scalarCodec != null || items;
        TypeNode.ScalarKind kind = scalar == null ? null : scalar.kind();
        // A number with no format prints as the language's plain number, not its exact decimal.
        boolean decimal = kind == TypeNode.ScalarKind.DECIMAL && scalar != null
                && typeText(scalar).equals(descriptor.scalarText(TypeNode.ScalarKind.DECIMAL));
        boolean decimalNumber = decimal && scalar != null && scalar.wire() == TypeNode.Wire.JSON_NUMBER;
        boolean decimalString = decimal && !decimalNumber;
        String narrowText = descriptor.narrowIntegerText();
        boolean narrow = decimalNumber
                || (scalar != null && narrowText != null && narrowText.equals(typeText(scalar)));
        TypeNode.Scalar addressed = scalarOrItem(type);
        TypeNode.ScalarKind addressKind = addressed == null ? null : addressed.kind();
        String address = f.addressFormat();
        boolean ip = address != null;
        boolean uuids = !levels.isEmpty() && addressKind == TypeNode.ScalarKind.UUID;
        String decode = text ? "decode" + codec : "";
        String encode = text ? "encode" + codec : "";
        return new DecidedModel.WireCodec(scalarCodec != null, items, f.presence() != Presence.REQUIRED,
                kind == TypeNode.ScalarKind.DATE, decode, encode,
                items ? wireTypeOf(levels) : "", items ? transformOf(levels, 0, decode) : "",
                items ? transformOf(levels, 1, decode) : "", items ? transformOf(levels, 0, encode) : "",
                items ? transformOf(levels, 1, encode) : "",
                decimalString, narrow, decimalNumber ? "DecimalNumber" : "Int32", ip,
                address == null ? "" : address, uuids);
    }

    /** The text as the body of a string literal: the descriptor's literal without its one-character quotes. */
    private String literalBody(String text) {
        String literal = descriptor.stringLiteral(text);
        return literal.substring(1, literal.length() - 1);
    }

    /** The arity of the tuple a field names, when the language has helpers for it, or null. */
    @Nullable
    private Integer tupleArity(Model.Field f) {
        if (!descriptor.hasWireCodecs() || !(f.type() instanceof TypeNode.Ref)) {
            return null;
        }
        Model target = models.get(((TypeNode.Ref) f.type()).target());
        if (!(target instanceof ObjectModel) || !((ObjectModel) target).tuple()) {
            return null;
        }
        int arity = ((ObjectModel) target).fields().size();
        return arity < 2 || arity > 8 ? null : arity;
    }

    /** Whether a null of the field is written as an explicit null (D222). */
    private static boolean writesNull(Model.Field f) {
        return f.presence() == Presence.REQUIRED_NULLABLE
                || (f.presence() == Presence.OPTIONAL_NULLABLE && f.defaultValue() != null);
    }

    /** The printed default of a field: its literal, in the forms the descriptor declares; null when none is written. */
    @Nullable
    private String fieldDefault(Model.Field f, Literal typed) {
        return renderDefault(f.type(), typed, false);
    }

    /**
     * The printed form of a default literal of a value of {@code type}. A literal a language has no
     * form for is not written, and a container or model that holds one is not written either. An enum
     * value is the enum's member where the language writes members ({@code enumMemberFieldDefaults}), or
     * the raw value given to the enum's initializer ({@code rawEnumDefaults}); a list, a map, a model
     * and a union are written only by a language that declares {@code emptyContainerDefaults}.
     */
    @Nullable
    private String renderDefault(TypeNode type, Literal lit, boolean nested) {
        Literal typed = typedLiteral(type, lit);
        switch (typed.kind()) {
            case EMPTY_LIST: {
                boolean unique = type instanceof TypeNode.ListOf && ((TypeNode.ListOf) type).unique();
                String form = descriptor.defaultForm(
                        unique && descriptor.defaultForm(ModelDescriptor.DefaultForm.SET) != null
                                ? ModelDescriptor.DefaultForm.SET : ModelDescriptor.DefaultForm.LIST);
                return form == null || !descriptor.emptyContainerDefaults() ? null : ModelDescriptor.fill(form, "");
            }
            case EMPTY_MAP: {
                if (isDeclaredFreeForm(type)) {
                    return null;
                }
                String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.EMPTY_MAP);
                return form == null || !descriptor.emptyContainerDefaults() ? null : form;
            }
            case LIST:
                return listDefault(type, typed);
            case MAP:
                return mapDefault(type, typed);
            case OBJECT:
                return objectDefault(type, typed);
            case UNION:
                return unionDefault(type, typed);
            default:
                return valueDefault(type, typed, nested);
        }
    }

    @Nullable
    private String listDefault(TypeNode type, Literal lit) {
        if (!(type instanceof TypeNode.ListOf) || !descriptor.emptyContainerDefaults()) {
            return null;
        }
        TypeNode.ListOf list = (TypeNode.ListOf) type;
        List<String> items = new ArrayList<>();
        for (Literal item : lit.items()) {
            String text = renderDefault(list.item(), item, true);
            if (text == null) {
                return null;
            }
            items.add(text);
        }
        String set = descriptor.defaultForm(ModelDescriptor.DefaultForm.SET);
        String form = list.unique() && set != null ? set : descriptor.defaultForm(ModelDescriptor.DefaultForm.LIST);
        return form == null ? null : ModelDescriptor.fill(form, String.join(descriptor.defaultSeparator(), items));
    }

    /** True when a map prints as the language's own free-form object type, which no map literal builds. */
    private boolean isDeclaredFreeForm(TypeNode type) {
        return type instanceof TypeNode.MapOf && ((TypeNode.MapOf) type).freeForm()
                && descriptor.declaredFreeFormObject() != null;
    }

    @Nullable
    private String mapDefault(TypeNode type, Literal lit) {
        if (isDeclaredFreeForm(type)) {
            return null;
        }
        String entryForm = descriptor.defaultForm(ModelDescriptor.DefaultForm.MAP_ENTRY);
        String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.MAP);
        if (!(type instanceof TypeNode.MapOf) || !descriptor.emptyContainerDefaults() || entryForm == null
                || form == null) {
            return null;
        }
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<String, Literal> e : lit.entries().entrySet()) {
            String value = renderDefault(((TypeNode.MapOf) type).value(), e.getValue(), true);
            if (value == null) {
                return null;
            }
            pairs.add(ModelDescriptor.fill(entryForm, descriptor.stringLiteral(e.getKey()), value));
        }
        return ModelDescriptor.fill(form, String.join(descriptor.defaultSeparator(), pairs));
    }

    @Nullable
    private String objectDefault(TypeNode type, Literal lit) {
        Model target = type instanceof TypeNode.Ref ? models.get(((TypeNode.Ref) type).target()) : null;
        String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL);
        String fieldForm = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_FIELD);
        if (!(target instanceof ObjectModel) || !descriptor.emptyContainerDefaults() || form == null
                || fieldForm == null) {
            return null;
        }
        ObjectModel object = (ObjectModel) target;
        List<String[]> given = new ArrayList<>();
        for (int i = 0; i < object.fields().size(); i++) {
            Model.Field f = object.fields().get(i);
            Literal value = lit.entries().get(f.wireName());
            if (value == null) {
                continue;
            }
            String text = renderDefault(f.type(), value, true);
            if (text == null) {
                return null;
            }
            boolean optional = f.presence() != Presence.REQUIRED;
            given.add(new String[] {decisions.fieldName(object.id(), i), text, optional ? "1" : "0"});
        }
        if (descriptor.requiredArgumentsFirst()) {
            given.sort((a, b) -> a[2].compareTo(b[2]));
        }
        List<String> arguments = new ArrayList<>();
        for (String[] g : given) {
            arguments.add(ModelDescriptor.fill(fieldForm, g[0], g[1]));
        }
        String empty = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_EMPTY);
        if (arguments.isEmpty() && empty != null) {
            return ModelDescriptor.fill(empty, decisions.typeName(object.id()));
        }
        return ModelDescriptor.fill(form, decisions.typeName(object.id()),
                String.join(descriptor.modelFieldSeparator(), arguments));
    }

    @Nullable
    private String unionDefault(TypeNode type, Literal lit) {
        Model target = type instanceof TypeNode.Ref ? models.get(((TypeNode.Ref) type).target()) : null;
        String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.UNION);
        if (!(target instanceof UnionModel) || !descriptor.emptyContainerDefaults() || form == null
                || lit.items().isEmpty()) {
            return null;
        }
        UnionModel union = (UnionModel) target;
        Model.Variant variant = union.variants().get(lit.branch());
        String variantType = typeText(variant.type());
        if (!wrapsUnionDefault(variantType)) {
            return null;
        }
        String inner = renderDefault(variant.type(), lit.items().get(0), true);
        if (inner == null) {
            return null;
        }
        return ModelDescriptor.fill(form, decisions.typeName(union.id()), inner,
                variantNames(union.id(), union).get(lit.branch()));
    }

    /** Whether a union default may wrap a variant of the printed type: any, or only the scalars named. */
    private boolean wrapsUnionDefault(String variantType) {
        if (descriptor.unionDefaultScalars().isEmpty()) {
            return true;
        }
        for (TypeNode.ScalarKind kind : descriptor.unionDefaultScalars()) {
            if (descriptor.scalarText(kind).equals(variantType)) {
                return true;
            }
        }
        return false;
    }

    /** A scalar, a date or an enum member as a default. */
    @Nullable
    private String valueDefault(TypeNode type, Literal typed, boolean nested) {
        Model target = type instanceof TypeNode.Ref ? models.get(((TypeNode.Ref) type).target()) : null;
        if (target instanceof EnumModel && descriptor.enumMemberFieldDefaults()) {
            EnumModel en = (EnumModel) target;
            String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER);
            for (int i = 0; form != null && i < en.members().size(); i++) {
                if (en.members().get(i).wireValue().equals(typed.value())) {
                    return ModelDescriptor.fill(form, decisions.typeName(en.id()), decisions.memberName(en.id(), i));
                }
            }
        }
        if (target instanceof EnumModel && descriptor.rawEnumDefaults()) {
            EnumModel en = (EnumModel) target;
            String typeName = decisions.typeName(en.id());
            String raw = descriptor.enumRawType(en.rawKind());
            if (raw != null && raw.isEmpty()) {
                for (int i = 0; i < en.members().size(); i++) {
                    if (en.members().get(i).wireValue().equals(typed.value())) {
                        String member = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER);
                        return member == null ? literal(typed)
                                : ModelDescriptor.fill(member, typeName, decisions.memberName(en.id(), i));
                    }
                }
            }
            String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_RAW_VALUE);
            if (form != null) {
                return ModelDescriptor.fill(form, typeName, literal(typed));
            }
        }
        if (type instanceof TypeNode.Scalar && typed.kind() != Literal.Kind.STRING
                && ((TypeNode.Scalar) type).kind() == TypeNode.ScalarKind.DECIMAL && nested
                && !descriptor.decimalElementDefaults()) {
            return null;
        }
        if (type instanceof TypeNode.Scalar && typed.kind() == Literal.Kind.STRING) {
            String date = dateDefault(((TypeNode.Scalar) type).kind(), typed.value());
            if (date != null) {
                return date;
            }
        }
        return literal(typed);
    }

    /** A date or date-time default in the descriptor's native form, or null when it declares none. */
    @Nullable
    private String dateDefault(TypeNode.ScalarKind kind, String text) {
        String form = descriptor.defaultForm(kind == TypeNode.ScalarKind.DATE
                ? ModelDescriptor.DefaultForm.DATE : ModelDescriptor.DefaultForm.DATE_TIME);
        if (form == null || (kind != TypeNode.ScalarKind.DATE && kind != TypeNode.ScalarKind.DATE_TIME)) {
            return null;
        }
        try {
            if (kind == TypeNode.ScalarKind.DATE) {
                java.time.LocalDate date = java.time.LocalDate.parse(text);
                return ModelDescriptor.fill(form, text, Integer.toString(date.getYear()),
                        Integer.toString(date.getMonthValue()), Integer.toString(date.getDayOfMonth()));
            }
            java.time.OffsetDateTime at = java.time.OffsetDateTime.parse(text);
            java.math.BigDecimal seconds = java.math.BigDecimal.valueOf(at.toEpochSecond())
                    .add(java.math.BigDecimal.valueOf(at.getNano(), 9)).stripTrailingZeros();
            return ModelDescriptor.fill(form, text, seconds.toPlainString());
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /**
     * The default a discriminated subtype gives its discriminator field: the value its discriminator maps
     * it to, as a string or as the member of the enum the field names, when the language writes it
     * ({@code discriminatorOnVariant}); null otherwise.
     */
    @Nullable
    private Literal tagLiteral(Model.Field f) {
        if (f.tag() == null || !descriptor.discriminatorOnVariant()) {
            return null;
        }
        if (f.type() instanceof TypeNode.Scalar && ((TypeNode.Scalar) f.type()).kind() == TypeNode.ScalarKind.STRING) {
            return Literal.of(Literal.Kind.STRING, f.tag());
        }
        Model target = f.type() instanceof TypeNode.Ref ? models.get(((TypeNode.Ref) f.type()).target()) : null;
        if (target instanceof EnumModel) {
            EnumModel en = (EnumModel) target;
            for (Model.Member m : en.members()) {
                if (m.wireValue().equals(f.tag())) {
                    return Literal.of(en.rawKind(), f.tag());
                }
            }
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
