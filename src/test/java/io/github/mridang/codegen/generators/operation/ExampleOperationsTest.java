package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class ExampleOperationsTest {

    private static CodegenOperation operation(boolean marked) {
        CodegenOperation op = new CodegenOperation();
        op.vendorExtensions.put("op", Map.of("streamsSse", marked));
        return op;
    }

    private static Map<String, Object> group(CodegenOperation... operations) {
        return Map.of("operation", List.of(operations));
    }

    private static Map<String, Object> data(List<Map<String, Object>> groups) {
        List<Map<String, Object>> apis = new java.util.ArrayList<>();
        for (Map<String, Object> operations : groups) {
            apis.add(Map.of("operations", operations));
        }
        Map<String, Object> data = new HashMap<>();
        data.put("apiInfo", Map.of("apis", apis));
        return data;
    }

    @Test
    void theFirstMarkedOperationIsHandedOverWithItsGroup() {
        CodegenOperation first = operation(true);
        Map<String, Object> second = group(operation(false), first);
        Map<String, Object> data = data(List.of(group(operation(false)), second, group(operation(true))));
        assertSame(first, ExampleOperations.put(data, "streamsSse", "sseStream"));
        assertEquals(true, data.get("hasSseStreamOperation"));
        assertSame(first, data.get("sseStreamOperation"));
        assertSame(second, data.get("sseStreamGroup"));
    }

    @Test
    void onlyTheFlagIsAddedWhenNoOperationIsMarked() {
        Map<String, Object> data = data(List.of(group(operation(false), new CodegenOperation())));
        assertNull(ExampleOperations.put(data, "streamsSse", "sseStream"));
        assertEquals(false, data.get("hasSseStreamOperation"));
        assertFalse(data.containsKey("sseStreamOperation"));
    }

    @Test
    void dataWithoutApisHasNoExample() {
        Map<String, Object> data = new HashMap<>();
        assertNull(ExampleOperations.put(data, "hasPagesMethod", "paged"));
        assertEquals(false, data.get("hasPagedOperation"));
    }
}
