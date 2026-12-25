package io.github.mridang.codegen;

import org.slf4j.LoggerFactory;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Operation;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PreNormalizer Tests")
class PreNormalizerTest {

    private static OpenAPI normalise(String schemas) {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                        + "components:\n  schemas:\n"
                                        + schemas,
                                null,
                                null)
                        .getOpenAPI();
        // The generator sets this rule for every document from OpenAPI 3.1 on.
        new PreNormalizer(api, Map.of("NORMALIZE_31SPEC", "true")).normalize();
        return api;
    }

    @Test
    @DisplayName("a component that is a oneOf of constants is generated as an enum")
    void aOneOfOfConstantsComponentBecomesAnEnum() {
        final OpenAPI api =
                normalise(
                        """
                            ActionTypes:
                              type: string
                              oneOf:
                                - {const: A, title: A}
                                - {const: B, title: B}
                        """);
        final Schema<?> actions =
                Objects.requireNonNull(api.getComponents().getSchemas().get("ActionTypes"));

        assertNull(actions.getOneOf());
        assertEquals(List.of("A", "B"), actions.getEnum());
    }

    /** The operation ids that survive a FILTER of a path with a GET, a POST, a QUERY and a LINK operation. */
    private static List<String> kept(String filter) {
        final OpenAPI api = new OpenAPI().paths(new io.swagger.v3.oas.models.Paths());
        api.getPaths().addPathItem("/search", new PathItem()
                .get(new Operation().operationId("opGet")).post(new Operation().operationId("opPost")));
        for (final String method : List.of("QUERY", "LINK")) {
            final Operation operation = new Operation().operationId("op" + method);
            operation.addExtension(OpenApi32ParserExtension.OPERATION_METHOD, method);
            api.getPaths().addPathItem("/search " + method, new PathItem().post(operation));
        }
        new PreNormalizer(api, Map.of("FILTER", filter)).normalize();
        return api.getPaths().values().stream().flatMap(item -> item.readOperations().stream())
                .filter(operation -> !Boolean.TRUE.equals(operation.getExtensions() == null
                        ? null : operation.getExtensions().get("x-internal")))
                .map(Operation::getOperationId).collect(java.util.stream.Collectors.toList());
    }

    @Test
    @DisplayName("FILTER matches a QUERY or custom method by the method and the path it declares")
    void filterMatchesTheDeclaredMethod() {
        assertEquals(List.of("opQUERY"), kept("method:query"));
        assertEquals(List.of("opLINK"), kept("method:LINK"));
        assertEquals(List.of("opPost"), kept("method:post"));
        assertEquals(List.of("opGet", "opPost", "opQUERY", "opLINK"), kept("path:/search"));
    }

    @Test
    @DisplayName("the warning pass reports a dangling reference in a run with the default normaliser")
    void theWarningPassRunsByDefault() {
        final OpenAPI api = normalise("    A: {type: object, properties: {b: {$ref: '#/components/schemas/B'}}}\n");

        assertThrows(IllegalStateException.class,
                () -> SpecWarnings.failWhenStrict(api, true, LoggerFactory.getLogger(PreNormalizerTest.class)));
    }

    @Test
    @DisplayName("a map keeps the nullable union its value is written as")
    void aMapKeepsItsNullableUnionValue() {
        final OpenAPI api =
                normalise(
                        """
                            Counts:
                              type: object
                              additionalProperties:
                                anyOf:
                                  - {type: integer}
                                  - {type: 'null'}
                        """);
        final Schema<?> counts =
                Objects.requireNonNull(api.getComponents().getSchemas().get("Counts"));
        final Schema<?> value = (Schema<?>) Objects.requireNonNull(counts.getAdditionalProperties());

        assertEquals(1, Objects.requireNonNull(value.getAnyOf()).size());
    }

    @Test
    @DisplayName("an untyped property is the empty schema")
    void anUntypedPropertyIsTheEmptySchema() {
        final OpenAPI api =
                normalise(
                        """
                            Box:
                              type: object
                              properties:
                                anything: {description: Any JSON value}
                        """);
        final Schema<?> box =
                Objects.requireNonNull(api.getComponents().getSchemas().get("Box"));

        assertEquals(new Schema<>(), box.getProperties().get("anything"));
    }

    @Test
    @DisplayName("a string that is a oneOf of references keeps its oneOf")
    void aStringKeepsItsOneOf() {
        final OpenAPI api =
                normalise(
                        """
                            Verdict:
                              type: string
                              oneOf:
                                - {$ref: '#/components/schemas/Yes'}
                                - {$ref: '#/components/schemas/No'}
                            Yes: {type: string, description: Passed}
                            No: {type: string, description: Failed}
                        """);
        final Schema<?> verdict =
                Objects.requireNonNull(api.getComponents().getSchemas().get("Verdict"));

        assertEquals(2, Objects.requireNonNull(verdict.getOneOf()).size());
    }

    @Test
    @DisplayName("a 3.1 tuple stays a tuple in every place a schema is written, with its positions rewritten")
    void aTupleIsKeptWhereverItIsWritten() {
        final OpenAPI api =
                normalise(
                        """
                            Track:
                              type: object
                              properties:
                                points:
                                  type: array
                                  items: {type: array, prefixItems: [{type: number}, {type: number}]}
                                nested:
                                  type: object
                                  properties:
                                    at: {type: array, prefixItems: [{type: number}, {type: number}]}
                              additionalProperties: {type: array, prefixItems: [{type: string}, {const: end}]}
                            Tour:
                              allOf:
                                - type: object
                                  properties:
                                    start: {type: array, prefixItems: [{type: number}, {type: number}]}
                                - type: object
                                  properties:
                                    guide: {type: string}
                        """);
        final Schema<?> track = Objects.requireNonNull(api.getComponents().getSchemas().get("Track"));
        final Schema<?> tour = Objects.requireNonNull(api.getComponents().getSchemas().get("Tour"));
        final Schema<?> values = (Schema<?>) Objects.requireNonNull(track.getAdditionalProperties());

        for (final Schema<?> tuple : List.<Schema<?>>of(
                Objects.requireNonNull(property(track, "points").getItems()),
                property(property(track, "nested"), "at"),
                values,
                property(tour.getAllOf().get(0), "start"))) {
            assertTrue(NormalizePrefixItemsRule.isTuple(tuple), tuple.toString());
            assertEquals("object", tuple.getType());
        }
        // The rule for constants saw the position, which it reaches only as a property.
        assertEquals("string", property(values, "item1").getType());
    }

    private static Schema<?> property(Schema<?> owner, String name) {
        return Objects.requireNonNull(owner.getProperties().get(name));
    }
}
