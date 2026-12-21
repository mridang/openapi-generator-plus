package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftSchemeArgumentsTest {

    private static final String OAUTH = "OAuth2ClientCredentialsAuthenticator";

    private static Map<String, Object> decide(boolean environmentBacked) {
        return decide(environmentBacked, "BasicAuthenticator");
    }

    private static Map<String, Object> decide(boolean environmentBacked, String baseClass) {
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put("hasEnvVars", environmentBacked);
        SwiftSchemeArguments.decide(ctx, new SchemeAuthSpec("scheme", "Scheme", "", baseClass,
                baseClass.startsWith("OAuth2"), List.of("host", "username"), null, null,
                "https://example.com/token", null, null, null, Map.of()));
        return ctx;
    }

    @Test
    void credentialsThatTheEnvironmentCanSupplyAreOptional() {
        assertEquals(
                List.of(
                        Map.of("name", "host", "typeText", "String", "defaultText", "", "separator", ", "),
                        Map.of("name", "username", "typeText", "String?", "defaultText", " = nil", "separator", "")),
                decide(true).get("parameters"));
    }

    @Test
    void credentialsAreRequiredWithoutTheEnvironment() {
        assertEquals(
                List.of(
                        Map.of("name", "host", "typeText", "String", "defaultText", "", "separator", ", "),
                        Map.of("name", "username", "typeText", "String", "defaultText", "", "separator", "")),
                decide(false).get("parameters"));
    }

    @Test
    void theBlocksFollowWhereTheCredentialsComeFrom() {
        assertEquals(List.of(true), decide(true).get("environmentBacked"));
        assertEquals(List.of(), decide(true).get("explicitOnly"));
        assertEquals(List.of(true), decide(false).get("explicitOnly"));
    }

    @Test
    void theInitializerOverridesTheBaseClassOnlyForBasicBearerAndDigest() {
        assertEquals("override ", decide(false, "BasicAuthenticator").get("overrideKeyword"));
        assertEquals("override ", decide(false, "BearerAuthenticator").get("overrideKeyword"));
        assertEquals("override ", decide(false, "DigestAuthenticator").get("overrideKeyword"));
        assertEquals("", decide(false, OAUTH).get("overrideKeyword"));
    }

    @Test
    void theInitializerThrowsWhenItValidatesOrTakesAnEnvironmentCredential() {
        assertEquals(" throws", decide(false, "BasicAuthenticator").get("throwsClause"));
        assertEquals(" throws", decide(true, OAUTH).get("throwsClause"));
        assertEquals("", decide(false, OAUTH).get("throwsClause"));
    }

    @Test
    void theBaseCallIsTriedOnlyWhenTheInitializerValidates() {
        assertTrue(((String) java.util.Objects.requireNonNull(decide(false, "BasicAuthenticator").get("superInit"))).startsWith("try super.init("));
        assertTrue(((String) java.util.Objects.requireNonNull(decide(false, OAUTH).get("superInit"))).startsWith("super.init("));
    }
}
