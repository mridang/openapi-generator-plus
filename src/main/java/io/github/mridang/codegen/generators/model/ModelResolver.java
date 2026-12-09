package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import javax.annotation.Nullable;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.openapitools.codegen.utils.ModelUtils;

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
        return ModelGraph.of(resolver.models.values(), resolver.diagnostics);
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

    /**
     * The component an {@code allOf} of one {@code $ref} names, with no properties and no union
     * (the normalizer's spelling of a {@code $ref} with siblings), or null. The codegen types such a
     * schema as the component even when it also lists an {@code enum} that narrows it.
     */
    @Nullable
    private String singleReference(Schema<?> s) {
        List<Schema> all = s.getAllOf();
        if (all == null || all.size() != 1 || all.get(0).get$ref() == null
                || nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf())
                || (s.getProperties() != null && !s.getProperties().isEmpty())) {
            return null;
        }
        return refName(all.get(0).get$ref());
    }

    /**
     * A schema that adds nothing of its own to a union it wraps in an {@code allOf} (no properties, one
     * referenced union and no discriminator of its own): the union it is, with the wrapper's description, or null.
     */
    @Nullable
    private Schema<?> unionThroughAllOf(Schema<?> s) {
        if (!nonEmpty(s.getAllOf()) || s.getDiscriminator() != null
                || (s.getProperties() != null && !s.getProperties().isEmpty())) {
            return null;
        }
        for (Schema member : s.getAllOf()) {
            String name = refName(member.get$ref());
            Schema<?> target = name == null ? null : components.get(name);
            if (target != null && (nonEmpty(target.getOneOf()) || nonEmpty(target.getAnyOf()))) {
                Schema<Object> merged = new Schema<>();
                merged.setOneOf(nonEmpty(target.getOneOf()) ? target.getOneOf() : null);
                merged.setAnyOf(nonEmpty(target.getOneOf()) ? null : target.getAnyOf());
                merged.setDiscriminator(s.getDiscriminator() != null ? s.getDiscriminator() : target.getDiscriminator());
                merged.setDescription(s.getDescription());
                return merged;
            }
        }
        return null;
    }

    /**
     * The component a schema inherits from: the first {@code allOf} reference to an object that has a
     * discriminator and no parent of its own (a discriminated base), or null. The fields of the
     * base are still collected into the child, so the child lists every field.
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
        Schema<?> inherited = unionThroughAllOf(s);
        if (inherited != null) {
            return buildUnion(id, inherited);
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
        return new ObjectModel(id, s.getDescription(), fields, additionalProperties(id, s), parent,
                discriminatorOf(s));
    }

    private Model buildEnum(ModelId id, Schema<?> s) {
        List<Model.Member> members = new ArrayList<>();
        for (Object v : s.getEnum()) {
            members.add(new Model.Member(String.valueOf(v)));
        }
        Literal def = enumDefault(id.key(), s, s.getDefault());
        return new EnumModel(id, s.getDescription(), members, def, scalarOf(s));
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
                type = resolveType(id, "oneOf" + i, alt, 0);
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
        // A model that inherits a union takes the properties of its variants, as the codegen merges them.
        List<Schema> alternatives = nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf();
        if (depth > 0 && nonEmpty(alternatives)) {
            for (Schema alternative : alternatives) {
                collectUnionVariantProperties(alternative, props, required, visited, depth + 1);
            }
        }
        if (nonEmpty(s.getAllOf())) {
            for (Schema member : s.getAllOf()) {
                collectProperties(member, props, required, visited, depth + 1);
            }
        }
        if (s.getProperties() != null) {
            for (Map.Entry<String, Schema> e : s.getProperties().entrySet()) {
                // A later allOf member redeclares a property in place: it keeps its first position
                // and takes the later schema, as the codegen merges them.
                props.put(e.getKey(), e.getValue());
            }
        }
        if (s.getRequired() != null) {
            required.addAll(s.getRequired());
        }
    }

    private void collectUnionVariantProperties(Schema<?> variant, Map<String, Schema<?>> props,
            Set<String> required, Set<String> visited, int depth) {
        Map<String, Schema<?>> own = new LinkedHashMap<>();
        collectProperties(variant, own, required, new HashSet<String>(visited), depth);
        for (Map.Entry<String, Schema<?>> e : own.entrySet()) {
            props.put(e.getKey(), e.getValue());
        }
    }

    private Model.Field field(ModelId owner, String name, Schema<?> ps, boolean required) {
        TypeNode type = resolveType(owner, name, ps, 0);
        boolean nullable = isNullable(ps);
        Literal def = defaultOf(owner, name, ps);
        return new Model.Field(name, type, Presence.of(required, nullable), def,
                Boolean.TRUE.equals(ps.getReadOnly()), Boolean.TRUE.equals(ps.getWriteOnly()),
                ps.getDescription(), "password".equals(ps.getFormat()));
    }

    /**
     * True when a null is a legal value of the schema: it is declared nullable, its type list holds
     * {@code null}, it is a {@code oneOf} or {@code anyOf} with a {@code null} member, or it has no type
     * at all (any value, null included). A reference
     * is nullable when the schema it points to is.
     */
    private boolean isNullable(Schema<?> s) {
        if (Boolean.TRUE.equals(s.getNullable()) || ModelUtils.isNullable(s) || ModelUtils.isAnyType(s)) {
            return true;
        }
        if (s.get$ref() != null) {
            Schema<?> target = followRefs(s);
            return target != null && (Boolean.TRUE.equals(target.getNullable()) || ModelUtils.isNullable(target));
        }
        return false;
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
        String single = singleReference(s);
        if (single != null) {
            return componentType(single);
        }
        if ("array".equals(typeOf(s)) || s.getItems() != null) {
            TypeNode item = s.getItems() == null
                    ? TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER)
                    : resolveType(holder, location + "Item", s.getItems(), depth + 1);
            return new TypeNode.ListOf(item, Boolean.TRUE.equals(s.getUniqueItems()));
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
            // An object with no properties that does not declare additional ones is free-form: the
            // codegen types it as any value, not as a map (only additionalProperties makes a map).
            if (ap == null || Boolean.FALSE.equals(ap)) {
                return scalar(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
            }
            TypeNode value = ap instanceof Schema
                    ? resolveType(holder, location + "Value", (Schema<?>) ap, depth + 1)
                    : TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_NUMBER);
            return new TypeNode.MapOf(value);
        }
        return scalarOf(s);
    }

    /** Maps a primitive schema to its scalar, with the integer origin of the normalizer (#270). */
    public static TypeNode.Scalar scalarOf(Schema<?> s) {
        String declared = typeOf(s);
        String type = declared == null ? "" : declared;
        String format = s.getFormat();
        switch (type) {
            case "string":
                return scalar(stringKind(format), TypeNode.Wire.JSON_STRING, TypeNode.Origin.DECLARED);
            case "integer":
                // A format other than int64 (int32, or one the codegen does not know, such as uint16 or
                // uint64) is the codegen's default integer type, which is 32 bits wide.
                if (format != null && !"int64".equals(format)) {
                    return scalar(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
                }
                // The normalizer gives an unformatted integer the int64 format, so only its record tells that
                // integer from one the author declared int64 (#270). Without a format it is unformatted by
                // definition, with or without the normalizer, so the origin never depends on an earlier run.
                boolean declared64 = "int64".equals(format) && !NormalizeIntegerWidthRule.isUnformattedInteger(s);
                return scalar(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER,
                        declared64 ? TypeNode.Origin.DECLARED : TypeNode.Origin.UNFORMATTED_INTEGER);
            case "number":
                return scalar(numberKind(format), TypeNode.Wire.JSON_NUMBER, TypeNode.Origin.DECLARED);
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
        if ("ipv4".equals(format)) {
            return TypeNode.ScalarKind.IPV4;
        }
        if ("ipv6".equals(format)) {
            return TypeNode.ScalarKind.IPV6;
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
        List<Model.Member> members = new ArrayList<>();
        boolean found = false;
        for (Object v : s.getEnum()) {
            members.add(new Model.Member(String.valueOf(v)));
            found |= String.valueOf(v).equals(String.valueOf(value));
        }
        if (!found) {
            diagnostics.add(where + " has a default that is not a member of its enum; the default is dropped");
            return null;
        }
        return Literal.of(EnumModel.rawKindOf(members), String.valueOf(value));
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
