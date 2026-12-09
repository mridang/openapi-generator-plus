package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javax.annotation.Nullable;

/**
 * The only place a name is made. {@link #apply} runs the seven steps of the shared design on one
 * raw key; {@link #resolveCollisions} runs step 7 over one scope. The output is deterministic: the
 * same key gives the same name on every run and every machine.
 */
public final class NamePipeline {

    private static final int HASH_HEX_DIGITS = 8;
    private static final String HASH_PREFIX = "_";
    private static final String INVALID = "[^A-Za-z0-9_]";

    private NamePipeline() {
    }

    /**
     * Returns the name of one raw key for one kind of identifier.
     *
     * @param raw the raw key, for example a component key or a property name
     * @param convention the casing of the kind
     * @param descriptor the language's name rules
     * @param canonicalKey the canonical key of the node, used for the long-name hash
     */
    public static String apply(String raw, NamingConvention convention, ModelDescriptor descriptor,
            String canonicalKey) {
        return apply(raw, convention, descriptor, canonicalKey, true, null);
    }

    private static String apply(String raw, NamingConvention convention, ModelDescriptor descriptor,
            String canonicalKey, boolean escapes, @Nullable ModelDescriptor.CasingKind kind) {
        // Step 1 and 2: split into words and apply the casing of the kind.
        String name = convention.apply(raw);
        // Step 3: replace each character the language cannot use.
        name = name.replaceAll(INVALID, "_");
        if (name.isEmpty()) {
            name = "_";
        }
        // Step 4: a leading digit gets the descriptor's prefix.
        if (Character.isDigit(name.charAt(0))) {
            name = descriptor.digitPrefix() + name;
        }
        // Step 5: a shadowed built-in takes its qualified spelling, a reserved word is escaped.
        String qualified = descriptor.shadowedBuiltins().get(name);
        if (qualified != null) {
            name = qualified;
        } else if (escapes && kind != null) {
            // The kind's own reserved words and escape (a field that may not shadow an inherited
            // member), falling back to the language-wide ones.
            name = escapeReserved(name, kind, descriptor);
        } else if (escapes && descriptor.reserved().contains(name)) {
            name = escape(name, descriptor);
        }
        // Step 6: a name longer than maxLength keeps a prefix and a stable hash of its key.
        if (name.length() > descriptor.maxLength()) {
            name = name.substring(0, descriptor.maxLength() - HASH_PREFIX.length() - HASH_HEX_DIGITS)
                    + HASH_PREFIX + hashOf(canonicalKey);
        }
        return name;
    }

    /**
     * Returns the name of one raw key for one kind of identifier, with the casing of that kind; a
     * reserved word of a kind the descriptor leaves unescaped is kept as it is.
     */
    public static String apply(String raw, ModelDescriptor.CasingKind kind, ModelDescriptor descriptor,
            String canonicalKey) {
        return apply(raw, descriptor.casing(kind), descriptor, canonicalKey, descriptor.escapes(kind), kind);
    }

    /**
     * Resolves step 7 over one scope. Candidates are visited in canonical key order; the first
     * keeps its name, and each later one that collides gets the next number. For file names with
     * {@code caseSensitiveFiles} false, the comparison ignores case.
     *
     * @param candidates the canonical key of each node, mapped to its base name
     * @return the final name of each canonical key, in the same order
     */
    public static Map<String, String> resolveCollisions(Map<String, String> candidates,
            ModelDescriptor descriptor, boolean ignoreCase) {
        Map<String, String> out = new TreeMap<>();
        Set<String> used = new HashSet<>();
        for (Map.Entry<String, String> e : new TreeMap<>(candidates).entrySet()) {
            out.put(e.getKey(), claim(e.getValue(), used, descriptor, ignoreCase));
        }
        return out;
    }

    /**
     * Resolves step 7 over one scope whose declared order is given by the list itself, not by any
     * string key: a declared field, member or variant at index {@code i} is visited at position
     * {@code i}, so the first declared one keeps its name at eleven or more siblings too.
     *
     * @param bases the base name of each node, in declared order
     * @return the final name of each node, in the same order
     */
    public static List<String> resolveInOrder(List<String> bases, ModelDescriptor descriptor, boolean ignoreCase) {
        List<String> out = new ArrayList<>(bases.size());
        Set<String> used = new HashSet<>();
        for (String base : bases) {
            out.add(claim(base, used, descriptor, ignoreCase));
        }
        return Collections.unmodifiableList(out);
    }

    private static String claim(String base, Set<String> used, ModelDescriptor descriptor, boolean ignoreCase) {
        String name = base;
        int next = 1;
        while (!used.add(comparable(name, ignoreCase))) {
            next++;
            String suffix = Integer.toString(next);
            String stem = base;
            if (stem.length() + suffix.length() > descriptor.maxLength()) {
                stem = stem.substring(0, descriptor.maxLength() - suffix.length());
            }
            name = stem + suffix;
        }
        return name;
    }

    private static String comparable(String name, boolean ignoreCase) {
        return ignoreCase ? name.toLowerCase(Locale.ROOT) : name;
    }

    /** Escapes a reserved word with the descriptor's escape rule. */
    public static String escape(String name, ModelDescriptor descriptor) {
        return escape(name, descriptor.escape(), descriptor.escapeText());
    }

    /**
     * Step 5 for one identifier kind: returns {@code name} escaped with the kind's rule when it is
     * one of the kind's reserved words ({@link ModelDescriptor#reserved(ModelDescriptor.CasingKind)}),
     * and {@code name} unchanged otherwise.
     */
    public static String escapeReserved(String name, ModelDescriptor.CasingKind kind, ModelDescriptor descriptor) {
        return descriptor.reserved(kind).contains(name)
                ? escape(name, descriptor.escape(kind), descriptor.escapeText(kind))
                : name;
    }

    private static String escape(String name, ModelDescriptor.EscapeRule rule, String text) {
        switch (rule) {
            case PREFIX:
                return text + name;
            case BACKTICK:
                return "`" + name + "`";
            case SUFFIX:
            default:
                return name + text;
        }
    }

    /** Returns the first eight lowercase hex digits of the SHA-256 of the UTF-8 key. */
    static String hashOf(String key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(HASH_HEX_DIGITS);
            for (int i = 0; i < HASH_HEX_DIGITS / 2; i++) {
                hex.append(String.format(Locale.ROOT, "%02x", digest[i] & 0xff));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
