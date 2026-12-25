package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Covers the documents {@link RoundTripSamples} builds from the shared sample values (D220, D1132). */
class RoundTripSamplesTest {

    private static Map<String, Object> property(final String name, final boolean required, final Map<String, Object> schema) {
        return Map.of("name", name, "required", required, "schema", schema);
    }

    private static List<String> documents(final Map<String, Object> schema) {
        return Objects.requireNonNull(RoundTripSamples.of(Map.of("Model", schema)).get("Model"));
    }

    private static List<JsonNode> parsed(final Map<String, Object> schema) throws Exception {
        final List<JsonNode> nodes = new ArrayList<>();
        for (final String text : documents(schema)) {
            nodes.add(new ObjectMapper().readTree(text));
        }
        return nodes;
    }

    @Test
    @DisplayName("the documents of a model use every sample value of its properties")
    void theDocumentsOfAModelUseEverySampleValue() throws Exception {
        final Map<String, Object> text = Map.of("t", "str");
        final Map<String, Object> model =
                Map.of("t", "object", "props", List.of(property("note", true, text)));
        final List<String> used =
                parsed(model).stream().map(node -> node.get("note").asText()).distinct().collect(Collectors.toList());
        assertEquals(RoundTripSamples.strings(text), used);
        assertTrue(used.contains(""));
        assertTrue(used.stream().anyMatch(value -> value.codePoints().anyMatch(point -> point > 0xFFFF)));
    }

    @Test
    @DisplayName("one document leaves out what is optional and one writes every null")
    void oneDocumentIsTheSmallestAndOneHoldsTheNulls() {
        final Map<String, Object> model = Map.of("t", "object", "props", List.of(
                property("id", true, Map.of("t", "bool")),
                property("note", false, Map.of("t", "str", "nullable", true))));
        final List<String> documents = documents(model);
        assertAll(
                () -> assertTrue(documents.stream().anyMatch(text -> !text.contains("note")), documents.toString()),
                () -> assertTrue(documents.stream().anyMatch(text -> text.contains("\"note\":null")), documents.toString()));
    }

    @Test
    @DisplayName("a list is empty in the smallest document and a unique one holds no value twice")
    void aListIsEmptyInTheSmallestDocument() {
        final Map<String, Object> model = Map.of("t", "array", "items", Map.of("t", "bool"), "unique", true,
                "minItems", 0, "maxItems", 3);
        assertEquals(List.of("[true,false]", "[]"), documents(model));
    }

    @Test
    @DisplayName("a number stays within its bounds, on its step, and is whole only when it is an integer")
    void aNumberMeetsItsBounds() {
        assertAll(
                () -> assertEquals(List.of("7", "1", "10"),
                        RoundTripSamples.numbers(Map.of("t", "int", "min", 1, "max", 10))),
                () -> assertEquals(List.of("0", "5", "10"),
                        RoundTripSamples.numbers(Map.of("t", "int", "min", 0, "max", 10, "mult", 5)).stream().sorted(
                                java.util.Comparator.comparingInt(Integer::parseInt)).toList()),
                () -> assertEquals(List.of("0.25", "0.75"),
                        RoundTripSamples.numbers(Map.of("t", "num", "min", "0.25", "max", "0.75"))),
                () -> assertEquals(List.of("1.5", "1.25", "1.75"),
                        RoundTripSamples.numbers(Map.of("t", "num", "min", "1", "max", "2"))),
                () -> assertEquals(List.of("0.1"), RoundTripSamples.numbers(Map.of("t", "num", "only", "0.1"))));
    }

    @Test
    @DisplayName("a text has a length its schema allows")
    void aTextHasALengthItsSchemaAllows() {
        final List<String> bounded = RoundTripSamples.strings(Map.of("t", "str", "minLen", 2, "maxLen", 5));
        assertAll(
                () -> assertFalse(bounded.isEmpty()),
                () -> assertTrue(bounded.stream().allMatch(text -> text.length() >= 2 && text.length() <= 5)),
                () -> assertEquals(List.of("loremaaaaaaaaaaaaaaaaaaaaaaaaa"),
                        RoundTripSamples.strings(Map.of("t", "str", "minLen", 30))),
                () -> assertEquals(List.of("x1"),
                        RoundTripSamples.strings(Map.of("t", "str", "choices", List.of("x1")))));
    }

    @Test
    @DisplayName("a value that needs another of its kind stops at a variant that does not")
    void aCycleOfVariantsEnds() {
        final Map<String, Object> schemas = Map.of(
                "Filter", Map.of("t", "union", "variants",
                        List.of(Map.of("t", "ref", "name", "Not"), Map.of("t", "bool"))),
                "Not", Map.of("t", "object", "props",
                        List.of(property("not", true, Map.of("t", "ref", "name", "Filter")))));
        assertTrue(Objects.requireNonNull(RoundTripSamples.of(schemas).get("Filter")).contains("{\"not\":true}"));
    }
}
