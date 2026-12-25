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

    @Test
    void anOptionalNullableValueWithADefaultTakesTheDefaultedFormFirst() {
        final PresenceSyntax defaulted = new PresenceSyntax()
                .form("f", PresenceSyntax.DEFAULTED_OPTIONAL_NULLABLE, "defaulted nullable")
                .form("f", "optionalNullable", "nullable")
                .form("f", "*", "any");
        assertEquals("defaulted nullable", defaulted.write(false, true, true, false, key -> null).get("f"));
        assertEquals("nullable", defaulted.write(false, true, false, false, key -> null).get("f"));
    }

    @Test
    void anOptionalValueWithADefaultTakesTheDefaultedFormOnlyWhenNotNullable() {
        final PresenceSyntax defaulted = new PresenceSyntax()
                .form("f", PresenceSyntax.DEFAULTED_OPTIONAL, "defaulted")
                .form("f", "optional", "optional")
                .form("f", "*", "any");
        assertEquals("defaulted", defaulted.write(false, false, true, false, key -> null).get("f"));
        assertEquals("optional", defaulted.write(false, false, false, false, key -> null).get("f"));
    }

    @Test
    void aRequiredOrUndefaultedValueNeverTakesADefaultedForm() {
        final PresenceSyntax defaulted = new PresenceSyntax()
                .form("f", PresenceSyntax.DEFAULTED_OPTIONAL_NULLABLE, "defaulted nullable")
                .form("f", PresenceSyntax.DEFAULTED_OPTIONAL, "defaulted")
                .form("f", "*", "any");
        assertEquals("any", defaulted.write(true, true, true, false, key -> null).get("f"));
        assertEquals("any", defaulted.write(false, true, false, false, key -> null).get("f"));
    }

    @Test
    void aThreeStateValueTakesItsOwnPatternAndOtherwiseThatOfAnOptionalNullableOne() {
        final PresenceSyntax states = new PresenceSyntax()
                .form("own", "*", "any").form("own", PresenceSyntax.THREE_STATE, "%{name}.held")
                .form("shared", "*", "any").form("shared", "nullable", "null");
        assertEquals(Map.of("own", "id.held", "shared", "null"),
                states.writeThreeState(Map.<String, Object>of("name", "id")::get));
    }
}
