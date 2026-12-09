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
    void anUnformattedNumberIsOnlyAFloat64() {
        assertThrows(IllegalArgumentException.class, () -> TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL,
                TypeNode.Origin.UNFORMATTED_NUMBER, TypeNode.Wire.JSON_NUMBER));
        assertNotEquals(TypeNode.Scalar.of(TypeNode.ScalarKind.FLOAT64, TypeNode.Wire.JSON_NUMBER),
                TypeNode.Scalar.of(TypeNode.ScalarKind.FLOAT64, TypeNode.Origin.UNFORMATTED_NUMBER,
                        TypeNode.Wire.JSON_NUMBER));
    }
}
