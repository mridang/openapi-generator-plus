package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CSharpFileHeaderTest {

    private final Map<String, Object> properties = new HashMap<>();
    private final CSharpFileHeader header = new CSharpFileHeader(properties, text -> "[" + text + "]");

    @Test
    void nothingIsPrintedWithoutMetadata() {
        assertTrue(header.appNameLines().isEmpty());
        assertTrue(header.descriptionLines().isEmpty());
        assertTrue(header.versionTexts().isEmpty());
    }

    @Test
    void theLinesFollowTheMetadataAddedLater() {
        properties.put("appName", "Shelf");
        properties.put("appDescriptionProse", "Books");
        assertEquals(List.of(true), header.appNameLines());
        assertEquals(List.of(true), header.descriptionLines());
    }

    @Test
    void theVersionIsCommentText() {
        properties.put("version", "1.2.3");
        assertEquals(List.of("[1.2.3]"), header.versionTexts());
    }
}
