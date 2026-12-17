package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RustTextsTest {

    @Test
    void nullFalseAndEmptyAreNotGiven() {
        assertFalse(RustTexts.given(null));
        assertFalse(RustTexts.given(false));
        assertFalse(RustTexts.given(""));
        assertFalse(RustTexts.given(List.of()));
    }

    @Test
    void valuesAreGiven() {
        assertTrue(RustTexts.given(true));
        assertTrue(RustTexts.given("a"));
        assertTrue(RustTexts.given(List.of(1)));
        assertTrue(RustTexts.given(new Object()));
    }

    @Test
    void nullIsEmptyText() {
        assertEquals("", RustTexts.text(null));
        assertEquals("7", RustTexts.text(7));
    }

    @Test
    void aValueThatIsNoListHasNoItems() {
        assertEquals(List.of(), RustTexts.items(null));
        assertEquals(List.of("a"), RustTexts.items(List.of("a")));
    }

    @Test
    void aCopyCanBeExtended() {
        final Map<String, Object> copy = RustTexts.copy(Map.of("a", 1));
        copy.put("b", 2);
        assertEquals(Map.of("a", 1, "b", 2), copy);
    }

    @Test
    void everyRowButTheLastHasAComma() {
        assertEquals(
                List.of(Map.of("v", 1, "separator", ", "), Map.of("v", 2, "separator", "")),
                RustTexts.separated(List.of(Map.of("v", 1), Map.of("v", 2))));
    }

    @Test
    void textInAStringLiteralIsEscaped() {
        assertEquals("a\\\\b\\\"c\\r\\n", RustTexts.inString("a\\b\"c\r\n"));
    }
}
