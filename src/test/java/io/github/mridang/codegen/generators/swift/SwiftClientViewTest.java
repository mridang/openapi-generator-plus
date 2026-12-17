package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftClientViewTest {

    private final Map<String, Object> data = new HashMap<>();
    private final SwiftClientView view = new SwiftClientView(data);

    @Test
    void theSchemeBlocksFollowTheirFlags() {
        assertEquals(List.of(), view.deviceAuthorization());
        assertEquals(List.of(), view.authorizationCode());
        assertEquals(List.of(), view.digestAuth());
        assertEquals(List.of(), view.apiKeyHeaderBlocks());
        assertEquals(List.of(), view.schemeBlocks());
        data.put("hasDigestAuth", true);
        assertEquals(List.of(true), view.digestAuth());
    }

    @Test
    void apiKeyHeaderNamesAreEscaped() {
        data.put("apiKeyHeaderNames", List.of(Map.of("name", "X-\"Key\"", "nameLower", "x-\"key\"")));
        assertEquals(
                List.of(Map.of("literal", "X-\\\"Key\\\"", "lowerLiteral", "x-\\\"key\\\"")), view.apiKeyHeaders());
    }

    @Test
    void theServersAreSeparatedByCommas() {
        data.put("serverConfigs", List.of(Map.of("serverIndex", 0), Map.of("serverIndex", 1)));
        assertEquals(", ", view.serverConfigs().get(0).get("separator"));
        assertEquals("", view.serverConfigs().get(1).get("separator"));
    }

    @Test
    void onlyTheFirstErrorSchemaIsExercised() {
        data.put("hasErrorSchemas", true);
        data.put("errorSchemas", List.of(Map.of("className", "A", "parentIsFamily", true), Map.of("className", "B")));
        assertEquals(1, view.firstErrorSchemas().size());
        assertEquals(List.of(true), view.firstErrorSchemas().get(0).get("familyParents"));
    }

    @Test
    void onlyTheFirstApiKeySchemeReadsTheEnvironment() {
        data.put("perSchemeAuthEntries", List.of(
                Map.of("isFirstApiKeyScheme", false), Map.of("isFirstApiKeyScheme", true, "className", "K")));
        assertEquals(List.of(Map.of("isFirstApiKeyScheme", true, "className", "K")), view.firstApiKeySchemes());
    }

    @Test
    void thePetGroupIsOptional() {
        assertEquals(List.of(), view.petGroups());
        data.put("petGroup", "pets");
        assertEquals(List.of("pets"), view.petGroups());
    }
}
