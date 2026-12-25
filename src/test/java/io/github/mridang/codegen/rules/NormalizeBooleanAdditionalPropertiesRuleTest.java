package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizeBooleanAdditionalPropertiesRuleTest
        extends BaseRuleTest<NormalizeBooleanAdditionalPropertiesRule> {

    @Test
    @DisplayName("additionalProperties false read as a boolean schema becomes the closed-model false")
    void booleanFalseBecomesClosedModel() {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.0.3
                                info: {title: t, version: '1'}
                                paths: {}
                                components:
                                  schemas:
                                    Closed:
                                      type: object
                                      additionalProperties: false
                                      properties:
                                        id: {type: string}
                                """,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);

        final Object declared = nn(api.getComponents().getSchemas().get("Closed")).getAdditionalProperties();
        assertInstanceOf(Boolean.class, declared);
        assertFalse((Boolean) declared);
    }

    @Test
    @DisplayName("additionalProperties with a real schema is left as the schema")
    void realSchemaIsKept() {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.0.3
                                info: {title: t, version: '1'}
                                paths: {}
                                components:
                                  schemas:
                                    Typed:
                                      type: object
                                      additionalProperties: {type: integer}
                                """,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);

        final Object declared = nn(api.getComponents().getSchemas().get("Typed")).getAdditionalProperties();
        assertInstanceOf(Schema.class, declared);
        assertFalse(Boolean.FALSE.equals(declared));
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
