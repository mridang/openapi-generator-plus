package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BlankLinesTest {

    private static final String END = System.lineSeparator();

    @Test
    @DisplayName("a run of blank lines becomes one, and the first of the run is kept as it is")
    void collapsesARun() {
        assertEquals("a" + END + "  " + END + "b" + END, BlankLines.collapse("a\n  \n\n\t\nb\n"));
    }

    @Test
    @DisplayName("the blank lines at the end go")
    void trimsTheEnd() {
        assertEquals("a" + END, BlankLines.collapse("a\n\n"));
        assertEquals("a" + END, BlankLines.collapse("a\n   "));
        assertEquals("", BlankLines.collapse("\n\n"));
    }

    @Test
    @DisplayName("a text with nothing to collapse is given back as it is, line endings included")
    void keepsACleanText() {
        for (final String text : new String[] {"", "a", "a\n", "a\r\n\r\nb", "\na\n\nb\rc"}) {
            assertSame(text, BlankLines.collapse(text));
        }
    }

    @Test
    @DisplayName("a text that changes gets the line ending of the platform on every line")
    void writesOneLineEnding() {
        assertEquals("a" + END + END + "b" + END + "c" + END, BlankLines.collapse("a\r\n\r\n\r\nb\rc"));
    }
}
