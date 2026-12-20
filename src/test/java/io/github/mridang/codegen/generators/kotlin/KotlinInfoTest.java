package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

class KotlinInfoTest {

    private final Map<String, Object> properties = new HashMap<>();
    private final KotlinInfo info = new KotlinInfo(properties, text -> "<" + text + ">");

    @Test
    void theNameLineIsPrintedOnlyForATitledDocument() {
        assertEquals(List.of(), info.when().getOrDefault("appName", List.of()));
        properties.put("appName", "Things");
        assertEquals(List.of(true), info.when().getOrDefault("appName", List.of()));
    }

    @Test
    void theDescriptionLineIsPrintedOnlyForADescribedDocument() {
        assertEquals(List.of(), info.descriptions());
        properties.put("appDescriptionProse", "About things");
        assertEquals(List.of(true), info.descriptions());
    }

    @Test
    void theConstraintModelsCarryTheirChecksWithEscapedMessages() {
        final org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.classname = "Pet";
        model.vendorExtensions.put("constraintProps", List.of(Map.of(
                "hasNestedModel", true,
                "checks", List.of(Map.of("message", "costs $1")))));
        properties.put("constraintModels", List.of(model));
        final Map<String, Object> row = info.constraintModels().get(0);
        assertEquals("Pet", row.get("classname"));
        final Map<?, ?> property = (Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(row.get("properties"))).get(0);
        assertEquals(List.of(true), property.get("nestedModels"));
        assertEquals(List.of(), property.get("nestedItems"));
        final Map<?, ?> check = (Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(property.get("checks"))).get(0);
        assertEquals("costs \\$1", check.get("messageLiteral"));
    }

    @Test
    void theVersionIsEscapedAndEmptyWhenMissing() {
        assertEquals("", info.version());
        properties.put("version", "1.2");
        assertEquals("<1.2>", info.version());
    }

    @Test
    void theHeapGrowsWithTheNumberOfModelsAndNeverFallsBelowTheLeast() {
        assertEquals(4, info.heapGigabytes());
        properties.put("modelCount", 3300);
        assertEquals(5, info.heapGigabytes());
        properties.put("modelCount", 10273);
        assertEquals(13, info.heapGigabytes());
    }
}
