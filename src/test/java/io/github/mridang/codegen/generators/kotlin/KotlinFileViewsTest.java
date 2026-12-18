package io.github.mridang.codegen.generators.kotlin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class KotlinFileViewsTest {

    @Test
    void parametersAndSuperArgumentsAreSeparatedAfterTheFirst() {
        final Map<String, Object> context = new HashMap<>();
        context.put(
                "constructorParams",
                List.of(Map.of("name", "host", "kind", "host"), Map.of("name", "token", "kind", "credential")));
        context.put("superArgs", List.of("host", "token"));
        KotlinFileViews.authenticator(context);
        assertEquals(
                List.of(
                        Map.of(
                                "name", "host", "kind", "host", "separator", "",
                                "host", List.of(true), "credential", List.of(), "provider", List.of()),
                        Map.of(
                                "name", "token", "kind", "credential", "separator", ", ",
                                "host", List.of(), "credential", List.of(true), "provider", List.of())),
                context.get("ktParameters"));
        assertEquals(
                List.of(Map.of("text", "host", "separator", ""), Map.of("text", "token", "separator", ", ")),
                context.get("ktSuperArguments"));
    }

    @Test
    void theOptionalBlocksOfAnAuthenticatorFollowItsFlags() {
        final Map<String, Object> context = new HashMap<>();
        context.put("schemeDeprecated", true);
        context.put("hasOAuth2MetadataUrl", false);
        KotlinFileViews.authenticator(context);
        assertEquals(List.of(true), context.get("ktDeprecations"));
        assertEquals(List.of(), context.get("ktMetadataUrls"));
        assertEquals(List.of(), context.get("ktThrowing"));
    }

    @Test
    void theStatusesOfAnErrorSchemaAreSeparated() {
        final Map<String, Object> context = new HashMap<>();
        context.put("statuses", List.of(400, 404));
        KotlinFileViews.errorSchema(context);
        assertEquals(
                List.of(Map.of("status", 400, "separator", ""), Map.of("status", 404, "separator", ", ")),
                context.get("ktStatuses"));
    }

    @Test
    void onlyASchemaUnderAFamilyTakesTheStatusCode() {
        final Map<String, Object> context = new HashMap<>();
        KotlinFileViews.errorSchema(context);
        assertEquals(List.of(), context.get("ktFamilies"));
        context.put("parentIsFamily", true);
        KotlinFileViews.errorSchema(context);
        assertEquals(List.of(true), context.get("ktFamilies"));
    }
}
