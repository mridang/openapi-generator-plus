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
        assertEquals(List.of(), info.appNames());
        properties.put("appName", "Things");
        assertEquals(List.of(true), info.appNames());
    }

    @Test
    void theDescriptionLineIsPrintedOnlyForADescribedDocument() {
        assertEquals(List.of(), info.descriptions());
        properties.put("appDescriptionProse", "About things");
        assertEquals(List.of(true), info.descriptions());
    }

    @Test
    void theVersionIsEscapedAndEmptyWhenMissing() {
        assertEquals("", info.version());
        properties.put("version", "1.2");
        assertEquals("<1.2>", info.version());
    }
}
