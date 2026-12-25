package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ShapeCodecTest {

    private final Shape number = Shape.scalar(
            TypeNode.Scalar.of(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER), "int", false);
    private final Shape when = Shape.scalar(
            TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING), "Date", true);

    private final ShapeCodec codec = ShapeCodec.declare()
            .rule("decode", "list", "list(%{item:decode})%{unique? unique}")
            .rule("decode", "map", "map(%{item:decode})")
            .rule("decode", "int32", "int")
            .rule("decode", "date", "date%{nullable??}%{!nullable?!}")
            .rule("guarded", "date,!nullable", "never")
            .rule("guarded", "date,nullable", "[%{self:decode}]")
            .rule("wire", "enumeration,!rawDouble", "%{type}(e as %{raw})")
            .rule("wire", "enumeration,rawDouble", "%{type}((e as num).toDouble())")
            .rule("field", "", "%{name}=json['%{wire}'] as %{type}");

    private String decode(Shape shape) {
        return codec.render("decode", shape, "", "");
    }

    @Test
    void aScalarTakesTheRuleOfItsKind() {
        assertEquals("int", decode(number));
    }

    @Test
    void aListDescendsIntoItsItem() {
        assertEquals("list(int)", decode(Shape.list(number, false, "List<int>", false)));
    }

    @Test
    void aMapDescendsIntoItsValue() {
        assertEquals("map(list(int))",
                decode(Shape.map(Shape.list(number, false, "List<int>", false), false, "Map", false)));
    }

    @Test
    void aConditionalTextIsWrittenWhenItsFlagHolds() {
        assertEquals("list(int) unique", decode(Shape.list(number, true, "Set<int>", false)));
    }

    @Test
    void aNegatedConditionalTextIsWrittenWhenItsFlagDoesNot() {
        assertEquals("date?", decode(when));
    }

    @Test
    void anEnumBackedByADoubleReadsAnyNumberToken() {
        Shape weight = Shape.reference(Shape.Kind.ENUM, "Weight", false, false, java.util.List.of()).backedBy("double");
        Shape code = Shape.reference(Shape.Kind.ENUM, "Code", false, false, java.util.List.of()).backedBy("String");
        assertEquals("Weight((e as num).toDouble())", codec.render("wire", weight, "", ""));
        assertEquals("Code(e as String)", codec.render("wire", code, "", ""));
    }

    @Test
    void everyTermOfAConditionMustHold() {
        assertEquals("[date?]", codec.render("guarded", when, "", ""));
    }

    @Test
    void theFieldSuppliesItsNameAndWireLiteral() {
        assertEquals("tag=json['the_tag'] as int", codec.render("field", number, "tag", "the_tag"));
    }

    @Test
    void anUndeclaredSetIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> codec.render("missing", number, "", ""));
    }

    @Test
    void anUnknownFlagIsRefused() {
        ShapeCodec broken = ShapeCodec.declare().rule("decode", "purple", "x");
        assertThrows(IllegalArgumentException.class, () -> broken.render("decode", number, "", ""));
    }

    @Test
    void anUnknownPlaceholderIsRefused() {
        ShapeCodec broken = ShapeCodec.declare().rule("decode", "", "%{purple}");
        assertThrows(IllegalArgumentException.class, () -> broken.render("decode", number, "", ""));
    }

    @Test
    void theFunctionsOfATupleStartWithItsTypeInLowerCamelCase() {
        assertEquals("geoPoint", ShapeCodec.functionStem("GeoPoint"));
    }
}
