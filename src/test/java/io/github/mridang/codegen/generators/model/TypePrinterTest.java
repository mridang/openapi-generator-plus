package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import io.github.mridang.codegen.generators.swift.SwiftModelDescriptor;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TypePrinterTest {

    private static final TypeNode PLAIN_NUMBER = TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL,
            TypeNode.Origin.UNFORMATTED_NUMBER, TypeNode.Wire.JSON_NUMBER);

    private static final TypeNode DECIMAL = TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER);

    private static String text(ModelDescriptor descriptor, TypeNode type) {
        return new TypePrinter(Map.of(), descriptor).text(type);
    }

    @Test
    void aNumberWithNoFormatPrintsTheNumberTypeOfTheLanguage() {
        assertEquals("float64", text(GoModelDescriptor.DESCRIPTOR, PLAIN_NUMBER));
        assertEquals("f64", text(RustModelDescriptor.DESCRIPTOR, PLAIN_NUMBER));
        assertEquals("Double", text(SwiftModelDescriptor.DESCRIPTOR, PLAIN_NUMBER));
        assertEquals("BigDecimal", text(JavaModelDescriptor.DESCRIPTOR, PLAIN_NUMBER));
    }

    @Test
    void aDeclaredDecimalKeepsTheDecimalType() {
        assertEquals("decimal.Decimal", text(GoModelDescriptor.DESCRIPTOR, DECIMAL));
        assertEquals("rust_decimal::Decimal", text(RustModelDescriptor.DESCRIPTOR, DECIMAL));
        assertEquals("ExactDecimal", text(SwiftModelDescriptor.DESCRIPTOR, DECIMAL));
    }

    @Test
    void aListOfPlainNumbersPrintsTheNumberTypeInside() {
        assertEquals("[]float64", text(GoModelDescriptor.DESCRIPTOR, new TypeNode.ListOf(PLAIN_NUMBER, false)));
    }

    @Test
    void aPlainNumberVariantIsNamedAfterTheTypeItHolds() {
        ModelDescriptor go = GoModelDescriptor.DESCRIPTOR;
        assertEquals("Float64", go.variantBaseName(text(go, PLAIN_NUMBER)));
        ModelDescriptor swift = SwiftModelDescriptor.DESCRIPTOR;
        assertEquals("Double", swift.variantBaseName(text(swift, PLAIN_NUMBER)));
    }
}
