package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class RetrySwitchTest {

    @Test
    void retriesAreOffOnlyWhenTheDocumentDisablesThem() {
        assertTrue(RetrySwitch.isOff(Map.of("x-fern-retries", Map.of("disabled", true))));
    }

    @Test
    void anythingElseKeepsTheRetries() {
        assertFalse(RetrySwitch.isOff(null));
        assertFalse(RetrySwitch.isOff(Map.of()));
        assertFalse(RetrySwitch.isOff(Map.of("x-fern-retries", Map.of("disabled", false))));
        assertFalse(RetrySwitch.isOff(Map.of("x-fern-retries", Map.of("disabled", "true"))));
        assertFalse(RetrySwitch.isOff(Map.of("x-fern-retries", true)));
    }
}
