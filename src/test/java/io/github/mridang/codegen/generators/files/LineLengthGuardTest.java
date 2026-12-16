package io.github.mridang.codegen.generators.files;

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
            new LineLengthDirectives("//", "", "skip", "off", "on", Pattern.compile("<<<(\\w+)$"));

    @Test
    void aLongLineIsMarkedOnceOnTheLineAbove() {
        List<String> marked = LineLengthGuard.mark(directives, List.of("a", "  long"), 1);
        assertEquals(List.of("a", "  // skip", "  long"), marked);
        assertEquals(marked, LineLengthGuard.mark(directives, marked, 2));
    }

    @Test
    void aLineInABlockCommentIsMarkedAsACommentLine() {
        assertEquals(List.of("/**", " * skip", " * long", " */"),
                LineLengthGuard.mark(directives, List.of("/**", " * long", " */"), 1));
    }

    @Test
    void aMultiLineStringIsWrappedInDisableAndEnable() {
        assertEquals(List.of("// off", "$a = <<<TXT", "long", "TXT", "// on"),
                LineLengthGuard.mark(directives, List.of("$a = <<<TXT", "long", "TXT"), 1));
    }

    @Test
    void onlyLinesOverTheLimitReachTheMarker(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("a.txt");
        Files.writeString(file, "ok\ntoo long", StandardCharsets.UTF_8);
        LineLengthGuard.enforce(dir, 5, (path, lines, index) -> {
            List<String> marked = new ArrayList<>(lines);
            marked.add(index, "#");
            return marked;
        });
        assertEquals("ok\n#\ntoo long", Files.readString(file, StandardCharsets.UTF_8));
    }
}
