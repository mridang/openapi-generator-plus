package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class SwiftOperationViewTest {

    private final CodegenOperation operation = new CodegenOperation();
    private final Map<String, Object> decorators = new HashMap<>();
    private final SwiftOperationView view;

    SwiftOperationViewTest() {
        operation.vendorExtensions.put("op", decorators);
        view = new SwiftOperationView(operation);
    }

    @Test
    void aValueIsTruthyWhenATemplateSectionWouldOpenOnIt() {
        assertFalse(SwiftOperationView.truthy(null));
        assertFalse(SwiftOperationView.truthy(false));
        assertFalse(SwiftOperationView.truthy(""));
        assertFalse(SwiftOperationView.truthy(List.of()));
        assertTrue(SwiftOperationView.truthy(true));
        assertTrue(SwiftOperationView.truthy("x"));
        assertTrue(SwiftOperationView.truthy(List.of(1)));
    }

    @Test
    void aDeprecatedOperationHasOneDeprecation() {
        assertEquals(0, view.deprecations().size());
        operation.isDeprecated = true;
        assertEquals(1, view.deprecations().size());
    }

    @Test
    void anOperationIsEitherAStreamOrACall() {
        assertEquals(0, view.streams().size());
        assertEquals(1, view.calls().size());
        decorators.put("streamOnly", true);
        assertEquals(1, view.streams().size());
        assertEquals(0, view.calls().size());
    }

    @Test
    void thePagedMethodIsOneItemOnlyWhenThereIsOne() {
        assertEquals(0, view.pages().size());
        decorators.put("hasPagesMethod", true);
        assertEquals(1, view.pages().size());
    }

    @Test
    void theContentTypeChoiceIsOneItemOnlyWhenTheCallerChooses() {
        assertEquals(0, view.contentTypeChoices().size());
        decorators.put("hasMultipleConsumes", true);
        assertEquals(1, view.contentTypeChoices().size());
    }

    @Test
    void theErrorHeadingIsOneItemOnlyWithErrorResponses() {
        assertEquals(0, view.errorResponseHeadings().size());
        decorators.put("hasErrorResponses", true);
        assertEquals(1, view.errorResponseHeadings().size());
    }

    @Test
    void theReturnTypeIsABlockThatIsEmptyForNoReturn() {
        assertEquals(List.of(), view.returns());
        operation.returnType = "";
        assertEquals(List.of(), view.returns());
        operation.returnType = "Pet";
        assertEquals(List.of("Pet"), view.returns());
    }

    @Test
    void everyRequiredArgumentButTheLastIsFollowedByAComma() {
        decorators.put("signatureArgsRequired", List.of(Map.of("paramName", "a"), Map.of("paramName", "b")));
        List<SwiftOperationView.Item> items = view.requiredSignature();
        assertEquals("a", items.get(0).get("paramName"));
        assertEquals(", ", items.get(0).get("separator"));
        assertEquals("", items.get(1).get("separator"));
    }
}
