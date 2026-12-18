package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ArgumentSyntaxTest {

    private final ArgumentSyntax syntax = new ArgumentSyntax()
            .form("decl", "*", "%{name}: %{type}")
            .form("decl", "*?", "%{name}: %{type}?")
            .form("decl", "body?", "%{name}: %{type}? = nil")
            .form("decl", "server", "%{name}: any %{type}");

    private String decl(String kind, boolean optional) {
        return java.util.Objects.requireNonNull(syntax.write(kind, optional, "x", "T").get("decl"));
    }

    @Test
    void aRequiredArgumentTakesTheGeneralPattern() {
        assertEquals("x: T", decl("path", false));
    }

    @Test
    void anOptionalArgumentTakesTheGeneralOptionalPattern() {
        assertEquals("x: T?", decl("options", true));
    }

    @Test
    void theOptionalPatternOfTheSlotWinsOverTheGeneralOne() {
        assertEquals("x: T? = nil", decl("body", true));
    }

    @Test
    void thePatternOfTheSlotWinsOverTheGeneralOptionalOne() {
        assertEquals("x: any T", decl("server", true));
    }

    @Test
    void aFormWithNoPatternForTheSlotIsRefused() {
        final ArgumentSyntax partial = new ArgumentSyntax().form("decl", "body", "%{name}");
        assertThrows(IllegalStateException.class, () -> partial.write("path", false, "x", "T"));
    }

    @Test
    void nothingIsWrittenWhenNoFormIsDeclared() {
        assertEquals(Map.of(), new ArgumentSyntax().write("path", false, "x", "T"));
    }
}
