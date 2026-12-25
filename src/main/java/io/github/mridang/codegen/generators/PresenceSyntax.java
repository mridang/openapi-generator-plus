package io.github.mridang.codegen.generators;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.stream.Stream;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * How a language writes something that depends on whether a value may be absent and whether it may
 * be null. A language declares named forms and, for each form, one pattern per presence; which
 * presence a parameter or a property has is decided here, so a template prints the written form and
 * tests nothing.
 *
 * <p>The presences are {@code required}, {@code requiredNullable}, {@code optional} and
 * {@code optionalNullable}. A form is looked up under the presence itself, then, for a nullable one,
 * under {@code nullable}, then under {@code required} or {@code optional}, then under {@code *}.
 *
 * <p>A pattern may contain {@code %{key}} placeholders. {@code %{name}} and {@code %{type}} are the
 * name and the printed type of the value, {@code %{wire}} is its name on the wire, and
 * {@code %{ext:key}} is the value of a vendor extension. A key declared with {@link #options} is
 * written one way when the Options object must be passed and another when it may be left out.
 */
public final class PresenceSyntax {

    private static final Pattern PLACEHOLDER = Pattern.compile("%\\{([^}]+)}");

    /** The form key of an optional nullable value that has a default, looked up before the others. */
    public static final String DEFAULTED_OPTIONAL_NULLABLE = "optionalNullableDefaulted";

    /** The form key of an optional value that is not nullable and has a default, looked up before the others. */
    public static final String DEFAULTED_OPTIONAL = "optionalDefaulted";

    /** The form key of an optional nullable property of a JSON PATCH body (D460), looked up before the others. */
    public static final String THREE_STATE = "threeState";

    private final Map<String, Map<String, String>> forms = new HashMap<>();
    private final Map<String, String> whenOptionsRequired = new HashMap<>();
    private final Map<String, String> whenOptionsOptional = new HashMap<>();

    /**
     * Declares how a form is written for one presence.
     *
     * @param form the name a template reads the form by
     * @param presence the presence the pattern is for
     * @param pattern the text, with its placeholders
     * @return this syntax
     */
    public PresenceSyntax form(String form, String presence, String pattern) {
        forms.computeIfAbsent(form, key -> new HashMap<>()).put(presence, OptionalBlock.oneLine(form, pattern));
        return this;
    }

    /**
     * Declares a placeholder that depends on whether the Options object may be left out.
     *
     * @param key the name of the placeholder
     * @param required its text when the Options object must be passed, and for anything that is not
     *     read from an Options object
     * @param optional its text when the Options object may be left out
     * @return this syntax
     */
    public PresenceSyntax options(String key, String required, String optional) {
        whenOptionsRequired.put(key, required);
        whenOptionsOptional.put(key, optional);
        return this;
    }

    /**
     * Every declared form for one value.
     *
     * @param required whether the value must be present
     * @param nullable whether the value may be null
     * @param optionsOptional whether the value is read from an Options object that may be left out
     * @param values the value of a placeholder, null when it has none
     * @return the text of each form, by form name
     */
    public Map<String, String> write(
            boolean required, boolean nullable, boolean optionsOptional, Function<String, Object> values) {
        return write(required, nullable, false, optionsOptional, values);
    }

    /**
     * Every declared form for one value, with a presence that may carry a default.
     *
     * <p>An optional nullable value with a default is looked up first under {@code optionalNullableDefaulted},
     * so a language that holds it in a three-state type (D289) declares that form. A language that declares
     * no such form gets the same text as before.
     *
     * @param required whether the value must be present
     * @param nullable whether the value may be null
     * @param defaulted whether the value has a schema default
     * @param optionsOptional whether the value is read from an Options object that may be left out
     * @param values the value of a placeholder, null when it has none
     * @return the text of each form, by form name
     */
    public Map<String, String> write(boolean required, boolean nullable, boolean defaulted, boolean optionsOptional,
            Function<String, Object> values) {
        return written((form, patterns) -> pattern(form, patterns, required, nullable, defaulted),
                optionsOptional, values);
    }

    /**
     * Every declared form for an optional nullable property that holds three states (D460). Such a property has
     * no default, and a form a language does not declare under {@link #THREE_STATE} is that of an optional
     * nullable value.
     *
     * @param values the value of a placeholder, null when it has none
     * @return the text of each form, by form name
     */
    public Map<String, String> writeThreeState(Function<String, Object> values) {
        return written((form, patterns) -> {
            final String own = patterns.get(THREE_STATE);
            return own != null ? own : pattern(form, patterns, false, true, false);
        }, false, values);
    }

    private Map<String, String> written(BiFunction<String, Map<String, String>, String> choice,
            boolean optionsOptional, Function<String, Object> values) {
        final Map<String, String> written = new HashMap<>();
        forms.forEach((form, patterns) ->
                written.put(form, fill(choice.apply(form, patterns), optionsOptional, values)));
        return written;
    }

    private static String pattern(
            String form, Map<String, String> patterns, boolean required, boolean nullable, boolean defaulted) {
        final String base = required ? "required" : "optional";
        final List<String> keys = nullable ? List.of(base + "Nullable", "nullable", base, "*") : List.of(base, "*");
        final List<String> chain = defaulted && !required
                ? Stream.concat(Stream.of(nullable ? DEFAULTED_OPTIONAL_NULLABLE : DEFAULTED_OPTIONAL), keys.stream())
                        .toList()
                : keys;
        for (final String key : chain) {
            final String pattern = patterns.get(key);
            if (pattern != null) {
                return pattern;
            }
        }
        throw new IllegalStateException("The form " + form + " has no pattern for a " + chain.getFirst() + " value");
    }

    private String fill(String pattern, boolean optionsOptional, Function<String, Object> values) {
        final Matcher matcher = PLACEHOLDER.matcher(pattern);
        final StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            final String key = matcher.group(1);
            @Nullable Object value = (optionsOptional ? whenOptionsOptional : whenOptionsRequired).get(key);
            if (value == null) {
                value = values.apply(key);
            }
            if (value == null) {
                throw new IllegalStateException("The placeholder %{" + key + "} has no value here");
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(value.toString()));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
