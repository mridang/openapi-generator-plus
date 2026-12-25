package io.github.mridang.codegen.generators;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenDiscriminator;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.ModelsMap;

/**
 * Describes every generated model as a small schema for the round-trip test (D220).
 *
 * <p>The generated test of each SDK reads JSON documents of every model, encodes each one, reads it
 * again and compares the two with the model's own equality. {@link RoundTripSamples} writes the
 * documents and needs to know what a valid value of each model looks like: which properties it has
 * and which are required, the enum members, the formats, the bounds, the variants of a oneOf or
 * anyOf and the value schema of the additional properties. This class reads that from the
 * normalised document once, in the same way for all twelve languages, and hands the templates the
 * JSON texts as one document, base64-encoded so that no language has to escape it, split into
 * short chunks so that no line breaks a linter.
 *
 * <p>The descriptor of a model or property is a map whose {@code t} names its kind: {@code str}
 * (with {@code fmt}, {@code minLen}, {@code maxLen}, and {@code choices} or {@code words} when a
 * pattern is set), {@code int} and {@code num} (with {@code fmt}, {@code min}, {@code max} and
 * {@code mult} where the schema sets them, and {@code only} for a range without a quarter in it),
 * {@code bool}, {@code enum} ({@code values}), {@code array} ({@code items}, {@code minItems},
 * {@code maxItems}, {@code unique}), {@code map} ({@code values}, {@code minProps}, {@code
 * maxProps}), {@code ref} ({@code name}, the class name of a model), {@code any}, {@code null},
 * {@code object} ({@code props}, each with {@code name}, {@code schema} and {@code required}, and
 * {@code extra}, the schema of the additional properties) and {@code union} ({@code variants}).
 * {@code nullable} marks a schema that also takes null. A model whose required property is a file
 * ({@code format: binary}, or a list of files) is a multipart body, not JSON, and is left out.
 */
public final class RoundTripSchemas {

    /** Writes the descriptors; it is safe to share between threads. */
    private static final ObjectMapper WRITER = new ObjectMapper();

    /** The number of characters of base64 per chunk. */
    static final int CHUNK = 76;

    private static final List<String> SAMPLE_WORDS =
            List.of("lorem", "ipsum", "dolor", "sit", "amet", "quis", "vel");
    private static final List<String> PATTERN_CANDIDATES =
            List.of("abc", "abcd", "ab", "a", "123", "1/abc", "abc123", "a1", "A1", "Abc");

    @Nullable private final OpenAPI openAPI;
    private final Map<String, String> classBySchema = new HashMap<>();
    /** The values of {@link #classBySchema}, which are asked for once per variant of a union. */
    private final Set<String> classes = new HashSet<>();
    private final Map<String, Map<String, String>> fixedValues = new HashMap<>();

    private RoundTripSchemas(@Nullable final OpenAPI openAPI) {
        this.openAPI = openAPI;
    }

    /**
     * Builds the template context of the round-trip test.
     *
     * @param openAPI the normalised document
     * @param models the {@code models} list handed to the supporting files
     * @return {@code roundTripModels} (one entry per model that has a JSON form, with {@code
     *     classname}, {@code isEnum}, {@code isUnion}, {@code isObject}, {@code isOneOf}, {@code
     *     hasDiscriminator}, the generator's model object under the key "model" and {@code isLast}) and
     *     {@code roundTripSampleChunks} (the base64 chunks of one JSON object that holds the
     *     JSON texts of each model by class name, each with {@code chunk} and {@code isLast})
     */
    public static Map<String, Object> describe(
            @Nullable final OpenAPI openAPI, final List<ModelMap> models) {
        final RoundTripSchemas schemas = new RoundTripSchemas(openAPI);
        return schemas.build(models);
    }

    /**
     * The descriptor of each model that has a JSON form.
     *
     * @param openAPI the normalised document
     * @param models the {@code models} list handed to the supporting files
     * @return the descriptors by class name, in the order of the models
     */
    static Map<String, Object> descriptors(@Nullable final OpenAPI openAPI, final List<ModelMap> models) {
        final Map<String, Object> document = new LinkedHashMap<>();
        new RoundTripSchemas(openAPI).build(models, document);
        return document;
    }

    private Map<String, Object> build(final List<ModelMap> models) {
        return build(models, new LinkedHashMap<>());
    }

    private Map<String, Object> build(final List<ModelMap> models, final Map<String, Object> document) {
        final Map<String, Schema<?>> components =
                openAPI == null || openAPI.getComponents() == null
                                || openAPI.getComponents().getSchemas() == null
                        ? Map.of()
                        : castSchemas(openAPI.getComponents().getSchemas());
        final List<CodegenModel> present = new ArrayList<>();
        for (final ModelMap entry : models) {
            final CodegenModel model = entry.getModel();
            if (model != null && components.containsKey(model.name)
                    && !isTuple(components.get(model.name))) {
                classBySchema.put(model.name, model.classname);
                classes.add(model.classname);
                present.add(model);
            }
        }
        for (final CodegenModel model : present) {
            final CodegenDiscriminator discriminator = model.discriminator;
            if (discriminator == null || discriminator.getMappedModels() == null) {
                continue;
            }
            for (final CodegenDiscriminator.MappedModel mapped : discriminator.getMappedModels()) {
                fixedValues
                        .computeIfAbsent(mapped.getModelName(), k -> new LinkedHashMap<>())
                        .putIfAbsent(discriminator.getPropertyBaseName(), mapped.getMappingName());
            }
        }
        final List<Map<String, Object>> entries = new ArrayList<>();
        for (final CodegenModel model : present) {
            final Schema<?> schema = components.get(model.name);
            if (schema == null || hasRequiredFile(schema, 0)) {
                continue;
            }
            document.put(model.classname, describeModel(model, schema));
            final Map<String, Object> entry = new LinkedHashMap<>();
            final boolean isUnion = isUnion(model);
            entry.put("classname", model.classname);
            entry.put("isEnum", model.isEnum);
            entry.put("isUnion", isUnion && !model.isEnum);
            entry.put("isObject", !isUnion && !model.isEnum);
            entry.put("isOneOf", model.oneOf != null && !model.oneOf.isEmpty() && !model.isEnum);
            entry.put("hasDiscriminator", model.discriminator != null);
            entry.put("model", model);
            entry.put("isLast", false);
            entries.add(entry);
        }
        if (!entries.isEmpty()) {
            entries.getLast().put("isLast", true);
        }
        final Map<String, Object> result = new LinkedHashMap<>();
        result.put("roundTripModels", entries);
        result.put("hasRoundTripModels", !entries.isEmpty());
        result.put("roundTripSampleChunks", chunks(encode(RoundTripSamples.of(document))));
        return result;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<String, Schema<?>> castSchemas(final Map<String, Schema> schemas) {
        return (Map<String, Schema<?>>) (Map) schemas;
    }

    private static boolean isUnion(final CodegenModel model) {
        return (model.oneOf != null && !model.oneOf.isEmpty())
                || (model.anyOf != null && !model.anyOf.isEmpty());
    }

    static String encode(final Map<String, List<String>> document) {
        try {
            final String json = WRITER.writeValueAsString(document);
            return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        } catch (final JsonProcessingException e) {
            throw new IllegalStateException("The round-trip samples could not be written", e);
        }
    }

    static List<Map<String, Object>> chunks(final String encoded) {
        final List<Map<String, Object>> chunks = new ArrayList<>();
        for (int start = 0; start < encoded.length(); start += CHUNK) {
            final Map<String, Object> chunk = new LinkedHashMap<>();
            chunk.put("chunk", encoded.substring(start, Math.min(encoded.length(), start + CHUNK)));
            chunk.put("isLast", start + CHUNK >= encoded.length());
            chunks.add(chunk);
        }
        return chunks;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> describeModel(final CodegenModel model, final Schema<?> schema) {
        final CodegenDiscriminator discriminator = model.discriminator;
        if (discriminator != null
                && discriminator.getMappedModels() != null
                && !discriminator.getMappedModels().isEmpty()) {
            final List<Object> variants = new ArrayList<>();
            for (final CodegenDiscriminator.MappedModel mapped : discriminator.getMappedModels()) {
                if (mapped.getModelName().equals(model.classname)) {
                    variants.add(describeObject(model.classname, schema));
                } else if (classes.contains(mapped.getModelName())) {
                    variants.add(ref(mapped.getModelName()));
                }
            }
            if (!variants.isEmpty()) {
                return union(variants);
            }
        }
        if (schema.getEnum() != null && !schema.getEnum().isEmpty()) {
            return describe(schema, 0);
        }
        final List<Schema> variants = schema.getOneOf() != null && !schema.getOneOf().isEmpty()
                ? schema.getOneOf()
                : schema.getAnyOf();
        if (variants != null && !variants.isEmpty() && !hasProperties(schema)) {
            return describe(schema, 0);
        }
        if (wrapsOneUnion(schema)) {
            return describe(schema, 0);
        }
        return describeObject(model.classname, schema);
    }

    /**
     * The enum node of an allOf that holds a reference to an enum beside members that only narrow it:
     * a list of values it keeps, or a {@code not} that lists values it drops. Null for any other allOf.
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> narrowedEnum(final Schema<?> schema) {
        if (schema.getAllOf() == null || schema.getAllOf().size() < 2 || hasProperties(schema)) {
            return null;
        }
        List<Object> values = null;
        final List<List<Object>> keeps = new ArrayList<>();
        final List<Object> drops = new ArrayList<>();
        for (final Schema member : schema.getAllOf()) {
            final Schema<?> resolved = member.get$ref() != null ? resolveRef(member) : member;
            if (member.get$ref() != null && resolved.getEnum() != null && !resolved.getEnum().isEmpty()
                    && values == null) {
                values = new ArrayList<>(resolved.getEnum());
            } else if (member.get$ref() == null && resolved.getEnum() != null && !resolved.getEnum().isEmpty()) {
                keeps.add(new ArrayList<>(resolved.getEnum()));
            } else if (member.get$ref() == null && resolved.getNot() != null
                    && resolved.getNot().getEnum() != null) {
                drops.addAll(resolved.getNot().getEnum());
            } else if (member.get$ref() != null || hasStructure(resolved)) {
                return null;
            }
        }
        if (values == null) {
            return null;
        }
        for (final List<Object> keep : keeps) {
            values.retainAll(keep);
        }
        values.removeAll(drops);
        if (values.isEmpty()) {
            return null;
        }
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "enum");
        final List<Object> out = new ArrayList<>();
        for (final Object value : values) {
            out.add(enumValue(value));
        }
        node.put("values", out);
        return node;
    }

    /**
     * The referenced list of an allOf that restates it: one reference to a list beside members that are
     * lists of their own. The property is the referenced list. Null for any other allOf.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private Schema<?> restatedList(final Schema<?> schema) {
        if (schema.getAllOf() == null || schema.getAllOf().size() < 2 || hasProperties(schema)) {
            return null;
        }
        Schema<?> referenced = null;
        for (final Schema member : schema.getAllOf()) {
            if (member.get$ref() != null) {
                final Schema<?> target = resolveRef(member);
                if (referenced != null || target.getItems() == null) {
                    return null;
                }
                referenced = target;
            } else if (member.getItems() == null) {
                return null;
            }
        }
        return referenced;
    }

    private static boolean hasStructure(final Schema<?> schema) {
        return hasProperties(schema) || schema.getItems() != null || schema.getAdditionalProperties() != null
                || (schema.getOneOf() != null && !schema.getOneOf().isEmpty())
                || (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty())
                || (schema.getAllOf() != null && !schema.getAllOf().isEmpty());
    }

    /** An allOf of one union and nothing else is that union: it has no properties to build a value from. */
    private boolean wrapsOneUnion(final Schema<?> schema) {
        if (schema.getAllOf() == null || schema.getAllOf().size() != 1 || hasProperties(schema)) {
            return false;
        }
        final Schema<?> member = resolveRef(schema.getAllOf().getFirst());
        return !hasProperties(member)
                && ((member.getOneOf() != null && !member.getOneOf().isEmpty())
                        || (member.getAnyOf() != null && !member.getAnyOf().isEmpty()));
    }

    private static boolean hasProperties(final Schema<?> schema) {
        return schema.getProperties() != null && !schema.getProperties().isEmpty();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> describeObject(final String classname, final Schema<?> schema) {
        final Map<String, Schema> properties = new LinkedHashMap<>();
        final List<String> required = new ArrayList<>();
        collect(schema, properties, required, 0);
        final Map<String, String> fixed = fixedValues.getOrDefault(classname, Map.of());
        final List<Object> props = new ArrayList<>();
        for (final Map.Entry<String, Schema> property : properties.entrySet()) {
            final String name = property.getKey();
            final boolean isRequired = required.contains(name);
            if (isFileOrFiles(property.getValue()) || isTuple(property.getValue())) {
                // A tuple is not drawn: it has no JSON object form, so an optional one is left
                // out and a required one leaves its model out (see hasRequiredFile).
                continue;
            }
            final Map<String, Object> described;
            if (fixed.containsKey(name)) {
                described = new LinkedHashMap<>();
                described.put("t", "enum");
                described.put("values", List.of(fixed.get(name)));
            } else {
                described = describe(property.getValue(), 1);
            }
            final Map<String, Object> prop = new LinkedHashMap<>();
            prop.put("name", name);
            prop.put("schema", described);
            // A discriminator value a variant is fixed to is always drawn: without it a payload of the
            // union cannot be told apart, even where the schema leaves the property optional.
            prop.put("required", isRequired || fixed.containsKey(name));
            props.add(prop);
        }
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "object");
        node.put("props", props);
        final Object extra = extraSchema(schema);
        if (extra != null) {
            node.put("extra", extra);
        }
        return node;
    }

    @Nullable
    @SuppressWarnings("rawtypes")
    private Object extraSchema(final Schema<?> schema) {
        final Object additional = schema.getAdditionalProperties();
        if (additional instanceof Schema) {
            return describe((Schema<?>) additional, 1);
        }
        if (Boolean.TRUE.equals(additional)) {
            return any();
        }
        if (additional == null && schema.getPatternProperties() != null) {
            for (final Schema pattern : schema.getPatternProperties().values()) {
                return describe(pattern, 1);
            }
        }
        if (additional == null && schema.getAllOf() != null) {
            for (final Schema member : schema.getAllOf()) {
                final Object found = extraSchema(resolveAlias(member));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void collect(
            final Schema<?> schema,
            final Map<String, Schema> properties,
            final List<String> required,
            final int depth) {
        if (schema == null || depth > 16) {
            return;
        }
        final Schema<?> resolved = resolveRef(schema);
        if (resolved.getAllOf() != null) {
            for (final Schema member : resolved.getAllOf()) {
                collect(member, properties, required, depth + 1);
            }
        }
        if (resolved.getProperties() != null) {
            properties.putAll(resolved.getProperties());
        }
        if (resolved.getRequired() != null) {
            for (final String name : resolved.getRequired()) {
                if (!required.contains(name)) {
                    required.add(name);
                }
            }
        }
    }

    private Schema<?> resolveRef(final Schema<?> schema) {
        Schema<?> current = schema;
        int guard = 0;
        while (current != null && current.get$ref() != null && guard++ < 16) {
            final Schema<?> target = component(current.get$ref());
            if (target == null) {
                break;
            }
            current = target;
        }
        return current;
    }

    /** Follows a reference to a schema that is not a generated model (an alias). */
    private Schema<?> resolveAlias(final Schema<?> schema) {
        Schema<?> current = schema;
        int guard = 0;
        while (current != null && current.get$ref() != null && guard++ < 16) {
            final String name = simpleRef(current.get$ref());
            if (classBySchema.containsKey(name)) {
                return current;
            }
            final Schema<?> target = component(current.get$ref());
            if (target == null) {
                break;
            }
            current = target;
        }
        return current;
    }

    @Nullable
    @SuppressWarnings("rawtypes")
    private Schema<?> component(final String ref) {
        if (openAPI == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return null;
        }
        final Schema found = openAPI.getComponents().getSchemas().get(simpleRef(ref));
        return found;
    }

    private static String simpleRef(final String ref) {
        final int slash = ref.lastIndexOf('/');
        return slash < 0 ? ref : ref.substring(slash + 1);
    }

    /**
     * Whether the schema, or the component it references, is a prefixItems tuple (D188, #85). The
     * generator's normaliser marks the rewritten schema with {@code x-generator-tuple}.
     */
    private boolean isTuple(@Nullable final Schema<?> schema) {
        if (schema == null) {
            return false;
        }
        final Schema<?> target = schema.get$ref() == null ? schema : component(schema.get$ref());
        final Map<String, Object> extensions = target == null ? null : target.getExtensions();
        return extensions != null && Boolean.TRUE.equals(extensions.get("x-generator-tuple"));
    }

    private static boolean isFile(final Schema<?> schema) {
        return schema != null && "binary".equals(schema.getFormat()) && hasType(schema, "string");
    }

    /** A file, or a list of files: both are multipart parts that have no JSON form. */
    private boolean isFileOrFiles(@Nullable final Schema<?> schema) {
        if (schema == null) {
            return false;
        }
        final Schema<?> value = resolveAlias(schema);
        if (hasType(value, "array") && value.getItems() != null) {
            return isFile(resolveAlias(value.getItems()));
        }
        return isFile(value);
    }

    @SuppressWarnings("rawtypes")
    private boolean hasRequiredFile(final Schema<?> schema, final int depth) {
        if (schema == null || depth > 16) {
            return false;
        }
        final Map<String, Schema> properties = new LinkedHashMap<>();
        final List<String> required = new ArrayList<>();
        collect(schema, properties, required, 0);
        for (final String name : required) {
            final Schema property = properties.get(name);
            if (property != null && (isFileOrFiles(property) || isTuple(property))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasType(final Schema<?> schema, final String type) {
        if (type.equals(schema.getType())) {
            return true;
        }
        final Set<String> types = schema.getTypes();
        return types != null && types.contains(type);
    }

    @Nullable
    private static String primaryType(final Schema<?> schema) {
        if (schema.getType() != null && !"null".equals(schema.getType())) {
            return schema.getType();
        }
        final Set<String> types = schema.getTypes();
        if (types != null) {
            for (final String type : types) {
                if (!"null".equals(type)) {
                    return type;
                }
            }
        }
        return null;
    }

    private static boolean isNullable(final Schema<?> schema) {
        if (Boolean.TRUE.equals(schema.getNullable())) {
            return true;
        }
        final Set<String> types = schema.getTypes();
        return types != null && types.contains("null");
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    Map<String, Object> describe(final Schema<?> raw, final int depth) {
        if (raw == null) {
            return any();
        }
        if (raw.get$ref() != null) {
            final String name = simpleRef(raw.get$ref());
            if (classBySchema.containsKey(name)) {
                return ref(classBySchema.get(name));
            }
            final Schema<?> target = component(raw.get$ref());
            return target == null || depth > 16 ? any() : describe(target, depth + 1);
        }
        final Schema<?> schema = raw;
        final Map<String, Object> node;
        final Map<String, Object> narrowed = narrowedEnum(schema);
        final Schema<?> restated = restatedList(schema);
        final List<Schema> variants = schema.getOneOf() != null && !schema.getOneOf().isEmpty()
                ? schema.getOneOf()
                : schema.getAnyOf();
        final String type = primaryType(schema);
        if (schema.getEnum() != null && !schema.getEnum().isEmpty()) {
            node = new LinkedHashMap<>();
            node.put("t", "enum");
            final List<Object> values = new ArrayList<>();
            for (final Object value : schema.getEnum()) {
                values.add(enumValue(value));
            }
            node.put("values", values);
        } else if (variants != null && !variants.isEmpty()) {
            final List<Object> described = new ArrayList<>();
            for (final Schema variant : variants) {
                if (!"null".equals(variant.getType())) {
                    described.add(describe(variant, depth + 1));
                }
            }
            node = union(described);
        } else if (narrowed != null) {
            node = narrowed;
        } else if (restated != null) {
            return describe(restated, depth + 1);
        } else if (schema.getAllOf() != null && schema.getAllOf().size() == 1
                && !hasProperties(schema)) {
            return describe(schema.getAllOf().getFirst(), depth + 1);
        } else if ("string".equals(type)) {
            node = describeString(schema);
        } else if ("integer".equals(type)) {
            node = describeNumber(schema, "int");
        } else if ("number".equals(type)) {
            node = describeNumber(schema, "num");
        } else if ("boolean".equals(type)) {
            node = new LinkedHashMap<>();
            node.put("t", "bool");
        } else if ("array".equals(type)) {
            node = new LinkedHashMap<>();
            node.put("t", "array");
            final Schema<?> items = schema.getItems();
            final Map<String, Object> item = describe(items, depth + 1);
            node.put("items", item);
            final boolean freeItems = "any".equals(item.get("t"))
                    || (items != null && items.get$ref() == null && isFreeForm(items));
            if (freeItems || schema.getContains() != null) {
                node.put("minItems", 0);
                node.put("maxItems", 0);
            } else {
                final int minItems = schema.getMinItems() == null ? 0 : schema.getMinItems();
                node.put("minItems", minItems);
                node.put("maxItems", schema.getMaxItems() == null
                        ? minItems + 3
                        : Math.min(schema.getMaxItems(), minItems + 3));
            }
            if (Boolean.TRUE.equals(schema.getUniqueItems())) {
                node.put("unique", true);
            }
        } else if (hasProperties(schema)) {
            node = describeObject("", schema);
        } else if ("object".equals(type)
                && (schema.getAdditionalProperties() instanceof Schema
                        || schema.getPatternProperties() != null)) {
            node = new LinkedHashMap<>();
            node.put("t", "map");
            node.put("values", extraSchema(schema));
            final int minProps = schema.getMinProperties() == null ? 0 : schema.getMinProperties();
            node.put("minProps", minProps);
            node.put("maxProps", schema.getMaxProperties() == null
                    ? 2
                    : Math.min(schema.getMaxProperties(), 2));
        } else if ("object".equals(type)) {
            /* A free-form object holds any keys with any values, but it is still an object: a
             * scalar in its place is refused by every typed SDK. */
            node = new LinkedHashMap<>();
            node.put("t", "map");
            node.put("values", any());
            node.put("minProps", 0);
            node.put("maxProps", 2);
        } else if (type == null && isNullable(schema)) {
            node = new LinkedHashMap<>();
            node.put("t", "null");
            return node;
        } else {
            node = any();
        }
        if (isNullable(schema)) {
            node.put("nullable", true);
        }
        return node;
    }

    private static Object enumValue(final Object value) {
        if (value instanceof BigDecimal number) {
            return number.stripTrailingZeros().scale() <= 0 ? (Object) number.longValueExact() : number;
        }
        return value;
    }

    private static boolean isFreeForm(final Schema<?> schema) {
        return (schema.getProperties() == null || schema.getProperties().isEmpty())
                && !(schema.getAdditionalProperties() instanceof Schema)
                && schema.getEnum() == null
                && schema.getOneOf() == null
                && schema.getAnyOf() == null
                && schema.getAllOf() == null
                && (primaryType(schema) == null || "object".equals(primaryType(schema)));
    }

    private static Map<String, Object> describeString(final Schema<?> schema) {
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "str");
        if (schema.getFormat() != null) {
            node.put("fmt", schema.getFormat());
        } else if ("base64".equals(schema.getContentEncoding())) {
            node.put("fmt", "byte");
        }
        final int minLength = schema.getMinLength() == null ? 0 : schema.getMinLength();
        final Integer maxLength = schema.getMaxLength();
        if (schema.getMinLength() != null) {
            node.put("minLen", minLength);
        }
        if (maxLength != null) {
            node.put("maxLen", maxLength);
        }
        if (schema.getPattern() != null) {
            final List<String> choices = patternChoices(schema, minLength, maxLength);
            if (choices == null) {
                node.put("words", true);
            } else {
                node.put("choices", choices);
            }
        }
        return node;
    }

    /**
     * Picks the strings that satisfy a pattern. A pattern that every lowercase word of the right length
     * matches needs no list, because the samples hold such words; otherwise the example and
     * a few short candidates are tried against the pattern and the length bounds.
     */
    @Nullable
    static List<String> patternChoices(
            final Schema<?> schema, final int minLength, final Integer maxLength) {
        final Pattern pattern;
        try {
            pattern = Pattern.compile(schema.getPattern());
        } catch (final PatternSyntaxException e) {
            return schema.getExample() instanceof String
                    ? List.of((String) schema.getExample())
                    : List.of();
        }
        boolean words = true;
        for (final String word : SAMPLE_WORDS) {
            if (!pattern.matcher(fit(word, minLength, maxLength)).find()) {
                words = false;
                break;
            }
        }
        if (words) {
            return null;
        }
        final List<String> choices = new ArrayList<>();
        final List<Object> candidates = new ArrayList<>();
        candidates.add(schema.getExample());
        candidates.addAll(PATTERN_CANDIDATES);
        for (final Object candidate : candidates) {
            if (candidate instanceof String text) {
                final boolean fits = text.length() >= minLength
                        && (maxLength == null || text.length() <= maxLength);
                if (fits && pattern.matcher(text).find() && !choices.contains(text)) {
                    choices.add(text);
                }
            }
        }
        return choices;
    }

    static String fit(final String word, final int minLength, @Nullable final Integer maxLength) {
        final StringBuilder fitted = new StringBuilder(word);
        while (fitted.length() < minLength) {
            fitted.append('a');
        }
        if (maxLength != null && fitted.length() > maxLength) {
            fitted.setLength(maxLength);
        }
        return fitted.toString();
    }

    private static Map<String, Object> describeNumber(final Schema<?> schema, final String kind) {
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", kind);
        if (schema.getFormat() != null) {
            node.put("fmt", schema.getFormat());
        }
        final boolean integer = "int".equals(kind);
        BigDecimal min = schema.getMinimum();
        BigDecimal max = schema.getMaximum();
        boolean exclusiveMin = Boolean.TRUE.equals(schema.getExclusiveMinimum());
        boolean exclusiveMax = Boolean.TRUE.equals(schema.getExclusiveMaximum());
        if (schema.getExclusiveMinimumValue() != null) {
            min = schema.getExclusiveMinimumValue();
            exclusiveMin = true;
        }
        if (schema.getExclusiveMaximumValue() != null) {
            max = schema.getExclusiveMaximumValue();
            exclusiveMax = true;
        }
        if (schema.getMultipleOf() != null) {
            node.put("mult", schema.getMultipleOf());
        }
        /* The bounds count in quarters (n / 4) for a number, which every float type holds exactly. */
        final BigDecimal unit = integer ? BigDecimal.ONE : new BigDecimal("0.25");
        final BigDecimal low = min == null ? null : inside(min, unit, RoundingMode.CEILING, exclusiveMin);
        final BigDecimal high = max == null ? null : inside(max, unit, RoundingMode.FLOOR, exclusiveMax);
        if (low != null && high != null && low.compareTo(high) > 0) {
            node.put("only", min.add(max).divide(BigDecimal.valueOf(2)));
            return node;
        }
        if (low != null) {
            node.put("min", low);
        }
        if (high != null) {
            node.put("max", high);
        }
        return node;
    }

    /** The first multiple of the unit from a bound inwards, which is not the bound itself when that is excluded. */
    private static BigDecimal inside(
            final BigDecimal bound, final BigDecimal unit, final RoundingMode inwards, final boolean excluded) {
        final BigDecimal nearest = bound.divide(unit, 0, inwards).multiply(unit);
        if (!excluded || nearest.compareTo(bound) != 0) {
            return nearest;
        }
        return inwards == RoundingMode.CEILING ? nearest.add(unit) : nearest.subtract(unit);
    }

    private static Map<String, Object> ref(final String classname) {
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "ref");
        node.put("name", classname);
        return node;
    }

    private static Map<String, Object> union(final List<Object> variants) {
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "union");
        node.put("variants", variants);
        return node;
    }

    private static Map<String, Object> any() {
        final Map<String, Object> node = new LinkedHashMap<>();
        node.put("t", "any");
        return node;
    }
}
