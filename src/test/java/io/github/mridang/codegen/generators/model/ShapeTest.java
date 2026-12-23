package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import org.junit.jupiter.api.Test;

class ShapeTest {

    private static Shape scalar(TypeNode.ScalarKind kind, TypeNode.Wire wire) {
        return Shape.scalar(TypeNode.Scalar.of(kind, wire), "x", false);
    }

    @Test
    void aDeclaredInt64IsToldFromAnUnformattedInteger() {
        Shape declared = scalar(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER);
        Shape plain = Shape.scalar(TypeNode.Scalar.of(TypeNode.ScalarKind.INT64,
                TypeNode.Origin.UNFORMATTED_INTEGER, TypeNode.Wire.JSON_NUMBER), "x", false);

        assertTrue(declared.int64());
        assertFalse(declared.unformattedInteger());
        assertTrue(plain.unformattedInteger());
        assertFalse(plain.int64());
        assertTrue(Shape.list(declared, false, "x", false).holdsInt64());
        assertFalse(Shape.list(plain, false, "x", false).holdsInt64());
    }

    @Test
    void anIntegerOfAnyWidthIsFoundAtAnyDepthOfAContainer() {
        Shape narrow = scalar(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER);
        Shape plain = Shape.scalar(TypeNode.Scalar.of(TypeNode.ScalarKind.INT64,
                TypeNode.Origin.UNFORMATTED_INTEGER, TypeNode.Wire.JSON_NUMBER), "x", false);

        assertTrue(narrow.holdsInteger());
        assertTrue(Shape.list(Shape.list(plain, false, "x", false), false, "x", false).holdsInteger());
        assertFalse(scalar(TypeNode.ScalarKind.FLOAT64, TypeNode.Wire.JSON_NUMBER).holdsInteger());
    }

    @Test
    void aDecimalIsToldByTheJsonTypeItTravelsAs() {
        assertTrue(scalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER).decimalNumber());
        assertTrue(scalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_STRING).decimalString());
    }

    @Test
    void onlyAStringWithNoFormatIsPlainText() {
        Shape email = Shape.scalar(TypeNode.Scalar.ofFormat(TypeNode.ScalarKind.STRING,
                TypeNode.Origin.DECLARED, TypeNode.Wire.JSON_STRING, "email"), "x", false);

        assertTrue(scalar(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING).plainText());
        assertTrue(email.text());
        assertFalse(email.plainText());
    }

    @Test
    void aValueWithNoCheckOfItsOwnIsTakenAsItIs() {
        assertTrue(scalar(TypeNode.ScalarKind.UUID, TypeNode.Wire.JSON_STRING).asIs());
        assertTrue(Shape.tuple("x", false).asIs());
        assertFalse(scalar(TypeNode.ScalarKind.BOOL, TypeNode.Wire.JSON_NUMBER).asIs());
    }

    @Test
    void aUnionWithoutAClassIsAnAlias() {
        Shape alias = Shape.reference(Shape.Kind.UNION, "Mixed", false, false, Collections.singletonList("string"));
        Shape wrapper = Shape.reference(Shape.Kind.UNION, "Pet", false, true, Collections.<String>emptyList());

        assertTrue(alias.unionAlias());
        assertFalse(wrapper.unionAlias());
        assertEquals("Mixed", alias.refName());
    }
    @Test
    void aNumberWithNoFormatIsNoDecimalTheSchemaDeclared() {
        Shape declared = scalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER);
        Shape plain = Shape.scalar(TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL,
                TypeNode.Origin.UNFORMATTED_NUMBER, TypeNode.Wire.JSON_NUMBER), "x", false);

        assertTrue(declared.declaredDecimal());
        assertTrue(declared.declaredDecimalNumber());
        assertFalse(plain.declaredDecimal());
        assertFalse(plain.declaredDecimalNumber());
    }

    @Test
    void aStringIsCastAndWrittenAsItIsWhileADateIsParsedAndProjected() {
        Shape text = scalar(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING);
        Shape date = scalar(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING);
        assertTrue(text.castable());
        assertTrue(text.writtenAsIs());
        assertFalse(text.projected());
        assertFalse(date.castable());
        assertFalse(date.writtenAsIs());
        assertTrue(date.projected());
        assertFalse(text.named());
    }

    @Test
    void aNumberWithNoFormatReadsAsABinaryFloat() {
        Shape declared = scalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER);
        Shape plain = Shape.scalar(TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL,
                TypeNode.Origin.UNFORMATTED_NUMBER, TypeNode.Wire.JSON_NUMBER), "x", false);
        assertFalse(declared.floatLike());
        assertTrue(plain.floatLike());
        assertTrue(scalar(TypeNode.ScalarKind.FLOAT64, TypeNode.Wire.JSON_NUMBER).floatLike());
    }

    @Test
    void theLeafOfNestedContainersIsTheInnermostValue() {
        Shape decimal = scalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER);
        Shape nested = Shape.list(Shape.list(decimal, false, "x", false), false, "x", false);
        assertTrue(nested.leaf().decimal());
        assertTrue(decimal.leaf().decimal());
    }

    @Test
    void anEnumBelowTheFirstLevelOfAMapOrOfNestedListsIsNamed() {
        Shape member = Shape.reference(Shape.Kind.ENUM, "Role", false, false, Collections.<String>emptyList());
        Shape text = scalar(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING);
        assertEquals("Role", Shape.map(member, false, "x", false).nestedEnumName());
        assertEquals("Role",
                Shape.list(Shape.list(member, false, "x", false), false, "x", false).nestedEnumName());
        assertEquals("Role",
                Shape.list(Shape.map(member, false, "x", false), false, "x", false).nestedEnumName());
        assertNull(Shape.list(member, false, "x", false).nestedEnumName());
        assertNull(member.nestedEnumName());
        assertNull(Shape.map(text, false, "x", false).nestedEnumName());
    }

    @Test
    void aTupleShapeKeepsItsArity() {
        assertEquals(3, Shape.tuple("(String, Int, Bool)", false, 3).arity());
        assertEquals(0, Shape.tuple("x", false).arity());
    }

    @Test
    void aPasswordHeldAsTheSecretTypeIsNeitherCastNorWrittenAsItIs() {
        Shape plain = scalar(TypeNode.ScalarKind.PASSWORD, TypeNode.Wire.JSON_STRING);
        Shape secret = scalar(TypeNode.ScalarKind.PASSWORD, TypeNode.Wire.JSON_STRING).asSecret();

        assertTrue(plain.castable());
        assertTrue(plain.writtenAsIs());
        assertFalse(plain.secret());
        assertTrue(secret.secret());
        assertFalse(secret.castable());
        assertFalse(secret.writtenAsIs());
        assertFalse(scalar(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING).asSecret().secret());
    }
}
