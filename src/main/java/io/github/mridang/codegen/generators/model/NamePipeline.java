package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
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

/**
 * The only place a name is made. {@link #apply} runs the seven steps of the shared design on one
 * raw key; {@link #resolveCollisions} runs step 7 over one scope. The output is deterministic: the
 * same key gives the same name on every run and every machine.
 */
public final class NamePipeline {

    private static final int HASH_HEX_DIGITS = 8;
    private static final String HASH_PREFIX = "_";
    private static final String INVALID = "[^A-Za-z0-9_]";
    /** Kebab case separates words with a hyphen, so a name in that casing keeps its hyphens. */
    private static final String INVALID_KEBAB = "[^A-Za-z0-9_-]";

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
        return finish(convention.apply(raw), descriptor, canonicalKey, descriptor.reserved(), true,
                convention == NamingConvention.KEBAB_CASE, false);
    }

    /**
     * Returns the name of one raw key for one kind of identifier, with the descriptor's casing of
     * that kind. A field name also follows the descriptor's rule for names written only in
     * capitals ({@link #caseField}); a reserved word of a kind the descriptor leaves unescaped is
     * kept as it is.
     */
    public static String apply(String raw, CasingKind kind, ModelDescriptor descriptor, String canonicalKey) {
        boolean typeLike = kind == CasingKind.TYPE || kind == CasingKind.FILE;
        String cleaned = typeLike ? sanitizeTypeName(raw, descriptor)
                : kind == CasingKind.FIELD ? sanitizeFieldName(raw, descriptor) : raw;
        String cased = kind == CasingKind.FIELD ? caseField(cleaned, descriptor)
                : descriptor.casing(kind).apply(cleaned);
        String name = finish(cased, descriptor, canonicalKey, descriptor.reserved(kind), descriptor.escapes(kind),
                descriptor.casing(kind) == NamingConvention.KEBAB_CASE, typeLike);
        return typeLike ? freeForbiddenTypeName(name, descriptor) : name;
    }

    /** Applies the descriptor's field-name clean-up rules, in order, to a wire name. */
    public static String sanitizeFieldName(String raw, ModelDescriptor descriptor) {
        String name = raw;
        for (Map.Entry<String, String> rule : descriptor.fieldNameSanitizers().entrySet()) {
            String next = name.replaceAll(rule.getKey(), rule.getValue());
            if (!next.isEmpty()) {
                name = next;
            }
        }
        return name;
    }

    /** Applies the descriptor's type-name clean-up rules, in order, to a raw type name. */
    public static String sanitizeTypeName(String raw, ModelDescriptor descriptor) {
        String name = raw;
        for (Map.Entry<String, String> rule : descriptor.typeNameSanitizers().entrySet()) {
            name = name.replaceAll(rule.getKey(), rule.getValue());
        }
        return name;
    }

    /**
     * Prefixes a type name the language refuses in any letter case ({@code String} in PHP) with the
     * descriptor's prefix; any other name is returned as it is.
     */
    public static String freeForbiddenTypeName(String name, ModelDescriptor descriptor) {
        return descriptor.forbiddenTypeNames().contains(name.toLowerCase(Locale.ROOT))
                ? descriptor.forbiddenTypePrefix() + name : name;
    }

    /**
     * Applies the field casing of the descriptor, after its rule for a name written only in
     * capitals, digits and underscores: {@code PRESERVE} keeps {@code MAX_RETRIES} as written, and
     * {@code LOWERCASE_FIRST} lower-cases {@code HTTP_METHOD} before casing it.
     */
    public static String caseField(String raw, ModelDescriptor descriptor) {
        NamingConvention casing = descriptor.casing(CasingKind.FIELD);
        switch (descriptor.uppercaseNames()) {
            case PRESERVE:
                return raw.matches("^[A-Z0-9_]*$") ? raw : casing.apply(raw);
            case LOWERCASE_FIRST:
                return raw.matches("^[A-Z_]*$") ? casing.apply(raw.toLowerCase(Locale.ROOT)) : casing.apply(raw);
            case APPLY_CASING:
            default:
                return casing.apply(raw);
        }
    }

    /** Steps 3 to 6 on a cased name. */
    private static String finish(String cased, ModelDescriptor descriptor, String canonicalKey,
            Set<String> reserved, boolean escapes, boolean keepsHyphen, boolean typeLike) {
        String name = cased;
        // Step 3: replace each character the language cannot use; a casing's own separator stays.
        name = name.replaceAll(keepsHyphen ? INVALID_KEBAB : INVALID, "_");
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
        } else if (escapes && reserved.contains(name)) {
            name = typeLike && descriptor.typeEscapePrefix() != null
                    ? descriptor.typeEscapePrefix() + name : escapeReserved(name, descriptor);
        }
        // Step 6: a name longer than maxLength keeps a prefix and a stable hash of its key.
        if (name.length() > descriptor.maxLength()) {
            name = name.substring(0, descriptor.maxLength() - HASH_PREFIX.length() - HASH_HEX_DIGITS)
                    + HASH_PREFIX + hashOf(canonicalKey);
        }
        return name;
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

    /**
     * Escapes a reserved word with the descriptor's rule. The caller decides that {@code name} is
     * reserved; this only spells the escape.
     */
    public static String escapeReserved(String name, ModelDescriptor descriptor) {
        switch (descriptor.escape()) {
            case PREFIX:
                return descriptor.escapeText() + name;
            case BACKTICK:
                return "`" + name + "`";
            case CASED_SUFFIX:
                return casedSuffix(name, descriptor.escapeText());
            case SUFFIX:
            default:
                return name + descriptor.escapeText();
        }
    }

    private static String casedSuffix(String name, String text) {
        String stem = name.replaceFirst("^_+", "");
        if (stem.isEmpty()) {
            return "underscore" + text;
        }
        return stem.chars().noneMatch(Character::isLowerCase)
                ? stem + "_" + text.toUpperCase(Locale.ROOT) : stem + text;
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
