package io.github.mridang.codegen.generators.files;

import java.util.List;

/**
 * How the path of a property that failed to decode is written into the error text, decided once for
 * the twelve SDKs (D407). A template prints the pieces from {@code decodePath}, and a runtime joins
 * the segments of the path with them. A property name or map key is written as it is on the wire; a
 * list index is written in brackets. A name that is not made of letters, digits, underscore and
 * hyphen is written as a quoted key in brackets, with the quote and the backslash escaped by a
 * backslash.
 */
public final class DecodePathSyntax {

    /** The key the templates read the pieces under. */
    public static final String KEY = "decodePath";

    /**
     * The text before the path in an error message, after the message the decoder gave.
     *
     * @return the text, a space and an opening parenthesis and {@code at} and a space
     */
    public String open() {
        return " (at ";
    }

    /**
     * The text after the path in an error message.
     *
     * @return the closing parenthesis
     */
    public String close() {
        return ")";
    }

    /**
     * The text between a name and the name before it.
     *
     * @return a dot
     */
    public String separator() {
        return ".";
    }

    /**
     * The characters a name may be made of to be written without quotes, as a character class.
     *
     * @return the body of a character class, without the brackets
     */
    public String plainNameClass() {
        return "A-Za-z0-9_-";
    }

    /**
     * Writes the path of segments.
     *
     * @param segments each segment is an {@link Integer} (a list index) or a {@link String} (a name or
     *     a map key)
     * @return the text of the path, empty when there are no segments
     */
    public String render(final List<?> segments) {
        final StringBuilder out = new StringBuilder();
        for (final Object segment : segments) {
            if (segment instanceof Integer index) {
                out.append('[').append(index).append(']');
            } else {
                final String name = String.valueOf(segment);
                if (!name.isEmpty() && name.chars().allMatch(DecodePathSyntax::isPlain)) {
                    if (!out.isEmpty()) {
                        out.append(separator());
                    }
                    out.append(name);
                } else {
                    out.append("[\"")
                            .append(name.replace("\\", "\\\\").replace("\"", "\\\""))
                            .append("\"]");
                }
            }
        }
        return out.toString();
    }

    /**
     * The message a decoder failure carries once the path is known.
     *
     * @param message what the decoder said
     * @param segments the path of the failing value
     * @return the message itself when the path is empty, else the message and the path
     */
    public String message(final String message, final List<?> segments) {
        if (segments.isEmpty()) {
            return message;
        }
        return message + open() + render(segments) + close();
    }

    private static boolean isPlain(final int c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_'
                || c == '-';
    }
}
