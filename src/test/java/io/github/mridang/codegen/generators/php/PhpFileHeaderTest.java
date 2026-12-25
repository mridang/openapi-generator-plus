package io.github.mridang.codegen.generators.php;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PhpFileHeaderTest {

    private final Map<String, Object> data = new HashMap<>();
    private final PhpFileHeader header = new PhpFileHeader(data, text -> "doc:" + text);

    @Test
    void printsNothingForWhatTheDocumentLeavesOut() {
        data.put("appName", "");
        assertEquals(List.of(), header.appNameComments());
        assertEquals(List.of(), header.descriptionComments());
        assertEquals(List.of(), header.versionComments());
    }

    @Test
    void spellsTheNameAndVersionAsDocComments() {
        data.put("appName", "Pets");
        data.put("version", "1.2.3");
        assertEquals(List.of("doc:Pets"), header.appNameComments());
        assertEquals(List.of("doc:1.2.3"), header.versionComments());
    }

    @Test
    void unescapesTheDescriptionBeforeItIsSpelled() {
        data.put("appDescriptionProse", "All \\\"pets\\\"");
        assertEquals(List.of("doc:All \"pets\""), header.descriptionComments());
    }
}
