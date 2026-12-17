package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.samskivert.mustache.Mustache;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class DecidedViewsTest {

    private final Map<String, Object> entry = new HashMap<>();

    private String render(String template) {
        return Mustache.compiler().defaultValue("").compile(template).execute(entry);
    }

    @Test
    void aServerAnswersForItsEntry() {
        DecidedViews.server(entry);
        entry.put("serverDescription", "Production");
        assertEquals(
                "Production",
                render("{{#decidedServer.serverText}}{{serverDescription}}{{/decidedServer.serverText}}"));
        assertEquals("", render("{{#decidedServer.serverTemplated}}yes{{/decidedServer.serverTemplated}}"));
    }

    @Test
    void aVariableAnswersForItsEntry() {
        DecidedViews.variable(entry);
        assertFalse(render("{{#decidedVariable.variableText}}yes{{/decidedVariable.variableText}}").contains("yes"));
    }

    @Test
    void theImportsOfAModelAreReadFromItsExtensions() {
        DecidedViews.imports(entry);
        DecidedViews.Imports imports = (DecidedViews.Imports) Objects.requireNonNull(entry.get("decidedImports"));
        assertNull(imports.importsModels());
        entry.put("hasModelImportLines", true);
        entry.put("modelImportLines", List.of("use crate::Pet;"));
        assertEquals(true, imports.importsModels());
        assertEquals(List.of("use crate::Pet;"), imports.importsModelLines());
    }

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
        assertEquals("p:x-audience", doc.docName());
        assertEquals("b:{}", doc.docValue());
    }

    @Test
    void anAbsentTextIsSpelledAsEmpty() {
        entry.put("value", "{}");
        DecidedViews.docs(entry, text -> "p:" + text, text -> "b:" + text);
        assertEquals("p:", ((DecidedViews.Doc) Objects.requireNonNull(entry.get("decidedDoc"))).docSummary());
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
