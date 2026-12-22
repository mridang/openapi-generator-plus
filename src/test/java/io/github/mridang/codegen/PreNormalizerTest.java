package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
                        "    ActionTypes:\n      type: string\n      oneOf:\n"
                                + "        - {const: A, title: A}\n"
                                + "        - {const: B, title: B}\n");
        final Schema<?> actions =
                Objects.requireNonNull(api.getComponents().getSchemas().get("ActionTypes"));

        assertNull(actions.getOneOf());
        assertEquals(List.of("A", "B"), actions.getEnum());
    }

    @Test
    @DisplayName("a map keeps the nullable union its value is written as")
    void aMapKeepsItsNullableUnionValue() {
        final OpenAPI api =
                normalise(
                        "    Counts:\n      type: object\n      additionalProperties:\n"
                                + "        anyOf:\n          - {type: integer}\n          - {type: 'null'}\n");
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
                        "    Box:\n      type: object\n      properties:\n"
                                + "        anything: {description: Any JSON value}\n");
        final Schema<?> box =
                Objects.requireNonNull(api.getComponents().getSchemas().get("Box"));

        assertEquals(new Schema<>(), box.getProperties().get("anything"));
    }

    @Test
    @DisplayName("a string that is a oneOf of references keeps its oneOf")
    void aStringKeepsItsOneOf() {
        final OpenAPI api =
                normalise(
                        "    Verdict:\n      type: string\n      oneOf:\n"
                                + "        - {$ref: '#/components/schemas/Yes'}\n"
                                + "        - {$ref: '#/components/schemas/No'}\n"
                                + "    Yes: {type: string, description: Passed}\n"
                                + "    No: {type: string, description: Failed}\n");
        final Schema<?> verdict =
                Objects.requireNonNull(api.getComponents().getSchemas().get("Verdict"));

        assertEquals(2, Objects.requireNonNull(verdict.getOneOf()).size());
    }
}
