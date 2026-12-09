package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class ModelIdTest {

    @Test
    void rejectsBlankKey() {
        assertThrows(IllegalArgumentException.class, () -> ModelId.of("  "));
    }

    @Test
    void rejectsNullKey() {
        assertThrows(NullPointerException.class, () -> ModelId.of(null));
    }

    @Test
    void inlineIdJoinsHolderAndLocation() {
        assertEquals("Pet#photos", ModelId.inline(ModelId.of("Pet"), "photos").key());
    }

    @Test
    void aComponentKeyWithADotIsNotTheIdOfAnInlinePath() {
        assertNotEquals(ModelId.of("Pet.photos"), ModelId.inline(ModelId.of("Pet"), "photos"));
    }

    @Test
    void equalKeysAreEqualIds() {
        assertEquals(ModelId.of("Pet"), ModelId.of("Pet"));
        assertEquals(ModelId.of("Pet").hashCode(), ModelId.of("Pet").hashCode());
    }

    @Test
    void comparesByCodeUnitOrder() {
        assertTrue(ModelId.of("PetStore").compareTo(ModelId.of("pet_store")) < 0);
    }
}
