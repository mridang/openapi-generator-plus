package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JavaSchemeViewTest {

    private final Map<String, Object> context = new HashMap<>();

    @Test
    void anOAuthSchemeIsNotAWrapper() {
        context.put("isOAuth", true);
        JavaSchemeView.attachScheme(context);
        assertEquals(List.of(true), context.get("oauthClass"));
        assertEquals(List.of(), context.get("wrapperClass"));
    }

    @Test
    void aCredentialWithAnEnvironmentVariableMayBeNull() {
        context.put("constructorParams", List.of(
                Map.of("name", "user", "type", "String", "hasEnv", true, "envName", "USER"),
                Map.of("name", "pass", "type", "String", "hasEnv", false)));
        context.put("superArgs", List.of("host", "user"));
        JavaSchemeView.attachScheme(context);
        final List<?> credentials = (List<?>) java.util.Objects.requireNonNull(context.get("credentials"));
        final Map<?, ?> first = (Map<?, ?>) credentials.get(0);
        final Map<?, ?> second = (Map<?, ?>) credentials.get(1);
        assertEquals("the user credential; when {@code null} it is read from the {@code USER} environment variable",
                first.get("credentialDoc"));
        assertEquals("the pass credential", second.get("credentialDoc"));
        assertEquals("the a&amp;b credential", JavaSchemeView.credentialDoc("a&b", null));
        assertEquals("", first.get("laterNull"));
        assertEquals("", second.get("nullMark"));
        assertEquals("@Nullable ", first.get("nullMark"));
        assertEquals("", first.get("laterNull"));
        assertEquals(", null", second.get("laterNull"));
        assertEquals(", ", second.get("lead"));
        assertEquals(List.of(Map.of("value", "host", "lead", ""), Map.of("value", "user", "lead", ", ")),
                context.get("baseArguments"));
    }

    @Test
    void aDigestWrapperImplementsTheChallengeAuthenticatorAndOtherWrappersDoNot() {
        context.put("isDigestWrapper", true);
        JavaSchemeView.attachScheme(context);
        assertEquals(" implements ChallengeAuthenticator", context.get("implementsChallenge"));
        assertEquals(List.of(true), context.get("digestParts"));
    }

    @Test
    void aBearerOrBasicWrapperImplementsNoExtraInterface() {
        context.put("isDigestWrapper", false);
        JavaSchemeView.attachScheme(context);
        assertEquals("", context.get("implementsChallenge"));
        assertEquals(List.of(), context.get("digestParts"));
    }

    @Test
    void theStatusesOfAnErrorTypeAreSeparated() {
        context.put("statuses", List.of("404", "409"));
        context.put("parentIsFamily", true);
        JavaSchemeView.attachError(context);
        assertEquals("statusCode, ", context.get("familyStatus"));
        assertEquals(List.of(true), context.get("familyParts"));
        assertEquals(List.of(Map.of("status", "404", "lead", ""), Map.of("status", "409", "lead", ", ")),
                context.get("declaredStatuses"));
    }
}
