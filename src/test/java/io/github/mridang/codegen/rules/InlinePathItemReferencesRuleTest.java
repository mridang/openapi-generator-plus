package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InlinePathItemReferencesRuleTest extends BaseRuleTest<InlinePathItemReferencesRule> {

    private OpenAPI run() {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.1.0
                                info: {title: t, version: '1'}
                                paths:
                                  /a: {$ref: '#/components/pathItems/Shared'}
                                  /b: {$ref: '#/components/pathItems/Shared'}
                                components:
                                  pathItems:
                                    Shared:
                                      summary: Shared summary
                                      get:
                                        operationId: getShared
                                        responses: {'200': {description: ok}}
                                """,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    @Test
    @DisplayName("a path item reference is replaced by the referenced operations")
    void thePathGetsTheOperations() {
        final OpenAPI api = run();

        assertNotNull(nn(api.getPaths().get("/a")).getGet());
        assertNull(nn(api.getPaths().get("/a")).get$ref());
        assertEquals("getShared", nn(api.getPaths().get("/a")).getGet().getOperationId());
    }

    @Test
    @DisplayName("an operationId used by a second path is dropped from the copy")
    void aRepeatedOperationIdIsDroppedFromTheCopy() {
        final OpenAPI api = run();

        assertNotNull(nn(api.getPaths().get("/b")).getGet());
        assertNull(nn(api.getPaths().get("/b")).getGet().getOperationId());
    }

    @Test
    @DisplayName("the path item summary reaches an operation with none")
    void theSummaryReachesTheOperation() {
        assertEquals("Shared summary", nn(nn(run().getPaths().get("/a")).getGet()).getSummary());
    }

    private OpenAPI chained(String pathItems) {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.1.0
                                info: {title: t, version: '1'}
                                paths:
                                  /a: {$ref: '#/components/pathItems/Near'}
                                components:
                                  pathItems:
                                """
                                        + pathItems,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    @Test
    @DisplayName("a reference to a path item that is itself a reference gets the operations at the end")
    void aChainIsFollowed() {
        final OpenAPI api =
                chained(
                        """
                            Near: {summary: Near summary, $ref: '#/components/pathItems/Far'}
                            Far:
                              summary: Far summary
                              get:
                                operationId: getFar
                                responses: {'200': {description: ok}}
                        """);

        final PathItem path = nn(api.getPaths().get("/a"));
        assertNull(path.get$ref());
        assertEquals("getFar", nn(path.getGet()).getOperationId());
        assertEquals("Near summary", path.getSummary());
        assertNotNull(nn(nn(api.getComponents().getPathItems()).get("Near")).get$ref());
    }

    @Test
    @DisplayName("a chain of references that comes back to itself is skipped")
    void aCycleIsSkipped() {
        final OpenAPI api =
                chained(
                        """
                            Near: {$ref: '#/components/pathItems/Far'}
                            Far: {$ref: '#/components/pathItems/Near'}
                        """);

        final PathItem path = nn(api.getPaths().get("/a"));
        assertEquals("#/components/pathItems/Near", path.get$ref());
        assertNull(path.getGet());
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
