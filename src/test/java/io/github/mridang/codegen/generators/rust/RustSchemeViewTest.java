package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RustSchemeViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> scheme = new HashMap<>();
    private final RustSchemeView view = new RustSchemeView(scheme);

    private void on(String... keys) {
        for (final String key : keys) {
            scheme.put(key, true);
        }
    }

    @Test
    void theOptionalPartsOfTheWrapper() {
        assertEquals(NO, view.apiKeyLocation());
        assertEquals(NO, view.deprecations());
        assertEquals(NO, view.metadataUrl());
        assertEquals(NO, view.bearer());
        on("needsApiKeyLocation", "schemeDeprecated", "hasOAuth2MetadataUrl", "isBearer");
        assertEquals(YES, view.apiKeyLocation());
        assertEquals(YES, view.deprecations());
        assertEquals(YES, view.metadataUrl());
        assertEquals(YES, view.bearer());
    }

    @Test
    void aCredentialParameterIsToldApartFromARequiredOne() {
        scheme.put("constructorParams", List.of(Map.of("isCredential", "true"), Map.of("name", "host")));
        assertEquals(YES, view.parameters().get(0).get("credential"));
        assertEquals(NO, view.parameters().get(0).get("typed"));
        assertEquals(YES, view.parameters().get(1).get("typed"));
    }

    @Test
    void aCallPassesAllNoneOrTheFirstOfTheCredentials() {
        scheme.put("credentialParams", List.of(
                Map.of("name", "host"),
                Map.of("name", "user", "isCredential", "true"),
                Map.of("name", "password", "isCredential", "true"),
                Map.of("name", "redirect")));
        assertEquals(YES, view.explicitArguments().get(0).get("hostUrl"));
        assertEquals(YES, view.explicitArguments().get(3).get("callbackUrl"));
        assertEquals(YES, view.explicitArguments().get(2).get("explicitly"));
        assertEquals(YES, view.bareArguments().get(1).get("unset"));
        assertEquals(YES, view.mixedArguments().get(1).get("explicitly"));
        assertEquals(YES, view.mixedArguments().get(2).get("unset"));
        assertEquals("", view.mixedArguments().get(3).get("separator"));
    }

    @Test
    void theArgumentsAreOneList() {
        scheme.put("superArgs", List.of("host", "token"));
        assertEquals("host, token", view.superArguments());
    }

    @Test
    void theConstructorIsFallibleOrNot() {
        assertEquals(YES, view.when().getOrDefault("infallible", java.util.List.of()));
        on("fallible");
        assertEquals(YES, view.fallible());
        assertEquals(NO, view.when().getOrDefault("infallible", java.util.List.of()));
    }

    @Test
    void theTestsOfASchemeFollowItsFlags() {
        assertEquals(NO, view.tested());
        assertEquals(YES, view.when().getOrDefault("unusedHelpers", java.util.List.of()));
        assertEquals(NO, view.commonTests());
        assertEquals(NO, view.metadataUrlTest());
        assertEquals(NO, view.mixedTest());
        assertEquals(NO, view.bearerIdTests());
        assertEquals(NO, view.emptyVariableTest());
        assertEquals(NO, view.basicTests());
        assertEquals(NO, view.apiKeyTests());
        on("hasSchemeTests", "commonBhvOnce", "metadataUrlTest", "mixedOnce", "bearerIdOnce", "emptyVariableBhv",
                "isBasic", "isApiKey");
        assertEquals(YES, view.tested());
        assertEquals(NO, view.when().getOrDefault("unusedHelpers", java.util.List.of()));
        assertEquals(YES, view.commonTests());
        assertEquals(YES, view.metadataUrlTest());
        assertEquals(YES, view.mixedTest());
        assertEquals(YES, view.bearerIdTests());
        assertEquals(YES, view.emptyVariableTest());
        assertEquals(YES, view.basicTests());
        assertEquals(YES, view.apiKeyTests());
    }

    @Test
    void onlyOneOfTheTwoExplicitTestsIsPrinted() {
        on("explicitNotOverriddenOnce");
        assertEquals(YES, view.when().getOrDefault("explicitNotOverriddenTest", java.util.List.of()));
        assertEquals(NO, view.explicitWinsTest());
        on("explicitWinsOnce");
        assertEquals(NO, view.when().getOrDefault("explicitNotOverriddenTest", java.util.List.of()));
        assertEquals(YES, view.explicitWinsTest());
    }

    @Test
    void aBearerSchemeHasItsTestsOrOnlyTheirSpacing() {
        assertEquals(NO, view.when().getOrDefault("bearerWithTests", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("bearerWithoutTests", java.util.List.of()));
        on("isBearer");
        assertEquals(YES, view.when().getOrDefault("bearerWithoutTests", java.util.List.of()));
        on("bearerIdOnce");
        assertEquals(YES, view.when().getOrDefault("bearerWithTests", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("bearerWithoutTests", java.util.List.of()));
    }
}
