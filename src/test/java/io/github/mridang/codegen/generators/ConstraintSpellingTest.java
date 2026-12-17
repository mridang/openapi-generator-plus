package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class ConstraintSpellingTest {

    private final Map<String, Object> check = new HashMap<>();
    private final Map<String, Object> property = new HashMap<>();
    private final CodegenModel model = new CodegenModel();

    private void spell() {
        check.put("limit", "5");
        check.put("pattern", "a+");
        property.put("name", "tag");
        property.put("checks", List.of(check));
        property.put("nestedModel", "Owner");
        model.classname = "Pet";
        model.vendorExtensions.put("constraintProps", List.of(property));
        new ConstraintSpelling(name -> "fn_" + name, (owner, name) -> owner + "." + name,
                text -> text + "L", text -> "/" + text + "/").spell(model);
    }

    @Test
    void theLanguageSpellsTheLimitAndThePattern() {
        spell();
        assertEquals("5L", check.get("limitLiteral"));
        assertEquals("/a+/", check.get("patternText"));
        assertEquals("Pet.tag", check.get("patternName"));
    }

    @Test
    void aBoundADoubleHoldsIsComparedAsWritten() {
        spell();
        assertEquals("5", check.get("comparableLimit"));
    }

    @Test
    void aBoundBeyondADoubleIsComparedAsADouble() {
        check.put("limitBeyondDouble", true);
        check.put("limitDouble", "9.0E18");
        spell();
        assertEquals("9.0E18", check.get("comparableLimit"));
    }

    @Test
    void theModelAndItsNestedModelAreNamedByTheLanguage() {
        spell();
        assertEquals("fn_Pet", model.vendorExtensions.get("validatorName"));
        assertEquals("fn_Owner", property.get("nestedValidatorName"));
    }
}
