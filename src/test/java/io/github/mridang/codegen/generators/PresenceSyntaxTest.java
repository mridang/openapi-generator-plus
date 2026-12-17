package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class PresenceSyntaxTest {

    private final PresenceSyntax syntax = new PresenceSyntax()
            .form("f", "required", "r")
            .form("f", "requiredNullable", "rn")
            .form("f", "nullable", "n")
            .form("f", "*", "any")
            .form("g", "optional", "o")
            .form("g", "*", "any");

    private String written(String form, boolean required, boolean nullable) {
        return Objects.requireNonNull(syntax.write(required, nullable, false, key -> null).get(form));
    }

    @Test
    void theMostSpecificPatternIsWritten() {
        assertEquals("r", written("f", true, false));
        assertEquals("rn", written("f", true, true));
        assertEquals("n", written("f", false, true));
        assertEquals("any", written("f", false, false));
        assertEquals("o", written("g", false, true));
        assertEquals("any", written("g", true, false));
    }

    @Test
    void placeholdersAreFilledFromTheValue() {
        final PresenceSyntax named = new PresenceSyntax().form("f", "*", "%{name}: %{type}");
        assertEquals(Map.of("f", "id: T"),
                named.write(true, false, false, Map.<String, Object>of("name", "id", "type", "T")::get));
    }

    @Test
    void anOptionsPlaceholderFollowsTheOptionsObject() {
        final PresenceSyntax reads =
                new PresenceSyntax().options("dot", ".", "?.").form("f", "*", "options%{dot}id");
        assertEquals(Map.of("f", "options.id"), reads.write(true, false, false, key -> null));
        assertEquals(Map.of("f", "options?.id"), reads.write(true, false, true, key -> null));
    }

    @Test
    void aPlaceholderWithNoValueIsRefused() {
        final PresenceSyntax named = new PresenceSyntax().form("f", "*", "%{name}");
        assertThrows(IllegalStateException.class, () -> named.write(true, false, false, key -> null));
    }

    @Test
    void aFormWithNoPatternForThePresenceIsRefused() {
        final PresenceSyntax partial = new PresenceSyntax().form("f", "optional", "o");
        assertThrows(IllegalStateException.class, () -> partial.write(true, false, false, key -> null));
    }
}
