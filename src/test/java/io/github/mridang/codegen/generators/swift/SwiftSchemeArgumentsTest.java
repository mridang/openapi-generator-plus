package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SwiftSchemeArgumentsTest {

    private static Map<String, Object> decide(boolean environmentBacked) {
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put("hasEnvVars", environmentBacked);
        SwiftSchemeArguments.decide(ctx, new SchemeAuthSpec("scheme", "Scheme", "", "BasicAuthenticator", false,
                List.of("host", "username"), null, null, null, null, null, null, null));
        return ctx;
    }

    @Test
    void credentialsThatTheEnvironmentCanSupplyAreOptional() {
        assertEquals(
                List.of(
                        Map.of("name", "host", "optional", List.of(), "defaulted", List.of(), "separator", ", "),
                        Map.of("name", "username", "optional", List.of(true), "defaulted", List.of(true), "separator", "")),
                decide(true).get("parameters"));
    }

    @Test
    void theBlocksFollowWhereTheCredentialsComeFrom() {
        assertEquals(List.of(true), decide(true).get("environmentBacked"));
        assertEquals(List.of(), decide(true).get("explicitOnly"));
        assertEquals(List.of(true), decide(false).get("explicitOnly"));
    }
}
