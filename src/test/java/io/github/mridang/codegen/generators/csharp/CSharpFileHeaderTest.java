package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
        assertFalse(header.appNameLines());
        assertFalse(header.descriptionLines());
        assertTrue(header.versionTexts().isEmpty());
    }

    @Test
    void theLinesFollowTheMetadataAddedLater() {
        properties.put("appName", "Shelf");
        properties.put("appDescriptionProse", "Books");
        assertTrue(header.appNameLines());
        assertTrue(header.descriptionLines());
    }

    @Test
    void theVersionIsCommentText() {
        properties.put("version", "1.2.3");
        assertEquals(List.of("[1.2.3]"), header.versionTexts());
    }
}
