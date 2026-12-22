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
        assertEquals(NO, view.when().getOrDefault("needsApiKeyLocation", List.of()));
        assertEquals(false, view.deprecations());
        assertEquals(NO, view.when().getOrDefault("hasOAuth2MetadataUrl", List.of()));
        assertEquals(NO, view.when().getOrDefault("isBearer", List.of()));
        on("needsApiKeyLocation", "schemeDeprecated", "hasOAuth2MetadataUrl", "isBearer");
        assertEquals(YES, view.when().getOrDefault("needsApiKeyLocation", List.of()));
        assertEquals(true, view.deprecations());
        assertEquals(YES, view.when().getOrDefault("hasOAuth2MetadataUrl", List.of()));
        assertEquals(YES, view.when().getOrDefault("isBearer", List.of()));
    }

    @Test
    void aCredentialParameterIsToldApartFromARequiredOne() {
        scheme.put("constructorParams", List.of(
                Map.of("isCredential", "true", "type", "&str"), Map.of("name", "host", "type", "&str")));
        assertEquals("Option<&str>", view.parameters().get(0).get("paramType"));
        assertEquals("&str", view.parameters().get(1).get("paramType"));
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
        assertEquals(YES, view.when().getOrDefault("fallible", List.of()));
        assertEquals(NO, view.when().getOrDefault("infallible", java.util.List.of()));
    }

    @Test
    void theTestsOfASchemeFollowItsFlags() {
        assertEquals(NO, view.when().getOrDefault("hasSchemeTests", List.of()));
        assertEquals(YES, view.when().getOrDefault("unusedHelpers", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("commonBhvOnce", List.of()));
        assertEquals(NO, view.when().getOrDefault("metadataUrlTest", List.of()));
        assertEquals(NO, view.when().getOrDefault("mixedOnce", List.of()));
        assertEquals(NO, view.when().getOrDefault("bearerIdOnce", List.of()));
        assertEquals(NO, view.when().getOrDefault("emptyVariableBhv", List.of()));
        assertEquals(NO, view.when().getOrDefault("isBasic", List.of()));
        assertEquals(NO, view.when().getOrDefault("isApiKey", List.of()));
        on("hasSchemeTests", "commonBhvOnce", "metadataUrlTest", "mixedOnce", "bearerIdOnce", "emptyVariableBhv",
                "isBasic", "isApiKey");
        assertEquals(YES, view.when().getOrDefault("hasSchemeTests", List.of()));
        assertEquals(NO, view.when().getOrDefault("unusedHelpers", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("commonBhvOnce", List.of()));
        assertEquals(YES, view.when().getOrDefault("metadataUrlTest", List.of()));
        assertEquals(YES, view.when().getOrDefault("mixedOnce", List.of()));
        assertEquals(YES, view.when().getOrDefault("bearerIdOnce", List.of()));
        assertEquals(YES, view.when().getOrDefault("emptyVariableBhv", List.of()));
        assertEquals(YES, view.when().getOrDefault("isBasic", List.of()));
        assertEquals(YES, view.when().getOrDefault("isApiKey", List.of()));
    }

    @Test
    void onlyOneOfTheTwoExplicitTestsIsPrinted() {
        on("explicitNotOverriddenOnce");
        assertEquals(YES, view.when().getOrDefault("explicitNotOverriddenTest", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("explicitWinsOnce", List.of()));
        on("explicitWinsOnce");
        assertEquals(NO, view.when().getOrDefault("explicitNotOverriddenTest", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("explicitWinsOnce", List.of()));
    }

    @Test
    void theArgumentTextOfEveryKindOfCall() {
        scheme.put("credentialParams", List.of(
                Map.of("name", "host"),
                Map.of("name", "user", "isCredential", "true"),
                Map.of("name", "password", "isCredential", "true"),
                Map.of("name", "redirect")));
        assertEquals("\"https://api.example.com\", None, None, \"https://app.example.com/callback\"",
                view.bareArgumentText());
        assertEquals("\"https://api.example.com\", Some(\"explicit-user\"), Some(\"explicit-password\"), "
                + "\"https://app.example.com/callback\"", view.explicitArgumentText());
        assertEquals("\"https://api.example.com\", Some(\"explicit-user\"), None, \"https://app.example.com/callback\"",
                view.mixedArgumentText());
    }

    @Test
    void aCallWithNoCredentialsAndNoUrlsPrintsNothing() {
        assertEquals("", view.bareArgumentText());
        assertEquals("", view.explicitArgumentText());
        assertEquals("", view.mixedArgumentText());
    }

    @Test
    void theDeadCodeAllowanceIsPrintedOnlyWhileTheHelpersAreUnused() {
        assertEquals(List.of(true), view.deadCodeAllowances());
        on("commonBhvOnce");
        assertEquals(List.of(), view.deadCodeAllowances());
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
