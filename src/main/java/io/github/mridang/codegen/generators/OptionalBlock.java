package io.github.mridang.codegen.generators;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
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
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        if (value instanceof CharSequence) {
            return ((CharSequence) value).length() > 0;
        }
        return true;
    }
}
