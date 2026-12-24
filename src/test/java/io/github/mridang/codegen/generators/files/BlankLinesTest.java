package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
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

    /** The rule line by line: a blank line after a blank one goes, and so do the blank ones at the end. */
    private static String naive(String text) {
        final List<String> lines = new ArrayList<>();
        for (final String line : text.split("\r\n|\n|\r", -1)) {
            if (!line.isBlank() || lines.isEmpty() || !lines.getLast().isBlank()) {
                lines.add(line);
            }
        }
        while (!lines.isEmpty() && lines.getLast().isBlank()) {
            lines.removeLast();
        }
        return lines.isEmpty() ? "" : String.join(END, lines) + END;
    }

    @Test
    @DisplayName("any text that changes is what the rule gives line by line, and any other is given back")
    void agreesWithTheRuleOnManyTexts() {
        final Random random = new Random(7);
        final String[] parts = {"a", "b c", " ", "\t", "\n", "\n", "\n\n", "\r\n", "\r"};
        for (int round = 0; round < 20_000; round++) {
            final int kinds = round % 2 == 0 ? 7 : parts.length;
            final StringBuilder text = new StringBuilder();
            for (int i = random.nextInt(12); i > 0; i--) {
                text.append(parts[random.nextInt(kinds)]);
            }
            final String before = text.toString();
            final String after = BlankLines.collapse(before);
            if (!after.equals(before)) {
                assertEquals(naive(before), after);
            }
            assertSame(after, BlankLines.collapse(after));
        }
    }
}
