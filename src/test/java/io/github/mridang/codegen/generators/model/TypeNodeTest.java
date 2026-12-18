package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TypeNodeTest {

    @Test
    void dateIsAValueType() {
        assertTrue(TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING).valueType());
    }

    @Test
    void stringIsNotAValueType() {
        assertFalse(TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING).valueType());
    }

    @Test
    void scalarOriginIsPartOfItsIdentity() {
        TypeNode declared = TypeNode.Scalar.of(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER);
        TypeNode widened = TypeNode.Scalar.of(TypeNode.ScalarKind.INT64, TypeNode.Origin.UNFORMATTED_INTEGER,
                TypeNode.Wire.JSON_NUMBER);
        assertNotEquals(declared, widened);
    }

    @Test
    void anUnformattedIntegerIsOnlyAnInt64() {
        assertThrows(IllegalArgumentException.class, () -> TypeNode.Scalar.of(TypeNode.ScalarKind.STRING,
                TypeNode.Origin.UNFORMATTED_INTEGER, TypeNode.Wire.JSON_STRING));
    }

    @Test
    void listsCompareByItemAndUniqueness() {
        TypeNode str = TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING);
        assertEquals(new TypeNode.ListOf(str, true), new TypeNode.ListOf(str, true));
        assertNotEquals(new TypeNode.ListOf(str, true), new TypeNode.ListOf(str, false));
    }

    @Test
    void refsCompareByTarget() {
        assertEquals(new TypeNode.Ref(ModelId.of("Pet")), new TypeNode.Ref(ModelId.of("Pet")));
        assertNotEquals(new TypeNode.Ref(ModelId.of("Pet")), new TypeNode.Ref(ModelId.of("Owner")));
    }

    @Test
    void mapAndListAreDifferentKinds() {
        TypeNode str = TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING);
        assertNotEquals(new TypeNode.MapOf(str), new TypeNode.ListOf(str, false));
    }

    @Test
    void theAddedKindsFallBackToAKindEveryDescriptorDeclares() {
        org.junit.jupiter.api.Assertions.assertEquals(TypeNode.ScalarKind.INT32, TypeNode.ScalarKind.INT16.fallback());
        org.junit.jupiter.api.Assertions.assertEquals(TypeNode.ScalarKind.FLOAT64, TypeNode.ScalarKind.NUMBER.fallback());
        org.junit.jupiter.api.Assertions.assertEquals(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.TIME.fallback());
        org.junit.jupiter.api.Assertions.assertEquals(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.DURATION.fallback());
        org.junit.jupiter.api.Assertions.assertEquals(TypeNode.ScalarKind.BYTES, TypeNode.ScalarKind.BINARY.fallback());
    }

    @Test
    void theFirstKindsHaveNoFallback() {
        for (TypeNode.ScalarKind kind : java.util.EnumSet.range(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.NULL)) {
            org.junit.jupiter.api.Assertions.assertNull(kind.fallback(), kind.name());
        }
    }

    @Test
    void onlyIntegersAndNumbersAreNumeric() {
        java.util.Set<TypeNode.ScalarKind> numeric = java.util.EnumSet.noneOf(TypeNode.ScalarKind.class);
        for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
            if (kind.isNumeric()) {
                numeric.add(kind);
            }
        }
        org.junit.jupiter.api.Assertions.assertEquals(java.util.EnumSet.of(TypeNode.ScalarKind.INT16,
                TypeNode.ScalarKind.INT32, TypeNode.ScalarKind.INT64, TypeNode.ScalarKind.FLOAT32,
                TypeNode.ScalarKind.FLOAT64, TypeNode.ScalarKind.DECIMAL, TypeNode.ScalarKind.NUMBER), numeric);
    }

    @Test
    void theAddressKindsFallBackToTheStringKind() {
        assertEquals(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.IPV4.fallback());
        assertEquals(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.IPV6.fallback());
    }

    @Test
    void theNullabilityOfAnItemOrAValueIsPartOfAContainersIdentity() {
        TypeNode text = TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING);

        org.junit.jupiter.api.Assertions.assertNotEquals(
                new TypeNode.ListOf(text, false, true), new TypeNode.ListOf(text, false));
        org.junit.jupiter.api.Assertions.assertNotEquals(
                new TypeNode.MapOf(text, false, true), new TypeNode.MapOf(text, false));
    }
}
