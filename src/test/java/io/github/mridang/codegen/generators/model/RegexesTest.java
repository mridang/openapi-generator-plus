package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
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
}
