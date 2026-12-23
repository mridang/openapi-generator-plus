package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class RegexesTest {

    private static final List<String[]> CASES = List.of(
            new String[] {"__a_b__", "^_+|_+$", ""},
            new String[] {"Pet-Store v2", "[^A-Za-z0-9]+", "_"},
            new String[] {"List<$1>", "\\bList\\b", "Set"},
            new String[] {"a.b/c\\d", "[\\\\/.]", "/"});

    @Test
    void answersLikeTheStringMethods() {
        for (String[] c : CASES) {
            assertEquals(c[0].replaceAll(c[1], c[2]), Regexes.replaceAll(c[0], c[1], c[2]));
            assertEquals(c[0].replaceFirst(c[1], c[2]), Regexes.replaceFirst(c[0], c[1], c[2]));
            assertEquals(c[0].matches(c[1]), Regexes.matches(c[0], c[1]));
        }
        assertTrue(Regexes.matches("Pet", "^[A-Z]\\w*$"));
        assertFalse(Regexes.matches("pet", "^[A-Z]\\w*$"));
    }

    @Test
    void compilesAPatternOnceAndKeepsIt() {
        final String regex = "[x]{3}regexes-test";

        assertFalse(Regexes.holds(regex));
        final var first = Regexes.of(regex);

        assertSame(first, Regexes.of(regex));
        assertTrue(Regexes.holds(regex));
    }

    /** A call of a {@link String} method with a pattern written in place: the method, then the pattern. */
    private static final Pattern INLINE = Pattern.compile(
            "\\.(replaceAll|replaceFirst|matches|split)\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*(,|\\))");

    /** The patterns {@code String.split} takes as plain text: one character, or an escaped symbol. */
    private static final Pattern PLAIN_SEPARATOR =
            Pattern.compile("\\\\[ntr\"]|[^\\\\.$|()\\[{^?*+]|\\\\\\\\[^A-Za-z0-9]");

    /** The calls in a source text that compile their pattern each time they run. */
    private static List<String> recompiled(final String source) {
        final List<String> found = new ArrayList<>();
        final Matcher call = INLINE.matcher(source);
        while (call.find()) {
            final String method = call.group(1);
            // One argument is the replacement of a compiled pattern's matcher, not a pattern.
            final boolean matcher = method.startsWith("replace") && ")".equals(call.group(3));
            final boolean plain = "split".equals(method) && PLAIN_SEPARATOR.matcher(call.group(2)).matches();
            if (!matcher && !plain) {
                found.add(call.group());
            }
        }
        return found;
    }

    @Test
    void findsACallThatCompilesItsPatternEachTime() {
        assertEquals(1, recompiled("a.replaceAll(\"\\\\s+\", \" \")").size());
        assertEquals(1, recompiled("a.replaceFirst(\n  \"^_\", \"\")").size());
        assertEquals(1, recompiled("a.matches(\"-?\\\\d+\")").size());
        assertEquals(1, recompiled("a.split(\"::\", -1)").size());
        assertEquals(1, recompiled("a.split(\"\\\\s\")").size());
        assertEquals(List.of(), recompiled("WORD.matcher(a).replaceAll(\"_\")"));
        assertEquals(List.of(), recompiled("a.split(\",\") b.split(\"\\n\", -1) c.split(\"\\\\.\", -1)"));
    }

    @Test
    void noSourceCompilesAFixedPatternOnEveryCall() throws IOException {
        final List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (final Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                recompiled(Files.readString(file)).forEach(call -> offenders.add(file + ": " + call));
            }
        }

        assertEquals(List.of(), offenders);
    }
}
