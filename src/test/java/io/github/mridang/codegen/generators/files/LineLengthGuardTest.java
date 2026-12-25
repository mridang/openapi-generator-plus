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

    private static void fill(Path dir) throws IOException {
        for (int i = 0; i < 120; i++) {
            Files.createDirectories(dir.resolve("d" + i % 7));
            Files.writeString(dir.resolve("d" + i % 7).resolve("f" + i + ".txt"),
                    "ok\nthis line is too long " + i + "\nok\nanother long line " + i, StandardCharsets.UTF_8);
        }
    }

    private static List<String> snapshot(Path dir) throws IOException {
        List<String> out = new ArrayList<>();
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted().collect(java.util.stream.Collectors.toList())) {
                out.add(dir.relativize(file) + "=" + Files.readString(file, StandardCharsets.UTF_8));
            }
        }
        return out;
    }

    @Test
    void theOutputDoesNotDependOnTheNumberOfThreads(@TempDir Path one, @TempDir Path eight) throws IOException {
        fill(one);
        fill(eight);
        LineLengthGuard.enforce(one, 5, (path, lines, index) -> markAbove(lines, index), 1);
        LineLengthGuard.enforce(eight, 5, (path, lines, index) -> markAbove(lines, index), 8);
        assertEquals(snapshot(one), snapshot(eight));
        assertEquals(240, snapshot(eight).stream().mapToInt(f -> f.split("// MARK", -1).length - 1).sum());
    }

    @Test
    void moreThanOneThreadMarksTheFiles(@TempDir Path dir) throws IOException {
        fill(dir);
        java.util.Set<String> threads = java.util.concurrent.ConcurrentHashMap.newKeySet();
        /* A pool of its own: another test can hold every other worker of the shared pool, and then one worker
         * marks all the files. The first marker waits for a second thread, so the check needs no timing. */
        java.util.concurrent.CountDownLatch second = new java.util.concurrent.CountDownLatch(2);
        GenerationPool.withThreads(GenerationPool.shared().parallelism() + 1, () -> {
            LineLengthGuard.enforce(dir, 5, (path, lines, index) -> {
                if (threads.add(Thread.currentThread().getName())) {
                    second.countDown();
                }
                try {
                    second.await(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return markAbove(lines, index);
            }, 4);
            return null;
        });
        org.junit.jupiter.api.Assertions.assertTrue(threads.size() > 1, "marked on " + threads);
        org.junit.jupiter.api.Assertions.assertFalse(threads.contains(Thread.currentThread().getName()));
    }

    @Test
    void aFailureOnAThreadIsThrownToTheCaller(@TempDir Path dir) throws IOException {
        fill(dir);
        IllegalStateException thrown = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> LineLengthGuard.enforce(dir, 5, (path, lines, index) -> {
                    throw new IllegalStateException("boom " + path);
                }, 4));
        assertEquals("boom d0/f0.txt", thrown.getMessage());
    }

    @Test
    void anyOtherFailureOfTheMarkerSurfacesAsAnIllegalStateExceptionOnEveryThreadCount(@TempDir Path dir)
            throws IOException {
        fill(dir);
        for (int threads : new int[] {1, 8}) {
            IllegalStateException thrown = org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                    () -> LineLengthGuard.enforce(dir, 5, (path, lines, index) -> {
                        throw new IllegalArgumentException("bad " + path);
                    }, threads));
            assertEquals("Cannot mark long lines in " + dir, thrown.getMessage(), "threads " + threads);
            org.junit.jupiter.api.Assertions.assertInstanceOf(IllegalArgumentException.class, thrown.getCause());
        }
    }

    @Test
    void anUncheckedIoFailureOfTheMarkerIsThrownAsItIsOnEveryThreadCount(@TempDir Path dir) throws IOException {
        fill(dir);
        for (int threads : new int[] {1, 8}) {
            java.io.UncheckedIOException thrown = org.junit.jupiter.api.Assertions.assertThrows(
                    java.io.UncheckedIOException.class,
                    () -> LineLengthGuard.enforce(dir, 5, (path, lines, index) -> {
                        throw new java.io.UncheckedIOException(new IOException("disk"));
                    }, threads));
            assertEquals("java.io.IOException: disk", thrown.getMessage(), "threads " + threads);
        }
    }

    @Test
    void everyLongLineOfAFileWithSeveralMultiLineStringsIsMarkedByItsOwnString(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("a.php");
        String longLine = "LONGLONGLONGLONG";
        Files.writeString(file, String.join("\n",
                "<<<'ONE'", longLine, "ONE;", "$b = 1;", "<<<'TWO'", "x", longLine, "TWO;", longLine, longLine, ""));
        LineLengthGuard.enforce(dir, 12, (path, lines, index) -> LineLengthGuard.mark(directives, lines, index));
        assertEquals(
                String.join("\n",
                        "/* off */", "<<<'ONE'", longLine, "ONE;", "/* on */", "$b = 1;",
                        "/* off */", "<<<'TWO'", "x", longLine, "TWO;", "/* on */",
                        "/* ignore-next */", longLine, "/* ignore-next */", longLine, ""),
                Files.readString(file));
    }

    @Test
    void anOpeningInsideAnotherStringAndAnUnclosedStringAreNotStrings() {
        assertEquals(
                List.of("a <<<'X'", "b <<<'Y'", "X;", "/* ignore-next */", "LONG"),
                mark(List.of("a <<<'X'", "b <<<'Y'", "X;", "LONG"), 3));
        assertEquals(
                List.of("a <<<'X'", "/* ignore-next */", "LONG"),
                mark(List.of("a <<<'X'", "LONG"), 1));
    }

    @Test
    void theListOfAMarkIsReadAsItIsWrittenAndCarriesTheStringsOn() {
        List<String> once = mark(List.of("$s = <<<'TXT'", "long", "TXT;", "$t = <<<'TWO'", "long", "TWO;"), 1);
        assertEquals(
                List.of("/* off */", "$s = <<<'TXT'", "long", "TXT;", "/* on */", "$t = <<<'TWO'", "long", "TWO;"), once);
        assertEquals(
                List.of("/* off */", "$s = <<<'TXT'", "long", "TXT;", "/* on */",
                        "/* off */", "$t = <<<'TWO'", "long", "TWO;", "/* on */"),
                mark(once, 6));
    }
}
