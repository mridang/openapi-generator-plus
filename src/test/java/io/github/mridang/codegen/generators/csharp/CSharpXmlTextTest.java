package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CSharpXmlTextTest {

    private static String line(CSharpXmlText text) {
        return text.open() + text.first() + text.close();
    }

    @Test
    void plainTextIsPrintedAsItIs() {
        assertEquals("a plain line", line(CSharpXmlText.of("a plain line")));
    }

    @Test
    void markupIsWrappedInCdata() {
        assertEquals("<![CDATA[a < b]]>", line(CSharpXmlText.of("a < b")));
        assertEquals("<![CDATA[a > b]]>", line(CSharpXmlText.of("a > b")));
        assertEquals("<![CDATA[a & b]]>", line(CSharpXmlText.of("a & b")));
    }

    @Test
    void aTerminatorInsideTheTextIsSplit() {
        assertEquals("<![CDATA[a]]]]><![CDATA[>b]]>", line(CSharpXmlText.of("a]]>b")));
    }

    @Test
    void aLineBreakContinuesTheComment() {
        assertEquals("a\n/// b\n/// c", line(CSharpXmlText.of("a\r\nb\rc")));
    }

    @Test
    void markupInAnyValueWrapsTheWholeLine() {
        final CSharpXmlText text = CSharpXmlText.of("plain", "a < b", null);
        assertEquals("<![CDATA[", text.open());
        assertEquals("plain", text.first());
        assertEquals("a < b", text.second());
        assertEquals("", text.third());
        assertEquals("]]>", text.close());
    }

    @Test
    void aMissingValueGivesNoBlock() {
        assertTrue(CSharpXmlText.ifPresent(null).isEmpty());
        assertTrue(CSharpXmlText.ifPresent(false).isEmpty());
        assertEquals("x", CSharpXmlText.ifPresent("x").get(0).first());
    }
}
