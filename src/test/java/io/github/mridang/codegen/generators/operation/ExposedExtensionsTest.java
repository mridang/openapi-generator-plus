package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.swagger.v3.oas.models.Operation;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExposedExtensionsTest {

    @Test
    void onlyTheListedExtensionsAreExposedInTheOptionsOrder() {
        Operation operation = new Operation();
        operation.addExtension("x-a", "1");
        operation.addExtension("x-b", List.of(2));
        operation.addExtension("x-hidden", "no");
        assertEquals(
                List.of(Map.of("name", "x-b", "value", "[2]"), Map.of("name", "x-a", "value", "1")),
                ExposedExtensions.of(operation, "x-b, x-a, nope"));
    }

    @Test
    void nothingIsExposedWithoutTheOption() {
        Operation operation = new Operation();
        operation.addExtension("x-a", "1");
        assertEquals(List.of(), ExposedExtensions.of(operation, null));
    }
}
