package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.files.GenerationPool;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.TreeMap;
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

    /** A date and time with milliseconds and an offset, as the literals write it. */
    static final java.time.format.DateTimeFormatter MILLISECONDS =
            java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSxxx");

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final String HOLE = "{0}";

    private final ModelGraph graph;
    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final Map<String, String> tokens;
    private Map<String, String> discriminatorDefaults = Collections.emptyMap();
    @Nullable
    private ModelId current;

    private ModelRenderer(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor,
            Map<String, String> tokens) {
        this.graph = graph;
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.tokens = tokens;
    }

    /**
     * The tuple components of {@code graph}, in component order, as the language writes them: the
     * positional type text and one printed type and sample value per item.
     */
    public static Map<String, DecidedTuple> renderTuples(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor, Map<String, String> tokens, PipelineInput input) {
        ModelRenderer r = new ModelRenderer(graph, decisions, descriptor, tokens);
        Map<String, DecidedTuple> out = new LinkedHashMap<>();
        for (Map.Entry<String, TypeNode.Tuple> e : graph.tuples().entrySet()) {
            List<DecidedTuple.Item> items = new ArrayList<>();
            List<TypeNode> nodes = e.getValue().items();
            for (int i = 0; i < nodes.size(); i++) {
                String text = r.typeText(nodes.get(i));
                items.add(new DecidedTuple.Item(i + 1, text, r.sample(nodes.get(i), text), i == nodes.size() - 1));
            }
            out.put(e.getKey(), new DecidedTuple(e.getKey(), NamePipeline.typeName(e.getKey(), descriptor, input),
                    r.typeText(e.getValue()), items));
        }
        return out;
    }

    /** A sample value of an item: its scalar kind's sample literal, otherwise the descriptor's default sample. */
    private String sample(TypeNode node, String typeText) {
        if (node instanceof TypeNode.Scalar scalar) {
            String literal = descriptor.sampleLiteral(scalar.kind());
            if (literal != null) {
                return literal;
            }
        }
        String pattern = descriptor.sampleDefault();
        return pattern == null ? "" : pattern.replace(HOLE, typeText);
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
        return render(graph, decisions, descriptor, tokens, Collections.<String, String>emptyMap());
    }

    /**
     * Renders every model of {@code graph} as above, with the schema each discriminated schema falls back
     * to when no mapping value matches ({@code defaultMapping}, by schema name; the parser keeps none).
     */
    public static Map<ModelId, DecidedModel> render(ModelGraph graph, ModelDecisions decisions,
            ModelDescriptor descriptor, Map<String, String> tokens, Map<String, String> discriminatorDefaults) {
        Map<ModelId, DecidedModel> out = new LinkedHashMap<>();
        Derived derived = new Derived();
        // A renderer remembers what it derived from the graph, so each part of the models has one of its own. What
        // takes a walk over every model is derived once for them all.
        for (List<DecidedModel> part : GenerationPool.shared().map(partsOf(graph), models -> {
            ModelRenderer own = new ModelRenderer(graph, decisions, descriptor, tokens);
            own.discriminatorDefaults = discriminatorDefaults;
            own.derived = derived;
            List<DecidedModel> views = new ArrayList<>(models.size());
            for (Map.Entry<ModelId, Model> e : models) {
                views.add(own.model(e.getKey(), e.getValue()));
            }
            return views;
        })) {
            for (DecidedModel view : part) {
                out.put(view.id(), view);
            }
        }
        ModelRenderer r = new ModelRenderer(graph, decisions, descriptor, tokens);
        r.discriminatorDefaults = discriminatorDefaults;
        r.derived = derived;
        for (Map.Entry<ModelId, DecidedModel> e : out.entrySet()) {
            String raw = e.getValue().rawType();
            e.getValue().rawPrimitive(raw != null && descriptor.comparedByIdentity().contains(raw));
        }
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            DecidedModel view = out.get(e.getKey());
            if (view != null && (e.getValue() instanceof ObjectModel || e.getValue() instanceof UnionModel)) {
                out.put(e.getKey(), view.withNestedEnums(r.nestedEnums(e.getValue(), out)));
            }
        }
        if (descriptor.annotationReference() != null) {
            for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
                DecidedModel view = out.get(e.getKey());
                if (view != null) {
                    r.annotate(e.getValue(), view, out);
                }
            }
        }
        return out;
    }

    /** The number of models one unit of the pool renders. */
    private static final int PART = 512;

    /** The models of the graph in their order, cut into parts that are rendered independently. */
    private static List<List<Map.Entry<ModelId, Model>>> partsOf(ModelGraph graph) {
        List<Map.Entry<ModelId, Model>> all = new ArrayList<>(graph.models().entrySet());
        List<List<Map.Entry<ModelId, Model>>> parts = new ArrayList<>();
        for (int from = 0; from < all.size(); from += PART) {
            parts.add(all.subList(from, Math.min(all.size(), from + PART)));
        }
        return parts;
    }

    /** Writes the type annotations and the runtime types of a model's fields. */
    private void annotate(Model m, DecidedModel view, Map<ModelId, DecidedModel> rendered) {
        if (!(m instanceof ObjectModel o)) {
            return;
        }
        for (int i = 0; i < o.fields().size() && i < view.fields().size(); i++) {
            Model.Field f = anyIsNullable(o.fields().get(i));
            StringBuilder open = new StringBuilder();
            StringBuilder close = new StringBuilder();
            TypeNode inner = f.type();
            while (inner instanceof TypeNode.ListOf || inner instanceof TypeNode.MapOf) {
                TypeNode next = inner instanceof TypeNode.ListOf ? ((TypeNode.ListOf) inner).item()
                        : ((TypeNode.MapOf) inner).value();
                String pattern = containerPattern(inner);
                int hole = pattern.indexOf(HOLE);
                if (hole < 0) {
                    break;
                }
                open.append(pattern, 0, hole);
                close.insert(0, pattern.substring(hole + HOLE.length()));
                inner = next;
            }
            DecidedModel inline = inner instanceof TypeNode.Ref && isInlineEnum(((TypeNode.Ref) inner).target())
                    ? rendered.get(((TypeNode.Ref) inner).target()) : null;
            String runtime = null;
            if (f.type() instanceof TypeNode.Scalar) {
                TypeNode.Scalar s = (TypeNode.Scalar) f.type();
                runtime = descriptor.runtimeScalar(s.kind(), s.wire());
            }
            DecidedModel.Field field = view.fields().get(i);
            String cell = token(cell(f, declaresDefault(f)).type())
                    .replace(HOLE, annotationText(f.type(), false));
            field.annotated(new DecidedModel.Annotation(cell, runtime == null ? typeText(f.type()) : runtime,
                    inline == null ? "" : open.toString(), inline == null ? "" : close.toString(), inline));
        }
        TypeNode extra = o.additionalProperties();
        String additional = extra == null ? descriptor.scalarText(TypeNode.ScalarKind.ANY)
                : annotationText(extra, false);
        if (extra != null && o.additionalNullable()) {
            additional = descriptor.fieldCell(Presence.REQUIRED_NULLABLE).type().replace(HOLE, additional);
        }
        view.annotations(additional);
    }

    private static boolean refers(TypeNode t) {
        if (t instanceof TypeNode.ListOf listOf) {
            return refers(listOf.item());
        }
        if (t instanceof TypeNode.MapOf mapOf) {
            return refers(mapOf.value());
        }
        return t instanceof TypeNode.Ref;
    }

    private boolean isInlineEnum(ModelId id) {
        return id.key().indexOf('#') >= 0 && graph.models().get(id) instanceof EnumModel;
    }

    private String containerPattern(TypeNode t) {
        if (t instanceof TypeNode.ListOf listOf) {
            return printsAsSet(listOf)
                    ? Objects.requireNonNull(descriptor.setPattern()) : descriptor.listPattern();
        }
        return descriptor.mapPattern();
    }

    /**
     * A type as a type annotation writes it: a model by the descriptor's annotation reference, an inline
     * enum held directly by its nested reference, and one held in a container by the union of its members.
     */
    private String annotationText(TypeNode t, boolean contained) {
        if (!refers(t)) {
            return typeText(t);
        }
        if (t instanceof TypeNode.ListOf || t instanceof TypeNode.MapOf) {
            String pattern = containerPattern(t);
            TypeNode item = t instanceof TypeNode.ListOf listOf ? listOf.item()
                    : ((TypeNode.MapOf) t).value();
            return pattern.indexOf(HOLE) < 0 ? pattern : pattern.replace(HOLE, annotationText(item, true));
        }
        if (!(t instanceof TypeNode.Ref ref)) {
            return typeText(t);
        }
        ModelId target = ref.target();
        String name = decisions.typeName(target);
        if (!isInlineEnum(target)) {
            return Objects.requireNonNull(descriptor.annotationReference()).replace("{module}", tokens.getOrDefault("moduleName", "")).replace(HOLE, name);
        }
        if (!contained) {
            return descriptor.annotationNestedReference().replace(HOLE, name);
        }
        EnumModel en = (EnumModel) Objects.requireNonNull(graph.models().get(target));
        List<String> members = new ArrayList<>();
        for (int i = 0; i < en.members().size(); i++) {
            members.add(descriptor.annotationEnumMember().replace(HOLE, decisions.memberName(target, i)));
        }
        return String.join(descriptor.annotationEnumSeparator(), members);
    }

    /** The models a type refers to, through its containers. */
    private static List<ModelId> refsOf(TypeNode t) {
        return switch (t) {
            case TypeNode.Ref ref -> Collections.singletonList(ref.target());
            case TypeNode.ListOf list -> refsOf(list.item());
            case TypeNode.MapOf map -> refsOf(map.value());
            case TypeNode.Scalar _, TypeNode.Tuple _ -> Collections.emptyList();
        };
    }

    private DecidedModel model(ModelId id, Model m) {
        current = id;
        Set<String> printed = new TreeSet<>();
        List<TypeRef> types = new ArrayList<>();
        List<DecidedModel.Field> fields = new ArrayList<>();
        List<DecidedModel.Member> members = new ArrayList<>();
        List<DecidedModel.Variant> variants = new ArrayList<>();
        String parent = null;
        String discriminator = null;
        String wrapped = null;
        String additional = null;
        String additionalValue = null;
        String defaultText = null;
        DecidedModel.Kind kind;
        String form;
        if (m instanceof ObjectModel o) {
            kind = DecidedModel.Kind.OBJECT;
            form = descriptor.objectForm().name();
            discriminator = o.discriminator();
            ModelId parentId = parentOf(o);
            if (parentId != null) {
                parent = decisions.typeName(parentId);
                if (descriptor.parentForm() != ModelDescriptor.ParentForm.UNION) {
                    // A language that makes the parent the union of its subtypes never names it in a child.
                    types.add(importRef(id, parent, new TypeNode.Ref(parentId)));
                }
            }
            Set<String> taken = inheritedFields(o);
            if (o.parent() == null && o.discriminator() != null) {
                for (DecidedModel.Variant subtype : subtypes(o)) {
                    variants.add(subtype);
                    ModelId subtypeId = ModelId.of(subtype.wireName());
                    if (descriptor.parentForm() == ModelDescriptor.ParentForm.UNION
                            && graph.models().containsKey(subtypeId)) {
                        types.add(importRef(id, subtype.typeText(), new TypeNode.Ref(subtypeId)));
                    }
                }
            }
            if (o.additionalProperties() != null) {
                additional = typeText(o.additionalProperties());
                additionalValue = additional;
                printed.add(additional);
                types.add(importRef(id, additional, o.additionalProperties()));
                if (o.additionalNullable()) {
                    additional = descriptor.fieldCell(Presence.REQUIRED_NULLABLE).type().replace(HOLE, additional);
                }
            }
            for (int i = 0; i < o.fields().size(); i++) {
                DecidedModel.Field decided = field(id, i, o.fields().get(i), printed);
                fields.add(taken.contains(decided.wireName()) ? decided.withInherited() : decided);
                types.add(importRef(id, decided.typeText(), o.fields().get(i).type()));
            }
        } else if (m instanceof EnumModel en) {
            kind = DecidedModel.Kind.ENUM;
            form = descriptor.enumForm().name();
            if (en.defaultValue() != null) {
                defaultText = literal(en.defaultValue());
            }
            printed.add(literalPattern(en.rawKind()));
            for (int i = 0; i < en.members().size(); i++) {
                Model.Member member = en.members().get(i);
                members.add(new DecidedModel.Member(decisions.memberName(id, i),
                        literal(Literal.of(en.rawKind(), member.wireValue())), member.wireValue(), member.doc()));
            }
        } else {
            UnionModel u = (UnionModel) m;
            kind = DecidedModel.Kind.UNION;
            form = descriptor.unionForm().name();
            discriminator = u.discriminator();
            if (discriminator != null && descriptor.unionOwnsVariants() && !ownedVariants().containsValue(id)) {
                discriminator = null;
                // A variant extends one union only, so this one wraps them and reads the property itself.
                wrapped = u.inclusive() || u.discriminatorMapping().isEmpty() ? null : u.discriminator();
            }
            for (int i = 0; i < u.variants().size(); i++) {
                Model.Variant v = u.variants().get(i);
                String type = boxedText(variantTypeText(v.type()), decisions.boxedVariant(id, i), id + " variant " + i);
                if (descriptor.unionForm() == ModelDescriptor.UnionForm.UNION_TYPE
                        && variants.stream().anyMatch(earlier -> earlier.typeText().equals(type))) {
                    // A union of types names a type once; a variant that prints as an earlier one adds nothing.
                    continue;
                }
                printed.add(type);
                TypeRef variantRef = importRef(id, type, v.type());
                // A variant that leads back to its own alias is left out of the alias and never printed.
                boolean leftOut = !classBacked().contains(id) && v.type() instanceof TypeNode.Ref
                        && reachesThroughAliases(((TypeNode.Ref) v.type()).target(), id);
                // A language that decodes a scalar member from its value prints it only where its template says so.
                if (!leftOut && (descriptor.primitiveUnionMembers() || !variantRef.models().isEmpty())) {
                    types.add(variantRef);
                }
                variants.add(new DecidedModel.Variant(decisions.variantName(id, i), v.wireName(),
                        v.discriminatorValue(), type, v.type() instanceof TypeNode.Ref, extendsUnion(id, v.type()),
                        descriptor.isPlainVariantType(type), descriptor.isAnyVariantType(type))
                        .discriminatorValueLiteral(descriptor.stringBody(v.discriminatorValue()))
                        .classBacked(v.type() instanceof TypeNode.Ref
                                && classBacked().contains(((TypeNode.Ref) v.type()).target()))
                        .holdingAnyValue(holdsAnyValue(v.type()))
                        .tupleReference(v.type() instanceof TypeNode.Ref && positional(((TypeNode.Ref) v.type()).target()))
                        .holdingRawBytes(v.type() instanceof TypeNode.Scalar
                                && ((TypeNode.Scalar) v.type()).kind() == TypeNode.ScalarKind.BYTES)
                        .freeForm(v.type() instanceof TypeNode.MapOf && ((TypeNode.MapOf) v.type()).freeForm()
                                ? descriptor.scalarText(TypeNode.ScalarKind.ANY) : null));
            }
            checkVariants(id, variants);
            numberVariantTypes(variants);
        }
        String fileName = decisions.fileName(id);
        String rawType = m instanceof EnumModel enumModel ? rawTypeText(enumModel.rawKind()) : null;
        if (rawType != null) {
            types.add(TypeRef.of(rawType, Collections.<ModelId>emptyList(), Collections.<String>emptyList()));
        }
        List<DecidedModel.Mapping> mapping = new ArrayList<>();
        Shape additionalShape = null;
        boolean alias = false;
        List<String> aliasTypes = new ArrayList<>();
        if (m instanceof ObjectModel o) {
            if (discriminator != null) {
                mapping = mapping(o.discriminatorMapping(), variants);
            }
            if (o.additionalProperties() != null && typedAdditional(m)) {
                additionalShape = shape(o.additionalProperties(), o.additionalNullable());
            }
        } else if (m instanceof UnionModel unionModel) {
            // A union that maps no value is matched by the shape of its variants, so it lists none.
            if (discriminator != null && !unionModel.discriminatorMapping().isEmpty()) {
                mapping = mapping(unionModel.discriminatorMapping(), variants);
            }
            alias = !classBacked().contains(id);
            if (alias) {
                aliasTypes = aliasTypes(id, unionModel);
            }
        }
        DecidedModel view = new DecidedModel(id, kind, decisions.typeName(id), fileName, path(fileName), form,
                m.doc(), parent, discriminator, additional, defaultText, decisions.equatable(id),
                decisions.hashable(id), imports(printed), fields, members, variants, rawType,
                m instanceof EnumModel enumModel ? descriptor.enumClause(enumModel.rawKind()) : null,
                m instanceof ObjectModel objectModel && objectModel.parent() != null,
                m instanceof EnumModel enumModel && integerKind(enumModel.rawKind()), new ArrayList<>(),
                additionalMapType(m, additional), typedAdditional(m), m instanceof UnionModel unionModel && unionModel.inclusive());
        String defaultVariant = null;
        String defaultTarget = discriminator == null && wrapped == null ? null : discriminatorDefaults.get(id.key());
        if (defaultTarget != null && graph.models().containsKey(ModelId.of(defaultTarget))) {
            defaultVariant = decisions.typeName(ModelId.of(defaultTarget));
        }
        if (wrapped != null) {
            List<DecidedModel.Mapping> selected = mapping(((UnionModel) m).discriminatorMapping(), variants);
            if (defaultVariant == null && defaultTarget != null) {
                defaultVariant = plainVariantType(defaultTarget, variants);
            }
            view.dispatching(wrapped, DecidedModel.merged(selected, plainMapping(m, variants)), defaultVariant);
            defaultVariant = null;
        }
        boolean backed = rawType == null || descriptor.backedEnumType(rawType);
        DecidedModel done = view.codec(mapping, additionalShape, alias, aliasTypes)
                .plainMapping(plainMapping(m, variants))
                .aliasedAs(decisions.aliasSuffix(id))
                .referencing(modelFiles(id, m))
                .printing(types)
                .composedBy(composed(id, mapping))
                .rawKind(m instanceof EnumModel enumModel ? enumModel.rawKind() : null)
                .positional(m instanceof ObjectModel objectModel && objectModel.positional())
                .parentDiscriminator(parentDiscriminator(m))
                .discriminatorSpelled(descriptor)
                .parentFile(parentFile(m))
                .nullableUnion(m instanceof UnionModel unionModel && unionModel.nullable())
                .genericArity(m instanceof ObjectModel objectModel && objectModel.positional()
                        && descriptor.hasGenericTuple(objectModel.fields().size())
                        ? objectModel.fields().size() : null)
                .additionalValueType(additionalValue)
                .extras(backed, defaultVariant, m instanceof ObjectModel objectModel && objectModel.closed(),
                        descriptor.copyKept(), descriptor.copyReplaced())
                .facts(decisions.defaultable(id), namesModels(m));
        return done.printing(types);
    }

    /**
     * The map type of the additional properties of an object: of the declared value type, or of the any
     * type when the schema allows any extra property; null for a model that is not an object.
     */
    @Nullable
    private String additionalMapType(Model m, @Nullable String additional) {
        if (!(m instanceof ObjectModel o)) {
            return null;
        }
        String value = additional != null ? additional : descriptor.scalarText(TypeNode.ScalarKind.ANY);
        if (o.additionalProperties() != null && o.additionalNullable() && !descriptor.docNullSuffix().isEmpty()) {
            // The documentation type marks a nullable value with the language's suffix, not its cell.
            value = typeText(o.additionalProperties()) + descriptor.docNullSuffix();
        }
        return descriptor.mapPattern().replace(HOLE, value);
    }

    /**
     * True when a declaration of the model names another model that is declared in a file of its own: a
     * field, a variant or the value of an additional property refers to one, directly or in containers.
     */
    private boolean namesModels(Model m) {
        List<TypeNode> types = new ArrayList<>();
        if (m instanceof ObjectModel o) {
            o.fields().forEach(f -> types.add(f.type()));
            if (o.additionalProperties() != null) {
                types.add(o.additionalProperties());
            }
            // A discriminated base is declared as the union of its subtypes.
            if (o.parent() == null && o.discriminator() != null && !subtypes(o).isEmpty()) {
                return true;
            }
        } else if (m instanceof UnionModel unionModel) {
            unionModel.variants().forEach(v -> types.add(v.type()));
        }
        return types.stream().anyMatch(this::namesModel);
    }

    private boolean namesModel(TypeNode t) {
        return switch (t) {
            case TypeNode.Ref ref -> ref.target().key().indexOf('#') < 0;
            case TypeNode.ListOf list -> namesModel(list.item());
            case TypeNode.MapOf map -> namesModel(map.value());
            case TypeNode.Tuple tuple -> tuple.items().stream().anyMatch(this::namesModel);
            case TypeNode.Scalar _ -> false;
        };
    }

    /** The mappings of a base that select a model composing it, so decoding one yields a subtype. */
    private List<DecidedModel.Mapping> composed(ModelId base, List<DecidedModel.Mapping> mapping) {
        Set<String> children = childrenByParent().getOrDefault(base, java.util.Collections.emptySet());
        return mapping.stream().filter(e -> children.contains(e.typeName())).toList();
    }

    /** The type names of the models that compose each model, read once from the graph instead of once per base. */
    private Map<ModelId, Set<String>> childrenByParent() {
        Map<ModelId, Set<String>> known = childrenByParent;
        if (known == null) {
            known = new java.util.HashMap<>();
            for (Model m : graph.models().values()) {
                ModelId parent = m instanceof ObjectModel objectModel ? objectModel.parent() : null;
                if (parent != null) {
                    known.computeIfAbsent(parent, k -> new java.util.HashSet<>()).add(decisions.typeName(m.id()));
                }
            }
            childrenByParent = known;
        }
        return known;
    }

    @Nullable
    private Map<ModelId, Set<String>> childrenByParent;

    /** The files of the other declared models that a model names, sorted by the name of the model. */
    private List<String> modelFiles(ModelId id, Model m) {
        Map<String, String> files = new TreeMap<>();
        List<TypeNode> types = new ArrayList<>();
        if (m instanceof ObjectModel o) {
            o.fields().forEach(f -> types.add(f.type()));
            if (o.additionalProperties() != null) {
                types.add(o.additionalProperties());
            }
            ModelId parent = parentOf(o);
            if (parent != null) {
                types.add(new TypeNode.Ref(parent));
            }
            if (o.parent() == null && o.discriminator() != null) {
                subtypes(o).forEach(v -> addModel(files, id, ModelId.of(v.wireName())));
            }
        } else if (m instanceof UnionModel unionModel) {
            unionModel.variants().forEach(v -> types.add(v.type()));
        }
        types.forEach(t -> addReferences(files, id, t));
        return new ArrayList<>(files.values());
    }

    private void addReferences(Map<String, String> files, ModelId owner, TypeNode t) {
        switch (t) {
            case TypeNode.ListOf list -> addReferences(files, owner, list.item());
            case TypeNode.MapOf map -> addReferences(files, owner, map.value());
            case TypeNode.Ref ref when !isInlineEnum(ref.target()) -> addModel(files, owner, ref.target());
            case TypeNode.Ref _, TypeNode.Scalar _, TypeNode.Tuple _ -> {}
        }
    }

    private void addModel(Map<String, String> files, ModelId owner, ModelId target) {
        if (!target.equals(owner) && graph.models().containsKey(target)) {
            files.put(decisions.typeName(target), decisions.fileName(target));
        }
    }

    /** The discriminator of the object the model composes with allOf, or null when it has none. */
    @Nullable
    private String parentDiscriminator(Model m) {
        if (!(m instanceof ObjectModel objectModel) || objectModel.parent() == null) {
            return null;
        }
        return graph.models().get(objectModel.parent()) instanceof ObjectModel base ? base.discriminator() : null;
    }

    /** True when the object declares the schema of its additional properties, and it is not the any type. */
    private static boolean typedAdditional(Model m) {
        if (!(m instanceof ObjectModel objectModel) || objectModel.additionalProperties() == null) {
            return false;
        }
        TypeNode t = objectModel.additionalProperties();
        return !(t instanceof TypeNode.Scalar scalar && scalar.kind() == TypeNode.ScalarKind.ANY);
    }

    private static boolean integerKind(Literal.Kind kind) {
        return kind == Literal.Kind.INT32 || kind == Literal.Kind.INT64;
    }

    /**
     * The model {@code o} extends: the base it composes with allOf, otherwise, for a language whose
     * parent form is {@code EXTENDS}, the first discriminated union (in declared order) that lists it
     * as a variant, so a variant is a subtype of the union that claims it first.
     */
    @Nullable
    private ModelId parentOf(ObjectModel o) {
        if (o.parent() != null) {
            return o.parent();
        }
        if (descriptor.parentForm() != ModelDescriptor.ParentForm.EXTENDS) {
            return null;
        }
        if (descriptor.unionOwnsVariants()) {
            return ownedVariants().get(o.id());
        }
        for (ModelId declared : graph.declaredOrder()) {
            Model m = graph.models().get(declared);
            if (m instanceof UnionModel unionModel && unionModel.discriminator() != null) {
                for (Model.Variant v : unionModel.variants()) {
                    if (v.type() instanceof TypeNode.Ref && ((TypeNode.Ref) v.type()).target().equals(o.id())) {
                        return declared;
                    }
                }
            }
        }
        return null;
    }

    @Nullable
    private Map<ModelId, ModelId> owned;

    /**
     * For a language whose union owns its variants: each variant object by the discriminated union that
     * claims it. A union claims its variants only when it can claim all of them (each an object with no
     * parent that no earlier union claimed); otherwise it claims none and is a plain union.
     */
    private Map<ModelId, ModelId> ownedVariants() {
        if (owned != null) {
            return owned;
        }
        Map<ModelId, ModelId> claim = new java.util.HashMap<>();
        // A class has one base class: the first union, in name order, to list a variant is its base.
        java.util.Set<ModelId> byName = new java.util.TreeSet<>(java.util.Comparator.comparing(ModelId::key));
        byName.addAll(graph.models().keySet());
        for (ModelId declared : byName) {
            Model m = graph.models().get(declared);
            if (!(m instanceof UnionModel unionModel) || unionModel.discriminator() == null
                    || (unionModel.inclusive() && descriptor.inclusiveUnionsStandAlone())) {
                continue;
            }
            List<ModelId> targets = new ArrayList<>();
            boolean all = true;
            for (Model.Variant v : unionModel.variants()) {
                Model target = v.type() instanceof TypeNode.Ref ? graph.models().get(((TypeNode.Ref) v.type()).target()) : null;
                if (target instanceof ObjectModel objectModel && objectModel.parent() == null
                        && !claim.containsKey(target.id()) && !targets.contains(target.id())) {
                    targets.add(target.id());
                } else {
                    all = false;
                }
            }
            if (all) {
                for (ModelId t : targets) {
                    claim.put(t, declared);
                }
            }
        }
        owned = claim;
        return owned;
    }

    /** True when the type is an object whose parent is the union {@code id}: it extends the union. */
    private boolean extendsUnion(ModelId id, TypeNode t) {
        if (!(t instanceof TypeNode.Ref ref)) {
            return false;
        }
        Model target = graph.models().get(ref.target());
        if (!(target instanceof ObjectModel objectModel)) {
            return false;
        }
        if (descriptor.unionOwnsVariants()) {
            return java.util.Objects.equals(id, ownedVariants().get(target.id()));
        }
        ModelId parentId = parentOf(objectModel);
        return parentId != null && id.equals(parentId);
    }

    /** The wire names of the fields the model takes from the base it composes . */
    private Set<String> inheritedFields(ObjectModel o) {
        Set<String> names = new TreeSet<>();
        Model parent = o.parent() == null ? null : graph.models().get(o.parent());
        if (parent instanceof ObjectModel objectModel) {
            for (Model.Field f : objectModel.fields()) {
                names.add(f.wireName());
            }
        }
        return names;
    }

    /**
     * The subtypes of a discriminated base: the models that compose it, each with its discriminator
     * value (the explicit mapping's, else the model's own name), in the order of their values.
     */
    private List<DecidedModel.Variant> subtypes(ObjectModel base) {
        Map<ModelId, String> valueOf = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, ModelId> e : base.discriminatorMapping().entrySet()) {
            valueOf.putIfAbsent(e.getValue(), e.getKey());
        }
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            ModelId parentId = e.getValue() instanceof ObjectModel ? ((ObjectModel) e.getValue()).parent() : null;
            if (parentId != null && base.id().equals(parentId)) {
                valueOf.putIfAbsent(e.getKey(), e.getKey().key());
            }
        }
        List<DecidedModel.Variant> out = new ArrayList<>();
        for (Map.Entry<ModelId, String> e : valueOf.entrySet()) {
            if (graph.models().containsKey(e.getKey())) {
                String type = decisions.typeName(e.getKey());
                out.add(new DecidedModel.Variant(type, e.getKey().key(), e.getValue(), type, true)
                        .discriminatorValueLiteral(descriptor.stringBody(e.getValue())));
            }
        }
        out.sort(java.util.Comparator.comparing(DecidedModel.Variant::discriminatorValue));
        return out;
    }

    /**
     * The enums a model declares inline, in the order it first uses them: the enum a field (or a union
     * variant) names, or a list or map of it, whose owner is the model. Each enum records the field or
     * variant that declares it.
     */
    private List<DecidedModel> nestedEnums(Model m, Map<ModelId, DecidedModel> rendered) {
        Map<ModelId, DecidedModel> found = new LinkedHashMap<>();
        if (m instanceof ObjectModel o) {
            Set<String> taken = inheritedFields(o);
            for (int i = 0; i < o.fields().size(); i++) {
                Model.Field f = o.fields().get(i);
                if (!taken.contains(f.wireName())) {
                    declare(m.id(), refsOf(f.type()), decisions.fieldName(m.id(), i), rendered, found);
                }
            }
        } else if (m instanceof UnionModel unionModel) {
            List<Model.Variant> variants = unionModel.variants();
            for (int i = 0; i < variants.size(); i++) {
                declare(m.id(), refsOf(variants.get(i).type()), decisions.variantName(m.id(), i), rendered, found);
            }
        }
        return new ArrayList<>(found.values());
    }

    /** True when {@code owner} declares the enum {@code ref}: nested in it, or an inline enum it writes itself. */
    private boolean declaredIn(ModelId owner, ModelId ref) {
        return java.util.Objects.equals(owner, decisions.nestedOwner(ref))
                || (descriptor.declaresInlineEnumsInOwner() && ref.key().startsWith(owner.key() + "#")
                        && graph.models().get(ref) instanceof EnumModel);
    }

    private void declare(ModelId owner, List<ModelId> refs, String declaredBy, Map<ModelId, DecidedModel> rendered,
            Map<ModelId, DecidedModel> found) {
        for (ModelId ref : refs) {
            DecidedModel enumView = rendered.get(ref);
            if (enumView != null && declaredIn(owner, ref) && !found.containsKey(ref)) {
                found.put(ref, enumView.declaredBy(declaredBy));
            }
        }
    }

    /** The descriptor's enum raw type text for a raw kind: its own, otherwise the scalar's. */
    private String rawTypeText(Literal.Kind kind) {
        String own = descriptor.enumRawType(kind);
        if (own != null) {
            return own;
        }
        return switch (kind) {
            case BOOL -> descriptor.scalarText(TypeNode.ScalarKind.BOOL);
            case INT32 -> descriptor.scalarText(TypeNode.ScalarKind.INT32);
            case INT64 -> descriptor.scalarText(TypeNode.ScalarKind.INT64);
            case FLOAT64 -> descriptor.scalarText(TypeNode.ScalarKind.FLOAT64);
            case DECIMAL -> descriptor.scalarText(TypeNode.ScalarKind.DECIMAL);
            default -> descriptor.scalarText(TypeNode.ScalarKind.STRING);
        };
    }

    private DecidedModel.Field field(ModelId owner, int index, Model.Field declared, Set<String> printed) {
        Model.Field f = anyIsNullable(declared);
        String type = fieldType(owner, index, f);
        printed.add(type);
        String def = null;
        Literal declaredDefault = effectiveDefault(f);
        if (declaredDefault != null && isNoValueOfItsType(f, declaredDefault)) {
            declaredDefault = null;
        }
        if (declaredDefault != null) {
            if (f.defaultValue() != null) {
                def = temporalDefault(f);
            }
            if (def == null) {
                Literal typed = typedLiteral(f.type(), declaredDefault);
                def = defaultText(f, typed);
                printed.add(literalPattern(typed.kind()));
            } else {
                printed.add(def);
            }
        }
        boolean runtime = false;
        if (def != null) {
            String written = def;
            runtime = descriptor.runtimeCalls().stream().anyMatch(written::contains);
            if (!runtime && buildsValue(f.type())) {
                def = descriptor.constantPrefix() + def;
            }
        }
        FieldCell cell = cell(f, declaredDefault != null);
        String name = decisions.fieldName(owner, index);
        boolean required = f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE;
        boolean nullable = f.presence() == Presence.REQUIRED_NULLABLE || f.presence() == Presence.OPTIONAL_NULLABLE;
        boolean hasDefault = declaredDefault != null;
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
                guarded, f.deprecated(), f.secret() && descriptor.redactsSecrets(), enumModel)
                .marked(marks(owner, index, f)).partially(f.threeState(), f.undefaulted(),
                        f.threeState() ? descriptor.threeStateValue(name) : null).wireLiteral(descriptor.escapeString(f.wireName())).index(index)
                .constantly(f.constant()).runtimeDefault(runtime).bodyAssigns(descriptor.bodyAssignsRuntimeDefaults()).deferring(builtPerInstance(f.type()))
                .stored(holdsEnum(f.type()) ? storedTypeText(f.type()) : null);
    }

    /** The file of the parent model, or null when the model has none. */
    @Nullable
    private String parentFile(Model m) {
        ModelId parent = m instanceof ObjectModel objectModel ? parentOf(objectModel) : null;
        return parent == null ? null : decisions.fileName(parent);
    }

    /** True when a default of the type cannot be written where the field is declared. */
    private boolean builtPerInstance(TypeNode t) {
        if (t instanceof TypeNode.Scalar scalar) {
            TypeNode.ScalarKind kind = scalar.kind();
            return kind == TypeNode.ScalarKind.DATE || kind == TypeNode.ScalarKind.DATE_TIME;
        }
        if (buildsValue(t)) {
            return true;
        }
        return t instanceof TypeNode.Ref ref && ref.target().key().indexOf('#') < 0;
    }

    /** True when a default of the type constructs a container or a model. */
    private boolean buildsValue(TypeNode t) {
        if (t instanceof TypeNode.ListOf || t instanceof TypeNode.MapOf) {
            return true;
        }
        return t instanceof TypeNode.Ref ref
                && !(graph.models().get(ref.target()) instanceof EnumModel);
    }

    /** True when a type is an enum, or a list or map that holds one at any depth. */
    private boolean holdsEnum(TypeNode t) {
        if (t instanceof TypeNode.ListOf listOf) {
            return holdsEnum(listOf.item());
        }
        if (t instanceof TypeNode.MapOf mapOf) {
            return holdsEnum(mapOf.value());
        }
        return t instanceof TypeNode.Ref ref && graph.models().get(ref.target()) instanceof EnumModel;
    }

    /** The type text of a value that holds enums, with each enum written as its raw type. */
    private String storedTypeText(TypeNode t) {
        if (t instanceof TypeNode.ListOf list) {
            String pattern = printsAsSet(list)
                    ? Objects.requireNonNull(descriptor.setPattern()) : descriptor.listPattern();
            return pattern.replace(HOLE, storedTypeText(list.item()));
        }
        if (t instanceof TypeNode.MapOf mapOf) {
            return descriptor.mapPattern().replace(HOLE, storedTypeText(mapOf.value()));
        }
        if (t instanceof TypeNode.Ref ref) {
            Model target = graph.models().get(ref.target());
            if (target instanceof EnumModel enumModel) {
                return rawTypeText(enumModel.rawKind());
            }
        }
        return typeText(t);
    }

    /**
     * Writes the declared types and the documentation types of a field, for the default it has when they
     * are asked. A language that declares the type of a property and of a parameter erases a
     * collection's items there (they are written in the documentation type), applies the presence cell,
     * and gives a defaulted optional field that is not nullable the cell of a required one, unless it
     * redeclares an inherited field whose parent leaves it without a default. A field of the any type is
     * never marked nullable: the type already holds null.
     */
    private DecidedModel.Declarer declarer(Model.Field f, String valueType, @Nullable Model.Field inherited) {
        TypeNode t = f.type();
        boolean any = t instanceof TypeNode.Scalar scalar && scalar.kind() == TypeNode.ScalarKind.ANY;
        boolean container = t instanceof TypeNode.ListOf
                || (t instanceof TypeNode.MapOf mapOf && !(mapOf.freeForm()
                        && descriptor.declaredFreeFormObject() != null));
        boolean required = f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE;
        boolean nullable = f.presence() == Presence.REQUIRED_NULLABLE || f.presence() == Presence.OPTIONAL_NULLABLE;
        String bare = container ? erased(t, valueType) : valueType;
        // A field redeclared from the parent takes the required cell only where the parent's does: a
        // discriminator default the child adds must not narrow the member the base left optional.
        boolean parentTakesRequiredCell = inherited == null || declaresDefault(inherited);
        return defaultText -> {
            boolean hasDefault = defaultText != null;
            String property;
            String parameter;
            if (any) {
                property = bare;
                parameter = bare;
            } else if (container) {
                property = hasDefault && !(required && nullable)
                        ? bare : cell(f, false).type().replace(HOLE, bare);
                parameter = hasDefault ? descriptor.fieldCell(Presence.OPTIONAL).type().replace(HOLE, bare) : property;
            } else {
                Presence cell = f.presence();
                if (!required && !nullable && hasDefault && parentTakesRequiredCell
                        && descriptor.defaultedTakeRequiredCell() && !namedReference(t)) {
                    cell = Presence.REQUIRED;
                }
                property = (f.threeState() ? descriptor.threeStateFieldCell() : descriptor.fieldCell(cell, hasDefault)).type().replace(HOLE, bare);
                // A default computed at run time cannot be a signature default, so the parameter
                // takes null and the constructor assigns the default.
                parameter = defaultText != null && descriptor.bodyAssignsRuntimeDefaults()
                        && descriptor.runtimeCalls().stream().anyMatch(defaultText::contains)
                        ? descriptor.fieldCell(Presence.OPTIONAL).type().replace(HOLE, bare) : property;
            }
            String suffix = descriptor.docNullSuffix();
            return new DecidedModel.Declared(property, parameter,
                    valueType + ((required ? nullable : !hasDefault) ? suffix : ""),
                    valueType + ((required ? nullable || hasDefault : true) ? suffix : ""), !property.equals(bare),
                    container);
        };
    }

    /**
     * True for a reference to a component schema (not an inline enum): the property keeps its optional
     * cell and its default, because an explicit null is the way a caller asks for the default's absence.
     */
    private static boolean namedReference(TypeNode t) {
        return t instanceof TypeNode.Ref ref && ref.target().key().indexOf('#') < 0;
    }

    /** The type of a container without its items, for a language whose declaration has no generics. */
    private String erased(TypeNode t, String printed) {
        if (!descriptor.erasesContainerItems()) {
            return printed;
        }
        String bare = t instanceof TypeNode.ListOf listOf
                ? (listOf.unique() ? descriptor.setName() : descriptor.listName())
                : descriptor.mapName();
        return bare.isEmpty() ? printed : bare;
    }

    /**
     * Gives each variant a type text no earlier variant of the union has: the second {@code String}
     * variant is {@code String2}, so two factories named after the type do not collide.
     */
    private static void numberVariantTypes(List<DecidedModel.Variant> variants) {
        Set<String> taken = new java.util.HashSet<>();
        for (DecidedModel.Variant variant : variants) {
            String unique = variant.typeText();
            for (int n = 2; !taken.add(unique); n++) {
                unique = variant.typeText() + n;
            }
            variant.distinct(unique);
        }
    }

    /**
     * Gives each variant of a union the label of its factory, its native type and the expression that
     * tells it from the others, for a language that declares tests. A variant with no test is left
     * out, and of two with one label the first stays.
     */
    private void checkVariants(ModelId id, List<DecidedModel.Variant> variants) {
        Set<String> labels = new java.util.HashSet<>();
        Model m = graph.models().get(id);
        if (!(m instanceof UnionModel unionModel)) {
            return;
        }
        List<Model.Variant> declared = unionModel.variants();
        int next = 0;
        for (DecidedModel.Variant variant : variants) {
            TypeNode type = null;
            for (; next < declared.size(); next++) {
                Model.Variant d = declared.get(next);
                if (d.wireName().equals(variant.wireName())) {
                    type = d.type();
                    next++;
                    break;
                }
            }
            if (type == null) {
                continue;
            }
            String text = variant.typeText();
            boolean erasable = type instanceof TypeNode.ListOf
                    || (type instanceof TypeNode.MapOf && !((TypeNode.MapOf) type).freeForm());
            String declaredText = erasable ? erased(type, text) : text;
            String label = null;
            String test = null;
            if (type instanceof TypeNode.Ref && descriptor.variantModelTest() != null) {
                label = decisions.typeName(((TypeNode.Ref) type).target());
                test = descriptor.variantModelTest().replace(HOLE, text);
            } else if (type instanceof TypeNode.Scalar) {
                TypeNode.Scalar scalar = (TypeNode.Scalar) type;
                // A number with no format is declared as the language's number, whatever it is parsed as.
                TypeNode.ScalarKind kind = scalar.origin() == TypeNode.Origin.UNFORMATTED_NUMBER
                        && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)
                                ? TypeNode.ScalarKind.NUMBER : scalar.kind();
                String[] own = descriptor.variantTest(kind);
                if (own != null) {
                    label = own[0];
                    test = own[1];
                }
            }
            if (test != null && !labels.add(label)) {
                label = null;
                test = null;
            }
            variant.checked(shape(type, false), declaredText, label, test == null ? null : text, test);
        }
    }

    /**
     * The default a field takes: its own, otherwise, for a language that follows referenced defaults,
     * the default of the enum its type names.
     */
    @Nullable
    private Literal effectiveDefault(Model.Field f) {
        // A partial update sends what the caller set and nothing else; a constant is no choice of the caller.
        if (f.undefaulted()) {
            return null;
        }
        if (f.defaultValue() != null || f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE || !descriptor.followsReferencedDefaults()
                || !(f.type() instanceof TypeNode.Ref)) {
            return f.defaultValue();
        }
        Model target = graph.models().get(((TypeNode.Ref) f.type()).target());
        return target instanceof EnumModel enumModel ? enumModel.defaultValue() : null;
    }

    /** The cell of a field: the three-state one of a PATCH body, else the one of its presence and default. */
    private FieldCell cell(Model.Field f, boolean defaulted) {
        return f.threeState() ? descriptor.threeStateFieldCell() : descriptor.fieldCell(f.presence(), defaulted);
    }

    /** True when the field takes no default of its kind, or its text is no value of a typed kind. */
    private boolean isNoValueOfItsType(Model.Field f, Literal declared) {
        if (!(f.type() instanceof TypeNode.Scalar)) {
            return false;
        }
        TypeNode.Scalar scalar = (TypeNode.Scalar) f.type();
        if (descriptor.defaultlessKinds().contains(scalar.kind())) {
            return true;
        }
        return scalar.origin() != TypeNode.Origin.UNFORMATTED_NUMBER
                && ScalarDefaults.isTyped(descriptor, scalar.kind())
                && ScalarDefaults.render(descriptor, scalar.kind(), declared.value()) == null
                && temporalDefault(f) == null;
    }

    /**
     * The text of a field's default: the member of an enum (the descriptor's {@code ENUM_MEMBER} form),
     * a date, a date-time or a uri (its own form), otherwise the typed literal.
     */
    private String defaultText(Model.Field f, Literal typed) {
        TypeNode t = f.type();
        if (t instanceof TypeNode.Ref ref) {
            ModelId target = ref.target();
            Model m = graph.models().get(target);
            if (m instanceof EnumModel enumModel) {
                String member = enumMemberDefault(target, enumModel, typed.value());
                if (member != null) {
                    return member;
                }
            }
        } else if (t instanceof TypeNode.Scalar scalar) {
            // A number with no format is the language's number, whatever kind it is read as, so it
            // keeps its plain literal.
            String form = scalar.origin() == TypeNode.Origin.UNFORMATTED_NUMBER
                    ? null : ScalarDefaults.render(descriptor, scalar.kind(), typed.value());
            if (form != null) {
                return decisions.layout(form);
            }
            // A format no scalar kind names (such as email) that the language types apart from its string.
            String formatted = descriptor.stringFormatDefault(scalar.format());
            if (formatted != null) {
                return decisions.layout(ModelDescriptor.fill(formatted, descriptor.escapeString(typed.value())));
            }
        }
        String text = literal(typed);
        if (typed.kind() == Literal.Kind.STRING) {
            String form = fillOneValue(ModelDescriptor.DefaultForm.STRING, text);
            if (form != null) {
                return form;
            }
        }
        return text;
    }

    /** The default of an enum field as the descriptor's enum-member form, or null when it declares none. */
    @Nullable
    private String enumMemberDefault(ModelId target, EnumModel en, String wire) {
        for (int i = 0; i < en.members().size(); i++) {
            if (en.members().get(i).wireValue().equals(wire)) {
                String type = decisions.typeName(target);
                int owner = target.key().indexOf('#');
                if (!descriptor.enumDefaultIsMember()) {
                    return null;
                }
                if (owner >= 0 && descriptor.nestsInlineEnums()) {
                    // A nested enum is in scope of its owner, so its member is named from the enum alone.
                    return type + descriptor.nestingSeparator() + decisions.memberName(target, i);
                }
                String text = descriptor.defaultLiteral(ModelDescriptor.DefaultForm.ENUM_MEMBER,
                        owner >= 0 ? type : qualify(type), decisions.memberName(target, i));
                return text == null ? null : decisions.layout(text);
            }
        }
        return null;
    }

    /** A default form of one text part, or null when the form takes more than one part or is absent. */
    @Nullable
    private String fillOneValue(ModelDescriptor.DefaultForm form, String value) {
        String pattern = descriptor.defaultForm(form);
        if (pattern == null || pattern.contains("{1}")) {
            return null;
        }
        return decisions.layout(ModelDescriptor.fill(pattern, value));
    }

    /** The field name as a parameter: camel case, escaped when the language reserves the word. */
    private String argName(String name) {
        String camel = NamingConvention.CAMEL_CASE.apply(name);
        Set<String> words = descriptor.declaresReserved(ModelDescriptor.CasingKind.FIELD)
                ? descriptor.reserved(ModelDescriptor.CasingKind.FIELD) : descriptor.reserved();
        return descriptor.isReserved(words, camel) ? NamePipeline.escapeReserved(camel, descriptor) : camel;
    }

    /** A field of the any type is nullable when the language says the any type holds null. */
    private Model.Field anyIsNullable(Model.Field f) {
        boolean any = f.type() instanceof TypeNode.Scalar
                && ((TypeNode.Scalar) f.type()).kind() == TypeNode.ScalarKind.ANY;
        if (!descriptor.anyIsNullable() || !any) {
            return f;
        }
        boolean required = f.presence() == Presence.REQUIRED || f.presence() == Presence.REQUIRED_NULLABLE;
        Model.Field nullable = new Model.Field(f.wireName(), f.type(), Presence.of(required, true), f.defaultValue(),
                f.readOnly(), f.writeOnly(), f.deprecated(), f.doc(), f.secret());
        Model.Field marked = f.constant() ? nullable.asConstant() : nullable;
        return f.partial() ? marked.asPartial(f.threeState()) : marked;
    }

    private static boolean holdsAnyValue(TypeNode t) {
        TypeNode value = t instanceof TypeNode.MapOf mapOf ? mapOf.value() : t;
        return value instanceof TypeNode.Scalar scalar && scalar.kind() == TypeNode.ScalarKind.ANY;
    }

    /**
     * True when a value of the type can be null in the language without a nullable wrapper: a
     * reference type. A value-type scalar, an enum and a tuple are never null, and the any type
     * accepts null itself.
     */
    private boolean holdsReference(TypeNode t) {
        if (t instanceof TypeNode.Scalar s) {
            return !s.valueType() && s.kind() != TypeNode.ScalarKind.ANY && s.kind() != TypeNode.ScalarKind.NULL;
        }
        if (t instanceof TypeNode.Ref ref) {
            return !(graph.models().get(ref.target()) instanceof EnumModel);
        }
        if (t instanceof TypeNode.MapOf mapOf && mapOf.freeForm() && descriptor.declaredFreeFormObject() != null) {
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
        boolean writesNull = nullable && !f.threeState() && (required || f.defaultValue() != null);
        String bare = boxedText(fieldTypeText(f.type()), decisions.boxed(owner, index), owner + " field " + index);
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
                kind == null ? null : descriptor.copyClass(kind), annotations, shape(f.type(), false),
                declarer(f, fieldValueType(owner, index, f), inheritedField(owner, f)));
    }

    /**
     * The field of the owner's parent that the owner's field redeclares, or null when the owner has no
     * parent or the parent has no such field. A subclass cannot narrow an inherited member, so the
     * type of the redeclared field follows the parent's declaration.
     */
    @Nullable
    private Model.Field inheritedField(ModelId owner, Model.Field f) {
        Model child = graph.models().get(owner);
        Model parent = child instanceof ObjectModel objectModel && objectModel.parent() != null
                ? graph.models().get(objectModel.parent()) : null;
        if (parent instanceof ObjectModel objectModel) {
            for (Model.Field inherited : objectModel.fields()) {
                if (inherited.wireName().equals(f.wireName())) {
                    return inherited;
                }
            }
        }
        return null;
    }

    /** True for a unique list printed with the set pattern. */
    private boolean printsAsSet(TypeNode.ListOf list) {
        return list.unique() && descriptor.setPattern() != null && !setFallsBack(list);
    }

    /** True for a unique list whose item cannot be hashed, in a language whose set needs it to be. */
    private boolean setFallsBack(TypeNode.ListOf list) {
        return list.unique() && descriptor.unhashableContainers().contains(ModelDescriptor.Container.SET)
                && !decisions.hashable(list.item(), descriptor);
    }

    /** The shape of a value of a type, as a codec branches on it. */
    private Shape shape(TypeNode t, boolean nullable) {
        return shapeOf(t, nullable).coded(descriptor.shapeCodec());
    }

    private Shape shapeOf(TypeNode t, boolean nullable) {
        return switch (t) {
            case TypeNode.Scalar scalar -> {
                Shape shape = Shape.scalar(scalar, typeText(t), nullable);
                yield descriptor.declaresScalar(TypeNode.ScalarKind.PASSWORD) ? shape.asSecret() : shape;
            }
            case TypeNode.ListOf list -> {
                Shape item = shape(list.item(), list.nullableItem());
                yield setFallsBack(list) ? Shape.uniqueAsList(item, typeText(t), nullable)
                        : Shape.list(item, list.unique(), typeText(t), nullable);
            }
            case TypeNode.MapOf map ->
                    Shape.map(shape(map.value(), map.nullableValue()), map.freeForm(), typeText(t), nullable);
            case TypeNode.Tuple _ -> Shape.tuple(typeText(t), nullable);
            case TypeNode.Ref ref -> referenceShape(ref, nullable);
        };
    }

    private Shape referenceShape(TypeNode.Ref ref, boolean nullable) {
        ModelId target = ref.target();
        Model model = graph.models().get(target);
        if (model instanceof ObjectModel objectModel && objectModel.positional()) {
            return Shape.tuple(typeText(ref), nullable, objectModel.fields().size());
        }
        List<String> variantTypes = new ArrayList<>();
        String raw = null;
        Shape.Kind kind = Shape.Kind.OBJECT;
        if (model instanceof EnumModel enumModel) {
            kind = Shape.Kind.ENUM;
            raw = rawTypeText(enumModel.rawKind());
        } else if (model instanceof UnionModel unionModel) {
            kind = Shape.Kind.UNION;
            for (Model.Variant v : unionModel.variants()) {
                String type = variantTypeText(v.type());
                if (!variantTypes.contains(type)) {
                    variantTypes.add(type);
                }
            }
        }
        return Shape.reference(kind, typeText(ref), nullable, classBacked().contains(target), variantTypes)
                .backedBy(raw);
    }

    /** What the renderers of one graph share: each value is derived by the first that asks, and only read after that. */
    private static final class Derived {

        @Nullable
        private Set<ModelId> classes;

        @Nullable
        private Map<String, String> filesByType;

        synchronized Set<ModelId> classes(Supplier<Set<ModelId>> made) {
            if (classes == null) {
                classes = made.get();
            }
            return classes;
        }

        synchronized Map<String, String> filesByType(Supplier<Map<String, String>> made) {
            if (filesByType == null) {
                filesByType = made.get();
            }
            return filesByType;
        }
    }

    private Derived derived = new Derived();

    @Nullable
    private Set<ModelId> classes;

    /**
     * The models that compile to a class: every object and, unless the language aliases unions of
     * values, every union. Where it does, a oneOf is a class when it has a discriminator or when every
     * variant is itself a class, which is settled by growing the set until no further union joins it.
     */
    private boolean positional(ModelId target) {
        return positional(graph.models().get(target));
    }

    private static boolean positional(@Nullable Model model) {
        return model instanceof ObjectModel objectModel && objectModel.positional();
    }

    private Set<ModelId> classBacked() {
        Set<ModelId> known = classes;
        if (known == null) {
            known = derived.classes(this::collectClassBacked);
            classes = known;
        }
        return known;
    }

    private Set<ModelId> collectClassBacked() {
        Set<ModelId> found = new java.util.HashSet<>();
        for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
            Model m = e.getValue();
            // A tuple the language writes as a type alias is not a class, so a union holding one is not either.
            boolean aliasedTuple = descriptor.aliasesUnionsOfValues() && positional(m);
            if ((m instanceof ObjectModel && !aliasedTuple) || (m instanceof UnionModel unionModel
                    && (unionModel.inclusive() || !descriptor.aliasesUnionsOfValues()
                            || unionModel.discriminator() != null))) {
                found.add(e.getKey());
            }
        }
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Map.Entry<ModelId, Model> e : graph.models().entrySet()) {
                if (e.getValue() instanceof UnionModel && !found.contains(e.getKey())
                        && ((UnionModel) e.getValue()).variants().stream().allMatch(v -> v.type() instanceof TypeNode.Ref
                                && found.contains(((TypeNode.Ref) v.type()).target()))) {
                    found.add(e.getKey());
                    grew = true;
                }
            }
        }
        return found;
    }

    /** True when {@code from} is a union alias that reaches {@code target} through union aliases only. */
    private boolean reachesThroughAliases(ModelId from, ModelId target) {
        Set<ModelId> seen = new java.util.HashSet<>();
        List<ModelId> queue = new ArrayList<>();
        queue.add(from);
        while (!queue.isEmpty()) {
            ModelId at = queue.removeLast();
            if (at.equals(target)) {
                return true;
            }
            Model m = graph.models().get(at);
            if (seen.add(at) && m instanceof UnionModel unionModel && !classBacked().contains(at)) {
                for (Model.Variant v : unionModel.variants()) {
                    if (v.type() instanceof TypeNode.Ref) {
                        queue.add(((TypeNode.Ref) v.type()).target());
                    }
                }
            }
        }
        return false;
    }

    /** The members of a union alias: a cycle of aliases adds no value of its own. */
    private List<String> aliasTypes(ModelId id, UnionModel union) {
        List<String> types = new ArrayList<>();
        for (Model.Variant v : union.variants()) {
            if (v.type() instanceof TypeNode.Ref && reachesThroughAliases(((TypeNode.Ref) v.type()).target(), id)) {
                continue;
            }
            String type = variantTypeText(v.type());
            if (!types.contains(type)) {
                types.add(type);
            }
        }
        if (types.isEmpty()) {
            types.add(descriptor.scalarText(TypeNode.ScalarKind.ANY));
        }
        return types;
    }

    /** The file of each model by its type name, built on the first discriminated model of the document. */
    @Nullable
    private Map<String, String> filesByType;

    /** The file of each model by its type name, the same for every discriminated model. */
    private Map<String, String> filesByType() {
        Map<String, String> files = filesByType;
        if (files == null) {
            files = derived.filesByType(this::collectFilesByType);
            filesByType = files;
        }
        return files;
    }

    private Map<String, String> collectFilesByType() {
        Map<String, String> files = new java.util.HashMap<>();
        for (ModelId model : graph.models().keySet()) {
            files.put(decisions.typeName(model), decisions.fileName(model));
        }
        return files;
    }

    /**
     * Every discriminator value of a model and the type it selects: the values the document maps,
     * then the own value of each variant or subtype it does not map, ordered by value.
     */
    private List<DecidedModel.Mapping> mapping(Map<String, ModelId> explicit, List<DecidedModel.Variant> variants) {
        Map<String, String> byValue = new java.util.TreeMap<>();
        Map<String, String> files = filesByType();
        Set<String> mapped = new java.util.HashSet<>();
        for (Map.Entry<String, ModelId> e : explicit.entrySet()) {
            if (graph.models().containsKey(e.getValue())) {
                String type = decisions.typeName(e.getValue());
                byValue.put(e.getKey(), type);
                mapped.add(type);
            }
        }
        for (DecidedModel.Variant v : variants) {
            if (v.reference() && v.discriminatorValue() != null
                    && mapped.stream().noneMatch(type -> variantOfType(variants, type) == v)) {
                byValue.putIfAbsent(v.discriminatorValue(), v.typeText());
            }
        }
        List<DecidedModel.Mapping> out = new ArrayList<>();
        for (Map.Entry<String, String> e : byValue.entrySet()) {
            DecidedModel.Variant selected = variantOfType(variants, e.getValue());
            out.add(new DecidedModel.Mapping(e.getKey(), e.getValue(), out.size() == byValue.size() - 1,
                    selected == null ? e.getValue() : selected.name(),
                    selected == null ? e.getValue() : selected.typeText(),
                    files.getOrDefault(e.getValue(), "")).valueLiteral(descriptor.stringBody(e.getKey())));
        }
        return out;
    }

    /**
     * The mapped values of a discriminated union whose target is no generated model: a component that
     * is a free-form or empty closed object is a plain variant, so {@link #mapping} leaves it out.
     */
    private List<DecidedModel.Mapping> plainMapping(Model m, List<DecidedModel.Variant> variants) {
        List<DecidedModel.Mapping> out = new ArrayList<>();
        if (!(m instanceof UnionModel unionModel) || unionModel.discriminator() == null) {
            return out;
        }
        for (Map.Entry<String, ModelId> e : unionModel.discriminatorMapping().entrySet()) {
            if (graph.models().containsKey(e.getValue())) {
                continue;
            }
            for (DecidedModel.Variant v : variants) {
                if (!v.reference() && e.getValue().key().equals(v.wireName())) {
                    out.add(new DecidedModel.Mapping(e.getKey(), v.typeText(), false, v.name(), v.typeText(), "", true, "")
                            .valueLiteral(descriptor.stringBody(e.getKey())));
                    break;
                }
            }
        }
        return out;
    }

    /** The type of the variant that stands for a schema that is no generated model; null when the union has none. */
    @Nullable
    private static String plainVariantType(String schema, List<DecidedModel.Variant> variants) {
        for (DecidedModel.Variant v : variants) {
            if (!v.reference() && schema.equals(v.wireName())) {
                return v.typeText();
            }
        }
        return null;
    }

    /** The variant that holds the model named {@code type}, boxed or not; null when the union has none. */
    @Nullable
    private DecidedModel.Variant variantOfType(List<DecidedModel.Variant> variants, String type) {
        String boxing = descriptor.boxingPattern();
        for (DecidedModel.Variant v : variants) {
            if (v.typeText().equals(type) || (boxing != null && v.typeText().equals(boxing.replace(HOLE, type)))) {
                return v;
            }
        }
        return null;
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
                        MILLISECONDS)));
            }
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
        return null;
    }

    /** The descriptor's annotation of a field whose type is a scalar, as the field's annotation lines. */
    private List<String> annotationLines(TypeNode type) {
        if (type instanceof TypeNode.Scalar s) {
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
        // The type that holds three states compares the value it holds by content itself (D460).
        boolean held = f.threeState()
                && descriptor.threeStateFieldCell().type().contains(ModelDescriptor.THREE_STATE_TYPE);
        DecidedModel.Equality decided = held ? mode(DecidedModel.Equality.Mode.DEFAULT) : equalityMode(name, f);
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
                || (!held && (f.type() instanceof TypeNode.ListOf || f.type() instanceof TypeNode.MapOf))) {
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
        if (t instanceof TypeNode.ListOf listOf && !listOf.unique()
                && scalarRule(listOf.item()) == ModelDescriptor.ContentEquality.IDENTITY) {
            return mode(DecidedModel.Equality.Mode.LIST_CONTENT);
        }
        if (t instanceof TypeNode.MapOf mapOf
                && scalarRule(mapOf.value()) == ModelDescriptor.ContentEquality.IDENTITY) {
            return mode(DecidedModel.Equality.Mode.MAP_CONTENT);
        }
        if (holdsIdentity(t) && descriptor.equalityPattern(ModelDescriptor.EqualityRole.FIELD_EQUALS) != null) {
            return mode(DecidedModel.Equality.Mode.DEEP);
        }
        if (holdsIdentity(t)) {
            String other = pattern(ModelDescriptor.EqualityRole.OTHER_FIELD).replace("{a}", name);
            String it = pattern(ModelDescriptor.EqualityRole.IMPLICIT_VALUE);
            // A field named like the parameter that holds the other value is hidden by it.
            String shadowed = descriptor.equalityPattern(ModelDescriptor.EqualityRole.SHADOWED_FIELD);
            String self = shadowed != null && other.startsWith(name + ".") ? shadowed.replace("{a}", name) : name;
            return new DecidedModel.Equality(DecidedModel.Equality.Mode.DEEP, deepEquals(t, self, other, 1),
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
        return t instanceof TypeNode.Scalar scalar ? descriptor.contentEquality(scalar.kind()) : null;
    }

    private boolean holdsIdentity(TypeNode t) {
        if (t instanceof TypeNode.ListOf listOf) {
            return holdsIdentity(listOf.item());
        }
        if (t instanceof TypeNode.MapOf mapOf) {
            return holdsIdentity(mapOf.value());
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
        if (t instanceof TypeNode.ListOf listOf && !listOf.unique()) {
            String x = fill(ModelDescriptor.EqualityRole.LIST_LEFT, a, b, d, "");
            String y = fill(ModelDescriptor.EqualityRole.LIST_RIGHT, a, b, d, "");
            return fill(ModelDescriptor.EqualityRole.LIST_EQUALS, a, b, d,
                    deepEquals(listOf.item(), x, y, d + 1));
        }
        if (t instanceof TypeNode.MapOf mapOf) {
            String x = fill(ModelDescriptor.EqualityRole.MAP_LEFT, a, b, d, "");
            String y = fill(ModelDescriptor.EqualityRole.MAP_RIGHT, a, b, d, "");
            return fill(ModelDescriptor.EqualityRole.MAP_EQUALS, a, b, d,
                    deepEquals(mapOf.value(), x, y, d + 1));
        }
        if (scalarRule(t) == ModelDescriptor.ContentEquality.IDENTITY) {
            return fill(ModelDescriptor.EqualityRole.CONTENT_EQUALS, a, b, d, "");
        }
        return fill(ModelDescriptor.EqualityRole.PLAIN_EQUALS, a, b, d, "");
    }

    /** Hashes a value of {@code t} in the order {@link #deepEquals} compares it. */
    private String deepHash(TypeNode t, String v, int d) {
        if (t instanceof TypeNode.ListOf listOf && !listOf.unique()) {
            String e = fill(ModelDescriptor.EqualityRole.LIST_HASH_ITEM, v, "", d, "");
            return fill(ModelDescriptor.EqualityRole.LIST_HASH, v, "", d,
                    deepHash(listOf.item(), e, d + 1));
        }
        if (t instanceof TypeNode.MapOf mapOf) {
            String e = fill(ModelDescriptor.EqualityRole.MAP_HASH_ITEM, v, "", d, "");
            return fill(ModelDescriptor.EqualityRole.MAP_HASH, v, "", d,
                    deepHash(mapOf.value(), e, d + 1));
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
        FieldCell cell = cell(f, declaresDefault(f));
        if (boxed && cell.ifIndirect() == IfIndirect.SKIP && cell.type().equals(HOLE)) {
            return base;
        }
        return cell.type().replace(HOLE, base);
    }

    /**
     * Whether a field declares a schema default that its type can hold, the same test {@link #field} makes
     * when it prints the default, so the cell chosen for the field and its printed default always agree (D289).
     */
    private boolean declaresDefault(Model.Field f) {
        final Literal declared = effectiveDefault(f);
        return declared != null && !isNoValueOfItsType(f, declared);
    }

    /** The printed type of a field without its presence cell: what the field holds when it is set. */
    private String fieldValueType(ModelId owner, int index, Model.Field f) {
        String printed = fieldTypeText(f.type());
        if (f.type() instanceof TypeNode.ListOf && ((TypeNode.ListOf) f.type()).unique()
                && descriptor.uniqueItemsField() != null) {
            printed = descriptor.uniqueItemsField()
                    .replace(HOLE, typeText(((TypeNode.ListOf) f.type()).item()));
        }
        FieldCell cell = cell(f, declaresDefault(f));
        // A cell that skips the boxing because it is itself an indirection holds the unboxed value.
        boolean indirect = cell.ifIndirect() == IfIndirect.SKIP && !cell.type().equals(HOLE);
        return boxedText(printed, decisions.boxed(owner, index) && !indirect, owner + " field " + index);
    }

    /**
     * The printed type of a union variant. A language whose runtime resolves a variant by the name
     * of its type declares a text for a scalar kind that differs from the field's
     * ({@link ModelDescriptor.Builder#variantScalar}); every other node is printed as a field's.
     */
    private String variantTypeText(TypeNode t) {
        if (t instanceof TypeNode.Scalar scalar) {
            String own = descriptor.variantScalarText(scalar.kind());
            if (own != null) {
                return own;
            }
        } else if (t instanceof TypeNode.ListOf list) {
            String pattern = printsAsSet(list)
                    ? Objects.requireNonNull(descriptor.setPattern()) : descriptor.listPattern();
            return pattern.replace(HOLE, variantTypeText(list.item()));
        } else if (t instanceof TypeNode.MapOf mapOf
                && (!mapOf.freeForm() || descriptor.freeFormVariantsAreMaps())) {
            return descriptor.mapPattern().replace(HOLE, variantTypeText(mapOf.value()));
        }
        return typeText(t);
    }

    /**
     * The printed type of a type node held inside a container or a variant: a free-form object there is
     * the map of the any type, not the type the language declares for a free-form field of its own.
     */
    private String nestedTypeText(TypeNode t) {
        if (t instanceof TypeNode.Scalar scalar) {
            String annotation = descriptor.elementAnnotation(scalar.kind());
            if (annotation != null) {
                return annotation + " " + typeText(t);
            }
        }
        if (t instanceof TypeNode.Ref ref && ref.target().key().indexOf('#') >= 0
                && !descriptor.nestsInlineEnums()) {
            return qualify(decisions.typeName(ref.target()));
        }
        if (t instanceof TypeNode.MapOf mapOf && mapOf.freeForm() && !descriptor.freeFormObjectInContainers()) {
            return descriptor.mapPattern().replace(HOLE, nestedTypeText(mapOf.value()));
        }
        return typeText(t);
    }

    /** A list item or map value printed as the language writes a value that may be null. */
    private String nullableItem(String text, boolean nullable) {
        return nullable ? descriptor.nullableItemPattern().replace(HOLE, text) : text;
    }

    /**
     * The printed type of a field itself: the type the language prints, with the annotation the
     * descriptor puts in the type of a scalar field ({@code @Contextual Any}) when it declares one.
     */
    private String fieldTypeText(TypeNode t) {
        if (t instanceof TypeNode.Scalar scalar) {
            String annotation = descriptor.fieldTypeAnnotation(scalar.kind());
            if (annotation != null) {
                return annotation + " " + typeText(t);
            }
        }
        return typeText(t);
    }

    /** The printed type of a type node, without any presence cell. */
    String typeText(TypeNode t) {
        return switch (t) {
            case TypeNode.Scalar scalar -> scalarTypeText(scalar);
            case TypeNode.ListOf list -> {
                String pattern = printsAsSet(list)
                        ? Objects.requireNonNull(descriptor.setPattern()) : descriptor.listPattern();
                yield pattern.replace(HOLE, nullableItem(nestedTypeText(list.item()), list.nullableItem()));
            }
            case TypeNode.MapOf map when map.freeForm() && descriptor.declaredFreeFormObject() != null ->
                    descriptor.declaredFreeFormObject();
            case TypeNode.MapOf map -> descriptor.mapPattern()
                    .replace(HOLE, nullableItem(nestedTypeText(map.value()), map.nullableValue()));
            case TypeNode.Tuple tuple -> tupleTypeText(tuple);
            case TypeNode.Ref ref -> referenceTypeText(ref.target());
        };
    }

    private String scalarTypeText(TypeNode.Scalar s) {
        String unformatted = descriptor.unformattedInteger();
        if (s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null) {
            return unformatted;
        }
        if (s.origin() == TypeNode.Origin.UNFORMATTED_NUMBER && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)) {
            return descriptor.operationScalarText(TypeNode.ScalarKind.NUMBER);
        }
        if (s.format() != null && descriptor.formats().containsKey(s.format())) {
            return descriptor.formats().get(s.format());
        }
        return descriptor.scalarText(s.kind());
    }

    private String tupleTypeText(TypeNode.Tuple tuple) {
        List<TypeNode> items = tuple.items();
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

    private String referenceTypeText(ModelId target) {
        ModelId owner = decisions.nestedOwner(target);
        if (owner != null && (descriptor.qualifiesOwnNestedTypes() || !java.util.Objects.equals(owner, current))) {
            return decisions.typeName(owner) + descriptor.nestingSeparator() + decisions.typeName(target);
        }
        // An inline enum is declared in its owner's namespace, so its name is never qualified.
        return target.key().indexOf('#') >= 0 ? decisions.typeName(target) : qualify(decisions.typeName(target));
    }

    /**
     * The printed type of a type node as a structured reference: the text the language writes, the generated
     * models it names and the identifiers it needs. The text is {@link #typeText(TypeNode)}.
     */
    TypeRef typeRef(TypeNode t) {
        List<ModelId> models = new ArrayList<>();
        collectModels(t, models);
        List<String> names = new ArrayList<>(models.size());
        for (ModelId id : models) {
            names.add(decisions.typeName(id));
        }
        return TypeRef.of(typeText(t), models, names);
    }

    /**
     * The reference of a type text a model's file prints for the node {@code t}: the text as written, and
     * the models of the node that have a file of their own other than {@code owner}'s, which the file imports.
     * An inline enum is declared in its owner's file, so it is never imported.
     */
    private TypeRef importRef(ModelId owner, String text, TypeNode t) {
        List<ModelId> all = new ArrayList<>();
        collectModels(t, all);
        List<String> names = new ArrayList<>(all.size());
        for (ModelId id : all) {
            names.add(decisions.typeName(id));
        }
        all.removeIf(id -> id.equals(owner) || isInlineEnum(id));
        return TypeRef.of(text, all, names);
    }

    /** True while the renderer prints the type of a response header, see {@link #forHeaders}. */
    private boolean headerPosition;

    /**
     * A renderer that prints the type of a response header: as an operation prints a type, except that an
     * integer with no format is the 32-bit integer unless the language declares a type for such an integer.
     */
    static ModelRenderer forHeaders(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor,
            Map<String, String> tokens) {
        ModelRenderer renderer = new ModelRenderer(graph, decisions, descriptor, tokens);
        renderer.headerPosition = true;
        return renderer;
    }

    /** A renderer that prints types outside any model, as an operation prints them. */
    static ModelRenderer forOperations(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor,
            Map<String, String> tokens) {
        return new ModelRenderer(graph, decisions, descriptor, tokens);
    }

    /**
     * The printed type of a type node in operation position (a parameter, a body, a response). An operation
     * writes the plain type of each scalar (no field annotation, no item annotation, no nullable wrapper),
     * a set only where the language writes sets outside models, a container of a language that erases its
     * items without them, and a reference by the language's reference pattern when it declares types.
     */
    String operationTypeText(TypeNode t) {
        return switch (t) {
            case TypeNode.Scalar scalar -> operationScalarText(scalar);
            case TypeNode.ListOf list -> {
                String setPattern = descriptor.setPattern();
                boolean set = list.unique() && setPattern != null && !descriptor.setsOnlyInModels();
                if (descriptor.erasesContainerItems()) {
                    yield set ? descriptor.setName() : descriptor.listName();
                }
                String pattern = set && setPattern != null ? setPattern : descriptor.listPattern();
                yield pattern.replace(HOLE, operationTypeText(list.item()));
            }
            case TypeNode.MapOf map when map.freeForm() -> descriptor.freeFormObjectText();
            case TypeNode.MapOf _ when descriptor.erasesContainerItems() -> descriptor.mapName();
            case TypeNode.MapOf map -> descriptor.mapPattern().replace(HOLE, operationTypeText(map.value()));
            case TypeNode.Tuple _ -> typeText(t);
            case TypeNode.Ref ref -> {
                String name = decisions.typeName(ref.target());
                if (descriptor.qualifiedBuiltins().containsKey(name) && descriptor.qualifiedReference() != null) {
                    yield decisions.layout(descriptor.qualifiedReference()).replace(HOLE, name);
                }
                yield descriptor.declaresTypes() ? qualify(name) : name;
            }
        };
    }

    private String operationScalarText(TypeNode.Scalar s) {
        String unformatted = descriptor.unformattedInteger();
        if (s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && unformatted != null) {
            return unformatted;
        }
        if (s.origin() == TypeNode.Origin.UNFORMATTED_INTEGER && headerPosition) {
            return descriptor.operationScalarText(TypeNode.ScalarKind.INT32);
        }
        if (s.kind() == TypeNode.ScalarKind.DECIMAL && s.origin() == TypeNode.Origin.UNFORMATTED_NUMBER) {
            // A number with no format is the language's number type (its floating-point type when it has none).
            return descriptor.operationScalarText(TypeNode.ScalarKind.NUMBER);
        }
        if (s.kind() == TypeNode.ScalarKind.DECIMAL && s.wire() == TypeNode.Wire.JSON_NUMBER) {
            TypeNode.ScalarKind declared = descriptor.formatScalar("number", "decimal");
            return descriptor.scalarText(declared != null ? declared : TypeNode.ScalarKind.DECIMAL);
        }
        return descriptor.operationScalarText(s.kind());
    }

    /** The structured reference of a type node as an operation prints it, see {@link #operationTypeText}. */
    TypeRef operationTypeRef(TypeNode t) {
        List<ModelId> models = new ArrayList<>();
        collectModels(t, models);
        List<String> names = new ArrayList<>(models.size());
        for (ModelId id : models) {
            names.add(decisions.typeName(id));
        }
        return TypeRef.of(operationTypeText(t), models, names);
    }

    /** The structured reference of {@code t}, as a field or a variant of {@code graph} prints it. */
    static TypeRef typeRefOf(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor, TypeNode t) {
        return new ModelRenderer(graph, decisions, descriptor, Collections.<String, String>emptyMap()).typeRef(t);
    }

    /** Every model a type names, through containers and tuples, in the order it names them. */
    private static void collectModels(TypeNode t, List<ModelId> out) {
        switch (t) {
            case TypeNode.Ref ref -> out.add(ref.target());
            case TypeNode.ListOf list -> collectModels(list.item(), out);
            case TypeNode.MapOf map -> collectModels(map.value(), out);
            case TypeNode.Tuple tuple -> tuple.items().forEach(item -> collectModels(item, out));
            case TypeNode.Scalar _ -> {}
        }
    }

    /**
     * A model's name as the language references it: the descriptor's model reference pattern, with its
     * {@code {package}} token read as the model package. The pattern is {@code {0}} unless the language
     * qualifies every reference (PHP writes {@code \Pkg\Models\Tag}), so the name is then unchanged.
     */
    private String qualify(String name) {
        String pattern = descriptor.modelReference();
        if (HOLE.equals(pattern)) {
            return name;
        }
        String modelPackage = tokens.get("modelPackage");
        return pattern.replace("{package}", modelPackage == null ? "" : modelPackage).replace(HOLE, name);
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
        if (lit.kind() == Literal.Kind.INT32 || lit.kind() == Literal.Kind.INT64
                || lit.kind() == Literal.Kind.UNFORMATTED_INTEGER) {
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
        if (lit.kind() == Literal.Kind.FLOAT64 && type instanceof TypeNode.Scalar scalar
                && scalar.kind() == TypeNode.ScalarKind.FLOAT32
                && descriptor.literal(Literal.Kind.FLOAT32) != null) {
            return Literal.of(Literal.Kind.FLOAT32, lit.value());
        }
        // A number with no format is declared as the language's number; where that is the double float,
        // its default is a float literal and not the exact decimal it would be parsed as.
        if (lit.kind() == Literal.Kind.DECIMAL && type instanceof TypeNode.Scalar scalar
                && scalar.origin() == TypeNode.Origin.UNFORMATTED_NUMBER
                && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)
                && descriptor.declaresScalar(TypeNode.ScalarKind.FLOAT64)
                && descriptor.scalarText(TypeNode.ScalarKind.NUMBER)
                        .equals(descriptor.scalarText(TypeNode.ScalarKind.FLOAT64))) {
            return Literal.of(Literal.Kind.FLOAT64, lit.value());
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
