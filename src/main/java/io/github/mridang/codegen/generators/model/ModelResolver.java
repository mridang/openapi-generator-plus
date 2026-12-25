package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * Reads every component schema once and builds the immutable {@link ModelGraph}. A component is a
 * model when it is an enum, a union or an object with properties; any other component is an alias,
 * and a reference to an alias resolves to the type the alias stands for, so a scalar alias never
 * reaches a container as a name. Nothing here depends on a language.
 *
 * <p>The swagger {@link Schema} API is generic-raw in several accessors, so its raw use is confined
 * to this class.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
public final class ModelResolver {

    /** A text that holds a letter or a digit. */
    private static final Pattern LETTER_OR_DIGIT = Pattern.compile("(?s).*[\\p{L}\\p{N}].*");

    private static final String REF_PREFIX = "#/components/schemas/";
    private static final int MAX_DEPTH = 32;

    private final Map<String, Schema<?>> components;
    private final Map<ModelId, Model> models = new TreeMap<>();
    private final Map<String, TypeNode> aliases = new HashMap<>();
    private final Set<String> building = new HashSet<>();
    /** The schema each inline id was built from, so a revisit of the same schema is told from a clash. */
    private final Map<ModelId, Schema<?>> inlineSources = new HashMap<>();
    private final List<String> diagnostics = new ArrayList<>();

    /** The language's descriptor, whose format scalars name the kind of a format; null when none. */
    @Nullable
    private final ModelDescriptor descriptor;
    private final boolean freeFormObjectIsAny;

    /** The schemas whose optional properties are those of a partial update (D460). */
    private final Set<String> partialSchemas;

    private ModelResolver(Map<String, Schema<?>> components, @Nullable ModelDescriptor descriptor,
            boolean freeFormObjectIsAny, Set<String> partialSchemas) {
        this.partialSchemas = partialSchemas;
        this.components = components;
        this.descriptor = descriptor;
        this.freeFormObjectIsAny = freeFormObjectIsAny;
    }

    /** Resolves every component of a document into a graph, with its diagnostics. */
    public static ModelGraph resolve(Map<String, Schema<?>> components) {
        return resolve(components, null);
    }

    /** Resolves a document whose language keeps a free-form object as the any type when the flag is set. */
    public static ModelGraph resolve(Map<String, Schema<?>> components, boolean freeFormObjectIsAny) {
        return resolve(components, null, freeFormObjectIsAny);
    }

    /**
     * Resolves every component of a document into a graph. A schema whose type and format the
     * descriptor declares as a format scalar ({@link ModelDescriptor.Builder#modelFormatScalar}) has that
     * kind, so a language can tell {@code ipv4}, {@code password} or {@code binary} from a string.
     */
    public static ModelGraph resolve(Map<String, Schema<?>> components, @Nullable ModelDescriptor descriptor) {
        return resolve(components, descriptor, descriptor != null && descriptor.freeFormObjectIsAny());
    }

    private static ModelGraph resolve(Map<String, Schema<?>> components, @Nullable ModelDescriptor descriptor,
            boolean freeFormObjectIsAny) {
        return run(components, descriptor, freeFormObjectIsAny, Set.of()).graph();
    }

    /**
     * Resolves a document and keeps the resolver, so a schema outside the components can be resolved
     * against the same aliases and models afterwards ({@link #resolveOperationType}).
     *
     * @param partialSchemas the schemas whose optional properties are those of a partial update (D460)
     */
    static ModelResolver run(Map<String, Schema<?>> components, @Nullable ModelDescriptor descriptor,
            Set<String> partialSchemas) {
        return run(components, descriptor, descriptor != null && descriptor.freeFormObjectIsAny(), partialSchemas);
    }

    private static ModelResolver run(Map<String, Schema<?>> components, @Nullable ModelDescriptor descriptor,
            boolean freeFormObjectIsAny, Set<String> partialSchemas) {
        ModelResolver resolver = new ModelResolver(components, descriptor, freeFormObjectIsAny, partialSchemas);
        for (String name : new TreeMap<>(components).keySet()) {
            resolver.componentType(name);
        }
        Map<String, TypeNode.Tuple> tuples = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Schema<?>> e : components.entrySet()) {
            Schema<?> s = e.getValue();
            if (s != null && resolver.tupled(s) && resolver.aliases.get(e.getKey()) instanceof TypeNode.Tuple) {
                tuples.put(e.getKey(), (TypeNode.Tuple) resolver.aliases.get(e.getKey()));
            }
        }
        resolver.graph = ModelGraph.of(resolver.models.values(), resolver.diagnostics,
                new ArrayList<>(components.keySet()), tuples);
        return resolver;
    }

    /** The graph of the components, built once by {@link #run}. */
    @Nullable
    private ModelGraph graph;

    /** True while a schema in operation position is resolved: it may name a model, never declare one. */
    private boolean operationPosition;

    private static final ModelId OPERATION = ModelId.of("(operation)");

    /** The graph of the components this resolver was run over. */
    ModelGraph graph() {
        return java.util.Objects.requireNonNull(graph, "the resolver has not run");
    }

    /**
     * Resolves the type of a schema in operation position (a parameter, a body, a response, a header or a
     * schema inline in one of them). A reference or an alias resolves as it does in a model, so the type is
     * the one the model graph decided. An inline enum is its base scalar and an inline schema that would
     * declare a model is any, each with a diagnostic where a model was lost: an operation never adds a
     * model to the graph.
     *
     * @return the type, and in {@code diagnostics} what was lost
     */
    TypeNode resolveOperationType(Schema<?> schema, List<String> diagnostics) {
        int before = this.diagnostics.size();
        operationPosition = true;
        try {
            return resolveType(OPERATION, "type", schema, 0);
        } finally {
            operationPosition = false;
            diagnostics.addAll(this.diagnostics.subList(before, this.diagnostics.size()));
            while (this.diagnostics.size() > before) {
                this.diagnostics.removeLast();
            }
        }
    }

    /** True when a schema is declared as a model rather than an alias. */
    static boolean isModel(Schema<?> s) {
        if (s.get$ref() != null) {
            return false;
        }
        return isEnum(s)
                || nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf())
                || nonEmpty(s.getAllOf())
                || (s.getProperties() != null && !s.getProperties().isEmpty());
    }

    /** True for a {@code prefixItems} schema the normalizer turned into a positional tuple. */
    static boolean isTuple(Schema<?> s) {
        return s.get$ref() == null && s.getExtensions() != null
                && Boolean.TRUE.equals(s.getExtensions().get(NormalizePrefixItemsRule.X_TUPLE))
                && s.getProperties() != null && !s.getProperties().isEmpty();
    }

    /** True for a positional schema in a language that declares a tuple syntax; any other language keeps it a model. */
    private boolean tupled(Schema<?> s) {
        return isTuple(s) && descriptor != null && descriptor.tuplePattern() != null;
    }

    /** The tuple of a positional schema: one item per property, in declared order. */
    @SuppressWarnings("rawtypes")
    private TypeNode tupleOf(ModelId holder, Schema<?> s, int depth) {
        List<TypeNode> items = new ArrayList<>();
        for (Map.Entry<String, Schema> e : s.getProperties().entrySet()) {
            items.add(resolveType(holder, e.getKey(), e.getValue(), depth + 1));
        }
        return new TypeNode.Tuple(items);
    }

    /**
     * The reference a schema is only a wrapper of: an {@code allOf} of one {@code $ref} that adds
     * annotations (a default, a description, a restated type) and no structure, alone or next to
     * members that only annotate (the {@code [$ref, {default, type}]} form a document uses for a
     * reference with a default), only narrow it to some of its values (the
     * {@code [$ref, {enum, type}]} form a document uses to pin a discriminator), exclude some of them
     * ({@code not}), or restate a list the reference already is. Returns the schema itself otherwise.
     */
    @SuppressWarnings("rawtypes")
    private static Schema<?> unwrapSoleRef(Schema<?> s) {
        if (s.get$ref() == null && s.getAllOf() != null && !s.getAllOf().isEmpty()
                && !nonEmpty(s.getOneOf()) && !nonEmpty(s.getAnyOf())
                && (s.getProperties() == null || s.getProperties().isEmpty()) && s.getItems() == null
                && !typesExtras(s)) {
            Schema<?> only = null;
            for (Object member : s.getAllOf()) {
                Schema<?> m = (Schema<?>) member;
                if (m.get$ref() != null) {
                    if (only != null) {
                        return s;
                    }
                    only = m;
                } else if (!annotationOnly(m) && !enumNarrowing(m) && !arrayRestating(m)) {
                    return s;
                }
            }
            return only == null ? s : only;
        }
        return s;
    }

    /** Whether a schema gives its extra properties a type, which a bare reference beside it would lose (#592). */
    private static boolean typesExtras(Schema<?> s) {
        return s.getAdditionalProperties() instanceof Schema
                && ((Schema<?>) s.getAdditionalProperties()).getBooleanSchemaValue() == null;
    }

    /** True for a member of an {@code allOf} that declares no structure: it only annotates the reference beside it. */
    @SuppressWarnings("rawtypes")
    private static boolean annotationOnly(Schema<?> m) {
        return m.get$ref() == null && (m.getProperties() == null || m.getProperties().isEmpty())
                && m.getItems() == null && !nonEmpty(m.getAllOf()) && !nonEmpty(m.getOneOf())
                && !nonEmpty(m.getAnyOf()) && m.getAdditionalProperties() == null
                && (m.getEnum() == null || m.getEnum().isEmpty())
                && m.getDiscriminator() == null;
    }

    /**
     * True for a member of an {@code allOf} that restates a list beside the reference to it: it says
     * {@code type: array} with items and no other structure, so the reference already holds the list.
     */
    @SuppressWarnings("rawtypes")
    private static boolean arrayRestating(Schema<?> m) {
        return m.get$ref() == null && "array".equals(typeOf(m)) && m.getItems() != null
                && (m.getProperties() == null || m.getProperties().isEmpty()) && !nonEmpty(m.getAllOf())
                && !nonEmpty(m.getOneOf()) && !nonEmpty(m.getAnyOf()) && m.getAdditionalProperties() == null
                && (m.getEnum() == null || m.getEnum().isEmpty()) && m.getDiscriminator() == null;
    }

    /**
     * True for a member of an {@code allOf} that lists values and declares no structure: beside a
     * reference it narrows the referenced enum, so it is that enum and declares no second type.
     */
    @SuppressWarnings("rawtypes")
    private static boolean enumNarrowing(Schema<?> m) {
        return m.get$ref() == null && nonEmpty(m.getEnum()) && (m.getProperties() == null || m.getProperties().isEmpty())
                && m.getItems() == null && !nonEmpty(m.getAllOf()) && !nonEmpty(m.getOneOf())
                && !nonEmpty(m.getAnyOf()) && m.getAdditionalProperties() == null && m.getNot() == null
                && m.getDiscriminator() == null;
    }

    /** Whether a schema is the {@code null} type: {@code type: null} or {@code types: [null]}. */
    private static boolean isNullType(Schema<?> s) {
        return "null".equals(s.getType())
                || (s.getTypes() != null && s.getTypes().size() == 1 && s.getTypes().contains("null"));
    }

    /** The alternatives of a oneOf or anyOf without its {@code null} type members. */
    @SuppressWarnings("rawtypes")
    private static List<Schema> nonNullAlternatives(List<Schema> alternatives) {
        List<Schema> out = new ArrayList<>();
        for (Schema alt : alternatives) {
            if (!isNullType(alt)) {
                out.add(alt);
            }
        }
        return out;
    }

    /** Whether a oneOf or anyOf of the schema has a {@code null} type member, so the value may be null. */
    @SuppressWarnings("rawtypes")
    private static boolean hasNullAlternative(Schema<?> s) {
        for (List<Schema> alternatives : Arrays.asList(s.getOneOf(), s.getAnyOf())) {
            if (alternatives != null) {
                for (Schema alt : alternatives) {
                    if (isNullType(alt)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether a value of the schema may be null: nullable, a type list with null, or a null alternative. */
    private static boolean mayBeNull(Schema<?> s) {
        return Boolean.TRUE.equals(s.getNullable())
                || (s.getTypes() != null && s.getTypes().contains("null") && s.getTypes().size() > 1)
                || hasNullAlternative(s);
    }

    private static boolean nonEmpty(List<?> list) {
        return list != null && !list.isEmpty();
    }

    /** The components whose single-reference target is being probed, so a cycle of aliases ends. */
    private final Set<String> aliasProbes = new HashSet<>();

    /**
     * True when a component only wraps a reference to a scalar, a list or a map (the spelling a
     * reference with sibling keywords takes after normalisation). No file is written for such a
     * component, so it is an alias of that type and not a model.
     */
    private boolean aliasesNonModel(String name, Schema<?> s) {
        Schema<?> wrapped = singleReference(s);
        String ref = wrapped == null ? null : refName(wrapped.get$ref());
        if (ref == null || !aliasProbes.add(name)) {
            return false;
        }
        try {
            return !(componentType(ref) instanceof TypeNode.Ref);
        } finally {
            aliasProbes.remove(name);
        }
    }

    private TypeNode componentType(String name) {
        Schema<?> s = components.get(name);
        if (s == null || name.isEmpty()) {
            diagnostics.add("component " + name + " is not a schema; treated as any");
            return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
        }
        if (descriptor != null && descriptor.freeFormAliasIsMap() && "object".equals(typeOf(s))
                && s.getAdditionalProperties() == null && (s.getProperties() == null || s.getProperties().isEmpty())
                && !isModel(s)) {
            TypeNode any = TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            return new TypeNode.MapOf(any, true);
        }
        if (tupled(s)) {
            TypeNode known = aliases.get(name);
            if (known != null) {
                return known;
            }
            if (!building.add(name)) {
                diagnostics.add("tuple " + name + " refers to itself; treated as any");
                return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            }
            TypeNode tuple = tupleOf(ModelId.of(name), s, 0);
            building.remove(name);
            aliases.put(name, tuple);
            return tuple;
        }
        if (isModel(s) && !wrapsAliasOnly(s) && !aliasesNonModel(name, s)) {
            ModelId id = ModelId.of(name);
            if (inlineSources.containsKey(id)) {
                throw collision(id);
            }
            if (!models.containsKey(id) && building.add(name)) {
                Model built = buildModel(id, s);
                building.remove(name);
                models.put(id, built);
            }
            return new TypeNode.Ref(id);
        }
        TypeNode alias = aliases.get(name);
        if (alias != null) {
            return alias;
        }
        if (!building.add(name)) {
            diagnostics.add("alias " + name + " refers to itself; treated as any");
            return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
        }
        TypeNode resolved = resolveType(ModelId.of(name), "alias", s, 0);
        building.remove(name);
        aliases.put(name, resolved);
        return resolved;
    }

    /**
     * True when a schema only wraps one reference (a description beside a {@code $ref}, which the
     * normalizer turns into a single-member {@code allOf}) and the reference is itself an alias, so
     * the wrapper stands for the same type and declares no model of its own.
     */
    private boolean wrapsAliasOnly(Schema<?> s) {
        Schema<?> wrapped = singleReference(s);
        if (wrapped == null) {
            return false;
        }
        String target = refName(wrapped.get$ref());
        Schema<?> targetSchema = target == null ? null : components.get(target);
        return targetSchema != null && (!isModel(targetSchema) || wrapsAliasOnly(targetSchema));
    }

    private Model buildModel(ModelId id, Schema<?> s) {
        if (hasEnumValues(s)) {
            return buildEnum(id, s);
        }
        if (nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf())) {
            return buildUnion(id, s);
        }
        Schema<?> wrapped = unionThroughAllOf(s);
        if (wrapped != null) {
            return buildUnion(id, wrapped);
        }
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Set<String> required = new HashSet<>();
        collectProperties(s, props, required, new HashSet<String>(), 0);
        List<Model.Field> fields = new ArrayList<>();
        for (Map.Entry<String, Schema<?>> e : props.entrySet()) {
            fields.add(field(id, e.getKey(), e.getValue(), required.contains(e.getKey())));
        }
        ModelId parent = null;
        String parentName = discriminatedParent(s, 0);
        if (parentName != null && componentType(parentName) instanceof TypeNode.Ref) {
            parent = ((TypeNode.Ref) componentType(parentName)).target();
        }
        boolean additionalNullable = s.getAdditionalProperties() instanceof Schema
                && acceptsNull((Schema<?>) s.getAdditionalProperties(), new HashSet<String>());
        return new ObjectModel(id, s.getDescription(), fields, additionalProperties(id, s), parent,
                discriminatorOf(s), composedNames(s), refWires(s), discriminatorMapping(s), additionalNullable, isTuple(s),
                s.getUnevaluatedProperties() != null
                        && Boolean.FALSE.equals(s.getUnevaluatedProperties().getBooleanSchemaValue()));
    }

    /**
     * A schema that adds nothing of its own to a union it wraps in an {@code allOf} (no properties of
     * its own or of another member, one union written inline or referenced): the union it is, with the
     * wrapper's discriminator and description, or null.
     */
    @Nullable
    private Schema<?> unionThroughAllOf(Schema<?> s) {
        if (!nonEmpty(s.getAllOf()) || (s.getProperties() != null && !s.getProperties().isEmpty())) {
            return null;
        }
        Schema<?> union = null;
        for (Schema member : s.getAllOf()) {
            String name = refName(member.get$ref());
            Schema<?> target = member.get$ref() == null ? member : name == null ? null : components.get(name);
            if (target == null) {
                return null;
            }
            if (nonEmpty(target.getOneOf()) || nonEmpty(target.getAnyOf())) {
                if (union != null) {
                    return null;
                }
                union = target;
            } else if ((target.getProperties() != null && !target.getProperties().isEmpty()) || nonEmpty(target.getAllOf())) {
                return null;
            }
        }
        if (union == null) {
            return null;
        }
        Schema<Object> merged = new Schema<>();
        merged.setOneOf(nonEmpty(union.getOneOf()) ? union.getOneOf() : null);
        merged.setAnyOf(nonEmpty(union.getOneOf()) ? null : union.getAnyOf());
        merged.setDiscriminator(s.getDiscriminator() != null ? s.getDiscriminator() : union.getDiscriminator());
        merged.setDescription(s.getDescription() != null ? s.getDescription() : union.getDescription());
        return merged;
    }

    /**
     * The discriminator mapping of a union, kept to the entries that name one of its variants. An
     * entry for a schema outside the union cannot decode into it, and a template that names the
     * mapped class would name a type the union never imports (#499).
     */
    private Map<String, ModelId> variantMapping(Schema<?> s) {
        Set<ModelId> held = new HashSet<>();
        List<Schema> members = new ArrayList<>();
        if (nonEmpty(s.getOneOf())) {
            members.addAll(s.getOneOf());
        }
        if (nonEmpty(s.getAnyOf())) {
            members.addAll(s.getAnyOf());
        }
        for (Schema member : members) {
            String name = refName(member.get$ref());
            if (name != null) {
                held.add(ModelId.of(name));
            }
        }
        Map<String, ModelId> mapping = discriminatorMapping(s);
        mapping.values().removeIf(target -> !held.contains(target));
        return mapping;
    }

    /** The component a mapping value names: the value is a reference or the bare name of a component. */
    @Nullable
    private String mappingTarget(String value) {
        return value.indexOf('/') < 0 ? value : refName(value);
    }

    /** The explicit discriminator mapping of a schema: wire value to the component it names. */
    private Map<String, ModelId> discriminatorMapping(Schema<?> s) {
        Map<String, ModelId> mapping = new LinkedHashMap<>();
        if (s.getDiscriminator() != null && s.getDiscriminator().getMapping() != null) {
            for (Map.Entry<String, String> e : s.getDiscriminator().getMapping().entrySet()) {
                String target = mappingTarget(e.getValue());
                if (target != null && components.containsKey(target)) {
                    mapping.put(e.getKey(), ModelId.of(target));
                }
            }
        }
        return mapping;
    }

    /**
     * The component a schema inherits from: the first {@code allOf} reference to an object that has a
     * discriminator and no parent of its own (a discriminated base), or null. The fields of the base
     * are still collected into the child, so the child lists every field.
     */
    @Nullable
    private String discriminatedParent(Schema<?> s, int depth) {
        if (depth > MAX_DEPTH || !nonEmpty(s.getAllOf())) {
            return null;
        }
        for (Schema member : s.getAllOf()) {
            String name = refName(member.get$ref());
            Schema<?> base = name == null ? null : components.get(name);
            if (base != null && base.getDiscriminator() != null && !isEnum(base)
                    && !nonEmpty(base.getOneOf()) && !nonEmpty(base.getAnyOf())
                    && discriminatedParent(base, depth + 1) == null) {
                return name;
            }
        }
        return null;
    }

    /** The wire names the {@code $ref} members of an allOf schema contribute. */
    private Set<String> refWires(Schema<?> s) {
        Set<String> wires = new java.util.LinkedHashSet<>();
        if (nonEmpty(s.getAllOf())) {
            for (Schema member : s.getAllOf()) {
                if (member.get$ref() != null) {
                    Map<String, Schema<?>> props = new LinkedHashMap<>();
                    collectProperties(member, props, new HashSet<String>(), new HashSet<String>(), 0);
                    wires.addAll(props.keySet());
                }
            }
        }
        return wires;
    }

    /** The words an allOf schema names before its fields; see {@link ObjectModel#composedNames()}. */
    private static List<String> composedNames(Schema<?> s) {
        List<String> names = new ArrayList<>();
        if (!nonEmpty(s.getAllOf())) {
            return names;
        }
        boolean inline = false;
        List<String> refs = new ArrayList<>();
        for (int i = 0; i < s.getAllOf().size(); i++) {
            names.add("all_of_" + i);
            String ref = ((Schema<?>) s.getAllOf().get(i)).get$ref();
            if (ref == null) {
                inline = true;
            } else {
                refs.add(ref.substring(ref.lastIndexOf('/') + 1));
            }
        }
        names.addAll(refs);
        if (inline) {
            names.add("Object");
        }
        return names;
    }

    private Model buildEnum(ModelId id, Schema<?> s) {
        List<Object> values = enumValues(s);
        Object names = extension(s, NAME_KEYS);
        Object docs = extension(s, DESCRIPTION_KEYS);
        List<Model.Member> members = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int index = 0;
        for (Object v : s.getEnum()) {
            // A value an enum lists twice is one member: the first listing wins, and the author's
            // names and descriptions stay aligned to the declared positions.
            if (v != null && seen.add(String.valueOf(v))) {
                String wire = String.valueOf(v);
                String doc = authorText(docs, index, wire);
                members.add(new Model.Member(wire, authorName(names, index, wire),
                        doc == null ? null : SpecProse.unescape(doc)));
            }
            index++;
        }
        Literal def = enumDefault(id.key(), s, s.getDefault());
        boolean numeric = "integer".equals(s.getType()) || "number".equals(s.getType());
        return new EnumModel(id, s.getDescription(), members, def, EnumModel.rawKindOf(s.getType(), values),
                numeric);
    }

    /** The spellings an author can use for member names; the first one present wins. */
    private static final List<String> NAME_KEYS = List.of("x-enum-varnames", "x-enumNames", "x-enumnames");

    /** The spellings an author can use for member descriptions; the first one present wins. */
    private static final List<String> DESCRIPTION_KEYS =
            List.of("x-enum-descriptions", "x-enumDescriptions", "x-enumdescriptions");

    /** The non-null values of an enum, in declared order. */
    private static List<Object> enumValues(Schema<?> s) {
        List<Object> values = new ArrayList<>();
        for (Object v : s.getEnum()) {
            if (v != null) {
                values.add(v);
            }
        }
        return values;
    }

    /** The value of the first of {@code keys} the schema carries, or null. */
    @Nullable
    private static Object extension(Schema<?> s, List<String> keys) {
        if (s.getExtensions() == null) {
            return null;
        }
        for (String key : keys) {
            if (s.getExtensions().containsKey(key)) {
                return s.getExtensions().get(key);
            }
        }
        return null;
    }

    /**
     * The word an author gave the member at {@code index} of the schema's {@code enum} array (an
     * array of names is matched by position, an object by wire value), trimmed; null when there is
     * none or it has no letter or digit.
     */
    @Nullable
    private static String authorName(@Nullable Object names, int index, String wire) {
        String text = authorText(names, index, wire);
        return text != null && LETTER_OR_DIGIT.matcher(text).matches() ? text : null;
    }

    /**
     * The text an author gave the member at {@code index} under one extension (an array is matched
     * by position, an object by wire value), trimmed; null when there is none or it is blank.
     */
    @Nullable
    private static String authorText(@Nullable Object names, int index, String wire) {
        Object raw = null;
        if (names instanceof List) {
            List<?> list = (List<?>) names;
            raw = index < list.size() ? list.get(index) : null;
        } else if (names instanceof Map) {
            for (Map.Entry<?, ?> e : ((Map<?, ?>) names).entrySet()) {
                if (String.valueOf(e.getKey()).equals(wire)) {
                    raw = e.getValue();
                    break;
                }
            }
        }
        if (!(raw instanceof String) || ((String) raw).isBlank()) {
            return null;
        }
        return ((String) raw).trim();
    }

    private Model buildUnion(ModelId id, Schema<?> s) {
        List<Schema> alternatives = nonNullAlternatives(nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf());
        String discriminator = discriminatorOf(s);
        Map<String, String> valueByRef = new HashMap<>();
        if (s.getDiscriminator() != null && s.getDiscriminator().getMapping() != null) {
            for (Map.Entry<String, String> e : s.getDiscriminator().getMapping().entrySet()) {
                String target = mappingTarget(e.getValue());
                if (target != null) {
                    valueByRef.put(target, e.getKey());
                }
            }
        }
        List<Model.Variant> variants = new ArrayList<>();
        for (int i = 0; i < alternatives.size(); i++) {
            Schema<?> alt = alternatives.get(i);
            // A one-branch union around one reference (a nullable anyOf of a oneOf) is that reference.
            Schema<?> onlyBranch = singleOneOfReference(alt);
            if (onlyBranch != null) {
                alt = onlyBranch;
            }
            String ref = refName(alt.get$ref());
            String wire;
            TypeNode type;
            if (ref != null) {
                wire = ref;
                type = componentType(ref);
            } else {
                // An enum written inline in an alternative is its base scalar: no model carries it.
                Schema<?> plain = alt;
                if (hasEnumValues(alt) && alt.getType() != null) {
                    plain = new Schema<>();
                    plain.setType(alt.getType());
                    plain.setFormat(alt.getFormat());
                } else if (enumItemsAreScalars(alt)) {
                    plain = arrayOfScalars(alt.getItems());
                }
                type = descriptor != null && descriptor.inlineEnumVariantsAsScalars() && isEnum(alt)
                        ? scalarOf(alt, descriptor) : resolveType(id, "oneOf" + i, plain, 0);
                // A variant that holds any object has no type to decode into, so it is the any type.
                if (freeFormObjectIsAny && type instanceof TypeNode.MapOf
                        && ((TypeNode.MapOf) type).value() instanceof TypeNode.Scalar
                        && ((TypeNode.Scalar) ((TypeNode.MapOf) type).value()).kind() == TypeNode.ScalarKind.ANY) {
                    type = TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
                }
                // An alternative that only wraps a reference is named for the model it refers to.
                wire = alt.getTitle() != null ? alt.getTitle()
                        : type instanceof TypeNode.Ref && ((TypeNode.Ref) type).target().key().indexOf("#") < 0
                                ? ((TypeNode.Ref) type).target().key() : "Variant" + i;
            }
            // Without a mapping the value is the name of the referenced schema, whatever its title says.
            String named = ref == null ? wire : ref;
            String value = discriminator == null ? null : valueByRef.getOrDefault(named, named);
            variants.add(new Model.Variant(wire, value, type));
        }
        UnionModel union = new UnionModel(id, s.getDescription(), variants, discriminator, !nonEmpty(s.getOneOf()),
                discriminator == null ? new LinkedHashMap<>() : variantMapping(s));
        return nullableSchema(s) ? union.asNullable() : union;
    }

    /**
     * Adds the properties of a schema, following an allOf and a reference, in declared order. A
     * property declared again by a later member takes the later schema.
     */
    private void collectProperties(Schema<?> s, Map<String, Schema<?>> props, Set<String> required,
            Set<String> visited, int depth) {
        if (depth > MAX_DEPTH) {
            diagnostics.add("allOf nesting exceeds " + MAX_DEPTH + "; the rest is skipped");
            return;
        }
        String ref = refName(s.get$ref());
        if (ref != null && visited.add(ref) && components.containsKey(ref)) {
            collectProperties(components.get(ref), props, required, visited, depth + 1);
        }
        if (nonEmpty(s.getAllOf())) {
            for (Schema member : s.getAllOf()) {
                // A later member refines an earlier one: a property both declare is the later one's,
                // and keeps the place the earlier one gave it.
                Map<String, Schema<?>> memberProps = new LinkedHashMap<>();
                collectProperties(member, memberProps, required, visited, depth + 1);
                props.putAll(memberProps);
            }
        }
        List<Schema> alternatives = nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf();
        if (nonEmpty(alternatives)) {
            // A union written inside an allOf next to more properties: the object carries the properties of
            // every alternative, each optional unless every alternative requires it.
            Set<String> common = null;
            for (Schema alternative : alternatives) {
                Set<String> own = new LinkedHashSet<>();
                collectProperties(alternative, props, own, new HashSet<>(visited), depth + 1);
                if (common == null) {
                    common = new LinkedHashSet<>(own);
                } else {
                    common.retainAll(own);
                }
            }
            if (common != null) {
                required.addAll(common);
            }
        }
        if (s.getProperties() != null) {
            for (Map.Entry<String, Schema> e : s.getProperties().entrySet()) {
                // The later schema restates the earlier: a property keeps the place of its first
                // declaration and takes the schema of its last (an allOf member narrows its base).
                props.put(e.getKey(), e.getValue());
            }
        }
        if (s.getRequired() != null) {
            required.addAll(s.getRequired());
        }
    }

    /** Whether a value of the schema may be null, however the document spells it. */
    private boolean nullableSchema(Schema<?> s) {
        return allowsNull(s, 0) || acceptsNull(s, new HashSet<String>()) || mayBeNull(s);
    }

    /**
     * Whether a schema accepts null: it says {@code nullable}, lists {@code null} among its types, is
     * a {@code oneOf} or {@code anyOf} with a {@code null} member, or is a reference to one that is.
     */
    private boolean acceptsNull(Schema<?> s, Set<String> seen) {
        if (Boolean.TRUE.equals(s.getNullable()) || (s.getTypes() != null && s.getTypes().contains("null"))) {
            return true;
        }
        String ref = refName(s.get$ref());
        if (ref != null) {
            Schema<?> target = components.get(ref);
            return target != null && seen.add(ref) && acceptsNull(target, seen);
        }
        for (List<Schema> members : Arrays.asList(s.getOneOf(), s.getAnyOf())) {
            if (members != null) {
                for (Schema<?> member : members) {
                    if ("null".equals(member.getType())
                            || (member.getTypes() != null && member.getTypes().size() == 1
                                    && member.getTypes().contains("null"))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private Model.Field field(ModelId owner, String name, Schema<?> ps, boolean required) {
        TypeNode type = resolveType(owner, name, ps, 0);
        boolean nullable = allowsNull(ps, 0) || acceptsNull(ps, new HashSet<String>()) || mayBeNull(ps);
        Literal def = defaultOf(owner, name, ps);
        Model.Field field = new Model.Field(name, type, Presence.of(required, nullable), def,
                Boolean.TRUE.equals(ps.getReadOnly()), Boolean.TRUE.equals(ps.getWriteOnly()),
                fieldDeprecated(ps), ps.getDescription(), SensitiveValues.isSecretFormat(ps.getFormat()));
        Model.Field decided = def != null && ps.getDefault() == null ? field.asConstant() : field;
        return !required && partialSchemas.contains(owner.key()) ? decided.asPartial(nullable) : decided;
    }

    /** Whether a property is deprecated: by its own schema, and through a reference when the language reads it so. */
    private boolean fieldDeprecated(Schema<?> ps) {
        if (descriptor != null && descriptor.deprecatedByReference()) {
            return deprecated(ps) || referencesDeprecated(ps);
        }
        return Boolean.TRUE.equals(ps.getDeprecated());
    }

    /** Whether the schema a property refers to is deprecated (an inline union is lifted to a component). */
    private boolean referencesDeprecated(Schema<?> ps) {
        Schema<?> target = followRefs(unwrapSoleRef(ps));
        return target != null && deprecated(target);
    }

    /**
     * Whether a property is deprecated: its schema says so, or it is a union of one real member and
     * {@code null} (how a nullable reference is written in 3.1) and that member says so.
     */
    private static boolean deprecated(Schema<?> ps) {
        if (Boolean.TRUE.equals(ps.getDeprecated())) {
            return true;
        }
        for (List<Schema> members : Arrays.asList(ps.getOneOf(), ps.getAnyOf())) {
            if (members == null) {
                continue;
            }
            Schema<?> real = null;
            int count = 0;
            for (Schema<?> member : members) {
                boolean isNull = "null".equals(member.getType()) || (member.getTypes() != null
                        && member.getTypes().size() == 1 && member.getTypes().contains("null"));
                if (!isNull) {
                    real = member;
                    count++;
                }
            }
            if (count == 1 && real != null && Boolean.TRUE.equals(real.getDeprecated())) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when a schema accepts a JSON null: it is {@code nullable}, or a union with a {@code null}
     * branch, or a reference to such a schema, or an {@code allOf} that wraps one.
     */
    private boolean allowsNull(Schema<?> s, int depth) {
        if (depth > MAX_DEPTH) {
            return false;
        }
        if (Boolean.TRUE.equals(s.getNullable())) {
            return true;
        }
        if (s.get$ref() != null) {
            String ref = refName(s.get$ref());
            Schema<?> target = ref == null ? null : components.get(ref);
            return target != null && allowsNull(target, depth + 1);
        }
        for (List<Schema> union : Arrays.asList(s.getAnyOf(), s.getOneOf())) {
            if (union != null) {
                for (Schema member : union) {
                    if ("null".equals(member.getType())) {
                        return true;
                    }
                }
            }
        }
        List<Schema> all = s.getAllOf();
        return all != null && all.size() == 1 && allowsNull(all.getFirst(), depth + 1);
    }

    @Nullable
    private TypeNode additionalProperties(ModelId holder, Schema<?> s) {
        if (s.getAdditionalProperties() instanceof Schema) {
            return resolveType(holder, "Value", (Schema<?>) s.getAdditionalProperties(), 0);
        }
        return null;
    }

    /**
     * A component key and an inline path share one namespace, so a model id that two schemas claim
     * cannot be resolved to either one. The generation fails and names the id, rather than reusing
     * whichever model was built first.
     */
    private static IllegalStateException collision(ModelId id) {
        return new IllegalStateException("model id " + id + " is both a component and an inline schema;"
                + " rename one of them");
    }

    @SuppressWarnings("ReferenceEquality")
    private static boolean isSameSchema(Schema<?> a, Schema<?> b) {
        return a == b;
    }

    /** Resolves the type of one schema at a location of its holder. */
    private TypeNode resolveType(ModelId holder, String location, Schema<?> given, int depth) {
        Schema<?> s = unwrapSoleRef(given);
        if (depth > MAX_DEPTH) {
            diagnostics.add(holder.key() + "." + location + " nests too deeply; treated as any");
            return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
        }
        if (s.get$ref() != null) {
            String ref = refName(s.get$ref());
            return ref == null ? TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER)
                    : componentType(ref);
        }
        if ("array".equals(typeOf(s)) || s.getItems() != null) {
            TypeNode item = s.getItems() == null
                    ? TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER)
                    : resolveType(holder, location + "Item", s.getItems(), depth + 1);
            boolean unique = Boolean.TRUE.equals(s.getUniqueItems());
            if (unique && descriptor != null && descriptor.uniqueDecimalsAreList() && item instanceof TypeNode.Scalar scalar
                    && scalar.kind() == TypeNode.ScalarKind.DECIMAL) {
                unique = false;
            }
            return new TypeNode.ListOf(item, unique, s.getItems() != null && nullableSchema(s.getItems()));
        }
        if (tupled(s)) {
            return tupleOf(ModelId.inline(holder, location), s, depth);
        }
        if (hasNullAlternative(s) && (s.getProperties() == null || s.getProperties().isEmpty())) {
            List<Schema> rest = nonNullAlternatives(nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf());
            if (rest.size() == 1 && s.getEnum() == null) {
                return resolveType(holder, location, rest.getFirst(), depth + 1);
            }
            if (rest.isEmpty()) {
                return TypeNode.Scalar.of(TypeNode.ScalarKind.NULL, TypeNode.Wire.JSON_NUMBER);
            }
        }
        Schema<?> wrapped = singleReference(s);
        if (wrapped != null) {
            return resolveType(holder, location, wrapped, depth + 1);
        }
        if (operationPosition && isModel(s)) {
            if (hasEnumValues(s) && !nonEmpty(s.getOneOf()) && !nonEmpty(s.getAnyOf())) {
                return scalarOf(s, descriptor);
            }
            diagnostics.add("an inline schema with its own structure in an operation declares no model; treated as any");
            return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
        }
        if (isModel(s)) {
            ModelId id = ModelId.inline(holder, location);
            Schema<?> seen = inlineSources.get(id);
            // Identity, not equals: swagger's Schema equality is by content, and two schemas that are
            // equal in content are still two schemas at two places.
            if (seen != null && isSameSchema(seen, s)) {
                return new TypeNode.Ref(id);
            }
            if (seen != null || models.containsKey(id) || building.contains(id.key())) {
                throw collision(id);
            }
            inlineSources.put(id, s);
            models.put(id, buildModel(id, s));
            return new TypeNode.Ref(id);
        }
        if ("object".equals(typeOf(s))) {
            Object ap = s.getAdditionalProperties();
            if (ap == null && freeFormObjectIsAny) {
                return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            }
            TypeNode value = ap instanceof Schema
                    ? resolveType(holder, location + "Value", (Schema<?>) ap, depth + 1)
                    : TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            return new TypeNode.MapOf(value, ap == null || Boolean.FALSE.equals(ap),
                    ap instanceof Schema && nullableSchema((Schema<?>) ap));
        }
        return scalarOf(s, descriptor);
    }

    /**
     * The referenced schema of one that only wraps a reference in a single-member allOf so a sibling
     * keyword (a default, or an enum that narrows the referenced one) can sit next to it, or null when
     * the schema declares anything of its own.
     */
    @Nullable
    private Schema<?> singleReference(Schema<?> s) {
        if (s.getAllOf() != null && s.getAllOf().size() == 1 && ((Schema<?>) s.getAllOf().getFirst()).get$ref() != null
                && !nonEmpty(s.getOneOf()) && !nonEmpty(s.getAnyOf())
                && (s.getProperties() == null || s.getProperties().isEmpty())
                && s.getAdditionalProperties() == null && s.getDiscriminator() == null) {
            Schema<?> reference = (Schema<?>) s.getAllOf().getFirst();
            // An enum that narrows the enum it wraps (a discriminator pinned to one of the values) is
            // that enum: the narrowing would only declare a second type with fewer members.
            if (s.getEnum() == null || isEnumReference(reference)) {
                return reference;
            }
        }
        return null;
    }

    private boolean isEnumReference(Schema<?> reference) {
        Schema<?> target = followRefs(reference);
        return target != null && isEnum(target);
    }

    /** Maps a primitive schema to its scalar, with the integer origin of the normalizer (#270). */
    static TypeNode.Scalar scalarOf(Schema<?> s) {
        return scalarOf(s, null);
    }

    /** The scalar of a schema, with the kind the descriptor declares for its type and format when it does. */
    private static TypeNode.Scalar scalarOf(Schema<?> s, @Nullable ModelDescriptor descriptor) {
        TypeNode.Scalar base = plainScalarOf(s, descriptor);
        String type = typeOf(s);
        TypeNode.ScalarKind declared = descriptor == null ? null : descriptor.modelFormatScalar(type, s.getFormat());
        if (declared == null && descriptor != null && "string".equals(type)
                && SensitiveValues.isSecretFormat(s.getFormat())
                && descriptor.declaresScalar(TypeNode.ScalarKind.PASSWORD)) {
            // A language that declares a text for a password holds every such value as a secret (D288).
            declared = TypeNode.ScalarKind.PASSWORD;
        }
        if (declared == null && descriptor != null && type != null) {
            declared = descriptor.formatScalar(type, s.getFormat());
        }
        return declared == null ? base : TypeNode.Scalar.of(declared, base.origin(), base.wire());
    }

    private static TypeNode.Scalar plainScalarOf(Schema<?> s, @Nullable ModelDescriptor descriptor) {
        String declared = typeOf(s);
        String type = declared == null ? "" : declared;
        String format = s.getFormat();
        return switch (type) {
            case "string" -> {
                TypeNode.ScalarKind kind = stringKind(format);
                if (kind == TypeNode.ScalarKind.STRING && format != null && !format.isEmpty()) {
                    yield TypeNode.Scalar.ofFormat(
                            kind, TypeNode.Origin.DECLARED, TypeNode.Wire.JSON_STRING, format);
                }
                yield scalar(kind, TypeNode.Wire.JSON_STRING, TypeNode.Origin.DECLARED);
            }
            case "integer" -> {
                // A format the document invents (unixtime, int16) is not a width: the type is a
                // plain int32, as
                // openapi-generator maps an unknown integer format.
                if (format != null
                        && !"int64".equals(format)
                        && !"int32".equals(format)
                        && descriptor != null
                        && descriptor.inventedIntegerFormatIsInt64()) {
                    yield scalar(
                            TypeNode.ScalarKind.INT64,
                            TypeNode.Wire.JSON_NUMBER,
                            TypeNode.Origin.DECLARED);
                }
                if (format != null && !"int64".equals(format)) {
                    yield scalar(
                            TypeNode.ScalarKind.INT32,
                            TypeNode.Wire.JSON_NUMBER,
                            TypeNode.Origin.DECLARED);
                }
                // The normalizer gives an unformatted integer the int64 format, so only its record
                // tells that
                // integer from one the author declared int64 (#270). Without a format it is
                // unformatted by
                // definition, with or without the normalizer, so the origin never depends on an
                // earlier run.
                boolean declared64 =
                        "int64".equals(format)
                                && !NormalizeIntegerWidthRule.isUnformattedInteger(s);
                yield scalar(
                        TypeNode.ScalarKind.INT64,
                        TypeNode.Wire.JSON_NUMBER,
                        declared64
                                ? TypeNode.Origin.DECLARED
                                : TypeNode.Origin.UNFORMATTED_INTEGER);
            }
            case "number" ->
                    scalar(
                            numberKind(format),
                            TypeNode.Wire.JSON_NUMBER,
                            format == null
                                    ? TypeNode.Origin.UNFORMATTED_NUMBER
                                    : TypeNode.Origin.DECLARED);
            case "boolean" ->
                    scalar(
                            TypeNode.ScalarKind.BOOL,
                            TypeNode.Wire.JSON_NUMBER,
                            TypeNode.Origin.DECLARED);
            default ->
                    scalar(
                            TypeNode.ScalarKind.ANY,
                            TypeNode.Wire.JSON_NUMBER,
                            TypeNode.Origin.DECLARED);
        };
    }

    private static TypeNode.Scalar scalar(TypeNode.ScalarKind kind, TypeNode.Wire wire, TypeNode.Origin origin) {
        return TypeNode.Scalar.of(kind, origin, wire);
    }

    /** The kind of a string with the given format. */
    public static TypeNode.ScalarKind stringKind(@Nullable String format) {
        if ("date".equals(format)) {
            return TypeNode.ScalarKind.DATE;
        }
        if ("date-time".equals(format)) {
            return TypeNode.ScalarKind.DATE_TIME;
        }
        if ("decimal".equals(format) || "number".equals(format)) {
            return TypeNode.ScalarKind.DECIMAL;
        }
        if ("time".equals(format)) {
            return TypeNode.ScalarKind.TIME;
        }
        if ("duration".equals(format)) {
            return TypeNode.ScalarKind.DURATION;
        }
        if ("uuid".equals(format)) {
            return TypeNode.ScalarKind.UUID;
        }
        if ("uri".equals(format) || "url".equals(format)) {
            return TypeNode.ScalarKind.URI;
        }
        if ("binary".equals(format)) {
            return TypeNode.ScalarKind.BINARY;
        }
        if ("byte".equals(format)) {
            return TypeNode.ScalarKind.BYTES;
        }
        if ("ipv4".equals(format)) {
            return TypeNode.ScalarKind.IPV4;
        }
        if ("ipv6".equals(format)) {
            return TypeNode.ScalarKind.IPV6;
        }
        return TypeNode.ScalarKind.STRING;
    }

    /**
     * The kind of a number. Only {@code float} and {@code double} name a binary float; a number with
     * no format, {@code decimal} or any other format is {@code DECIMAL}, the kind the generator's type
     * table gives the {@code number} key.
     */
    private static TypeNode.ScalarKind numberKind(String format) {
        if ("float".equals(format)) {
            return TypeNode.ScalarKind.FLOAT32;
        }
        if ("double".equals(format)) {
            return TypeNode.ScalarKind.FLOAT64;
        }
        return TypeNode.ScalarKind.DECIMAL;
    }

    /**
     * The type of a schema: its {@code type}, or under OpenAPI 3.1 the one non-null entry of its
     * {@code types}, or null when it declares none or several.
     */
    @Nullable
    static String typeOf(Schema<?> s) {
        if (s.getType() != null) {
            return s.getType();
        }
        if (s.getTypes() == null) {
            return null;
        }
        String only = null;
        for (String t : s.getTypes()) {
            if ("null".equals(t)) {
                continue;
            }
            if (only != null) {
                return null;
            }
            only = t;
        }
        return only;
    }

    /**
     * The value a property schema gives a field when none is sent: its default, otherwise its
     * {@code const}, otherwise the one value of an inline enum of one value (the parser's spelling of a const).
     */
    @Nullable
    private static Object fixedValue(Schema<?> ps) {
        if (ps.getDefault() != null) {
            return ps.getDefault();
        }
        if (ps.getConst() != null) {
            return ps.getConst();
        }
        if (ps.get$ref() == null && ps.getEnum() != null && ps.getEnum().size() == 1 && ps.getEnum().getFirst() != null) {
            return ps.getEnum().getFirst();
        }
        return null;
    }

    /** The default of a field, or null. A default that does not fit its type is dropped and reported. */
    @Nullable
    private Literal defaultOf(ModelId owner, String field, Schema<?> ps) {
        Object value = fixedValue(ps);
        if (value == null) {
            return null;
        }
        Schema<?> target = followRefs(unwrapSoleRef(ps));
        String where = owner.key() + "." + field;
        // An enum is a model, so it is checked before the model guard: its members are the legal defaults.
        if (target != null && isEnum(target)) {
            return enumDefault(where, target, value);
        }
        if (target == null || isModel(target) || "array".equals(typeOf(target))
                || "object".equals(typeOf(target))) {
            // A default on a model or a container is no scalar literal: SchemaDefaults writes it from the
            // schema (D225), so the resolver keeps none and reports nothing as dropped.
            return null;
        }
        Literal.Kind kind = Literal.forScalar(scalarOf(target, descriptor)).orElse(null);
        // An exact decimal may be a string on the wire, and then its default is one too.
        boolean decimalText = kind == Literal.Kind.DECIMAL && value instanceof String;
        if (kind == null || !(decimalText || typeMatches(kind, value)) || !Literal.fits(kind, String.valueOf(value))) {
            diagnostics.add(where + " has a default that does not fit its type; the default is dropped");
            return null;
        }
        return Literal.of(kind, String.valueOf(value));
    }

    /**
     * The one reference a union of one branch wraps ({@code oneOf: [$ref]}), or null when the schema is
     * not such a wrapper. A union of one model would otherwise be a union whose only variant is another
     * union, which no language can print.
     */
    @Nullable
    private static Schema<?> singleOneOfReference(Schema<?> s) {
        if (!nonEmpty(s.getOneOf()) && !nonEmpty(s.getAnyOf())) {
            return null;
        }
        List<Schema> branches = nonNullAlternatives(nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf());
        if (branches.size() != 1 || s.getDiscriminator() != null
                || (s.getProperties() != null && !s.getProperties().isEmpty())) {
            return null;
        }
        Schema<?> only = branches.getFirst();
        return only.get$ref() != null ? only : singleOneOfReference(only);
    }

    /**
     * True when an array alternative whose items are an inline enum takes its items' base scalar. No
     * language declares an enum for it, not even one that nests the inline enums of an object in its
     * owner (a union declares no nested type), so it would be referenced and never declared (#365).
     */
    private boolean enumItemsAreScalars(Schema<?> alt) {
        if (descriptor == null || !"array".equals(typeOf(alt)) || alt.getItems() == null) {
            return false;
        }
        Schema<?> items = alt.getItems();
        return hasEnumValues(items) && items.getType() != null;
    }

    /** An array of the base scalar of an inline enum, with no enum of its own. */
    private static Schema<?> arrayOfScalars(Schema<?> items) {
        Schema<Object> scalar = new Schema<>();
        scalar.setType(items.getType());
        scalar.setFormat(items.getFormat());
        Schema<Object> array = new Schema<>();
        array.setType("array");
        array.setItems(scalar);
        return array;
    }

    /** True for a schema that is an enum: it lists values and is not an array of them. */
    private static boolean isEnum(Schema<?> s) {
        return hasEnumValues(s) && !"array".equals(typeOf(s));
    }

    /**
     * True when the schema lists at least one value other than null. An enum of only null (a nullable
     * object that lists null as its one value) has no member to name, so it is its type, not a model.
     */
    private static boolean hasEnumValues(Schema<?> s) {
        return nonEmpty(s.getEnum()) && !enumValues(s).isEmpty();
    }

    @Nullable
    private Literal enumDefault(String where, Schema<?> s, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        List<Object> values = enumValues(s);
        for (Object v : values) {
            if (sameValue(v, value)) {
                // The member's own spelling: a default of 1 names the member 1.0.
                return Literal.of(EnumModel.rawKindOf(s.getType(), values), String.valueOf(v));
            }
        }
        diagnostics.add(where + " has a default that is not a member of its enum; the default is dropped");
        return null;
    }

    /** True when two enum values are equal: numbers by amount, every other value by its text. */
    private static boolean sameValue(@Nullable Object member, Object value) {
        if (member instanceof Number && value instanceof Number) {
            return new java.math.BigDecimal(member.toString())
                    .compareTo(new java.math.BigDecimal(value.toString())) == 0;
        }
        return String.valueOf(member).equals(String.valueOf(value));
    }

    private static boolean typeMatches(Literal.Kind kind, Object value) {
        return switch (kind) {
            case STRING -> value instanceof String;
            case BOOL -> value instanceof Boolean;
            case INT32, INT64, UNFORMATTED_INTEGER ->
                    value instanceof Integer || value instanceof Long;
            default -> value instanceof Number;
        };
    }

    /** Follows references to a component schema, or returns null when a reference is broken. */
    @Nullable
    private Schema<?> followRefs(Schema<?> s) {
        Schema<?> cur = s;
        for (int i = 0; i < MAX_DEPTH && cur.get$ref() != null; i++) {
            String ref = refName(cur.get$ref());
            Schema<?> next = ref == null ? null : components.get(ref);
            if (next == null) {
                return null;
            }
            cur = next;
        }
        return cur.get$ref() == null ? cur : null;
    }

    @Nullable
    private String discriminatorOf(Schema<?> s) {
        Discriminator d = s.getDiscriminator();
        return d == null ? null : d.getPropertyName();
    }

    /** Returns the component name of a local reference, or null with a diagnostic for others. */
    @Nullable
    private String refName(@Nullable String ref) {
        if (ref == null) {
            return null;
        }
        if (ref.startsWith(REF_PREFIX)) {
            return ref.substring(REF_PREFIX.length());
        }
        diagnostics.add("reference " + ref + " is not a component of this document; treated as any");
        return null;
    }
}
