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
                List.of(
                        Map.of("name", "host", "kind", "host"),
                        Map.of("name", "token", "kind", "credential", "variable", "API_TOKEN")));
        context.put("superArgs", List.of("host", "token"));
        KotlinFileViews.authenticator(context);
        assertEquals(
                List.of(
                        Map.of(
                                "name", "host", "kind", "host", "separator", "",
                                "declaredType", "String", "doc", "the base URL of the API"),
                        Map.of(
                                "name", "token", "kind", "credential", "variable", "API_TOKEN", "separator", ", ",
                                "declaredType", "String? = null",
                                "doc", "the token credential; left out, it is read once from `API_TOKEN` "
                                        + "(an empty value counts as unset)")),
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
        context.put("hasEnvVars", true);
        KotlinFileViews.authenticator(context);
        assertEquals(
                List.of("@throws IllegalArgumentException if a credential is neither passed nor set in its variable"),
                context.get("ktThrowing"));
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
        for (final String key : List.of("ktStatusDocs", "ktStatusParameters", "ktStatusArguments")) {
            assertEquals(List.of(), context.get(key), key);
        }
        context.put("parentIsFamily", true);
        KotlinFileViews.errorSchema(context);
        assertEquals(
                List.of("@param statusCode the HTTP status code of the response"), context.get("ktStatusDocs"));
        assertEquals(List.of("statusCode: Int,"), context.get("ktStatusParameters"));
        assertEquals(List.of("statusCode,"), context.get("ktStatusArguments"));
    }

    @Test
    void theStatusArgumentIsPassedToTheParentOnlyUnderAFamily() {
        final Map<String, Object> context = new HashMap<>();
        KotlinFileViews.errorSchema(context);
        assertEquals("", context.get("superStatusArgument"));
        context.put("parentIsFamily", true);
        KotlinFileViews.errorSchema(context);
        assertEquals("statusCode, ", context.get("superStatusArgument"));
    }

    @Test
    void theDeclaredTypeOfAnAuthenticatorParameterFollowsItsKind() {
        assertEquals("String", KotlinFileViews.declaredType("host"));
        assertEquals("String? = null", KotlinFileViews.declaredType("credential"));
        assertEquals("(suspend () -> String)? = null", KotlinFileViews.declaredType("provider"));
        assertEquals("", KotlinFileViews.declaredType("other"));
        assertEquals("", KotlinFileViews.declaredType(null));
    }

    @Test
    void theHostDocOfAnAuthenticatorParameterIsTheBaseUrlText() {
        assertEquals("the base URL of the API", KotlinFileViews.parameterDoc(Map.of("kind", "host")));
    }

    @Test
    void theCredentialDocOfAnAuthenticatorParameterNamesItsVariable() {
        assertEquals(
                "the clientId credential; left out, it is read once from `CLIENT_ID` (an empty value counts as unset)",
                KotlinFileViews.parameterDoc(Map.of("kind", "credential", "name", "clientId", "variable", "CLIENT_ID")));
    }

    @Test
    void theProviderDocOfAnAuthenticatorParameterSaysWhenItIsUsed() {
        assertEquals(
                "returns the current credential on every request, used when neither the argument nor the "
                        + "environment variable is set",
                KotlinFileViews.parameterDoc(Map.of("kind", "provider")));
    }

    @Test
    void anAuthenticatorParameterOfAnyOtherKindHasNoDoc() {
        assertEquals("", KotlinFileViews.parameterDoc(Map.of("kind", "other")));
    }
}
