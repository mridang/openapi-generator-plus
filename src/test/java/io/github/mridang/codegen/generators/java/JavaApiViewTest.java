package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JavaApiViewTest {

    private final DocText docText = new DocText(JavaModelDescriptor.DESCRIPTOR);

    @Test
    void aFileWithoutOperationsIsLeftAlone() {
        final Map<String, Object> file = new HashMap<>();
        JavaApiView.attach(file, docText);
        assertFalse(file.containsKey("javaApiClasses"));
    }

    @Test
    void theTagTextIsPreparedAsOptionalComments() {
        final Map<String, Object> operations = new HashMap<>();
        operations.put("tagSummary", "Pets");
        operations.put("tagExternalDocs", Map.of("url", "https://example.com", "description", "More"));
        final Map<String, Object> file = new HashMap<>(Map.of("operations", operations, "hasBodyReturn", true));
        JavaApiView.attach(file, docText);
        assertEquals(List.of(operations), file.get("javaApiClasses"));
        assertEquals(List.of(true), file.get("javaBodyReturns"));
        assertEquals(List.of("Pets"), operations.get("javaTagSummaries"));
        assertEquals(List.of(), operations.get("javaTagDescriptions"));
        assertEquals(List.of(), operations.get("javaTagParents"));
        assertEquals(List.of(Map.of("url", "https://example.com", "commentText", "More")),
                operations.get("javaTagExternalDocs"));
    }

    @Test
    void aVariantSaysWhetherItIsDescribedAndSeparatesItsVariables() {
        final Map<String, Object> first = new HashMap<>(Map.of("hasEnumValues", true, "enumValues",
                List.of(Map.of("name", "EU", "value", "eu"), Map.of("name", "US", "value", "us"))));
        final Map<String, Object> second = new HashMap<>();
        final Map<String, Object> variant =
                new HashMap<>(Map.of("serverVariables", new ArrayList<>(List.of(first, second))));
        JavaApiView.variant(variant, docText);
        assertEquals(List.of(), variant.get("describedVariants"));
        assertEquals(List.of(true), variant.get("undescribedVariants"));
        assertEquals("", first.get("javaLead"));
        assertEquals(", ", second.get("javaLead"));
        assertEquals(List.of(Map.of("constants", List.of(
                Map.of("name", "EU", "doc", "eu", "literal", "eu", "end", ","),
                Map.of("name", "US", "doc", "us", "literal", "us", "end", ";")))), first.get("javaEnums"));
        assertEquals(List.of(), second.get("javaEnums"));
    }
}
