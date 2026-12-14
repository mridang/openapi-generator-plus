package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class LiteralTest {

    @Test
    void stringScalarsCarryStringLiterals() {
        assertEquals(Optional.of(Literal.Kind.STRING), Literal.forScalar(TypeNode.ScalarKind.DATE));
    }

    @Test
    void floatsCarryDoubleLiterals() {
        assertEquals(Optional.of(Literal.Kind.FLOAT64), Literal.forScalar(TypeNode.ScalarKind.FLOAT32));
    }

    @Test
    void anyHasNoLiteralKind() {
        assertEquals(Optional.empty(), Literal.forScalar(TypeNode.ScalarKind.ANY));
    }

    @Test
    void acceptsOnlyTrueOrFalseForBool() {
        assertTrue(Literal.fits(Literal.Kind.BOOL, "true"));
        assertFalse(Literal.fits(Literal.Kind.BOOL, "yes"));
    }

    @Test
    void rejectsIntegerOutsideThirtyTwoBits() {
        assertFalse(Literal.fits(Literal.Kind.INT32, "3000000000"));
        assertTrue(Literal.fits(Literal.Kind.INT64, "3000000000"));
    }

    @Test
    void rejectsTextThatIsNotADecimal() {
        assertFalse(Literal.fits(Literal.Kind.DECIMAL, "1.2.3"));
    }

    @Test
    void anUnformattedIntegerAcceptsAnyWholeNumberButNoFraction() {
        assertTrue(Literal.fits(Literal.Kind.UNFORMATTED_INTEGER, "5000000000"));
        assertFalse(Literal.fits(Literal.Kind.UNFORMATTED_INTEGER, "1.5"));
    }

    @Test
    void equalKindAndValueAreEqual() {
        assertEquals(Literal.of(Literal.Kind.INT32, "4"), Literal.of(Literal.Kind.INT32, "4"));
    }
}
