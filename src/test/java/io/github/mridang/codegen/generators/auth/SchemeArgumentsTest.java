package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;

class SchemeArgumentsTest {

    private static SchemeAuthSpec scheme(
            SchemeKind kind, @Nullable String keyName, @Nullable String tokenUrl, @Nullable String refreshUrl) {
        return new SchemeAuthSpec("s", "S", "", kind.baseClass(), false, List.of("host"), keyName, "query",
                tokenUrl, "https://a/authorize", refreshUrl, "https://a/oidc", Map.of("read", "Read"));
    }

    private static SchemeAuthSpec password(@Nullable String refreshUrl) {
        return scheme(SchemeKind.PASSWORD, null, "https://a/o'k/$token", refreshUrl);
    }

    private static SchemeArguments.Builder refreshing(String argument) {
        return SchemeArguments.builder().literal("'", "'").kind(SchemeKind.PASSWORD, "host", argument);
    }

    @Test
    void aUrlIsWrittenThroughTheLiteralFunctionWithoutFurtherSubstitution() {
        assertEquals(List.of("'https://a/o'k/$token'"), SchemeArguments.builder().literal("'", "'")
                .kind(SchemeKind.PASSWORD, "{tokenUrl}").build().of(password(null)));
    }

    @Test
    void anAbsentUrlReachesTheLiteralFunctionAsNull() {
        assertEquals(List.of("'null'"), SchemeArguments.builder().literal("'", "'")
                .kind(SchemeKind.PASSWORD, "{tokenUrl}").build()
                .of(scheme(SchemeKind.PASSWORD, null, null, null)));
    }

    @Test
    void anAbsentUrlIsEmptyForAFunctionThatTakesNoNull() {
        assertEquals(List.of("<>"), SchemeArguments.builder().nonNullLiteral(url -> "<" + url + ">")
                .kind(SchemeKind.PASSWORD, "{tokenUrl}").build()
                .of(scheme(SchemeKind.PASSWORD, null, null, null)));
    }

    @Test
    void theAuthorizationAndDiscoveryUrlsHaveTheirOwnPlaceholders() {
        assertEquals("'https://a/authorize' 'https://a/oidc'", SchemeArguments.builder().literal("'", "'")
                .kind(SchemeKind.PASSWORD, "{authorizationUrl} ", "{openIdConnectUrl}").build()
                .joined(password(null)));
    }

    @Test
    void aDeclaredRefreshUrlIsWritten() {
        assertEquals(List.of("host", "'https://a/r'"), refreshing("{refreshUrl}").build().of(password("https://a/r")));
    }

    @Test
    void anArgumentNamingAnAbsentRefreshUrlIsDropped() {
        assertEquals(List.of("host"), refreshing("refresh_url: {refreshUrl}").build().of(password(null)));
    }

    @Test
    void anAbsentRefreshUrlPrintsItsFallbackWhenTheTableGivesOne() {
        assertEquals(List.of("host", "refresh_url: nil"),
                refreshing("refresh_url: {refreshUrl|nil}").build().of(password(null)));
    }

    @Test
    void theFallbackMayBeAnEmptyStringLiteral() {
        assertEquals(List.of("host", "\"\""), refreshing("{refreshUrl|\"\"}").build().of(password(null)));
    }

    @Test
    void theKeyNameIsWrittenThroughItsOwnFunctionAndIsEmptyWhenAbsent() {
        SchemeArguments table = SchemeArguments.builder().keyLiteral(name -> "[" + name + "]")
                .kind(SchemeKind.API_KEY, "{keyParamName}").build();
        assertEquals(List.of("[X-Key]"), table.of(scheme(SchemeKind.API_KEY, "X-Key", null, null)));
        assertEquals(List.of("[]"), table.of(scheme(SchemeKind.API_KEY, null, null, null)));
    }

    @Test
    void theLocationIsWrittenThroughItsFunction() {
        assertEquals(List.of(":QUERY"), SchemeArguments.builder().location(in -> "QUERY")
                .kind(SchemeKind.API_KEY, ":{location}").build()
                .of(scheme(SchemeKind.API_KEY, "k", null, null)));
    }

    @Test
    void theScopesAreWrittenThroughTheirFunction() {
        assertEquals(List.of("[read]"), SchemeArguments.builder().scopes(scopes -> scopes.keySet().toString())
                .kind(SchemeKind.PASSWORD, "{scopes}").build().of(password(null)));
    }

    @Test
    void aCredentialFieldAndItsVariableAreWrittenThroughTheirFunctions() {
        assertEquals("require(clientId, ID) ID", SchemeArguments.builder()
                .credential((field, names) -> "require(" + field + ", " + names.get(field) + ")")
                .kind(SchemeKind.PASSWORD, "{credential:clientId} {env:clientId}").build()
                .joined(password(null), Map.of("clientId", "ID")));
    }

    @Test
    void aVariableThatIsNotKnownIsRefused() {
        SchemeArguments table = SchemeArguments.builder().kind(SchemeKind.PASSWORD, "{env:clientId}").build();
        assertThrows(NullPointerException.class, () -> table.of(password(null)));
    }

    @Test
    void anUnknownPlaceholderIsRefused() {
        SchemeArguments table = SchemeArguments.builder().kind(SchemeKind.PASSWORD, "{nope}").build();
        assertThrows(IllegalArgumentException.class, () -> table.of(password(null)));
    }

    @Test
    void bracesThatOpenNoPlaceholderAreLiteralText() {
        assertEquals(List.of("token?.takeIf { it.isNotEmpty() }"), SchemeArguments.builder()
                .kind(SchemeKind.PASSWORD, "token?.takeIf { it.isNotEmpty() }").build().of(password(null)));
    }

    @Test
    void aKindTheTableDoesNotListHasNoArguments() {
        assertEquals(List.of(), SchemeArguments.builder().build().of(password(null)));
    }

    @Test
    void joinedConcatenatesWithoutASeparator() {
        assertEquals("a, b", SchemeArguments.builder()
                .kind(SchemeKind.PASSWORD, "a", ", refresh: {refreshUrl}", ", b").build().joined(password(null)));
    }
}
