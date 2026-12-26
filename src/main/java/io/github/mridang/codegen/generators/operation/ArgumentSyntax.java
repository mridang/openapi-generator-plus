package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How a language writes the arguments of an operation's signature. A language declares named forms
 * (a parameter declaration, a type alone, a forwarded argument) and, for each form, one pattern per
 * slot. Whether an argument is optional is decided before this class is asked, so a template prints
 * {@code {{{decidedSlot.slotText.<form>}}}} and tests nothing. A form that is a line of its own is read as
 * the loop {@code {{#decidedSlot.slotLines.<form>}}}: a pattern never holds a line break or an indentation.
 *
 * <p>A slot is {@code path}, {@code body}, {@code options} or {@code server}, with a trailing
 * {@code ?} for an argument the caller may leave out, or {@code *} for any slot. The pattern of the
 * most specific slot wins: {@code body?}, then {@code body}, then {@code *?}, then {@code *}. A pattern
 * may contain {@code %{name}}, {@code %{type}} and {@code %{accepted}}, the type a signature accepts where
 * that is wider than the type of the argument.
 */
public final class ArgumentSyntax {

    private final Map<String, Map<String, String>> forms = new HashMap<>();

    /**
     * Declares how one slot of a form is written.
     *
     * @param form the name a template reads the form by
     * @param slot the slot the pattern is for
     * @param pattern the text, with {@code %{name}}, {@code %{type}} and {@code %{accepted}}
     * @return this syntax
     */
    public ArgumentSyntax form(String form, String slot, String pattern) {
        forms.computeIfAbsent(form, key -> new HashMap<>()).put(slot, OptionalBlock.oneLine(form, pattern));
        return this;
    }

    /** Every declared form of an argument whose signature accepts its own type. */
    Map<String, String> write(String kind, boolean optional, String name, String type) {
        return write(kind, optional, name, type, type);
    }

    /**
     * Every declared form of one argument.
     *
     * @param kind the slot the argument fills
     * @param optional whether the caller may leave it out
     * @param name the argument's name
     * @param type the argument's type as the language prints it
     * @param accepted the type a signature accepts, which is {@code type} unless the language widens it
     * @return the text of each form, by form name
     */
    Map<String, String> write(String kind, boolean optional, String name, String type, String accepted) {
        final Map<String, String> written = new HashMap<>();
        forms.forEach((form, patterns) -> written.put(form, pattern(form, patterns, kind, optional)
                .replace("%{name}", name)
                .replace("%{type}", type)
                .replace("%{accepted}", accepted)));
        return written;
    }

    private static String pattern(String form, Map<String, String> patterns, String kind, boolean optional) {
        final List<String> slots = optional ? List.of(kind + "?", kind, "*?", "*") : List.of(kind, "*");
        for (final String slot : slots) {
            final String pattern = patterns.get(slot);
            if (pattern != null) {
                return pattern;
            }
        }
        throw new IllegalStateException("The form " + form + " has no pattern for the slot " + kind);
    }
}
