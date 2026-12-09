package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import javax.annotation.Nullable;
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
        resolver.wireDiscriminators();
        return ModelGraph.of(resolver.models.values(), resolver.diagnostics, new ArrayList<>(components.keySet()));
    }

    /**
     * Gives each variant of a discriminated union, and each model that composes a discriminated base
     * (or that the base's mapping names), its own discriminator value as the default of the
     * discriminator field; a model that composes the base also takes it as its parent.
     */
    private void wireDiscriminators() {
        for (Model m : new ArrayList<>(models.values())) {
            String property = m instanceof UnionModel ? ((UnionModel) m).discriminator() : null;
            if (property != null) {
                for (Model.Variant v : ((UnionModel) m).variants()) {
                    String value = v.discriminatorValue();
                    if (value != null && v.type() instanceof TypeNode.Ref) {
                        discriminatorDefault(((TypeNode.Ref) v.type()).target(), property, value);
                    }
                }
            }
        }
        for (Map.Entry<String, Schema<?>> e : components.entrySet()) {
            Model base = models.get(ModelId.of(e.getKey()));
            Discriminator d = e.getValue().getDiscriminator();
            if (!(base instanceof ObjectModel) || d == null || d.getPropertyName() == null) {
                continue;
            }
            Map<String, String> valueOf = new HashMap<>();
            if (d.getMapping() != null) {
                for (Map.Entry<String, String> mapped : d.getMapping().entrySet()) {
                    String target = mappingTarget(mapped.getValue());
                    if (target != null) {
                        valueOf.putIfAbsent(target, mapped.getKey());
                    }
                }
            }
            for (Map.Entry<String, Schema<?>> c : components.entrySet()) {
                if (composesReference(c.getValue(), e.getKey())) {
                    valueOf.putIfAbsent(c.getKey(), c.getKey());
                    Model child = models.get(ModelId.of(c.getKey()));
                    if (child instanceof ObjectModel && ((ObjectModel) child).parent() == null) {
                        models.put(child.id(), ((ObjectModel) child).withParent(base.id()));
                    }
                }
            }
            for (Map.Entry<String, String> v : valueOf.entrySet()) {
                discriminatorDefault(ModelId.of(v.getKey()), d.getPropertyName(), v.getValue());
            }
        }
    }

    /** Whether an allOf of the schema names the component directly. */
    private static boolean composesReference(Schema<?> s, String component) {
        if (s.getAllOf() == null) {
            return false;
        }
        for (Object member : s.getAllOf()) {
            String ref = ((Schema<?>) member).get$ref();
            if (ref != null && ref.equals(REF_PREFIX + component)) {
                return true;
            }
        }
        return false;
    }

    /** Sets the default of the discriminator field of an object to the discriminator value, when it has none. */
    private void discriminatorDefault(ModelId target, String property, String value) {
        Model m = models.get(target);
        if (!(m instanceof ObjectModel)) {
            return;
        }
        ObjectModel o = (ObjectModel) m;
        for (int i = 0; i < o.fields().size(); i++) {
            Model.Field f = o.fields().get(i);
            if (!f.wireName().equals(property) || f.defaultValue() != null) {
                continue;
            }
            Literal lit = null;
            if (f.type() instanceof TypeNode.Scalar && ((TypeNode.Scalar) f.type()).kind() == TypeNode.ScalarKind.STRING) {
                lit = Literal.of(Literal.Kind.STRING, value);
            } else if (f.type() instanceof TypeNode.Ref && models.get(((TypeNode.Ref) f.type()).target()) instanceof EnumModel) {
                EnumModel en = (EnumModel) models.get(((TypeNode.Ref) f.type()).target());
                for (Model.Member member : en.members()) {
                    if (member.wireValue().equals(value)) {
                        lit = Literal.of(en.rawKind(), value);
                    }
                }
            }
            if (lit != null) {
                List<Model.Field> fields = new ArrayList<>(o.fields());
                fields.set(i, f.withDefault(lit));
                models.put(target, o.withFields(fields));
            }
            return;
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
            return buildUnion(id, s, s);
        }
        Schema<?> union = singleUnionReference(s);
        if (union != null) {
            return buildUnion(id, union, s);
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

    /**
     * The union a schema only wraps: an allOf of one reference to a oneOf or anyOf that declares no
     * property of its own, so the schema is that union under another name. Null otherwise.
     */
    @Nullable
    private Schema<?> singleUnionReference(Schema<?> s) {
        if (s.getAllOf() == null || s.getAllOf().size() != 1
                || (s.getProperties() != null && !s.getProperties().isEmpty())) {
            return null;
        }
        String ref = refName(((Schema<?>) s.getAllOf().get(0)).get$ref());
        Schema<?> target = ref == null ? null : components.get(ref);
        return target != null && (nonEmpty(target.getOneOf()) || nonEmpty(target.getAnyOf())) ? target : null;
    }

    /**
     * Builds a union of the alternatives of {@code source}; the discriminator and the description are
     * those of {@code owner}, or of {@code source} where the owner declares none.
     */
    private Model buildUnion(ModelId id, Schema<?> source, Schema<?> owner) {
        Schema<?> s = source;
        List<Schema> alternatives = nonNullAlternatives(nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf());
        Discriminator declared = owner.getDiscriminator() != null ? owner.getDiscriminator() : s.getDiscriminator();
        String discriminator = declared == null ? null : declared.getPropertyName();
        Map<String, String> valueByRef = new HashMap<>();
        if (declared != null && declared.getMapping() != null) {
            for (Map.Entry<String, String> e : declared.getMapping().entrySet()) {
                String target = mappingTarget(e.getValue());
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
                type = resolveType(id, "oneOf" + i, alt, 0);
                // An alternative that only wraps a reference is named for the model it refers to.
                wire = alt.getTitle() != null ? alt.getTitle()
                        : type instanceof TypeNode.Ref && ((TypeNode.Ref) type).target().key().indexOf('#') < 0
                                ? ((TypeNode.Ref) type).target().key() : "Variant" + i;
            }
            String value = discriminator == null ? null : valueByRef.getOrDefault(wire, wire);
            variants.add(new Model.Variant(wire, value, type));
        }
        return new UnionModel(id, owner.getDescription() != null ? owner.getDescription() : s.getDescription(),
                variants, discriminator, nonEmpty(s.getOneOf()));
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
                // A oneOf or anyOf inside an allOf adds the properties of each of its variants, as
                // the document loader flattens it.
                if (nonEmpty(member.getOneOf())) {
                    for (Object variant : member.getOneOf()) {
                        collectProperties((Schema<?>) variant, props, required, visited, depth + 1);
                    }
                }
                if (nonEmpty(member.getAnyOf())) {
                    for (Object variant : member.getAnyOf()) {
                        collectProperties((Schema<?>) variant, props, required, visited, depth + 1);
                    }
                }
            }
        }
        if (s.getProperties() != null) {
            for (Map.Entry<String, Schema> e : s.getProperties().entrySet()) {
                // A later declaration refines an earlier one (an allOf member narrows its parent), and
                // keeps the position of the first.
                props.put(e.getKey(), e.getValue());
            }
        }
        if (s.getRequired() != null) {
            required.addAll(s.getRequired());
        }
    }

    private Model.Field field(ModelId owner, String name, Schema<?> ps, boolean required) {
        TypeNode type = resolveType(owner, name, ps, 0);
        boolean nullable = mayBeNull(ps) || referencedMayBeNull(ps, 0);
        Literal def = defaultOf(owner, name, ps);
        return new Model.Field(name, type, Presence.of(required, nullable), def,
                Boolean.TRUE.equals(ps.getReadOnly()), Boolean.TRUE.equals(ps.getWriteOnly()),
                ps.getDescription());
    }

    /** Whether the schema is a reference, or wraps one, to a component whose values may be null. */
    private boolean referencedMayBeNull(Schema<?> s, int depth) {
        if (depth > MAX_DEPTH) {
            return false;
        }
        String ref = refName(s.get$ref());
        if (ref == null && s.getAllOf() != null && s.getAllOf().size() == 1) {
            ref = refName(((Schema<?>) s.getAllOf().get(0)).get$ref());
        }
        Schema<?> target = ref == null ? null : components.get(ref);
        return target != null && (mayBeNull(target) || referencedMayBeNull(target, depth + 1));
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
        if (hasNullAlternative(s) && (s.getProperties() == null || s.getProperties().isEmpty())) {
            List<Schema> rest = nonNullAlternatives(nonEmpty(s.getOneOf()) ? s.getOneOf() : s.getAnyOf());
            if (rest.size() == 1 && s.getEnum() == null) {
                return resolveType(holder, location, rest.get(0), depth + 1);
            }
            if (rest.isEmpty()) {
                return TypeNode.Scalar.of(TypeNode.ScalarKind.NULL, TypeNode.Wire.JSON_NUMBER);
            }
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
            return new TypeNode.MapOf(value, ap == null || Boolean.FALSE.equals(ap));
        }
        return scalarOf(s);
    }

    /**
     * The referenced schema of one that only wraps a reference in a single-member allOf so a sibling
     * keyword (a default) can sit next to it, or null when the schema declares anything of its own.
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
                TypeNode.ScalarKind kind = stringKind(format);
                if (kind == TypeNode.ScalarKind.STRING && format != null && !format.isEmpty()) {
                    return TypeNode.Scalar.ofFormat(kind, TypeNode.Origin.DECLARED, TypeNode.Wire.JSON_STRING, format);
                }
                return scalar(kind, TypeNode.Wire.JSON_STRING, TypeNode.Origin.DECLARED);
            case "integer":
                if ("int32".equals(format)) {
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
    private Literal defaultOf(ModelId owner, String field, Schema<?> ps) {
        Object value = ps.getDefault();
        if (value == null && ps.get$ref() == null) {
            // A const is the only value the field can hold, so it is also the field's default.
            value = ps.getConst();
        }
        if (value == null && ps.get$ref() == null && isEnum(ps) && enumValues(ps).size() == 1) {
            // An enum of one value (what a const becomes) leaves the field no other value to hold.
            value = enumValues(ps).get(0);
        }
        // A sibling default next to a lone reference in an allOf belongs to the referenced type.
        Schema<?> wrapped = singleReference(ps);
        Schema<?> referring = wrapped != null ? wrapped : ps;
        Schema<?> target = followRefs(referring);
        // A reference to a schema that declares a default gives the property that default.
        if (value == null && referring.get$ref() != null && target != null) {
            value = target.getDefault();
        }
        if (value == null) {
            return null;
        }
        return literalOf(owner.key() + "." + field, target, value);
    }

    /**
     * The literal of {@code value} for a schema: a scalar, an enum member, a list, set or map of
     * literals, or the JSON null; null (with a diagnostic) when it does not fit the schema.
     */
    @Nullable
    private Literal literalOf(String where, @Nullable Schema<?> target, Object raw) {
        Object value = raw;
        if (value instanceof com.fasterxml.jackson.databind.JsonNode) {
            com.fasterxml.jackson.databind.JsonNode node = (com.fasterxml.jackson.databind.JsonNode) value;
            if (node.isNull()) {
                return Literal.nullValue();
            }
            value = io.swagger.v3.core.util.Json.mapper().convertValue(node, Object.class);
        }
        // An enum is a model, so it is checked before the model guard: its members are the legal defaults.
        if (target != null && isEnum(target)) {
            return enumDefault(where, target, value);
        }
        if (target != null && isUnionSchema(target)) {
            return unionDefault(where, target, value);
        }
        if (target != null && value instanceof Map && target.getProperties() != null && !target.getProperties().isEmpty()
                && !nonEmpty(target.getAllOf())) {
            Map<String, Literal> fields = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                Schema<?> propSchema = target.getProperties().get(String.valueOf(entry.getKey()));
                Literal lit = propSchema == null ? null : literalOf(where, followRefs(propSchema), entry.getValue());
                if (lit == null) {
                    diagnostics.add(where + " has a model default with a field that does not fit; the default is dropped");
                    return null;
                }
                fields.put(String.valueOf(entry.getKey()), lit);
            }
            return Literal.model(fields);
        }
        if (target != null && value instanceof List && ("array".equals(typeOf(target)) || target.getItems() != null)) {
            List<Literal> items = new ArrayList<>();
            Schema<?> itemSchema = target.getItems() == null ? null : followRefs(target.getItems());
            for (Object item : (List<?>) value) {
                Literal lit = itemSchema == null ? null : literalOf(where, itemSchema, item);
                if (lit == null) {
                    diagnostics.add(where + " has a list default with an element that does not fit; the default is dropped");
                    return null;
                }
                items.add(lit);
            }
            return Literal.list(Boolean.TRUE.equals(target.getUniqueItems()), items);
        }
        if (target != null && value instanceof Map && !isModel(target)
                && ("object".equals(typeOf(target)) || target.getAdditionalProperties() instanceof Schema)) {
            Map<String, Literal> entries = new LinkedHashMap<>();
            Schema<?> valueSchema = target.getAdditionalProperties() instanceof Schema
                    ? followRefs((Schema<?>) target.getAdditionalProperties()) : null;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                Literal lit = valueSchema == null ? null : literalOf(where, valueSchema, entry.getValue());
                if (lit == null) {
                    diagnostics.add(where + " has a map default with a value that does not fit; the default is dropped");
                    return null;
                }
                entries.put(String.valueOf(entry.getKey()), lit);
            }
            return Literal.map(entries);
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
    private static boolean isUnionSchema(Schema<?> s) {
        return nonEmpty(s.getOneOf()) || nonEmpty(s.getAnyOf());
    }

    /** The default of a union: the literal of the one branch that accepts the value, wrapped as that branch. */
    @Nullable
    private Literal unionDefault(String where, Schema<?> union, Object value) {
        List<Schema> alternatives = nonNullAlternatives(nonEmpty(union.getOneOf()) ? union.getOneOf() : union.getAnyOf());
        int branch = -1;
        Discriminator d = union.getDiscriminator();
        if (d != null && d.getPropertyName() != null) {
            Object tag = value instanceof Map ? ((Map<?, ?>) value).get(d.getPropertyName()) : null;
            String mapped = tag == null || d.getMapping() == null ? null : d.getMapping().get(String.valueOf(tag));
            String targetName = tag == null ? null : mapped != null ? mappingTarget(mapped) : String.valueOf(tag);
            for (int i = 0; i < alternatives.size() && targetName != null; i++) {
                if (targetName.equals(refName(alternatives.get(i).get$ref()))) {
                    branch = i;
                }
            }
        } else {
            for (int i = 0; i < alternatives.size(); i++) {
                if (accepts(followRefs(alternatives.get(i)), value)) {
                    if (branch >= 0) {
                        branch = -1;
                        break;
                    }
                    branch = i;
                }
            }
        }
        if (branch < 0) {
            diagnostics.add(where + " has a union default that matches no single branch; the default is dropped");
            return null;
        }
        Literal inner = literalOf(where, followRefs(alternatives.get(branch)), value);
        return inner == null ? null : Literal.union(branch, inner);
    }

    /** Whether a union branch accepts a default by its JSON type or its enum. */
    private static boolean accepts(@Nullable Schema<?> s, Object value) {
        if (s == null) {
            return false;
        }
        if (isEnum(s)) {
            for (Object member : enumValues(s)) {
                if (String.valueOf(member).equals(String.valueOf(value))) {
                    return true;
                }
            }
            return false;
        }
        if (isUnionSchema(s) || nonEmpty(s.getAllOf())) {
            return false;
        }
        String type = typeOf(s);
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
        return value instanceof Map;
    }

    private static boolean isEnum(Schema<?> s) {
        return nonEmpty(s.getEnum()) && !"array".equals(typeOf(s));
    }

    @Nullable
    private Literal enumDefault(String where, Schema<?> s, @Nullable Object value) {
        if (value == null) {
            return null;
        }
        List<Object> values = enumValues(s);
        Object found = null;
        for (Object v : values) {
            if (found == null && sameEnumValue(v, value)) {
                found = v;
            }
        }
        if (found == null) {
            diagnostics.add(where + " has a default that is not a member of its enum; the default is dropped");
            return null;
        }
        return Literal.of(EnumModel.rawKindOf(s.getType(), values), String.valueOf(found));
    }

    /** Whether a default is an enum value: the same text, or the same number (1 is 1.0). */
    private static boolean sameEnumValue(Object member, Object value) {
        if (String.valueOf(member).equals(String.valueOf(value))) {
            return true;
        }
        if (member instanceof Number && value instanceof Number) {
            return new java.math.BigDecimal(String.valueOf(member))
                    .compareTo(new java.math.BigDecimal(String.valueOf(value))) == 0;
        }
        return false;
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

    /** The component a discriminator mapping value names: a reference, or a bare schema name. */
    @Nullable
    private String mappingTarget(@Nullable String value) {
        if (value != null && !value.startsWith(REF_PREFIX) && components.containsKey(value)) {
            return value;
        }
        return refName(value);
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
