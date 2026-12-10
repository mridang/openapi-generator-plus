package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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

    private final ModelGraph graph;
    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final Map<String, String> tokens;
    @Nullable
    private ModelId current;

    private ModelRenderer(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor,
            Map<String, String> tokens) {
        this.graph = graph;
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
        ModelRenderer r = new ModelRenderer(graph, decisions, descriptor, tokens);
        Map<ModelId, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            out.put(e.getKey(), r.model(e.getKey(), e.getValue()));
        }
        if (descriptor.variantsExtendTheirUnion()) {
            // A class has one base class: the first union, in name order, to list a variant is its base.
            Set<ModelId> claimed = new java.util.HashSet<>();
            Set<ModelId> byName = new TreeSet<>(Comparator.comparing(ModelId::key));
            byName.addAll(out.keySet());
            for (ModelId id : byName) {
                Model m = graph.models().get(id);
                if (!(m instanceof UnionModel) || ((UnionModel) m).discriminator() == null) {
                    continue;
                }
                List<ModelId> targets = new ArrayList<>();
                for (Model.Variant v : ((UnionModel) m).variants()) {
                    targets.addAll(refsOf(v.type()));
                }
                if (Collections.disjoint(claimed, targets)) {
                    claimed.addAll(targets);
                    Objects.requireNonNull(out.get(id), "decided union").extendedByVariants();
                }
            }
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
                String type = boxedText(variantTypeText(u.variants().get(i).type()), decisions.boxedVariant(id, i),
                        id + " variant " + i);
                printed.add(type);
                types.add(type);
            }
            List<String> names = variantNames(id, types);
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = types.get(i);
                if (descriptor.unionForm() == ModelDescriptor.UnionForm.UNION_TYPE
                        && variants.stream().anyMatch(earlier -> earlier.typeText().equals(type))) {
                    // A union of types names a type once; a variant that prints as an earlier one adds nothing.
                    continue;
                }
                variants.add(new DecidedModel.Variant(names.get(i), v.wireName(), v.discriminatorValue(), type,
                        v.type() instanceof TypeNode.Ref, descriptor.isPlainVariantType(type),
                        descriptor.isAnyVariantType(type)));
            }
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel ? rawTypeText(((EnumModel) m).rawKind()) : null;
        return new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType,
                m instanceof EnumModel ? descriptor.enumClause(((EnumModel) m).rawKind()) : null);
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

    private DecidedModel.Field field(ModelId owner, int index, Model.Field declared, Set<String> printed) {
        Model.Field f = anyIsNullable(declared);
        String type = fieldType(owner, index, f);
        printed.add(type);
        String def = null;
        if (f.defaultValue() != null) {
            def = enumMemberDefault(f);
            if (def == null) {
                def = temporalDefault(f);
            }
            if (def == null) {
                Literal typed = typedLiteral(f.type(), f.defaultValue());
                def = literal(typed);
                printed.add(literalPattern(typed.kind()));
            } else {
                printed.add(def);
            }
        }
        FieldCell cell = descriptor.fieldCell(f.presence());
        String name = decisions.fieldName(owner, index);
        boolean required = f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE;
        boolean nullable = f.presence() == Presence.REQUIRED_NULLABLE || f.presence() == Presence.OPTIONAL_NULLABLE;
        boolean hasDefault = f.defaultValue() != null;
        boolean absentable = !required || hasDefault;
        boolean obsolete = f.deprecated() && (!descriptor.obsoleteSkipsRequired() || absentable);
        boolean guarded = descriptor.guardsRequiredReferences() && f.presence() == Presence.REQUIRED
                && !hasDefault && holdsReference(f.type());
        ModelId enumModel = f.type() instanceof TypeNode.Ref
                && graph.models().get(((TypeNode.Ref) f.type()).target()) instanceof EnumModel
                ? ((TypeNode.Ref) f.type()).target() : null;
        return new DecidedModel.Field(name, argName(name), NamingConvention.CAMEL_CASE.apply(name), f.wireName(), type, fieldValueType(owner, index, f),
                cell.marker(), def, decisions.boxed(owner, index), f.readOnly(), f.writeOnly(), f.doc(),
                equality(name, f), annotationLines(f.type()), required, nullable, absentable, obsolete,
                guarded, f.deprecated(), enumModel).marked(marks(owner, index, f));
    }

    /** The field name as a parameter: camel case, escaped when the language reserves the word. */
    private String argName(String name) {
        String camel = NamingConvention.CAMEL_CASE.apply(name);
        return descriptor.reserved().contains(camel) ? NamePipeline.escapeReserved(camel, descriptor) : camel;
    }

    /** A field of the any type is nullable when the language says the any type holds null. */
    private Model.Field anyIsNullable(Model.Field f) {
        boolean any = f.type() instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) f.type()).kind() == TypeNode.ScalarKind.ANY;
        if (!descriptor.anyIsNullable() || !any) {
            return f;
        }
        boolean required = f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE;
        return new Model.Field(f.wireName(), f.type(), Presence.of(required, true), f.defaultValue(),
                f.readOnly(), f.writeOnly(), f.deprecated(), f.doc());
    }

    /**
     * True when a value of the type can be null in the language without a nullable wrapper: a
     * reference type. A value-type scalar, an enum and a tuple are never null, and the any type
     * accepts null itself.
     */
    private boolean holdsReference(TypeNode t) {
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            return !s.valueType() && s.kind() != TypeNode.ScalarKind.ANY && s.kind() != TypeNode.ScalarKind.NULL;
        }
        if (t instanceof TypeNode.Ref) {
            return !(graph.models().get(((TypeNode.Ref) t).target()) instanceof EnumModel);
        }
        if (t instanceof TypeNode.MapOf && ((TypeNode.MapOf) t).freeForm() && descriptor.declaredFreeFormObject() != null) {
            return false;
        }
        return t instanceof TypeNode.ListOf || t instanceof TypeNode.MapOf;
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

    /**
     * The default of a date or date-time field, written with the descriptor's date or date-time
     * literal pattern when it declares one; null otherwise, or when the text is no date.
     */
    @Nullable
    private String temporalDefault(Model.Field f) {
        Literal value = f.defaultValue();
        if (value == null || !(f.type() instanceof TypeNode.Scalar)) {
            return null;
        }
        TypeNode.ScalarKind kind = ((TypeNode.Scalar) f.type()).kind();
        try {
            if (kind == TypeNode.ScalarKind.DATE && descriptor.literal(Literal.Kind.DATE) != null) {
                java.time.LocalDate date = java.time.LocalDate.parse(value.value());
                return literal(Literal.of(Literal.Kind.DATE, date.toString()));
            }
            if (kind == TypeNode.ScalarKind.DATE_TIME && descriptor.literal(Literal.Kind.DATE_TIME) != null) {
                java.time.OffsetDateTime dateTime = java.time.OffsetDateTime.parse(value.value());
                return literal(Literal.of(Literal.Kind.DATE_TIME, dateTime.format(
                        java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx"))));
            }
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
        return null;
    }

    /**
     * The default of a field that holds an enum, written as the member of the enum when the
     * language's enum default is a member and declares the member form; null otherwise.
     */
    @Nullable
    private String enumMemberDefault(Model.Field f) {
        String form = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER);
        Literal value = f.defaultValue();
        if (form == null || value == null || !descriptor.enumDefaultIsMember() || !(f.type() instanceof TypeNode.Ref)) {
            return null;
        }
        ModelId target = ((TypeNode.Ref) f.type()).target();
        Model model = graph.models().get(target);
        if (!(model instanceof EnumModel)) {
            return null;
        }
        List<Model.Member> members = ((EnumModel) model).members();
        for (int i = 0; i < members.size(); i++) {
            if (members.get(i).wireValue().equals(value.value())) {
                return form.replace("{0}", decisions.typeName(target)).replace("{1}", decisions.memberName(target, i));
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

    /**
     * The printed type of a union variant. A language whose runtime resolves a variant by the name
     * of its type declares a text for a scalar kind that differs from the field's
     * ({@link ModelDescriptor.Builder#variantScalar}); every other node is printed as a field's.
     */
    private String variantTypeText(TypeNode t) {
        if (t instanceof TypeNode.Scalar) {
            String own = descriptor.variantScalarText(((TypeNode.Scalar) t).kind());
            if (own != null) {
                return own;
            }
        } else if (t instanceof TypeNode.ListOf) {
            TypeNode.ListOf list = (TypeNode.ListOf) t;
            String pattern = list.unique() && descriptor.setPattern() != null
                    ? descriptor.setPattern() : descriptor.listPattern();
            return pattern.replace(HOLE, variantTypeText(list.item()));
        } else if (t instanceof TypeNode.MapOf
                && (!((TypeNode.MapOf) t).freeForm() || descriptor.freeFormVariantsAreMaps())) {
            return descriptor.mapPattern().replace(HOLE, variantTypeText(((TypeNode.MapOf) t).value()));
        }
        return typeText(t);
    }

    /**
     * The printed type of a type node held inside a container or a variant: a free-form object there is
     * the map of the any type, not the type the language declares for a free-form field of its own.
     */
    private String nestedTypeText(TypeNode t) {
        if (t instanceof TypeNode.MapOf && ((TypeNode.MapOf) t).freeForm()) {
            return descriptor.mapPattern().replace(HOLE, typeText(((TypeNode.MapOf) t).value()));
        }
        return typeText(t);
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
            return pattern.replace(HOLE, nestedTypeText(list.item()));
        }
        if (t instanceof TypeNode.MapOf) {
            if (((TypeNode.MapOf) t).freeForm() && descriptor.declaredFreeFormObject() != null) {
                return descriptor.declaredFreeFormObject();
            }
            return descriptor.mapPattern().replace(HOLE, nestedTypeText(((TypeNode.MapOf) t).value()));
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
                printed.add(typeText(item));
            }
            return pattern.replace(HOLE, String.join(", ", printed));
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
