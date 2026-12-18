package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class ConstraintSyntaxTest {

    private static Map<String, Object> check(String keyword, String key, Object value) {
        final Map<String, Object> check = new HashMap<>();
        check.put("keyword", keyword);
        check.put(key, value);
        return check;
    }

    @Test
    void theFirstRuleThatHoldsWritesTheKey() {
        final ConstraintSyntax syntax = ConstraintSyntax.declare()
                .rule("out", "minimum,+limitDouble", "f(%{limitDouble})")
                .rule("out", "minimum", "i(%{limit})")
                .rule("out", "", "%{Keyword}:%{keyword}");
        final Map<String, Object> number = check("minimum", "limitDouble", "3.0");
        syntax.write(number);
        assertEquals("f(3.0)", number.get("out"));
        final Map<String, Object> plain = check("minimum", "limit", "3");
        syntax.write(plain);
        assertEquals("i(3)", plain.get("out"));
        final Map<String, Object> other = check("maxItems", "limit", "3");
        syntax.write(other);
        assertEquals("MaxItems:maxItems", other.get("out"));
    }

    @Test
    void aTermCanBeNegated() {
        final ConstraintSyntax syntax = ConstraintSyntax.declare()
                .rule("out", "!pattern,!+integerLimit", "plain")
                .rule("out", "", "%{integerLimit}");
        final Map<String, Object> check = check("minLength", "integerLimit", "7");
        syntax.write(check);
        assertEquals("7", check.get("out"));
    }

    @Test
    void aPatternIsWrittenAsALiteralAndIsNotReadForPlaceholders() {
        final ConstraintSyntax syntax = ConstraintSyntax.declare()
                .literal(text -> "'" + text + "'")
                .rule("out", "", "m(%{literal}, %{pattern})");
        final Map<String, Object> check = check("pattern", "pattern", "a%{limit}");
        syntax.write(check);
        assertEquals("m('a%{limit}', a%{limit})", check.get("out"));
    }

    @Test
    void aKeyWithNoRuleThatHoldsIsRefused() {
        final ConstraintSyntax syntax = ConstraintSyntax.declare().rule("out", "minimum", "x");
        assertThrows(IllegalArgumentException.class, () -> syntax.write(check("maximum", "limit", "1")));
    }

    @Test
    void anUnknownPlaceholderIsRefused() {
        final ConstraintSyntax syntax = ConstraintSyntax.declare().rule("out", "", "%{nope}");
        assertThrows(IllegalArgumentException.class, () -> syntax.write(check("maximum", "limit", "1")));
    }

    @Test
    void namesAndLiteralsAreWrittenOnTheModelItsPropertiesAndItsChecks() {
        final Map<String, Object> check = check("pattern", "pattern", "a+");
        final Map<String, Object> property = new HashMap<>(Map.of(
                "name", "code", "nestedModel", "Inner", "nestedItemsModel", "Item",
                "checks", new ArrayList<>(List.of(check))));
        final CodegenModel model = new CodegenModel();
        model.classname = "Order";
        model.vendorExtensions.put("constraintProps", List.of(property));
        ConstraintSyntax.declare()
                .functionName(name -> "v" + name)
                .patternName((owner, name) -> owner + "_" + name)
                .patternText(text -> "/" + text + "/")
                .spell(List.of(model));
        assertEquals("vOrder", model.vendorExtensions.get("validatorName"));
        assertEquals("vInner", property.get("nestedValidatorName"));
        assertEquals("vItem", property.get("nestedItemsValidatorName"));
        assertEquals("Order_code", check.get("patternName"));
        assertEquals("/a+/", check.get("patternText"));
    }

    @Test
    void aBoundBeyondADoubleIsComparedAsItsFloatingLiteral() {
        final Map<String, Object> exact = check("maximum", "limit", "5");
        final Map<String, Object> beyond = check("maximum", "limit", "99999999999999999");
        beyond.put("limitDouble", "1.0E17");
        beyond.put("limitBeyondDouble", true);
        final CodegenModel model = new CodegenModel();
        model.classname = "Order";
        model.vendorExtensions.put("constraintProps",
                List.of(new HashMap<>(Map.of("name", "n", "checks", List.of(exact, beyond)))));
        ConstraintSyntax.declare().limitLiteral(text -> text + "_").spell(List.of(model));
        assertEquals("5", exact.get("comparableLimit"));
        assertEquals("5_", exact.get("limitLiteral"));
        assertEquals("1.0E17", beyond.get("comparableLimit"));
    }
}
