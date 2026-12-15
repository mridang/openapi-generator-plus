package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class TypeRefTest {

    private static final ModelId PET = ModelId.of("Pet");

    @Test
    void aBareWordIsAnIdentifier() {
        assertEquals(new LinkedHashSet<>(Arrays.asList("Map", "String")),
                TypeRef.of("Map<String, Pet>", List.of(PET), List.of("Pet")).identifiers());
    }

    @Test
    void aDottedPathIsOneIdentifier() {
        assertEquals(Collections.singleton("decimal.Decimal"),
                TypeRef.of("decimal.Decimal", List.of(), List.of()).identifiers());
    }

    @Test
    void aModelNamedAsASegmentOfAPathIsNotAnIdentifier() {
        assertTrue(TypeRef.of("Owner.StatusEnum", List.of(PET), List.of("StatusEnum")).identifiers().isEmpty());
    }

    @Test
    void aFullyQualifiedPathNamesOnlyItsRoot() {
        assertEquals(Collections.singleton("std"),
                TypeRef.of("std::net::Ipv4Addr", List.of(), List.of()).identifiers());
    }

    @Test
    void aBackslashQualifiedNameNamesNothing() {
        assertTrue(TypeRef.of("\\Brick\\Math\\BigDecimal", List.of(), List.of()).identifiers().isEmpty());
    }

    @Test
    void aPrintedModelNameIsNotAnIdentifier() {
        TypeRef ref = TypeRef.of("List<Pet>", List.of(PET), List.of("Pet"));
        assertEquals(Collections.singleton("List"), ref.identifiers());
        assertEquals(Collections.singleton(PET), ref.models());
    }

    @Test
    void theTextIsKeptAsWritten() {
        assertEquals("byte[]", TypeRef.of("byte[]", List.of(), List.of()).text());
        assertEquals(Collections.singleton("byte"), TypeRef.of("byte[]", List.of(), List.of()).identifiers());
    }

    @Test
    void theWordsOfAStringLiteralAreNotIdentifiers() {
        assertEquals(Collections.singleton("Expose"),
                TypeRef.of("Expose(\"Pet name\")", List.of(), List.of()).identifiers());
    }

    @Test
    void aTypeRefIsStrictAndTextIsNot() {
        assertTrue(TypeRef.of("Pet", List.of(), List.of()).strict());
        assertTrue(!TypeRef.ofText("Pet", List.of()).strict());
    }

    @Test
    void theTextOfATemplateNamesTheModelsItWasGiven() {
        TypeRef text = TypeRef.ofText("new Pet()", List.of(PET), List.of("Pet"));
        assertEquals(Collections.singleton(PET), text.models());
        assertEquals(Collections.singleton("new"), text.identifiers());
    }

    @Test
    void aModelsOnlyReferenceNamesTheModelsAndNoIdentifier() {
        TypeRef text = TypeRef.ofModels("Some(Kind::Pet(Pet::Calm))", List.of(PET));
        assertEquals(Collections.singleton(PET), text.models());
        assertTrue(text.identifiers().isEmpty());
        assertTrue(!text.strict());
    }
}
