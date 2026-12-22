package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class OverridePathParametersRuleTest {

    private static final Logger LOGGER = LoggerFactory.getLogger(OverridePathParametersRuleTest.class);

    private static final String COMPONENTS = "components:\n  parameters:\n"
            + "    Trace: {name: X-Trace, in: header, schema: {type: string}}\n"
            + "    Page: {name: page, in: query, schema: {type: integer}}\n";

    private static OpenAPI spec(final String paths) {
        return new OpenAPIV3Parser()
                .readContents("openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths:\n" + paths + COMPONENTS, null, null)
                .getOpenAPI();
    }

    private static List<String> described(final Operation operation) {
        return Objects.requireNonNull(operation.getParameters()).stream()
                .map(parameter -> parameter.get$ref() != null
                        ? parameter.get$ref()
                        : parameter.getName() + ":" + Objects.requireNonNull(parameter.getSchema()).getTypes())
                .collect(Collectors.toList());
    }

    @Test
    @DisplayName("an operation parameter replaces the referenced path-level parameter of its name and location")
    void anOwnParameterReplacesTheReferencedSharedOne() {
        final OpenAPI api = spec("  /p:\n    parameters:\n      - $ref: '#/components/parameters/Trace'\n"
                + "      - $ref: '#/components/parameters/Page'\n"
                + "    get:\n      operationId: getP\n      parameters:\n"
                + "        - {name: X-Trace, in: header, schema: {type: integer}}\n"
                + "      responses:\n        '204': {description: done}\n"
                + "    delete:\n      operationId: deleteP\n"
                + "      responses:\n        '204': {description: done}\n");
        new OverridePathParametersRule(Map.of()).apply(api, Map.of(), LOGGER);

        final PathItem item = Objects.requireNonNull(api.getPaths().get("/p"));
        assertNull(item.getParameters());
        assertEquals(List.of("X-Trace:[integer]", "#/components/parameters/Page"), described(item.getGet()));
        assertEquals(
                List.of("#/components/parameters/Trace", "#/components/parameters/Page"),
                described(item.getDelete()));
    }

    @Test
    @DisplayName("a referenced operation parameter replaces the path-level parameter written in place")
    void aReferencedOwnParameterReplacesTheSharedOne() {
        final OpenAPI api = spec("  /p:\n    parameters:\n"
                + "      - {name: page, in: query, schema: {type: string}}\n"
                + "    get:\n      operationId: getP\n      parameters:\n"
                + "        - $ref: '#/components/parameters/Page'\n"
                + "      responses:\n        '204': {description: done}\n");
        new OverridePathParametersRule(Map.of()).apply(api, Map.of(), LOGGER);

        final PathItem item = Objects.requireNonNull(api.getPaths().get("/p"));
        assertNull(item.getParameters());
        assertEquals(List.of("#/components/parameters/Page"), described(item.getGet()));
    }

    @Test
    @DisplayName("a path item with no override through a reference is left as it was")
    void aPathItemWithoutSuchAnOverrideIsUntouched() {
        final OpenAPI api = spec("  /p:\n    parameters:\n      - $ref: '#/components/parameters/Trace'\n"
                + "      - {name: size, in: query, schema: {type: string}}\n"
                + "    get:\n      operationId: getP\n      parameters:\n"
                + "        - {name: size, in: query, schema: {type: integer}}\n"
                + "        - $ref: '#/components/parameters/Page'\n"
                + "      responses:\n        '204': {description: done}\n");
        final PathItem item = Objects.requireNonNull(api.getPaths().get("/p"));
        final List<Parameter> shared = Objects.requireNonNull(item.getParameters());
        final List<Parameter> own = Objects.requireNonNull(item.getGet().getParameters());
        new OverridePathParametersRule(Map.of()).apply(api, Map.of(), LOGGER);

        assertSame(shared, item.getParameters());
        assertSame(own, item.getGet().getParameters());
    }

    @Test
    @DisplayName("where the parser kept the path-level parameter, the one the operation wrote takes its place")
    void theWrittenParameterTakesThePlaceOfTheKeptOne() {
        final OpenAPI api = spec("  /p:\n    get:\n      operationId: getP\n"
                + "      responses:\n        '204': {description: done}\n");
        final Operation operation = Objects.requireNonNull(api.getPaths().get("/p")).getGet();
        final List<Parameter> kept = new ArrayList<>();
        kept.add(new HeaderParameter().name("X-Trace").schema(new StringSchema()));
        kept.add(new QueryParameter().name("size").schema(new StringSchema()));
        kept.add(new HeaderParameter().name("X-Trace").schema(new StringSchema()));
        operation.setParameters(kept);
        final Parameter written = new HeaderParameter().name("X-Trace").schema(new IntegerSchema());

        new OverridePathParametersRule(Map.of("GET /p", List.of(written))).apply(api, Map.of(), LOGGER);

        final List<Parameter> result = Objects.requireNonNull(operation.getParameters());
        assertEquals(2, result.size());
        assertSame(written, result.get(0));
        assertEquals("size", result.get(1).getName());
        assertEquals(3, kept.size());
    }

    @Test
    @DisplayName("a written parameter the operation no longer holds is added")
    void aWrittenParameterThatIsGoneIsAdded() {
        final OpenAPI api = spec("  /p:\n    get:\n      operationId: getP\n"
                + "      responses:\n        '204': {description: done}\n");
        final Operation operation = Objects.requireNonNull(api.getPaths().get("/p")).getGet();
        final Parameter written = new Parameter().$ref("#/components/parameters/Page");

        new OverridePathParametersRule(Map.of("GET /p", List.of(written), "PUT /p", List.of(written)))
                .apply(api, Map.of(), LOGGER);

        assertEquals(List.of(written), operation.getParameters());
    }
}
