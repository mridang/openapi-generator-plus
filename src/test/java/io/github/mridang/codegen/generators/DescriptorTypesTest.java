package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DescriptorTypesTest {

    private static ModelDescriptor withCollections() {
        return ModelFixtures.javaBuilder()
                .collections("List", "Set", "Map")
                .extraType("time", "LocalTime")
                .extraType("binary", "File")
                .primitiveKeywords(Set.of("integer"))
                .build();
    }

    @Test
    void eachScalarSourceNameMapsToItsText() {
        Map<String, String> m = DescriptorTypes.typeMapping(ModelFixtures.java());
        assertEquals("Long", m.get("long"));
        assertEquals("Double", m.get("number"));
        assertEquals("LocalDate", m.get("Date"));
    }

    @Test
    void anExtraTypeWinsOverAScalarOfTheSameSourceName() {
        assertEquals("File", DescriptorTypes.typeMapping(withCollections()).get("binary"));
    }

    @Test
    void anExtraTypeWithoutAScalarIsMapped() {
        assertEquals("LocalTime", DescriptorTypes.typeMapping(withCollections()).get("time"));
    }

    @Test
    void theCollectionNamesAreMapped() {
        Map<String, String> m = DescriptorTypes.typeMapping(withCollections());
        assertEquals("List", m.get("array"));
        assertEquals("Set", m.get("set"));
        assertEquals("Map", m.get("Map"));
    }

    @Test
    void noCollectionIsMappedWhenNoneIsDeclared() {
        assertFalse(DescriptorTypes.typeMapping(ModelFixtures.java()).containsKey("array"));
    }

    @Test
    void theInstantiationTypesAreTheCollections() {
        assertEquals(Map.of("array", "List", "list", "List", "set", "Set", "map", "Map"),
                DescriptorTypes.instantiationTypes(withCollections()));
    }

    @Test
    void thePrimitivesHoldEveryTextAndTheKeywords() {
        Set<String> p = DescriptorTypes.primitives(withCollections());
        assertTrue(p.contains("Void"));
        assertTrue(p.contains("LocalTime"));
        assertTrue(p.contains("integer"));
    }
}
