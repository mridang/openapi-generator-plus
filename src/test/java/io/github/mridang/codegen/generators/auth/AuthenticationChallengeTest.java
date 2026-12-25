package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AuthenticationChallengeTest {

    private static AuthenticationChallenge only(String header) {
        final List<AuthenticationChallenge> challenges = AuthenticationChallenge.parse(header);
        assertEquals(1, challenges.size(), header);
        return challenges.get(0);
    }

    @Test
    void readsTheStepUpChallengeOfRfc9470() {
        final AuthenticationChallenge challenge = only("Bearer error=\"insufficient_user_authentication\","
                + " error_description=\"A different authentication level is required\","
                + " acr_values=\"myACR\", max_age=\"5\"");
        assertEquals("Bearer", challenge.scheme());
        assertEquals("insufficient_user_authentication", challenge.parameters().get("error"));
        assertEquals("myACR", challenge.parameters().get("acr_values"));
        assertEquals(5, challenge.maxAge());
    }

    @Test
    void readsQuotedAndUnquotedValues() {
        assertEquals(Map.of("realm", "a b", "error", "invalid_token"),
                only("Bearer realm=\"a b\", error=invalid_token").parameters());
        assertEquals("say \"hi\", \\ there", only("Bearer realm=\"say \\\"hi\\\", \\\\ there\"").parameters().get("realm"));
        assertEquals("", only("Bearer realm=\"\"").parameters().get("realm"));
    }

    @Test
    void comparesNamesWithoutCaseAndKeepsTheFirst() {
        assertEquals(Map.of("error", "one"), only("Bearer ERROR=\"one\", Error=\"two\"").parameters());
        assertEquals("bEARER", only("bEARER realm=x").scheme());
    }

    @Test
    void readsSeveralChallengesInOrder() {
        final List<AuthenticationChallenge> challenges = AuthenticationChallenge.parse(
                "Digest realm=\"d\", nonce=\"n=1\", qop=\"auth,auth-int\", Negotiate, Bearer scope=\"a\"");
        assertEquals(List.of("Digest", "Negotiate", "Bearer"),
                challenges.stream().map(AuthenticationChallenge::scheme).toList());
        assertEquals(Map.of("realm", "d", "nonce", "n=1", "qop", "auth,auth-int"), challenges.get(0).parameters());
        assertTrue(challenges.get(1).parameters().isEmpty());
        assertEquals("a", challenges.get(2).parameters().get("scope"));
    }

    @Test
    void skipsAToken68() {
        final List<AuthenticationChallenge> challenges =
                AuthenticationChallenge.parse("Negotiate YII/b+c==, Bearer error=x");
        assertEquals(2, challenges.size());
        assertTrue(challenges.get(0).parameters().isEmpty());
        assertEquals("x", challenges.get(1).parameters().get("error"));
    }

    @Test
    void keepsWhatItCanReadOfAMalformedHeader() {
        assertEquals("open, scope=a", only("Bearer error=\"open, scope=a").parameters().get("error"));
        assertEquals("x", only("Bearer @ error=x").parameters().get("error"));
        assertEquals(Map.of("scope", "a"), only("error=x, Bearer scope=a").parameters());
        assertEquals(Map.of("scope", "a b", "error", "x"), only("Bearer scope=\"a b\" error=x").parameters());
        assertEquals("Bearer", only("Bearer realm=a Basic").scheme());
    }

    @Test
    void neverFails() {
        for (final String header : List.of("", " ", ",", "=", "\"", "\\", "==,==", "\"open", "a=", "\u0000\u00e9")) {
            assertNotNull(AuthenticationChallenge.parse(header));
            assertNotNull(AuthenticationChallenge.parse("Bearer " + header));
            assertNotNull(AuthenticationChallenge.parse("Bearer error=" + header));
        }
    }

    @Test
    void aMaxAgeThatIsNoNumberOfSecondsIsAbsent() {
        for (final String value : List.of("soon", "-1", "1.5", "4000000000", "", "+5")) {
            assertNull(only("Bearer max_age=\"" + value + "\"").maxAge(), value);
        }
    }

    @Test
    void theCallbackAnswersTheFirstChallengeThatNamesAnError() {
        final AuthenticationChallenge chosen = AuthenticationChallenge.toAnswer(
                AuthenticationChallenge.parse("Basic realm=x, Bearer error=y, Custom error=z"));
        assertNotNull(chosen);
        assertEquals("Bearer", chosen.scheme());
        final AuthenticationChallenge first =
                AuthenticationChallenge.toAnswer(AuthenticationChallenge.parse("Basic realm=x, Bearer realm=y"));
        assertNotNull(first);
        assertEquals("Basic", first.scheme());
        assertNull(AuthenticationChallenge.toAnswer(List.of()));
    }
}
