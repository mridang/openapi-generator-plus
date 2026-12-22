package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DropEmptyPropertyNamesRuleTest extends BaseRuleTest<DropEmptyPropertyNamesRule> {

    private Schema<?> run(String schema) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.0.2\ninfo: {title: t, version: '1'}\npaths: {}\n"
                        + "components:\n  schemas:\n    Notification:\n" + schema, null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return Objects.requireNonNull(api.getComponents().getSchemas().get("Notification"));
    }

    @Test
    @DisplayName("a property named with the empty string is removed, and its siblings stay")
    void theEmptyPropertyIsRemoved() {
        final Schema<?> schema =
                run(
                        """
                                           type: object
                                           required: [status, '']
                                           properties:
                                             status: {type: string}
                                             '': {type: string}
                                     """);

        assertEquals(Set.of("status"), schema.getProperties().keySet());
        assertEquals(List.of("status"), schema.getRequired());
    }

    @Test
    @DisplayName("a required list that only named the empty string is removed")
    void aRequiredListLeftEmptyIsRemoved() {
        final Schema<?> schema =
                run(
                        """
                                           type: object
                                           required: ['']
                                           properties:
                                             '': {type: string}
                                     """);

        assertNull(schema.getRequired());
    }

    @Test
    @DisplayName("a nested schema is cleaned too")
    void aNestedSchemaIsCleaned() {
        final Schema<?> schema =
                run(
                        """
                                           type: object
                                           properties:
                                             inner:
                                               type: object
                                               properties:
                                                 '': {type: string}
                                                 id: {type: string}
                                     """);

        assertEquals(Set.of("id"), Objects.requireNonNull((Schema<?>) schema.getProperties().get("inner")).getProperties().keySet());
    }
}
