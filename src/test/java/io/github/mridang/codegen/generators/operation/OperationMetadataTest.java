package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Operation metadata")
class OperationMetadataTest {

    private static Operation operation() {
        final Operation operation = new Operation();
        operation.setTags(List.of("pets", "unsafe"));
        operation.setSummary("Deletes a pet");
        operation.setDeprecated(true);
        operation.addSecurityItem(new SecurityRequirement().addList("oauth", List.of("pets:write")));
        operation.addSecurityItem(new SecurityRequirement());
        final Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("level", "high");
        audit.put("count", 2);
        operation.addExtension("x-audit", audit);
        operation.addExtension("x-note", "a \"b\"");
        operation.addExtension("x-success-union", "Added");
        operation.addExtension("x-oas32-method", "Added");
        return operation;
    }

    @Test
    @DisplayName("documents tags, deprecation, security and extensions in that order")
    void documentsTheParts() {
        assertEquals(
                List.of(
                        "Tags: pets, unsafe",
                        "Deprecated: yes",
                        "Security: oauth (pets:write) or none",
                        "Extensions: x-note=\"a \\\"b\\\"\""),
                OperationMetadata.of(operation(), null).docLines(List.of("x-audit")));
    }

    @Test
    @DisplayName("documents nothing for an operation that has none of the parts")
    void documentsNothing() {
        assertTrue(OperationMetadata.of(new Operation(), null).docLines(List.of()).isEmpty());
    }

    @Test
    @DisplayName("takes the security of the document when the operation declares none")
    void inheritsSecurity() {
        final OpenAPI spec = new OpenAPI().addSecurityItem(new SecurityRequirement().addList("basic"));

        assertEquals(List.of("Security: basic"), OperationMetadata.of(new Operation(), spec).docLines(List.of()));
    }

    @Test
    @DisplayName("hands a template every value as a literal, without the extensions the generator added")
    @SuppressWarnings("unchecked")
    void buildsTheView() {
        final Map<String, Object> view = OperationMetadata.of(operation(), null)
                .view("deletePet", "delete", "/pet/{petId}", UnaryOperator.identity());

        assertEquals("DELETE", view.get("method"));
        assertEquals("deletePet", view.get("operationId"));
        final List<Map<String, Object>> extensions = (List<Map<String, Object>>) java.util.Objects.requireNonNull(view.get("extensions"));
        assertEquals(
                List.of("x-audit", "x-note"),
                extensions.stream().map(row -> (String) row.get("name")).collect(java.util.stream.Collectors.toList()));
        assertEquals("{\"level\":\"high\",\"count\":2}", extensions.get(0).get("value"));
        assertEquals(", ", ((List<Map<String, Object>>) java.util.Objects.requireNonNull(view.get("tags"))).get(1).get("lead"));
    }
}
