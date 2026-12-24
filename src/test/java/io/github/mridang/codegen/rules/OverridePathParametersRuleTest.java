package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OverridePathParametersRuleTest extends BaseRuleTest<OverridePathParametersRule> {

    private static final String SPEC =
            """
            openapi: 3.1.0
            info: {title: t, version: '1'}
            paths:
              /p:
                parameters:
                  - $ref: '#/components/parameters/Trace'
                  - $ref: '#/components/parameters/Page'
                get:
                  operationId: getP
                  parameters:
                    - {name: X-Trace, in: header, schema: {type: integer}}
                  responses:
                    '204': {description: done}
                put:
                  operationId: putP
                  responses:
                    '204': {description: done}
            components:
              parameters:
                Trace: {name: X-Trace, in: header, schema: {type: string}}
                Page: {name: page, in: query, schema: {type: integer}}
            """;

    private OpenAPI run() {
        final OpenAPI api = new OpenAPIV3Parser().readContents(SPEC, null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    private static Operation operation(final OpenAPI api, final boolean get) {
        final var item = Objects.requireNonNull(api.getPaths().get("/p"));
        return Objects.requireNonNull(get ? item.getGet() : item.getPut());
    }

    @Test
    @DisplayName("an operation parameter replaces a referenced path-level parameter with the same name and place")
    void operationParameterWins() {
        final List<Parameter> parameters = operation(run(), true).getParameters();
        assertAll(
                () -> assertEquals(2, parameters.size()),
                () -> assertEquals(java.util.Set.of("integer"), parameters.get(0).getSchema().getTypes()),
                () -> assertEquals("#/components/parameters/Page", parameters.get(1).get$ref()));
    }

    @Test
    @DisplayName("an operation that overrides nothing receives every path-level parameter")
    void otherOperationKeepsAll() {
        assertEquals(2, operation(run(), false).getParameters().size());
    }

    @Test
    @DisplayName("the path-level list is cleared so the stock generator does not add it again")
    void pathListIsCleared() {
        assertNull(Objects.requireNonNull(run().getPaths().get("/p")).getParameters());
    }

    @Test
    @DisplayName("an operation parameter the reader replaced is put back from the document as written")
    void declaredParameterIsRestored() {
        final OpenAPI declaredCopy = new OpenAPIV3Parser().readContents(SPEC, null, null).getOpenAPI();
        final OpenAPI merged = new OpenAPIV3Parser().readContents(SPEC, null, null).getOpenAPI();
        final var item = Objects.requireNonNull(merged.getPaths().get("/p"));
        // What the reader of a 3.0 document leaves: the path-level parameter where the operation's own was.
        Objects.requireNonNull(item.getGet()).setParameters(new java.util.ArrayList<>(List.of(
                Objects.requireNonNull(item.getParameters()).getFirst())));
        new OverridePathParametersRule(declaredCopy).apply(merged, Map.of(), logger);
        final List<Parameter> parameters = operation(merged, true).getParameters();
        assertAll(
                () -> assertEquals(2, parameters.size()),
                () -> assertEquals(java.util.Set.of("integer"), parameters.get(0).getSchema().getTypes()));
    }
}
