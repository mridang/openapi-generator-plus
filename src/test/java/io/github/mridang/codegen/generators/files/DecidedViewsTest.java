package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class DecidedViewsTest {

    private final Map<String, Object> entry = new HashMap<>();

    @Test
    void documentationTextIsSpelledAsProseAndValuesAsBlocks() {
        Map<String, Object> example = new HashMap<>();
        example.put("heading", "Response");
        example.put("summary", "Small");
        example.put("description", "A small one");
        example.put("name", "x-audience");
        example.put("value", "{}");
        entry.put("examples", new ArrayList<>(List.of(example)));

        DecidedViews.docs(entry, text -> "p:" + text, text -> "b:" + text);

        DecidedViews.Doc doc = (DecidedViews.Doc) Objects.requireNonNull(example.get("decidedDoc"));
        assertEquals("p:Response", doc.docHeading());
        assertEquals("p:Small", doc.docSummary());
        assertEquals("p:A small one", doc.docDescription());
        assertEquals(List.of("p:A small one"), doc.docDescriptions());
        assertEquals("p:x-audience", doc.docName());
        assertEquals("b:{}", doc.docValue());
    }

    @Test
    void anAbsentTextIsSpelledAsEmpty() {
        entry.put("value", "{}");
        DecidedViews.docs(entry, text -> "p:" + text, text -> "b:" + text);
        DecidedViews.Doc doc = (DecidedViews.Doc) Objects.requireNonNull(entry.get("decidedDoc"));
        assertEquals("p:", doc.docSummary());
        assertEquals(List.of(), doc.docDescriptions());
    }

    @Test
    void anEntryThatCannotBeExtendedIsLeftAlone() {
        Map<String, Object> fixed = Map.of("value", "{}");
        DecidedViews.docs(fixed, text -> text, text -> text);
        assertFalse(fixed.containsKey("decidedDoc"));
    }

    @Test
    void anEntryWithoutDocumentationTextGetsNoView() {
        entry.put("name", "limit");
        DecidedViews.docs(entry, text -> text, text -> text);
        assertFalse(entry.containsKey("decidedDoc"));
    }
}
