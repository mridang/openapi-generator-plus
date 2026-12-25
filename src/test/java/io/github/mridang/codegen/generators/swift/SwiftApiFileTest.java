package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class SwiftApiFileTest {

    private final Map<String, Object> operations = new HashMap<>();
    private final SwiftApiFile file = new SwiftApiFile(operations, text -> "<" + text + ">", text -> "[" + text + "]");

    @Test
    void aTagWithoutDocumentationHasNoBlocks() {
        assertEquals(List.of(), file.tagSummaries());
        assertEquals(List.of(), file.tagDescriptions());
        assertEquals(List.of(), file.tagParents());
        assertEquals(List.of(), file.tagExternalDocs());
    }

    @Test
    void theTagTextIsWrittenAsCommentLines() {
        operations.put("tagSummary", "s");
        operations.put("tagDescription", "d");
        operations.put("tagParent", "p");
        operations.put("tagExternalDocs", Map.of("url", "u", "description", "e"));
        assertEquals(List.of("[s]"), file.tagSummaries());
        assertEquals(List.of("[d]"), file.tagDescriptions());
        assertEquals(List.of("[p]"), file.tagParents());
        assertEquals(List.of(Map.of("url", "u", "prose", "[e]")), file.tagExternalDocs());
    }

    @Test
    @SuppressWarnings("unchecked")
    void aServerVariantWithVariablesBuildsItsUrl() {
        operations.put("serverTypeDefs", List.of(Map.of("serverTypeName", "Srv", "variants", List.of(Map.of(
                "urlLiteral", "https://{a}.{b}",
                "serverVariables", List.of(Map.of("nameLiteral", "a", "hasEnumValues", true), Map.of("nameLiteral", "b")))))));
        final Map<String, Object> variant =
                variantOf();
        assertEquals(List.of(true), variant.get("templatedUrls"));
        assertEquals(List.of(), variant.get("fixedUrls"));
        assertEquals("https://{a}.{b}", variant.get("urlLiteral"));
        assertEquals("Server variant for Srv.", variant.get("docLine"));
        final List<Map<String, Object>> variables = (List<Map<String, Object>>) Objects.requireNonNull(variant.get("serverVariables"));
        assertEquals(List.of(true), variables.get(0).get("enums"));
        assertEquals("a", variables.get(0).get("nameLiteral"));
        assertEquals(", ", variables.get(0).get("separator"));
        assertEquals("", variables.get(1).get("separator"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDescribedVariantWithoutVariablesHasAFixedUrl() {
        operations.put("serverTypeDefs", List.of(Map.of("variants", List.of(Map.of(
                "urlLiteral", "/v1", "hasDescription", true, "description", "main")))));
        final Map<String, Object> variant =
                variantOf();
        assertEquals("<main>", variant.get("docLine"));
        assertEquals(List.of("return \"/v1\""), variant.get("fixedUrls"));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> variantOf() {
        return ((List<Map<String, Object>>) Objects.requireNonNull(file.serverTypes().get(0).get("variants"))).get(0);
    }
}
