package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import javax.annotation.Nullable;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import org.apache.commons.text.StringEscapeUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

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

    private static final String REF_PREFIX = "#/components/schemas/";
    private static final int MAX_DEPTH = 32;

    private final Map<String, Schema<?>> components;
    private final Map<ModelId, Model> models = new TreeMap<>();
    private final Map<String, TypeNode> aliases = new HashMap<>();
    private final Set<String> building = new HashSet<>();
    /** The schema each inline id was built from, so a revisit of the same schema is told from a clash. */
    private final Map<ModelId, Schema<?>> inlineSources = new HashMap<>();
    private final List<String> diagnostics = new ArrayList<>();

    private ModelResolver(Map<String, Schema<?>> components) {
        this.components = components;
    }

    /** Resolves every component of a document into a graph, with its diagnostics. */
    public static ModelGraph resolve(Map<String, Schema<?>> components) {
        ModelResolver resolver = new ModelResolver(components);
        for (String name : new TreeMap<>(components).keySet()) {
            resolver.componentType(name);
        }
        resolver.tagDiscriminators();
        return ModelGraph.of(resolver.models.values(), resolver.diagnostics, new ArrayList<>(components.keySet()));
    }

    /**
     * Marks, on each subtype a discriminator maps to, the field that is the discriminator property with
     * the value the discriminator maps the subtype to, so a language that defaults a variant's tag can.
     */
    private void tagDiscriminators() {
        Map<ModelId, Map<String, String>> tags = new LinkedHashMap<>();
        for (Model m : new ArrayList<>(models.values())) {
            if (m instanceof ObjectModel && ((ObjectModel) m).discriminator() != null) {
                ObjectModel base = (ObjectModel) m;
                for (Map.Entry<String, ModelId> e : base.mapped().entrySet()) {
                    tags.computeIfAbsent(e.getValue(), k -> new LinkedHashMap<>())
                            .putIfAbsent(base.discriminator(), e.getKey());
                }
            } else if (m instanceof UnionModel && ((UnionModel) m).discriminator() != null) {
                UnionModel union = (UnionModel) m;
                for (Model.Variant v : union.variants()) {
                    if (v.type() instanceof TypeNode.Ref && v.discriminatorValue() != null) {
                        tags.computeIfAbsent(((TypeNode.Ref) v.type()).target(), k -> new LinkedHashMap<>())
                                .putIfAbsent(union.discriminator(), v.discriminatorValue());
                    }
                }
            }
        }
        for (Map.Entry<ModelId, Map<String, String>> e : tags.entrySet()) {
            Model child = models.get(e.getKey());
            if (!(child instanceof ObjectModel)) {
                continue;
            }
            ObjectModel object = (ObjectModel) child;
            List<Model.Field> fields = new ArrayList<>();
            for (Model.Field f : object.fields()) {
                String value = e.getValue().get(f.wireName());
                fields.add(value == null || f.tag() != null ? f : f.withTag(value));
            }
            models.put(e.getKey(), object.withFields(fields));
        }
    }

    /** True when a schema is declared as a model rather than an alias. */
    static boolean isModel(Schema<?> s) {
        if (s.get$ref() != null) {
            return false;
        }
        return isEnum(s)
                || nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf()) || nonEmpty(s.getAllOf())
                || (s.getProperties() != null && !s.getProperties().isEmpty());
    }

    private static boolean nonEmpty(List<?> list) {
        return list != null && !list.isEmpty();
    }

    private TypeNode componentType(String name) {
        Schema<?> s = components.get(name);
        if (s == null || name.isEmpty()) {
            diagnostics.add("component " + name + " is not a schema; treated as any");
            return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
        }
        if (isModel(s)) {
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

    private Model buildModel(ModelId id, Schema<?> s) {
        if (isEnum(s)) {
            return buildEnum(id, s);
        }
        if (nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf())) {
            return buildUnion(id, s);
        }
        Schema<?> composed = unionOfAllOf(s);
        if (composed != null) {
            return buildUnion(id, composed);
        }
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Set<String> required = new HashSet<>();
        collectProperties(s, props, required, new HashSet<String>(), 0);
        List<Model.Field> fields = new ArrayList<>();
        for (Map.Entry<String, Schema<?>> e : props.entrySet()) {
            fields.add(field(id, e.getKey(), e.getValue(), required.contains(e.getKey())));
        }
        boolean nullableValues = s.getAdditionalProperties() instanceof Schema
                && isNullable((Schema<?>) s.getAdditionalProperties());
        ObjectModel built = new ObjectModel(id, s.getDescription(), fields, additionalProperties(id, s), null, discriminatorOf(s),
                composedNames(s), refWires(s), mappedChildren(id, s), nullableValues);
        boolean tuple = s.getExtensions() != null
                && Boolean.TRUE.equals(s.getExtensions().get(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE));
        return tuple ? built.asTuple() : built;
    }

    /**
     * The subtypes a discriminator maps to, by discriminator value. The explicit mapping comes first, in
     * the order it lists them; every other component that extends the schema through an allOf reference
     * follows, in name order, mapped by its own name. A schema without a discriminator maps nothing.
     */
    private Map<String, ModelId> mappedChildren(ModelId id, Schema<?> s) {
        Map<String, ModelId> mapped = new LinkedHashMap<>();
        if (s.getDiscriminator() == null || s.getDiscriminator().getPropertyName() == null) {
            return mapped;
        }
        Set<ModelId> taken = new HashSet<>();
        if (s.getDiscriminator().getMapping() != null) {
            for (Map.Entry<String, String> e : s.getDiscriminator().getMapping().entrySet()) {
                String target = refName(e.getValue());
                if (target != null && components.containsKey(target)) {
                    ModelId child = ModelId.of(target);
                    mapped.put(e.getKey(), child);
                    taken.add(child);
                }
            }
        }
        for (Map.Entry<String, Schema<?>> e : new TreeMap<>(components).entrySet()) {
            String name = e.getKey();
            if (!name.equals(id.key()) && extendsComponent(e.getValue(), id.key()) && taken.add(ModelId.of(name))) {
                mapped.put(name, ModelId.of(name));
            }
        }
        return mapped;
    }

    /** True when an allOf member of the schema references the component {@code name}. */
    private boolean extendsComponent(Schema<?> candidate, String name) {
        if (!nonEmpty(candidate.getAllOf())) {
            return false;
        }
        for (Schema member : candidate.getAllOf()) {
            if (member.get$ref() != null && name.equals(refName(member.get$ref()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The union an allOf schema is made of: a schema that declares no properties of its own and whose
     * members are inline schemas of which exactly one is a oneOf or anyOf is that union. The other
     * members may declare properties; the union has no place for them, so they are dropped and reported.
     */
    @Nullable
    private Schema<?> unionOfAllOf(Schema<?> s) {
        if (!nonEmpty(s.getAllOf()) || (s.getProperties() != null && !s.getProperties().isEmpty())) {
            return null;
        }
        Schema<?> union = null;
        boolean extra = false;
        for (Schema member : s.getAllOf()) {
            if (member.get$ref() != null) {
                return null;
            }
            if (nonEmpty(member.getOneOf()) || nonEmpty(member.getAnyOf())) {
                if (union != null) {
                    return null;
                }
                union = member;
            } else if (member.getProperties() != null && !member.getProperties().isEmpty()) {
                extra = true;
            }
        }
        if (union != null && extra) {
            diagnostics.add("an allOf of a union and properties is the union; the properties are dropped");
        }
        return union;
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
        int index = 0;
        for (Object v : enumList(s)) {
            if (v != null) {
                String wire = String.valueOf(v);
                String doc = authorText(docs, index, wire);
                members.add(new Model.Member(wire, authorName(names, index, wire),
                        doc == null ? null : StringEscapeUtils.unescapeHtml4(doc)));
            }
            index++;
        }
        Literal def = enumDefault(id.key(), s, s.getDefault() != null ? s.getDefault() : s.getConst());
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
        for (Object v : enumList(s)) {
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
        return text != null && text.matches("(?s).*[\\p{L}\\p{N}].*") ? text : null;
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
        List<Schema> alternatives = nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf();
        boolean anyOf = !nonEmpty(s.getOneOf());
        String discriminator = discriminatorOf(s);
        Map<String, String> valueByRef = new HashMap<>();
        if (s.getDiscriminator() != null && s.getDiscriminator().getMapping() != null) {
            for (Map.Entry<String, String> e : s.getDiscriminator().getMapping().entrySet()) {
                String target = refName(e.getValue());
                if (target != null) {
                    valueByRef.put(target, e.getKey());
                }
            }
        }
        List<Model.Variant> variants = new ArrayList<>();
        for (int i = 0; i < alternatives.size(); i++) {
            Schema<?> alt = alternatives.get(i);
            String ref = refName(alt.get$ref());
            String wire;
            TypeNode type;
            if (ref != null) {
                wire = ref;
                type = componentType(ref);
            } else {
                wire = alt.getTitle() != null ? alt.getTitle() : "Variant" + i;
                type = resolveType(id, "oneOf" + i, alt, 0);
            }
            String value = discriminator == null ? null : valueByRef.getOrDefault(wire, wire);
            variants.add(new Model.Variant(wire, value, type));
        }
        return new UnionModel(id, s.getDescription(), variants, discriminator, anyOf);
    }

    /** Adds the properties of a schema, following an allOf and a reference, in declared order. */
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
                collectProperties(member, props, required, visited, depth + 1);
            }
        }
        if (s.getProperties() != null) {
            // A later member of an allOf, and the schema's own properties, refine an earlier member's
            // property of the same name; the property keeps the place it was first declared at.
            for (Map.Entry<String, Schema> e : s.getProperties().entrySet()) {
                props.put(e.getKey(), e.getValue());
            }
        }
        if (s.getRequired() != null) {
            required.addAll(s.getRequired());
        }
    }

    private Model.Field field(ModelId owner, String name, Schema<?> ps, boolean required) {
        TypeNode type = resolveType(owner, name, ps, 0);
        Schema<?> named = followRefs(ps);
        // A field that names a nullable schema is nullable too: the value may be null.
        boolean nullable = isNullable(ps) || (ps.get$ref() != null && named != null && isNullable(named));
        Literal def = defaultOf(owner, name, ps, required);
        return new Model.Field(name, type, Presence.of(required, nullable), def,
                Boolean.TRUE.equals(ps.getReadOnly()), Boolean.TRUE.equals(ps.getWriteOnly()),
                ps.getDescription(), null, addressFormatOf(ps), "password".equals(ps.getFormat()));
    }

    /** {@code ipv4} or {@code ipv6} when the schema, or the items of an array or map schema, has that format. */
    @Nullable
    private static String addressFormatOf(Schema<?> ps) {
        Schema<?> inner = ps.getItems() != null ? ps.getItems()
                : ps.getAdditionalProperties() instanceof Schema ? (Schema<?>) ps.getAdditionalProperties() : ps;
        String format = inner.getFormat();
        return "ipv4".equals(format) || "ipv6".equals(format) ? format : null;
    }

    /** True when a schema admits null: {@code nullable: true}, or {@code null} among its OpenAPI 3.1 types. */
    static boolean isNullable(Schema<?> s) {
        return Boolean.TRUE.equals(s.getNullable()) || (s.getTypes() != null && s.getTypes().contains("null"));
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
    private TypeNode resolveType(ModelId holder, String location, Schema<?> s, int depth) {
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
            return new TypeNode.ListOf(item, Boolean.TRUE.equals(s.getUniqueItems()));
        }
        Schema<?> wrapped = singleReference(s);
        if (wrapped != null) {
            return resolveType(holder, location, wrapped, depth + 1);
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
            TypeNode value = ap instanceof Schema
                    ? resolveType(holder, location + "Value", (Schema<?>) ap, depth + 1)
                    : TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            // An object that says nothing of its values holds anything; one that says true is a map of any.
            return new TypeNode.MapOf(value, ap == null || Boolean.FALSE.equals(ap));
        }
        return scalarOf(s);
    }

    /**
     * The referenced schema of one that only wraps a reference in a single-member allOf so a sibling
     * keyword (a default, a narrowing {@code enum}, a {@code type} or {@code format}) can sit next to it,
     * or null when the schema declares anything of its own. The reference decides the type.
     */
    @Nullable
    private static Schema<?> singleReference(Schema<?> s) {
        if (s.getAllOf() != null && s.getAllOf().size() == 1 && ((Schema<?>) s.getAllOf().get(0)).get$ref() != null
                && !nonEmpty(s.getOneOf()) && !nonEmpty(s.getAnyOf())
                && (s.getProperties() == null || s.getProperties().isEmpty())
                && s.getAdditionalProperties() == null && s.getDiscriminator() == null) {
            return (Schema<?>) s.getAllOf().get(0);
        }
        return null;
    }

    /** Maps a primitive schema to its scalar, with the integer origin of the normalizer (#270). */
    static TypeNode.Scalar scalarOf(Schema<?> s) {
        String declared = typeOf(s);
        String type = declared == null ? "" : declared;
        String format = s.getFormat();
        switch (type) {
            case "string":
                return scalar(stringKind(format), TypeNode.Wire.JSON_STRING, TypeNode.Origin.DECLARED);
            case "integer":
                if (format != null && !"int64".equals(format)) {
                    // Any width the generator has no key for (int32, uint16, uint8) is the 32-bit integer.
                    return scalar(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
                }
                // The normalizer gives an unformatted integer the int64 format, so only its record tells that
                // integer from one the author declared int64 (#270). Without a format it is unformatted by
                // definition, with or without the normalizer, so the origin never depends on an earlier run.
                boolean declared64 = "int64".equals(format) && !NormalizeIntegerWidthRule.isUnformattedInteger(s);
                return scalar(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER,
                        declared64 ? TypeNode.Origin.DECLARED : TypeNode.Origin.UNFORMATTED_INTEGER);
            case "number":
                return scalar(numberKind(format), TypeNode.Wire.JSON_NUMBER,
                        "float".equals(format) || "double".equals(format) || "decimal".equals(format)
                                ? TypeNode.Origin.DECLARED : TypeNode.Origin.UNFORMATTED_NUMBER);
            case "boolean":
                return scalar(TypeNode.ScalarKind.BOOL, TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
            default:
                return scalar(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
        }
    }

    private static TypeNode.Scalar scalar(TypeNode.ScalarKind kind, TypeNode.Wire wire, TypeNode.Origin origin) {
        return TypeNode.Scalar.of(kind, origin, wire);
    }

    private static TypeNode.ScalarKind stringKind(String format) {
        if ("date".equals(format)) {
            return TypeNode.ScalarKind.DATE;
        }
        if ("date-time".equals(format)) {
            return TypeNode.ScalarKind.DATE_TIME;
        }
        if ("decimal".equals(format)) {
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
        if ("binary".equals(format) || "byte".equals(format)) {
            return TypeNode.ScalarKind.BYTES;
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

    /** The default of a field, or null. A default that does not fit its type is dropped and reported. */
    @Nullable
    private Literal defaultOf(ModelId owner, String field, Schema<?> ps, boolean required) {
        Object value = ps.getDefault();
        Schema<?> wrapped = singleReference(ps);
        Schema<?> typed = wrapped != null ? wrapped : ps;
        Schema<?> target = followRefs(typed);
        if (value == null && target != null && (wrapped != null || ps.get$ref() != null)) {
            // A field that only names a type takes the default the type declares itself.
            value = target.getDefault();
        }
        if (value == null && !required && target != null && isEnum(target) && ps.getConst() != null) {
            // A const of one value is an enum of one member and its default.
            value = ps.getConst();
        }
        if (value == null && !required && wrapped == null && ps.get$ref() == null && isEnum(ps) && enumList(ps).size() == 1) {
            // An optional field that is an enum of one value is that value: nothing else can be sent.
            value = enumList(ps).get(0);
        }
        if (value == null) {
            return null;
        }
        return literalFor(owner.key() + "." + field, typed, value, 0);
    }

    /**
     * The literal of {@code value} as a default of the type {@code s} describes: a scalar, an enum
     * member, a list, a map, a model built from a JSON object, or the one variant of a union that takes
     * it. A value that does not fit is dropped, whole, and reported.
     */
    @Nullable
    private Literal literalFor(String where, Schema<?> s, Object value, int depth) {
        if (depth > MAX_DEPTH) {
            diagnostics.add(where + " has a default that nests too deeply; the default is dropped");
            return null;
        }
        if (value instanceof com.fasterxml.jackson.databind.JsonNode) {
            value = plainValue((com.fasterxml.jackson.databind.JsonNode) value);
        }
        Schema<?> inner = singleReference(s);
        if (inner != null) {
            return literalFor(where, inner, value, depth + 1);
        }
        Schema<?> target = followRefs(s);
        if (target == null) {
            diagnostics.add(where + " has a default on a type that cannot be resolved; the default is dropped");
            return null;
        }
        // An enum is a model, so it is checked before the model guard: its members are the legal defaults.
        if (isEnum(target)) {
            return enumDefault(where, target, value);
        }
        if (nonEmpty(target.getOneOf()) || nonEmpty(target.getAnyOf())) {
            return unionLiteral(where, target, value, depth);
        }
        String type = typeOf(target);
        if ("array".equals(type) || target.getItems() != null) {
            return listLiteral(where, target, value, depth);
        }
        if (isModel(target)) {
            return objectLiteral(where, target, value, depth);
        }
        if ("object".equals(type)) {
            return mapLiteral(where, target, value, depth);
        }
        TypeNode.Scalar scalar = scalarOf(target);
        Literal.Kind kind = Literal.forScalar(scalar.kind()).orElse(null);
        Object wire = wireTextOf(scalar.kind(), value);
        if (kind == null || !typeMatches(kind, wire) || !Literal.fits(kind, String.valueOf(wire))) {
            diagnostics.add(where + " has a default that does not fit its type; the default is dropped");
            return null;
        }
        return Literal.of(kind, String.valueOf(wire));
    }

    /** A JSON default the parser kept as a tree, as the plain maps, lists and scalars of a 3.0 default. */
    private static Object plainValue(com.fasterxml.jackson.databind.JsonNode node) {
        if (node.isObject()) {
            Map<String, Object> out = new LinkedHashMap<>();
            node.properties().forEach(e -> out.put(e.getKey(), plainValue(e.getValue())));
            return out;
        }
        if (node.isArray()) {
            List<Object> out = new ArrayList<>();
            node.forEach(e -> out.add(plainValue(e)));
            return out;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isIntegralNumber()) {
            return node.bigIntegerValue();
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        return node.isNull() ? node : node.asText();
    }

    /** A date or date-time default the parser read as an instant is the text the wire carries. */
    private static Object wireTextOf(TypeNode.ScalarKind kind, Object value) {
        boolean dateTime = kind == TypeNode.ScalarKind.DATE_TIME;
        if (value instanceof java.util.Date) {
            java.time.OffsetDateTime at = ((java.util.Date) value).toInstant().atOffset(java.time.ZoneOffset.UTC);
            return dateTime ? at.toString() : at.toLocalDate().toString();
        }
        if (value instanceof java.time.OffsetDateTime) {
            return dateTime ? value.toString() : ((java.time.OffsetDateTime) value).toLocalDate().toString();
        }
        return value;
    }

    @Nullable
    private Literal listLiteral(String where, Schema<?> target, Object value, int depth) {
        if (!(value instanceof List) || target.getItems() == null) {
            diagnostics.add(where + " has a list default that does not fit its type; the default is dropped");
            return null;
        }
        List<?> list = (List<?>) value;
        if (list.isEmpty()) {
            return Literal.of(Literal.Kind.EMPTY_LIST, "");
        }
        List<Literal> items = new ArrayList<>();
        for (Object element : list) {
            Literal item = element == null ? null : literalFor(where, (Schema<?>) target.getItems(), element, depth + 1);
            if (item == null) {
                return null;
            }
            items.add(item);
        }
        return Literal.list(items);
    }

    @Nullable
    private Literal mapLiteral(String where, Schema<?> target, Object value, int depth) {
        if (!(value instanceof Map)) {
            diagnostics.add(where + " has an object default that does not fit its type; the default is dropped");
            return null;
        }
        Map<?, ?> map = (Map<?, ?>) value;
        if (map.isEmpty()) {
            return Literal.of(Literal.Kind.EMPTY_MAP, "");
        }
        if (!(target.getAdditionalProperties() instanceof Schema)) {
            diagnostics.add(where + " has a default on an untyped object; the default is dropped");
            return null;
        }
        Map<String, Literal> entries = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            Literal item = e.getValue() == null ? null
                    : literalFor(where, (Schema<?>) target.getAdditionalProperties(), e.getValue(), depth + 1);
            if (item == null) {
                return null;
            }
            entries.put(String.valueOf(e.getKey()), item);
        }
        return Literal.map(entries);
    }

    @Nullable
    private Literal objectLiteral(String where, Schema<?> target, Object value, int depth) {
        if (!(value instanceof Map)) {
            diagnostics.add(where + " has a model default that is not an object; the default is dropped");
            return null;
        }
        Map<?, ?> object = (Map<?, ?>) value;
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Set<String> required = new HashSet<>();
        collectProperties(target, props, required, new HashSet<String>(), 0);
        for (Object key : object.keySet()) {
            if (!props.containsKey(String.valueOf(key))) {
                diagnostics.add(where + " has a model default with a property the model does not declare; the default is dropped");
                return null;
            }
        }
        Map<String, Literal> fields = new LinkedHashMap<>();
        for (Map.Entry<String, Schema<?>> p : props.entrySet()) {
            if (!object.containsKey(p.getKey())) {
                if (required.contains(p.getKey())) {
                    diagnostics.add(where + " has a model default that leaves out a required property; the default is dropped");
                    return null;
                }
                continue;
            }
            Object element = object.get(p.getKey());
            Literal field = element == null ? null : literalFor(where, p.getValue(), element, depth + 1);
            if (field == null) {
                return null;
            }
            fields.put(p.getKey(), field);
        }
        return Literal.object(fields);
    }

    @Nullable
    private Literal unionLiteral(String where, Schema<?> union, Object value, int depth) {
        List<Schema> alternatives = nonEmpty(union.getOneOf()) ? union.getOneOf() : union.getAnyOf();
        Integer branch = matchedBranch(union, alternatives, value);
        if (branch == null) {
            diagnostics.add(where + " has a union default that matches no single variant; the default is dropped");
            return null;
        }
        Literal inner = literalFor(where, alternatives.get(branch), value, depth + 1);
        return inner == null ? null : Literal.union(branch, inner);
    }

    /** The index of the one variant a union default belongs to, or null when none or several take it. */
    @Nullable
    private Integer matchedBranch(Schema<?> union, List<Schema> alternatives, Object value) {
        Discriminator discriminator = union.getDiscriminator();
        if (discriminator != null && discriminator.getPropertyName() != null) {
            if (!(value instanceof Map)) {
                return null;
            }
            Object tag = ((Map<?, ?>) value).get(discriminator.getPropertyName());
            if (!(tag instanceof String)) {
                return null;
            }
            String mapped = discriminator.getMapping() == null ? null : discriminator.getMapping().get(tag);
            String target = mapped == null ? (String) tag : refName(mapped);
            for (int i = 0; i < alternatives.size(); i++) {
                if (alternatives.get(i).get$ref() != null && java.util.Objects.equals(target, refName(alternatives.get(i).get$ref()))) {
                    return i;
                }
            }
            return null;
        }
        Integer found = null;
        for (int i = 0; i < alternatives.size(); i++) {
            if (acceptsDefault(alternatives.get(i), value)) {
                if (found != null) {
                    return null;
                }
                found = i;
            }
        }
        return found;
    }

    /** Whether a union variant takes a default value by its JSON type, or by its enum members. */
    private boolean acceptsDefault(Schema<?> variant, Object value) {
        Schema<?> resolved = followRefs(variant);
        if (resolved == null) {
            return false;
        }
        if (isEnum(resolved)) {
            for (Object member : enumValues(resolved)) {
                if (String.valueOf(member).equals(String.valueOf(value))) {
                    return true;
                }
            }
            return false;
        }
        if (nonEmpty(resolved.getAllOf()) || nonEmpty(resolved.getOneOf()) || nonEmpty(resolved.getAnyOf())) {
            return false;
        }
        String type = typeOf(resolved);
        if ("string".equals(type)) {
            return value instanceof String;
        }
        if ("integer".equals(type)) {
            return value instanceof Integer || value instanceof Long || value instanceof java.math.BigInteger;
        }
        if ("number".equals(type)) {
            return value instanceof Number;
        }
        if ("boolean".equals(type)) {
            return value instanceof Boolean;
        }
        if ("array".equals(type)) {
            return value instanceof List;
        }
        return value instanceof Map && ("object".equals(type) || resolved.getProperties() != null);
    }

    /** True for a schema that is an enum: it lists values and is not an array of them. */
    private static boolean isEnum(Schema<?> s) {
        return (nonEmpty(s.getEnum()) || s.getConst() != null) && !"array".equals(typeOf(s));
    }

    /** The values of an enum; a {@code const} is an enum of its one value. */
    private static List<?> enumList(Schema<?> s) {
        return nonEmpty(s.getEnum()) ? s.getEnum() : List.of(s.getConst());
    }

    @Nullable
    private Literal enumDefault(String where, Schema<?> s, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        List<Object> values = enumValues(s);
        String member = null;
        for (Object v : values) {
            if (String.valueOf(v).equals(String.valueOf(value)) || sameNumber(v, value)) {
                member = String.valueOf(v);
                break;
            }
        }
        if (member == null) {
            diagnostics.add(where + " has a default that is not a member of its enum; the default is dropped");
            return null;
        }
        return Literal.of(EnumModel.rawKindOf(s.getType(), values), member);
    }

    /** True when both are numbers of the same value, whatever their written form ({@code 1} and {@code 1.0}). */
    private static boolean sameNumber(Object a, Object b) {
        if (!(a instanceof Number) || !(b instanceof Number)) {
            return false;
        }
        return new java.math.BigDecimal(String.valueOf(a)).compareTo(new java.math.BigDecimal(String.valueOf(b))) == 0;
    }

    private static boolean typeMatches(Literal.Kind kind, Object value) {
        switch (kind) {
            case STRING:
                return value instanceof String;
            case BOOL:
                return value instanceof Boolean;
            case INT32:
            case INT64:
                return value instanceof Integer || value instanceof Long;
            default:
                return value instanceof Number;
        }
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
