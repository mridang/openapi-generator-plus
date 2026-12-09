package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import org.junit.jupiter.api.Test;

class GoModelDescriptorTest {

    private static final ModelDescriptor GO = GoModelDescriptor.DESCRIPTOR;

    @Test
    void theKeywordsAndPredeclaredIdentifiersAreReserved() {
        assertTrue(GO.reserved().containsAll(java.util.Set.of("type", "func", "map", "string", "error", "any")));
    }

    @Test
    void errorIsNotReservedForAModelName() {
        assertFalse(GO.reserved(CasingKind.TYPE).contains("error"));
    }

    @Test
    void everyOtherWordIsReservedForAModelName() {
        assertEquals(GO.reserved().size() - 1, GO.reserved(CasingKind.TYPE).size());
        assertTrue(GO.reserved(CasingKind.TYPE).contains("string"));
    }

    @Test
    void aFieldIsPascalCase() {
        assertEquals("PetName", NamePipeline.apply("pet_name", CasingKind.FIELD, GO, "Pet.pet_name"));
    }

    @Test
    void anUpperCaseAbbreviationFieldIsKept() {
        assertEquals("HTTP_METHOD", NamePipeline.caseField("HTTP_METHOD", GO));
    }

    @Test
    void anEnumMemberIsPascalCase() {
        assertEquals("PendingReview", NamePipeline.apply("pending_review", CasingKind.ENUM_MEMBER, GO,
                "Status.pending_review"));
    }

    @Test
    void anIntegerEnumMemberIsPascalCase() {
        assertEquals("NumberMinus1", new BetterGoCodegen().toEnumVarName("-1", "int32"));
        assertEquals("Number1Dot5", new BetterGoCodegen().toEnumVarName("1.5", "float64"));
    }

    @Test
    void aReservedWordTakesTheUnderscorePrefix() {
        assertEquals("_type", NamePipeline.escapeReserved("type", GO));
    }

    @Test
    void aFileIsSnakeCase() {
        assertEquals("pet_store", NamePipeline.apply("PetStore", CasingKind.FILE, GO, "PetStore"));
    }

    @Test
    void theScalarsAreTheGoTypes() {
        assertEquals("decimal.Decimal", GO.scalarText(ScalarKind.DECIMAL));
        assertEquals("civil.Date", GO.scalarText(ScalarKind.DATE));
        assertEquals("DateTime", GO.scalarText(ScalarKind.DATE_TIME));
        assertEquals("uuid.UUID", GO.scalarText(ScalarKind.UUID));
        assertEquals("[]byte", GO.scalarText(ScalarKind.BYTES));
    }

    @Test
    void aRecursiveEdgeIsAPointerAndAContainerIsNilable() {
        assertEquals("*{0}", GO.boxingPattern());
        assertTrue(GO.nilableContainers());
    }
}
