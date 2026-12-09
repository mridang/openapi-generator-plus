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
}
