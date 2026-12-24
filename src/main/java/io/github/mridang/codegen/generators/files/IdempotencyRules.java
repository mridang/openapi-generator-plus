package io.github.mridang.codegen.generators.files;

import java.util.List;

/**
 * The rules of the idempotency key, decided once for the twelve SDKs (D405). A template prints them
 * from {@code idempotency} and never writes the list of methods itself.
 */
public final class IdempotencyRules {

    /** The key the templates read the rules under. */
    public static final String KEY = "idempotency";

    private static final List<String> SAFE_METHODS = List.of("GET", "HEAD", "OPTIONS", "TRACE");

    /**
     * The upper-case methods that never get a generated key, because they are safe to repeat.
     *
     * @return the methods in the order the documentation lists them
     */
    public List<String> safeMethods() {
        return SAFE_METHODS;
    }

    /**
     * The safe methods written for a sentence, such as {@code GET, HEAD, OPTIONS or TRACE}.
     *
     * @return the methods joined by commas and a final {@code or}
     */
    public String safeMethodsText() {
        final int last = SAFE_METHODS.size() - 1;
        return String.join(", ", SAFE_METHODS.subList(0, last)) + " or " + SAFE_METHODS.get(last);
    }

    /**
     * The header name the documentation uses in its examples.
     *
     * @return the name
     */
    public String exampleHeader() {
        return "Idempotency-Key";
    }

    /**
     * Whether a call with this method gets a generated key.
     *
     * @param method the HTTP method in any case
     * @return {@code true} unless the method is a safe one
     */
    public boolean appliesTo(final String method) {
        return !SAFE_METHODS.contains(method.toUpperCase(java.util.Locale.ROOT));
    }
}
