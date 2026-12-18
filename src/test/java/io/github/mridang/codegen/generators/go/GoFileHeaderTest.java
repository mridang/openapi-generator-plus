package io.github.mridang.codegen.generators.go;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GoFileHeaderTest {

    private final Map<String, Object> data = new HashMap<>();
    private final GoFileHeader header = new GoFileHeader(data, t -> "head:" + t, t -> "doc:" + t);

    @Test
    void printsNothingForWhatTheDocumentLeavesOut() {
        data.put("appName", "");
        assertEquals(List.of(), header.appNameComments());
        assertEquals(List.of(), header.descriptionComments());
        assertEquals(List.of(), header.versionComments());
    }

    @Test
    void spellsTheNameAndDescriptionAsHeaderComments() {
        data.put("appName", "Pets");
        data.put("appDescriptionProse", "All pets");
        assertEquals(List.of("head:Pets"), header.appNameComments());
        assertEquals(List.of("head:All pets"), header.descriptionComments());
    }

    @Test
    void spellsTheVersionAsADocComment() {
        data.put("version", "1.2.3");
        assertEquals(List.of("doc:1.2.3"), header.versionComments());
    }
}
