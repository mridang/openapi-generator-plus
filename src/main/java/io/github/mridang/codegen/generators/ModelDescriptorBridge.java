package io.github.mridang.codegen.generators;

import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Reads a {@link ModelDescriptor} into the vocabulary of openapi-generator's model path (its type
 * keys and container templates), so a migrated language's {@code CodegenModel} carrier is filled
 * from the descriptor's data and not from registrations in its own class. It holds no language
 * value: every text it returns comes from the descriptor.
 */
public final class ModelDescriptorBridge {

    private static final String HOLE = "{0}";

    /** The openapi-generator type keys each scalar kind stands for. */
    private static final Map<ScalarKind, List<String>> TYPE_KEYS = typeKeys();

    /** The openapi-generator type key of each string format a descriptor may name. */
    private static final Map<String, String> FORMAT_KEYS = formatKeys();

    private ModelDescriptorBridge() {
    }

    private static Map<ScalarKind, List<String>> typeKeys() {
        Map<ScalarKind, List<String>> keys = new EnumMap<>(ScalarKind.class);
        keys.put(ScalarKind.STRING, Collections.singletonList("string"));
        keys.put(ScalarKind.BOOL, Collections.singletonList("boolean"));
        keys.put(ScalarKind.INT32, Arrays.asList("integer", "short"));
        keys.put(ScalarKind.INT64, Collections.singletonList("long"));
        keys.put(ScalarKind.FLOAT32, Collections.singletonList("float"));
        keys.put(ScalarKind.FLOAT64, Arrays.asList("double", "number"));
        keys.put(ScalarKind.DECIMAL, Arrays.asList("decimal", "Decimal"));
        keys.put(ScalarKind.DATE, Collections.singletonList("date"));
        keys.put(ScalarKind.DATE_TIME, Collections.singletonList("DateTime"));
        keys.put(ScalarKind.UUID, Collections.singletonList("UUID"));
        keys.put(ScalarKind.URI, Collections.singletonList("URI"));
        keys.put(ScalarKind.BYTES, Arrays.asList("binary", "File", "file", "ByteArray"));
        keys.put(ScalarKind.ANY, Collections.singletonList("AnyType"));
        return Collections.unmodifiableMap(keys);
    }

    private static Map<String, String> formatKeys() {
        Map<String, String> keys = new LinkedHashMap<>();
        keys.put("email", "Email");
        keys.put("time", "time");
        keys.put("duration", "duration");
        return Collections.unmodifiableMap(keys);
    }

    /**
     * The type mapping of a descriptor: each openapi-generator type key to the text the language
     * prints for it, including the container keys ({@code array}, {@code set}, {@code map}) and the
     * free-form object.
     *
     * @throws IllegalStateException when the descriptor names a format openapi-generator has no key for
     */
    public static Map<String, String> typeMapping(ModelDescriptor descriptor) {
        Map<String, String> mapping = new LinkedHashMap<>();
        for (Map.Entry<ScalarKind, List<String>> e : TYPE_KEYS.entrySet()) {
            for (String key : e.getValue()) {
                mapping.put(key, descriptor.scalarText(e.getKey()));
            }
        }
        for (Map.Entry<String, String> e : descriptor.formats().entrySet()) {
            String key = FORMAT_KEYS.get(e.getKey());
            if (key == null) {
                throw new IllegalStateException(descriptor.language() + ": no type key for format " + e.getKey());
            }
            mapping.put(key, e.getValue());
        }
        mapping.put("object", descriptor.freeFormObject());
        mapping.put("array", containerName(descriptor.listPattern()));
        mapping.put("set", containerName(descriptor.setPattern()));
        String anyMap = descriptor.mapPattern().replace(HOLE, descriptor.scalarText(ScalarKind.ANY));
        mapping.put("map", anyMap);
        mapping.put("Map", anyMap);
        return Collections.unmodifiableMap(mapping);
    }

    /**
     * The texts an enum's values are printed bare for (a number or a boolean), and not quoted: the
     * texts of the 32-bit integer, the floats and the boolean.
     */
    public static Set<String> numericTexts(ModelDescriptor descriptor) {
        Set<String> texts = new LinkedHashSet<>();
        for (ScalarKind kind : Arrays.asList(ScalarKind.INT32, ScalarKind.FLOAT32, ScalarKind.FLOAT64,
                ScalarKind.BOOL)) {
            texts.add(descriptor.scalarText(kind));
        }
        return Collections.unmodifiableSet(texts);
    }

    /**
     * The name of a generic container, the text before its item: {@code Array} of {@code Array<{0}>}.
     * A pattern that does not start with a name followed by {@code <} is its own name.
     */
    public static String containerName(String pattern) {
        int open = pattern.indexOf('<');
        return open > 0 && pattern.startsWith(HOLE + ">", open + 1) ? pattern.substring(0, open) : pattern;
    }

    /** The text a pattern prints before its item: {@code Array<} of {@code Array<{0}>}. */
    public static String prefixOf(String pattern) {
        return pattern.substring(0, pattern.indexOf(HOLE));
    }

    /** Spells a container pattern with its item. */
    public static String apply(String pattern, String item) {
        return pattern.replace(HOLE, item);
    }

    /** The quote a string literal opens with: the first character of the string literal pattern. */
    public static char quoteChar(ModelDescriptor descriptor) {
        String pattern = descriptor.literal(Literal.Kind.STRING);
        if (pattern == null || pattern.startsWith(HOLE)) {
            throw new IllegalStateException(descriptor.language() + ": no quoted string literal pattern");
        }
        return pattern.charAt(0);
    }

    /** A string literal of {@code text}, escaped by the descriptor's rule and quoted by its pattern. */
    public static String stringLiteral(ModelDescriptor descriptor, String text) {
        char quote = quoteChar(descriptor);
        boolean ecmascript = descriptor.stringEscape() == ModelDescriptor.StringEscape.ECMASCRIPT;
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\') {
                out.append("\\\\");
            } else if (c == quote) {
                out.append('\\').append(c);
            } else if (ecmascript && c == '\n') {
                out.append("\\n");
            } else if (ecmascript && c == '\r') {
                out.append("\\r");
            } else if (ecmascript && c == '\t') {
                out.append("\\t");
            } else if (ecmascript && c == '\u2028') {
                out.append("\\u2028");
            } else if (ecmascript && c == '\u2029') {
                out.append("\\u2029");
            } else {
                out.append(c);
            }
        }
        return fill(java.util.Objects.requireNonNull(descriptor.literal(Literal.Kind.STRING)), out.toString());
    }

    /**
     * The default of a composite form with its parts, or null when the descriptor declares no
     * pattern for the form (the language writes no such default).
     */
    @Nullable
    public static String defaultOf(ModelDescriptor descriptor, DefaultForm form, String... parts) {
        String pattern = descriptor.defaultPattern(form);
        return pattern == null ? null : fill(pattern, parts);
    }

    /** Fills the holes {@code {0}}, {@code {1}}... of a pattern in one pass, so a part is never re-read. */
    static String fill(String pattern, String... parts) {
        StringBuilder out = new StringBuilder(pattern.length());
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            int close = pattern.indexOf('}', i);
            if (c == '{' && close == i + 2 && Character.isDigit(pattern.charAt(i + 1))
                    && pattern.charAt(i + 1) - '0' < parts.length) {
                out.append(parts[pattern.charAt(i + 1) - '0']);
                i = close + 1;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }
}
