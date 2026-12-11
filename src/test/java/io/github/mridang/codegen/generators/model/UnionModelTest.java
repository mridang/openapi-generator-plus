package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Collections;
import org.junit.jupiter.api.Test;

class UnionModelTest {

    @Test
    void theDiscriminatorMappingIsPartOfAUnion() {
        UnionModel plain = new UnionModel(ModelId.of("Pet"), null, Collections.<Model.Variant>emptyList(), "kind");
        UnionModel mapped = new UnionModel(ModelId.of("Pet"), null, Collections.<Model.Variant>emptyList(), "kind",
                false, Collections.singletonMap("hound", ModelId.of("Dog")));

        assertEquals(Collections.emptyMap(), plain.discriminatorMapping());
        assertNotEquals(plain, mapped);
    }
}
