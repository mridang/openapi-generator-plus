package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;

/**
 * Text of a C# XML documentation comment, made of up to three values that the template joins with
 * its own words. A line holding a markup character is one CDATA section, so the template prints
 * {@link #open()} before its words and {@link #close()} after them; the words themselves hold no
 * markup. A line break in a value continues the {@code ///} comment on the next line.
 */
public final class CSharpXmlText {

    private final List<String> values;
    private final boolean wrapped;

    private CSharpXmlText(List<String> values) {
        this.values = values;
        this.wrapped = values.stream()
                .anyMatch(v -> v.indexOf('<') >= 0 || v.indexOf('>') >= 0 || v.indexOf('&') >= 0);
    }

    static CSharpXmlText of(@Nullable Object... values) {
        final List<String> texts = new ArrayList<>();
        for (final Object value : values) {
            texts.add(value == null ? "" : String.valueOf(value));
        }
        return new CSharpXmlText(texts);
    }

    /** The text as a block that is printed only when the value is there. */
    static List<CSharpXmlText> ifPresent(@Nullable Object value) {
        return value == null || Boolean.FALSE.equals(value)
                ? Collections.emptyList() : OptionalBlock.of(of(value));
    }

    private String value(int index) {
        String text = values.get(index);
        if (wrapped) {
            text = text.replace("]]>", "]]]]><![CDATA[>");
        }
        return text.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\n/// ");
    }

    /** What opens the line: the start of a CDATA section, or nothing. */
    public String open() {
        return wrapped ? "<![CDATA[" : "";
    }

    /** What closes the line: the end of a CDATA section, or nothing. */
    public String close() {
        return wrapped ? "]]>" : "";
    }

    /** The first value. */
    public String first() {
        return value(0);
    }

    /** The second value. */
    public String second() {
        return value(1);
    }

    /** The third value. */
    public String third() {
        return value(2);
    }
}
