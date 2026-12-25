package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

@SuppressWarnings("NullAway")
class RustConstraintViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenModel model = new CodegenModel();
    private final RustConstraintView view = new RustConstraintView(model, new java.util.LinkedHashMap<>());

    @Test
    void theModelIsATupleOrNamed() {
        model.classname = "Pet";
        assertEquals("Pet", view.constraintModel());
        assertEquals(YES, view.named());
        assertEquals(NO, view.when().getOrDefault("tupleModel", java.util.List.of()));
        model.vendorExtensions.put("isTuple", true);
        assertEquals(YES, view.when().getOrDefault("tupleModel", java.util.List.of()));
        assertEquals(NO, view.named());
    }

    @Test
    void aPropertyIsCheckedNestedOrBoth() {
        model.vendorExtensions.put("constraintProps", List.of(
                Map.of("name", "tags", "vendorExtensions", Map.of("wireLiteral", "Tags"), "hasChecks", true,
                        "checks", List.of(Map.of("checkKind", "MinItems", "checkLimit", "1.0", "message", "a")),
                        "hasNestedModel", false, "hasNestedItemsModel", true),
                Map.of("name", "owner", "vendorExtensions", Map.of("wireLiteral", "Owner"), "hasNestedModel", true),
                Map.of("name", "plain")));
        final List<Map<String, Object>> properties = view.properties();
        assertEquals(
                List.of("check(&self.tags, &join(path, \"Tags\"), CHECKS_0)?;", "self.tags.validate(&join(path, \"Tags\"))?;"),
                properties.get(0).get("validationLines"));
        assertEquals(
                List.of("self.owner.validate(&join(path, \"Owner\"))?;"), properties.get(1).get("validationLines"));
        assertEquals(List.of(), properties.get(2).get("validationLines"));
    }

    @Test
    void propertiesWithTheSameChecksShareOneTable() {
        final Map<String, Object> same = Map.of(
                "hasChecks", true, "checks", List.of(Map.of("checkKind", "MinLength", "checkLimit", "1.0", "message", "a")));
        final Map<String, Object> other = Map.of(
                "hasChecks", true, "checks", List.of(Map.of("checkKind", "MaxLength", "checkLimit", "9.0", "message", "b")));
        model.vendorExtensions.put("constraintProps", List.of(same, other, same));
        final List<Map<String, Object>> rows = view.properties();
        assertEquals(rows.get(0).get("tableId"), rows.get(2).get("tableId"));
        assertEquals(false, rows.get(0).get("tableId").equals(rows.get(1).get("tableId")));
    }

    @Test
    void theTextsOfACheckAreEscaped() {
        model.vendorExtensions.put("constraintProps", List.of(Map.of(
                "checks", List.of(Map.of("checkPattern", "a\\d", "message", "say \"a\"")))));
        final Map<?, ?> check = (Map<?, ?>) ((List<?>) view.properties().get(0).get("checks")).get(0);
        assertEquals("a\\\\d", check.get("patternInString"));
        assertEquals("say \\\"a\\\"", check.get("ruleInString"));
    }
}
