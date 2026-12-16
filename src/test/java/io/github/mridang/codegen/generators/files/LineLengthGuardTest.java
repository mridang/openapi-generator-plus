package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LineLengthGuardTest {

    private final LineLengthDirectives directives =
            new LineLengthDirectives("/*", "*/", "ignore-next", "off", "on", Pattern.compile("<<<'(\\w+)'$"));

    private List<String> mark(List<String> lines, int index) {
        return LineLengthGuard.mark(directives, lines, index);
    }

    private static List<String> markAbove(List<String> lines, int index) {
        List<String> marked = new ArrayList<>(lines);
        marked.add(index, "// MARK");
        return marked;
    }

    @Test
    void aLongCodeLineGetsTheIgnoreCommentAboveItAtItsIndent() {
        assertEquals(
                List.of("class A {", "    /* ignore-next */", "    $x = 1;", "}"),
                mark(List.of("class A {", "    $x = 1;", "}"), 1));
    }

    @Test
    void aLongLineOfABlockCommentGetsTheDirectiveAsACommentLine() {
        assertEquals(
                List.of("    /**", "     * ignore-next", "     * long text", "     */"),
                mark(List.of("    /**", "     * long text", "     */"), 1));
    }

    @Test
    void aStarLineOutsideABlockCommentIsMarkedAsCode() {
        assertEquals(
                List.of("    $a = ['*/*' => 1]", "    /* ignore-next */", "    * $b;"),
                mark(List.of("    $a = ['*/*' => 1]", "    * $b;"), 1));
    }

    @Test
    void aLongLineOfAMultiLineStringTurnsTheCheckOffAroundTheString() {
        assertEquals(
                List.of("    /* off */", "    $s = <<<'TXT'", "        long text", "        TXT;",
                        "    /* on */", "    $y = 2;"),
                mark(List.of("    $s = <<<'TXT'", "        long text", "        TXT;", "    $y = 2;"), 1));
    }

    @Test
    void aLineThatAlreadyCarriesItsMarkIsLeftAsItIs() {
        List<String> code = List.of("    /* ignore-next */", "    $x = 1;");
        List<String> string = List.of("    /* off */", "    $s = <<<'TXT'", "        long", "        TXT;", "    /* on */");
        assertEquals(code, mark(code, 1));
        assertEquals(string, mark(string, 2));
    }

    @Test
    void onlyLinesOverTheLimitReachTheMarker(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("a.txt");
        Files.writeString(file, "ok\ntoo long", StandardCharsets.UTF_8);
        LineLengthGuard.enforce(dir, 5, (path, lines, index) -> markAbove(lines, index));
        assertEquals("ok\n// MARK\ntoo long", Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    void aFileThatIsNotTextIsLeftAlone(@TempDir Path dir) throws IOException {
        byte[] binary = {(byte) 0xC3, (byte) 0x28};
        Files.write(dir.resolve("Blob.kt"), binary);
        LineLengthGuard.enforce(dir, 1, (path, lines, index) -> markAbove(lines, index));
        assertArrayEquals(binary, Files.readAllBytes(dir.resolve("Blob.kt")));
    }
}
