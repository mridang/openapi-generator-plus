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
    void equalKindAndValueAreEqual() {
        assertEquals(Literal.of(Literal.Kind.INT32, "4"), Literal.of(Literal.Kind.INT32, "4"));
    }
    @Test
    void aListHoldsItsItemsAndAMapHoldsItsValuesByKeyInOrder() {
        Literal list = Literal.list(java.util.Arrays.asList(Literal.of(Literal.Kind.STRING, "a")));
        java.util.Map<String, Literal> entries = new java.util.LinkedHashMap<>();
        entries.put("z", Literal.of(Literal.Kind.INT32, "1"));
        entries.put("a", Literal.of(Literal.Kind.INT32, "2"));
        Literal map = Literal.map(entries);
        assertEquals("a", list.items().get(0).value());
        assertEquals(java.util.Arrays.asList("z", "a"), new java.util.ArrayList<>(map.entries().keySet()));
    }

    @Test
    void aUnionHoldsTheVariantThatTookTheDefault() {
        Literal union = Literal.union(1, Literal.of(Literal.Kind.INT64, "7"));
        assertEquals(1, union.branch());
        assertEquals("7", union.items().get(0).value());
        assertEquals(Literal.Kind.UNION, union.kind());
    }

    @Test
    void literalsOfTheSameShapeAreEqualAndOfAnotherShapeAreNot() {
        Literal a = Literal.list(java.util.Arrays.asList(Literal.of(Literal.Kind.STRING, "a")));
        assertEquals(a, Literal.list(java.util.Arrays.asList(Literal.of(Literal.Kind.STRING, "a"))));
        assertFalse(a.equals(Literal.list(java.util.Arrays.asList(Literal.of(Literal.Kind.STRING, "b")))));
    }
}
