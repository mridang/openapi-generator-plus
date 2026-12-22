package io.github.mridang.codegen.generators.model;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * The regular-expression calls of {@link String} ({@code replaceAll}, {@code replaceFirst},
 * {@code matches}) compile their pattern on every call. Naming a schema, a property or a parameter runs
 * several of them with the same few patterns, tens of thousands of times in a large document, so the
 * compiled pattern is kept. Each method here gives the answer the {@link String} method of the same name
 * gives.
 */
public final class Regexes {

    /** The most patterns kept. A pattern asked after that is compiled for the one call, as {@link String} does. */
    private static final int LIMIT = 4096;

    private static final Map<String, Pattern> COMPILED = new ConcurrentHashMap<>();

    private Regexes() {}

    /** The compiled pattern of {@code regex}, compiled once. */
    public static Pattern of(final String regex) {
        final Pattern known = COMPILED.get(regex);
        if (known != null) {
            return known;
        }
        final Pattern compiled = Pattern.compile(regex);
        if (COMPILED.size() >= LIMIT) {
            return compiled;
        }
        final Pattern raced = COMPILED.putIfAbsent(regex, compiled);
        return raced != null ? raced : compiled;
    }

    /** {@code text.replaceAll(regex, replacement)}. */
    public static String replaceAll(final String text, final String regex, final String replacement) {
        return of(regex).matcher(text).replaceAll(replacement);
    }

    /** {@code text.replaceFirst(regex, replacement)}. */
    public static String replaceFirst(final String text, final String regex, final String replacement) {
        return of(regex).matcher(text).replaceFirst(replacement);
    }

    /** {@code text.matches(regex)}. */
    public static boolean matches(final String text, final String regex) {
        return of(regex).matcher(text).matches();
    }

    /** True when the pattern of {@code regex} is kept, for the tests. */
    static boolean holds(final String regex) {
        return COMPILED.containsKey(regex);
    }
}
