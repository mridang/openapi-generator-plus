package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import org.apache.commons.text.StringEscapeUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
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

    private static final String REF_PREFIX = "#/components/schemas/";
    private static final int MAX_DEPTH = 32;

    private final Map<String, Schema<?>> components;
    private final Map<ModelId, Model> models = new TreeMap<>();
    private final Map<String, TypeNode> aliases = new HashMap<>();
    private final Set<String> building = new HashSet<>();
    /** The schema each inline id was built from, so a revisit of the same schema is told from a clash. */
    private final Map<ModelId, Schema<?>> inlineSources = new HashMap<>();
    private final List<String> diagnostics = new ArrayList<>();

    private final boolean freeFormObjectIsAny;
    private final boolean enumVariantsAreRaw;

    private ModelResolver(Map<String, Schema<?>> components, boolean freeFormObjectIsAny,
            boolean enumVariantsAreRaw) {
        this.components = components;
        this.freeFormObjectIsAny = freeFormObjectIsAny;
        this.enumVariantsAreRaw = enumVariantsAreRaw;
    }

    /** Resolves every component of a document into a graph, with its diagnostics. */
    public static ModelGraph resolve(Map<String, Schema<?>> components) {
        return resolve(components, false);
    }

    /**
     * Resolves every component of a document into a graph. A language that keeps a free-form object
     * as the any type ({@link ModelDescriptor#freeFormObjectIsAny()}) has one resolve as the any
     * scalar, not as a map of any.
     */
    public static ModelGraph resolve(Map<String, Schema<?>> components, boolean freeFormObjectIsAny) {
        return resolve(components, freeFormObjectIsAny, false);
    }

    /**
     * Resolves every component of a document into a graph. A language whose unions hold the wire
     * type of an inline enum ({@link ModelDescriptor#enumVariantsAreRaw()}) has such a variant
     * resolve as the enum's scalar, not as a model of its own.
     */
    public static ModelGraph resolve(Map<String, Schema<?>> components, boolean freeFormObjectIsAny,
            boolean enumVariantsAreRaw) {
        ModelResolver resolver = new ModelResolver(components, freeFormObjectIsAny, enumVariantsAreRaw);
        for (String name : new TreeMap<>(components).keySet()) {
            resolver.componentType(name);
        }
        return ModelGraph.of(resolver.models.values(), resolver.diagnostics, new ArrayList<>(components.keySet()));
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
        if (nonEmpty(s.getEnum())) {
            return buildEnum(id, s);
        }
        if (nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf())) {
            return buildUnion(id, s);
        }
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Set<String> required = new HashSet<>();
        collectProperties(s, props, required, new HashSet<String>(), 0);
        List<Model.Field> fields = new ArrayList<>();
        for (Map.Entry<String, Schema<?>> e : props.entrySet()) {
            fields.add(field(id, e.getKey(), e.getValue(), required.contains(e.getKey())));
        }
        return new ObjectModel(id, s.getDescription(), fields, additionalProperties(id, s), null, discriminatorOf(s),
                composedNames(s), refWires(s));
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
        for (Object v : s.getEnum()) {
            if (v != null) {
                String wire = String.valueOf(v);
                String doc = authorText(docs, index, wire);
                members.add(new Model.Member(wire, authorName(names, index, wire),
                        doc == null ? null : StringEscapeUtils.unescapeHtml4(doc)));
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
                type = enumVariantsAreRaw && isEnum(alt) ? scalarOf(alt) : resolveType(id, "oneOf" + i, alt, 0);
                // A variant that holds any object has no type to decode into, so it is the any type.
                if (freeFormObjectIsAny && type instanceof TypeNode.MapOf
                        && ((TypeNode.MapOf) type).value() instanceof TypeNode.Scalar
                        && ((TypeNode.Scalar) ((TypeNode.MapOf) type).value()).kind() == TypeNode.ScalarKind.ANY) {
                    type = TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
                }
            }
            String value = discriminator == null ? null : valueByRef.getOrDefault(wire, wire);
            variants.add(new Model.Variant(wire, value, type));
        }
        return new UnionModel(id, s.getDescription(), variants, discriminator);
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
            for (Map.Entry<String, Schema> e : s.getProperties().entrySet()) {
                // A later member of an allOf refines an earlier one, so its definition of a property wins
                // and the property keeps the position of its first declaration.
                props.put(e.getKey(), e.getValue());
            }
        }
        if (s.getRequired() != null) {
            required.addAll(s.getRequired());
        }
    }

    private Model.Field field(ModelId owner, String name, Schema<?> ps, boolean required) {
        TypeNode type = resolveType(owner, name, ps, 0);
        boolean nullable = allowsNull(ps, 0);
        Literal def = defaultOf(owner, name, ps);
        return new Model.Field(name, type, Presence.of(required, nullable), def,
                Boolean.TRUE.equals(ps.getReadOnly()), Boolean.TRUE.equals(ps.getWriteOnly()),
                ps.getDescription());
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
        return all != null && all.size() == 1 && allowsNull(all.get(0), depth + 1);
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
            if (ap == null && freeFormObjectIsAny) {
                return TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            }
            TypeNode value = ap instanceof Schema
                    ? resolveType(holder, location + "Value", (Schema<?>) ap, depth + 1)
                    : TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            return new TypeNode.MapOf(value, ap == null);
        }
        return scalarOf(s);
    }

    /**
     * The referenced schema of one that only wraps a reference in a single-member allOf so a sibling
     * keyword (a default) can sit next to it, or null when the schema declares anything of its own.
     */
    @Nullable
    private Schema<?> singleReference(Schema<?> s) {
        if (s.getAllOf() != null && s.getAllOf().size() == 1 && ((Schema<?>) s.getAllOf().get(0)).get$ref() != null
                && !nonEmpty(s.getOneOf()) && !nonEmpty(s.getAnyOf())
                && (s.getProperties() == null || s.getProperties().isEmpty())
                && s.getAdditionalProperties() == null && s.getDiscriminator() == null) {
            Schema<?> reference = (Schema<?>) s.getAllOf().get(0);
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
        String declared = typeOf(s);
        String type = declared == null ? "" : declared;
        String format = s.getFormat();
        switch (type) {
            case "string":
                return scalar(stringKind(format), TypeNode.Wire.JSON_STRING, TypeNode.Origin.DECLARED);
            case "integer":
                if ("int32".equals(format)) {
                    return scalar(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
                }
                // The normalizer gives an unformatted integer the int64 format, so only its record tells that
                // integer from one the author declared int64 (#270). Without a format it is unformatted by
                // definition, with or without the normalizer, so the origin never depends on an earlier run.
                boolean declared64 = "int64".equals(format) && !NormalizeIntegerWidthRule.isUnformattedInteger(s);
                return scalar(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER,
                        declared64 ? TypeNode.Origin.DECLARED
                                : format != null && !"int64".equals(format)
                                        ? TypeNode.Origin.UNKNOWN_FORMAT_INTEGER
                                        : TypeNode.Origin.UNFORMATTED_INTEGER);
            case "number":
                return scalar(numberKind(format), TypeNode.Wire.JSON_NUMBER,
                        format == null ? TypeNode.Origin.UNFORMATTED_NUMBER : TypeNode.Origin.DECLARED);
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

    /** The default of a field, or null. A default that does not fit its type is dropped and reported. */
    @Nullable
    private Literal defaultOf(ModelId owner, String field, Schema<?> ps) {
        Object value = ps.getDefault();
        if (value == null) {
            return null;
        }
        Schema<?> target = followRefs(ps);
        String where = owner.key() + "." + field;
        // An enum is a model, so it is checked before the model guard: its members are the legal defaults.
        if (target != null && isEnum(target)) {
            return enumDefault(where, target, value);
        }
        if (target == null || isModel(target) || "array".equals(typeOf(target))
                || "object".equals(typeOf(target))) {
            diagnostics.add(where + " has a default on a model or container; the default is dropped");
            return null;
        }
        Literal.Kind kind = Literal.forScalar(scalarOf(target).kind()).orElse(null);
        if (kind == null || !typeMatches(kind, value) || !Literal.fits(kind, String.valueOf(value))) {
            diagnostics.add(where + " has a default that does not fit its type; the default is dropped");
            return null;
        }
        return Literal.of(kind, String.valueOf(value));
    }

    /** True for a schema that is an enum: it lists values and is not an array of them. */
    private static boolean isEnum(Schema<?> s) {
        return nonEmpty(s.getEnum()) && !"array".equals(typeOf(s));
    }

    @Nullable
    private Literal enumDefault(String where, Schema<?> s, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        List<Object> values = enumValues(s);
        boolean found = false;
        for (Object v : values) {
            found |= String.valueOf(v).equals(String.valueOf(value));
        }
        if (!found) {
            diagnostics.add(where + " has a default that is not a member of its enum; the default is dropped");
            return null;
        }
        return Literal.of(EnumModel.rawKindOf(s.getType(), values), String.valueOf(value));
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
