package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class DecidedConstraintsTest {

    private final Map<String, Object> check = new HashMap<>();
    private final Map<String, Object> property = new HashMap<>();
    private final CodegenModel model = new CodegenModel();

    private DecidedConstraints.Check decide(String keyword, boolean decimal) {
        check.put("keyword", keyword);
        check.put("limit", "5");
        check.put("pattern", "a+");
        property.put("name", "tag");
        property.put("decimalNumber", decimal);
        property.put("checks", List.of(check));
        property.put("nestedModel", "Owner");
        property.put("hasNestedModel", true);
        model.classname = "Pet";
        model.vendorExtensions.put("constraintProps", List.of(property));
        DecidedConstraints.attach(model, new DecidedConstraints.Spelling(
                name -> "fn_" + name, (owner, name) -> owner + "." + name, text -> text + "L", text -> "/" + text + "/"));
        return (DecidedConstraints.Check) Objects.requireNonNull(check.get("decided"));
    }

    @Test
    void aCheckAnswersForItsKeywordOnly() {
        DecidedConstraints.Check decided = decide("minimum", false);
        assertTrue(decided.checkMinimum());
        assertFalse(decided.checkMaximum());
        assertFalse(decided.checkPattern());
    }

    @Test
    void theLanguageSpellsTheLimitAndThePattern() {
        DecidedConstraints.Check decided = decide("pattern", false);
        assertEquals("5L", decided.checkLimitLiteral());
        assertEquals("/a+/", decided.checkPatternText());
        assertEquals("Pet.tag", decided.checkPatternName());
    }

    @Test
    void aCheckKnowsWhetherItsPropertyIsDecimal() {
        assertTrue(decide("maximum", true).checkDecimal());
    }

    @Test
    void aBoundBeyondADoubleIsComparedAsADouble() {
        check.put("limitBeyondDouble", true);
        check.put("limitDouble", "9.0E18");
        assertEquals("9.0E18", decide("maximum", false).checkComparableLimit());
    }

    @Test
    void theModelAndItsNestedModelAreNamedByTheLanguage() {
        decide("maxItems", false);
        DecidedConstraints.Model owner =
                (DecidedConstraints.Model) Objects.requireNonNull(model.vendorExtensions.get("decidedChecks"));
        DecidedConstraints.Property decided =
                (DecidedConstraints.Property) Objects.requireNonNull(property.get("decided"));
        assertEquals("fn_Pet", owner.validatorName());
        assertEquals("fn_Owner", decided.nestedValidatorName());
        assertTrue(decided.propertyHoldsModel());
        assertFalse(decided.propertyHoldsModels());
    }
}
