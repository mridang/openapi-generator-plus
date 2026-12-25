package io.github.mridang.codegen.generators.operation;

import io.swagger.v3.oas.models.Operation;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/**
 * What the vendor extensions of an operation say about its place in the life of the API: why it is
 * deprecated and what replaces it (D971), and whether it is a pre-release (D972). The names are fixed and
 * their text is meant for the callers, so they are read without the {@code exposedExtensions} option.
 */
public final class LifecycleNotes {

    /** The sentence every deprecation marker starts with. */
    public static final String DEPRECATED = "This operation is deprecated.";

    private static final Set<String> PRE_RELEASES = Set.of("alpha", "beta", "preview");
    private static final Pattern DATE_TIME = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})[Tt ].*");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private LifecycleNotes() {
    }

    /**
     * The text of the deprecation marker of an operation, on one line: the sentence that it is deprecated,
     * then the reason, the method to use instead, the version and the day of the deprecation and the day of
     * the removal, each when an extension declares it. {@code x-speakeasy-deprecation-message} and
     * {@code x-speakeasy-deprecation-replacement} are read, and the {@code description}, {@code version},
     * {@code date} and {@code removalDate} of {@code x-ms-deprecation}; the message wins over the
     * description.
     *
     * @param operation the operation
     * @param methodName the name of the method of an operation id
     * @return the text
     */
    public static String deprecation(Operation operation, UnaryOperator<String> methodName) {
        final Map<String, Object> extensions = operation.getExtensions() == null ? Map.of() : operation.getExtensions();
        final Map<?, ?> microsoft = extensions.get("x-ms-deprecation") instanceof Map<?, ?> found ? found : Map.of();
        final List<String> sentences = new ArrayList<>(List.of(DEPRECATED));
        final String message = text(extensions.get("x-speakeasy-deprecation-message"));
        final String reason = message == null ? text(microsoft.get("description")) : message;
        if (reason != null) {
            sentences.add(sentence(reason));
        }
        final String replacement = text(extensions.get("x-speakeasy-deprecation-replacement"));
        if (replacement != null) {
            sentences.add("Use " + methodName.apply(replacement) + " instead.");
        }
        final String version = text(microsoft.get("version"));
        final String since = day(microsoft.get("date"));
        if (version != null) {
            sentences.add("Deprecated since version " + version + (since == null ? "." : " (" + since + ")."));
        } else if (since != null) {
            sentences.add("Deprecated since " + since + ".");
        }
        final String removal = day(microsoft.get("removalDate"));
        if (removal != null) {
            sentences.add("It will be removed on " + removal + ".");
        }
        return String.join(" ", sentences);
    }

    /**
     * The pre-release stage {@code x-fern-availability} declares for an operation, as a plain value or as
     * the {@code status} of an object.
     *
     * @param operation the operation
     * @return {@code alpha}, {@code beta} or {@code preview}, or null for an operation that is no pre-release
     */
    @Nullable
    public static String preRelease(Operation operation) {
        final Object declared = availability(operation);
        final String status = text(declared instanceof Map<?, ?> object ? object.get("status") : declared);
        final String stage = status == null ? null : status.toLowerCase(Locale.ROOT);
        return stage != null && PRE_RELEASES.contains(stage) ? stage : null;
    }

    /**
     * The sentence that documents a pre-release operation, with the message the extension gives.
     *
     * @param operation the operation
     * @return the text, or null for an operation that is no pre-release
     */
    @Nullable
    public static String preReleaseNote(Operation operation) {
        final String stage = preRelease(operation);
        if (stage == null) {
            return null;
        }
        final String message = availability(operation) instanceof Map<?, ?> object ? text(object.get("message")) : null;
        return "Pre-release (" + stage + "): this operation can change or be removed without notice."
                + (message == null ? "" : " " + sentence(message));
    }

    /**
     * Adds a note to the end of a description, in the same line. A description of several lines gets a paragraph
     * more, because its last line can close a code block or a list.
     *
     * @param description the description, or null
     * @param note the note
     * @return the description with the note
     */
    public static String append(@Nullable String description, String note) {
        if (description == null || description.isBlank()) {
            return note;
        }
        final String text = description.stripTrailing();
        if (text.indexOf('\n') >= 0) {
            return text + "\n\n" + note;
        }
        return (Character.isLetterOrDigit(text.charAt(text.length() - 1)) ? text + "." : text) + " " + note;
    }

    @Nullable
    private static Object availability(Operation operation) {
        return operation.getExtensions() == null ? null : operation.getExtensions().get("x-fern-availability");
    }

    private static String sentence(String text) {
        final char last = text.charAt(text.length() - 1);
        return last == '.' || last == '!' || last == '?' ? text : text + ".";
    }

    /** A declared day without a time of day, or the text as it is when it is no date. */
    @Nullable
    private static String day(@Nullable Object value) {
        final String text = value instanceof java.util.Date date ? date.toInstant().toString() : text(value);
        if (text == null) {
            return null;
        }
        final java.util.regex.Matcher dated = DATE_TIME.matcher(text);
        return dated.matches() ? dated.group(1) : text;
    }

    @Nullable
    private static String text(@Nullable Object value) {
        if (value == null || value instanceof Map || value instanceof List) {
            return null;
        }
        final String text = SPACE.matcher(String.valueOf(value)).replaceAll(" ").strip();
        return text.isEmpty() ? null : text;
    }
}
