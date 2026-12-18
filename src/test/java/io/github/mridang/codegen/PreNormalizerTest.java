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
        new PreNormalizer(api, Map.of()).normalize();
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
}
