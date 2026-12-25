package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizeIntegerWidthRuleTest extends BaseRuleTest<NormalizeIntegerWidthRule> {

    @Test
    @DisplayName("an integer with no format becomes int64 and a formatted integer is left alone")
    void unformattedIntegerBecomesInt64() {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.0.3
                                info: {title: t, version: '1'}
                                paths: {}
                                components:
                                  schemas:
                                    A: {type: integer}
                                    B: {type: integer, format: int32}
                                    C: {type: array, items: {type: integer}}
                                    D: {type: number}
                                """,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);

        assertEquals("int64", nn(api.getComponents().getSchemas().get("A")).getFormat());
        assertEquals("int32", nn(api.getComponents().getSchemas().get("B")).getFormat());
        assertEquals(
                "int64", nn(nn(api.getComponents().getSchemas().get("C")).getItems()).getFormat());
        assertEquals(null, nn(api.getComponents().getSchemas().get("D")).getFormat());
    }

    @Test
    @DisplayName("only the integers the rule rewrites are reported as unformatted")
    void rewrittenIntegersAreRemembered() {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                openapi: 3.0.3
                                info: {title: t, version: '1'}
                                paths: {}
                                components:
                                  schemas:
                                    A: {type: integer}
                                    B: {type: integer, format: int32}
                                    E: {type: integer, format: int64}
                                """,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);

        assertTrue(NormalizeIntegerWidthRule.isUnformattedInteger(nn(api.getComponents().getSchemas().get("A"))));
        assertFalse(NormalizeIntegerWidthRule.isUnformattedInteger(nn(api.getComponents().getSchemas().get("B"))));
        assertFalse(NormalizeIntegerWidthRule.isUnformattedInteger(nn(api.getComponents().getSchemas().get("E"))));
    }

    @Test
    @DisplayName("applying the rule twice to one document leaves the format and the mark as they were")
    void repeatedRunKeepsTheFormatAndTheMark() {
        final OpenAPI api = parse("    A: {type: integer}\n    B: {type: integer, format: int64}\n");
        rule.apply(api, Map.of(), logger);
        rule.apply(api, Map.of(), logger);

        assertEquals("int64", nn(api.getComponents().getSchemas().get("A")).getFormat());
        assertTrue(NormalizeIntegerWidthRule.isUnformattedInteger(nn(api.getComponents().getSchemas().get("A"))));
        assertFalse(NormalizeIntegerWidthRule.isUnformattedInteger(nn(api.getComponents().getSchemas().get("B"))));
    }

    @Test
    @DisplayName("two threads that each run their own rule on their own document mark only their own schemas")
    void parallelRunsDoNotShareMarks() throws Exception {
        final OpenAPI first = parse("    A: {type: integer}\n    B: {type: integer, format: int32}\n");
        final OpenAPI second = parse("    C: {type: integer, format: int32}\n    D: {type: integer}\n");
        final CountDownLatch start = new CountDownLatch(1);
        final ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            final Future<?> a = pool.submit(() -> {
                start.await();
                new NormalizeIntegerWidthRule().apply(first, Map.of(), logger);
                return null;
            });
            final Future<?> b = pool.submit(() -> {
                start.await();
                new NormalizeIntegerWidthRule().apply(second, Map.of(), logger);
                return null;
            });
            start.countDown();
            a.get();
            b.get();
        } finally {
            pool.shutdownNow();
        }

        assertTrue(NormalizeIntegerWidthRule.isUnformattedInteger(nn(first.getComponents().getSchemas().get("A"))));
        assertFalse(NormalizeIntegerWidthRule.isUnformattedInteger(nn(first.getComponents().getSchemas().get("B"))));
        assertFalse(NormalizeIntegerWidthRule.isUnformattedInteger(nn(second.getComponents().getSchemas().get("C"))));
        assertTrue(NormalizeIntegerWidthRule.isUnformattedInteger(nn(second.getComponents().getSchemas().get("D"))));
    }

    @Test
    @DisplayName("the rule holds no static collection, so nothing it rewrote outlives its document")
    void holdsNoStaticCollection() {
        for (final Field field : NormalizeIntegerWidthRule.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) {
                assertFalse(
                        Collection.class.isAssignableFrom(field.getType()) || Map.class.isAssignableFrom(field.getType()),
                        field.getName());
            }
        }
    }

    private static OpenAPI parse(final String schemas) {
        return new OpenAPIV3Parser()
                .readContents(
                        "openapi: 3.0.3\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                + "components:\n  schemas:\n" + schemas,
                        null,
                        null)
                .getOpenAPI();
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
