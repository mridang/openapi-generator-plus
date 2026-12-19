package io.github.mridang.codegen.generators;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The one decision of what is sensitive in the twelve SDKs (D288).
 *
 * <p>Every language's {@code SecretString} is generated with the same name, the same accessor and
 * the same placeholder, so this class holds those values once. A header is sensitive when its
 * name is in {@link #ALWAYS_SENSITIVE_HEADERS}, contains one of {@link #SENSITIVE_HEADER_WORDS}, or
 * is one of the names the caller or the spec adds. A schema property or parameter holds a secret
 * when its format is {@code password}.
 */
public final class SensitiveValues {

    /** The class name of the secret type in every SDK. */
    public static final String TYPE_NAME = "SecretString";

    /** The accessor that returns the raw value; the idiomatic casing is each language's own. */
    public static final String ACCESSOR = "expose";

    /** The accessor of the languages whose public methods are capitalised (C# and Go). */
    public static final String CAPITALISED_ACCESSOR = "Expose";

    /**
     * The accessor of the secret type in a language.
     *
     * @param language the descriptor's language id
     * @return {@code Expose} for C# and Go, otherwise {@link #ACCESSOR}
     */
    public static String accessorFor(final String language) {
        return "csharp".equals(language) || "go".equals(language) ? CAPITALISED_ACCESSOR : ACCESSOR;
    }

    /** The text every default string, structure or JSON form of a secret prints. */
    public static final String PLACEHOLDER = "***";

    /** Header names that are always sensitive, compared case-insensitively. */
    public static final Set<String> ALWAYS_SENSITIVE_HEADERS = Set.of(
            "authorization",
            "proxy-authorization",
            "cookie",
            "set-cookie",
            "www-authenticate",
            "proxy-authenticate");

    /** A header whose name contains one of these words is sensitive, compared case-insensitively. */
    public static final Set<String> SENSITIVE_HEADER_WORDS = Set.of("key", "token", "secret");

    /** The format a schema property or parameter carries when it holds a secret. */
    public static final String PASSWORD_FORMAT = "password";

    private SensitiveValues() {}

    /**
     * The always-sensitive header names, sorted, as template rows.
     *
     * @return rows with {@code name} and the separators {@code comma}, {@code pipe}, {@code space} and {@code or}, each empty on the final row
     */
    public static java.util.List<java.util.Map<String, Object>> headerNameRows() {
        return rows(ALWAYS_SENSITIVE_HEADERS, "name");
    }

    /**
     * The words that make a header name sensitive, sorted, as template rows.
     *
     * @return rows with {@code word} and the same separators
     */
    public static java.util.List<java.util.Map<String, Object>> headerWordRows() {
        return rows(SENSITIVE_HEADER_WORDS, "word");
    }

    private static java.util.List<java.util.Map<String, Object>> rows(final Set<String> values, final String key) {
        final java.util.List<String> sorted = new java.util.ArrayList<>(values);
        java.util.Collections.sort(sorted);
        final java.util.List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            final java.util.Map<String, Object> row = new java.util.HashMap<>();
            row.put(key, sorted.get(i));
            final boolean last = i == sorted.size() - 1;
            row.put("comma", last ? "" : ", ");
            row.put("pipe", last ? "" : "|");
            row.put("space", last ? "" : " ");
            row.put("or", last ? "" : " || ");
            rows.add(row);
        }
        return rows;
    }

    /**
     * Whether a header is sensitive under the one rule.
     *
     * @param name the header name, in any letter case; {@code null} is not sensitive
     * @param extraNames names the spec or the caller adds, compared case-insensitively; may be empty
     * @return {@code true} when the header must never be printed, logged or sent across origins
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "HTTP header names are ASCII")
    public static boolean isSensitiveHeader(@Nullable final String name, @Nullable final Collection<String> extraNames) {
        if (name == null) {
            return false;
        }
        final String lower = name.toLowerCase(Locale.ROOT);
        if (ALWAYS_SENSITIVE_HEADERS.contains(lower)) {
            return true;
        }
        for (final String word : SENSITIVE_HEADER_WORDS) {
            if (lower.contains(word)) {
                return true;
            }
        }
        if (extraNames != null) {
            for (final String extra : extraNames) {
                if (extra != null && extra.toLowerCase(Locale.ROOT).equals(lower)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Whether a schema property or parameter with this format holds a secret.
     *
     * @param format the OpenAPI format, possibly {@code null}
     * @return {@code true} for {@code format: password}; {@code writeOnly} alone is not a secret
     */
    public static boolean isSecretFormat(@Nullable final String format) {
        return PASSWORD_FORMAT.equals(format);
    }
}
