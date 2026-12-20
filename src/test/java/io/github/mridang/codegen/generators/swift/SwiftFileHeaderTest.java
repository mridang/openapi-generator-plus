package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftFileHeaderTest {

    private final Map<String, Object> properties = new HashMap<>();
    private final SwiftFileHeader header = new SwiftFileHeader(properties, text -> "<" + text + ">");

    @Test
    void theTitleLineIsPrintedOnlyWithATitle() {
        assertEquals(List.of(), header.when().getOrDefault("appNamesFlag", java.util.List.of()));
        properties.put("appName", "");
        assertEquals(List.of(), header.when().getOrDefault("appNamesFlag", java.util.List.of()));
        properties.put("appName", "Pets");
        assertEquals(1, header.when().getOrDefault("appNamesFlag", java.util.List.of()).size());
    }

    @Test
    void theDescriptionLineIsPrintedOnlyWithADescription() {
        assertEquals(List.of(), header.descriptions());
        properties.put("appDescriptionProse", "All pets");
        assertEquals(1, header.descriptions().size());
    }

    @Test
    void theVersionIsWrittenAsCommentText() {
        assertEquals("", header.version());
        properties.put("version", "1.2.3");
        assertEquals("<1.2.3>", header.version());
    }
}
