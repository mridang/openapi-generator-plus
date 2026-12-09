package io.github.mridang.codegen.generators;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import io.swagger.v3.oas.models.media.Schema;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The openapi-generator type registrations of a language that declares a {@link ModelDescriptor}:
 * the type mapping, the language primitives and the instantiation types, all derived from the
 * descriptor, so the language registers none of them in its constructor (catalogue row 29).
 */
public final class DescriptorTypes {

    /** The openapi-generator type names each scalar kind stands for. */
    private static final Map<ScalarKind, List<String>> SOURCE_NAMES = sourceNames();

    private DescriptorTypes() {
    }

    private static Map<ScalarKind, List<String>> sourceNames() {
        Map<ScalarKind, List<String>> m = new EnumMap<>(ScalarKind.class);
        m.put(ScalarKind.STRING, List.of("string"));
        m.put(ScalarKind.BOOL, List.of("boolean"));
        m.put(ScalarKind.INT32, List.of("integer"));
        m.put(ScalarKind.INT64, List.of("long"));
        m.put(ScalarKind.FLOAT32, List.of("float"));
        m.put(ScalarKind.FLOAT64, List.of("double", "number"));
        m.put(ScalarKind.DECIMAL, List.of("decimal"));
        m.put(ScalarKind.DATE, List.of("date", "Date"));
        m.put(ScalarKind.DATE_TIME, List.of("DateTime"));
        m.put(ScalarKind.UUID, List.of("UUID"));
        m.put(ScalarKind.URI, List.of("URI"));
        m.put(ScalarKind.BYTES, List.of("ByteArray", "binary", "byte"));
        m.put(ScalarKind.ANY, List.of("AnyType"));
        m.put(ScalarKind.NULL, List.<String>of());
        return Collections.unmodifiableMap(m);
    }

    /**
     * The type mapping: each scalar's source names to its text, the collection names, then the
     * descriptor's extra types, which win over a scalar of the same source name.
     */
    public static Map<String, String> typeMapping(ModelDescriptor d) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<ScalarKind, List<String>> e : SOURCE_NAMES.entrySet()) {
            for (String source : e.getValue()) {
                out.put(source, d.scalarText(e.getKey()));
            }
        }
        out.putAll(instantiationTypes(d));
        if (!d.mapName().isEmpty()) {
            out.put("Map", d.mapName());
        }
        out.putAll(d.extraTypes());
        return out;
    }

    /** The instantiation types: the list, set and map names a container is created as. */
    public static Map<String, String> instantiationTypes(ModelDescriptor d) {
        Map<String, String> out = new LinkedHashMap<>();
        if (!d.listName().isEmpty()) {
            out.put("array", d.listName());
            out.put("list", d.listName());
        }
        if (!d.setName().isEmpty()) {
            out.put("set", d.setName());
        }
        if (!d.mapName().isEmpty()) {
            out.put("map", d.mapName());
        }
        return out;
    }

    /** The language primitives: every text the type mapping prints, every scalar text, and the keywords. */
    public static Set<String> primitives(ModelDescriptor d) {
        Set<String> out = new HashSet<>(typeMapping(d).values());
        for (ScalarKind kind : ScalarKind.values()) {
            out.add(d.scalarText(kind));
        }
        out.addAll(d.primitiveKeywords());
        return out;
    }

    /**
     * The schema type of a language that declares types from its descriptor, from the type the
     * shared mapping gave: a number with the decimal format is the decimal scalar, a composed schema
     * keeps its type, a primitive is itself, and any other type names a model.
     *
     * @param schema the schema, or null
     * @param mapped the type the shared type mapping gave, or null when it gave none
     * @param primitives the language primitives
     * @param toModelName the language's model name function
     */
    @SuppressWarnings("rawtypes")
    public static String schemaType(@Nullable Schema schema, @Nullable String mapped, ModelDescriptor d,
            Set<String> primitives, UnaryOperator<String> toModelName) {
        if (mapped == null) {
            return "UNKNOWN_OPENAPI_TYPE";
        }
        if (schema == null) {
            return primitives.contains(mapped) ? mapped : toModelName.apply(mapped);
        }
        if ("decimal".equals(schema.getFormat()) && ModelUtils.isNumberSchema(schema)) {
            return d.scalarText(ScalarKind.DECIMAL);
        }
        if (isComposed(schema) || primitives.contains(mapped)) {
            return mapped;
        }
        return toModelName.apply(mapped);
    }

    @SuppressWarnings("rawtypes")
    private static boolean isComposed(Schema schema) {
        return (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty())
                || (schema.getOneOf() != null && !schema.getOneOf().isEmpty());
    }

    /** A reference to a model, written with the descriptor's pattern in the model package. */
    public static String modelReference(String modelName, ModelDescriptor d, String modelPackage) {
        return d.modelReference().replace("{package}", modelPackage).replace("{0}", modelName);
    }

    /** The numeric types: the texts of the integer and floating-point scalars. */
    public static Set<String> numericTypes(ModelDescriptor d) {
        Set<String> out = new HashSet<>();
        for (ScalarKind kind : new ScalarKind[] {ScalarKind.INT32, ScalarKind.INT64, ScalarKind.FLOAT32,
                ScalarKind.FLOAT64}) {
            out.add(d.scalarText(kind));
        }
        return out;
    }

    /**
     * A {@link String#format} template from a container pattern: the pattern's {@code {0}} becomes
     * {@code hole} and every percent sign is doubled, so the container name is printed as declared.
     */
    public static String formatTemplate(String pattern, String hole) {
        return pattern.replace("%", "%%").replace("{0}", hole);
    }

    /**
     * Fills a pattern in one pass: each {@code {n}} becomes the n-th argument, so an argument that
     * itself contains a placeholder is printed as it is.
     */
    public static String fill(String pattern, String... args) {
        StringBuilder out = new StringBuilder(pattern.length() + 16);
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            if (c == '{' && i + 2 < pattern.length() && Character.isDigit(pattern.charAt(i + 1))
                    && pattern.charAt(i + 2) == '}' && pattern.charAt(i + 1) - '0' < args.length) {
                out.append(args[pattern.charAt(i + 1) - '0']);
                i += 3;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    /** The raw type of an enum of {@code kind}: the text of the scalar that kind stands for. */
    public static String enumRawType(ModelDescriptor d, AbstractBetterCodegen.EnumValueKind kind, boolean isLong) {
        switch (kind) {
            case INTEGER:
                return d.scalarText(isLong ? ScalarKind.INT64 : ScalarKind.INT32);
            case NUMBER:
                return d.scalarText(ScalarKind.FLOAT64);
            case BOOLEAN:
                return d.scalarText(ScalarKind.BOOL);
            case STRING:
            default:
                return d.scalarText(ScalarKind.STRING);
        }
    }

    /** True when a union default may wrap a variant of the printed type {@code branchType}. */
    public static boolean wrapsUnionDefault(ModelDescriptor d, String branchType) {
        for (ScalarKind kind : d.unionDefaultScalars()) {
            if (d.scalarText(kind).equals(branchType)) {
                return true;
            }
        }
        return false;
    }
}
