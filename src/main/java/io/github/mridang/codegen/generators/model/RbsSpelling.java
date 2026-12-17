package io.github.mridang.codegen.generators.model;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;

/** How a decided Ruby type is written in an RBS signature file. */
public final class RbsSpelling {

    private RbsSpelling() {}

    /**
     * The RBS spelling of a type: {@code Boolean} is {@code bool}, {@code Object} is {@code untyped}
     * and generics take square brackets. A keyword is replaced only as a whole identifier, so a model
     * named {@code AuditLogObjectChangeResponse} keeps its name.
     *
     * @param type the type, or {@code null} for none
     * @return the type as the signature file writes it
     */
    public static String of(@Nullable String type) {
        if (type == null) {
            return "void";
        }
        return word(word(type, "Boolean", "bool"), "Object", "untyped").replace("<", "[").replace(">", "]");
    }

    /** The text with a word replaced wherever it is a whole identifier. */
    public static String word(String text, String word, String replacement) {
        return Pattern.compile("\\b" + Pattern.quote(word) + "\\b")
                .matcher(text)
                .replaceAll(Matcher.quoteReplacement(replacement));
    }
}
