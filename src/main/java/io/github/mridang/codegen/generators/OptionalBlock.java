package io.github.mridang.codegen.generators;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * An optional part of a logicless template, as a list of no items or one item. A template never asks
 * whether something is there: it loops over the list, so the text in the loop is printed once or not at
 * all. The decision is made by the caller, in Java, where it is unit tested.
 */
public final class OptionalBlock {

    private OptionalBlock() {}

    /**
     * A block for a value that may be missing: no items for null, otherwise the value alone, which the
     * loop prints as {@code {{{.}}}}.
     *
     * @param value the value, or null
     * @param <T> the type of the value
     * @return an empty list, or a list holding the value
     */
    public static <T> List<T> of(@Nullable T value) {
        return value == null ? Collections.emptyList() : Collections.singletonList(value);
    }

    /**
     * A block of text that needs no value of its own: one item when it is printed.
     *
     * @param printed whether the block is printed
     * @return an empty list, or a list of one item
     */
    public static List<Boolean> when(boolean printed) {
        return printed ? Collections.singletonList(true) : Collections.emptyList();
    }

    /**
     * The written forms as blocks of one line or none: a form that is empty for a value prints no line. A
     * template loops over {@code slotLines}, {@code paramLines} or {@code fieldLines} where a form is a line of
     * its own, so the line break and the indentation stay in the template (#563).
     *
     * @param forms the text of each form, by form name
     * @return the line of each form, by form name
     */
    public static Map<String, List<String>> lines(Map<String, String> forms) {
        final Map<String, List<String>> lines = new HashMap<>();
        forms.forEach((form, text) -> lines.put(form, of(text.isEmpty() ? null : text)));
        return lines;
    }

    /**
     * A form is a piece of one line: a line break or an indentation belongs in the template.
     *
     * @param form the name of the form
     * @param pattern its text
     * @return the pattern
     * @throws IllegalArgumentException when the pattern spans lines or starts with an indentation
     */
    public static String oneLine(String form, String pattern) {
        if (pattern.indexOf('\n') >= 0 || pattern.startsWith("  ") || pattern.startsWith("\t")) {
            throw new IllegalArgumentException(
                    "The form " + form + " holds a line break or an indentation: write it in the template and loop"
                            + " over the form's line");
        }
        return pattern;
    }

    /**
     * Whether a decided value says yes: not null, not {@code false}, not an empty text and not an empty
     * collection. Every language reads the decided flags, lists and texts of a template through this one
     * rule.
     *
     * @param value the value, or null
     * @return {@code true} when the value is set
     */
    public static boolean isSet(@Nullable Object value) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        if (value instanceof CharSequence charSequence) {
            return charSequence.length() > 0;
        }
        return true;
    }
}
