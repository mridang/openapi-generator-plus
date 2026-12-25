package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class IdempotencyRulesTest {

    @Test
    void safeMethodsNeverGetAKey() {
        final IdempotencyRules rules = new IdempotencyRules();
        assertEquals(List.of("GET", "HEAD", "OPTIONS", "TRACE"), rules.safeMethods());
        assertEquals("GET, HEAD, OPTIONS or TRACE", rules.safeMethodsText());
        assertFalse(rules.appliesTo("get"));
        assertFalse(rules.appliesTo("TRACE"));
    }

    @Test
    void everyOtherMethodGetsAKey() {
        final IdempotencyRules rules = new IdempotencyRules();
        assertTrue(rules.appliesTo("POST"));
        assertTrue(rules.appliesTo("patch"));
        assertTrue(rules.appliesTo("DELETE"));
        assertEquals("Idempotency-Key", rules.exampleHeader());
    }
}
