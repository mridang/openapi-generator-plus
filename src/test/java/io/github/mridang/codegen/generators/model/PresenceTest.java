package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PresenceTest {

    @Test
    void requiredNotNullableIsRequired() {
        assertEquals(Presence.REQUIRED, Presence.of(true, false));
    }

    @Test
    void requiredNullableIsRequiredNullable() {
        assertEquals(Presence.REQUIRED_NULLABLE, Presence.of(true, true));
    }

    @Test
    void optionalNotNullableIsOptional() {
        assertEquals(Presence.OPTIONAL, Presence.of(false, false));
    }

    @Test
    void optionalNullableIsOptionalNullable() {
        assertEquals(Presence.OPTIONAL_NULLABLE, Presence.of(false, true));
    }
}
