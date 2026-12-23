package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftFileHeaderTest {

    private final Map<String, Object> properties = new HashMap<>();
    private final SwiftFileHeader header = new SwiftFileHeader(
            properties, text -> "<" + text + ">", text -> "<" + text + ">");

    @Test
    void theTitleLineIsPrintedOnlyWithATitle() {
        assertEquals(List.of(), header.appNameLines());
        properties.put("appName", "");
        assertEquals(List.of(), header.appNameLines());
        properties.put("appName", "Pets");
        assertEquals(List.of("// <Pets>"), header.appNameLines());
    }

    @Test
    void theDescriptionLineIsPrintedOnlyWithADescription() {
        assertEquals(List.of(), header.descriptionLines());
        properties.put("appDescriptionProse", "All pets");
        assertEquals(List.of("// <All pets>"), header.descriptionLines());
    }

    @Test
    void theVersionIsWrittenAsCommentText() {
        assertEquals("", header.version());
        properties.put("version", "1.2.3");
        assertEquals("<1.2.3>", header.version());
    }
}
