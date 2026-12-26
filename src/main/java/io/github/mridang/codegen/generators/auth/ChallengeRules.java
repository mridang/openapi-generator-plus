package io.github.mridang.codegen.generators.auth;

import java.util.List;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/**
 * The rules of the challenge callback, decided once for the twelve SDKs (D1124). A template prints
 * them from {@code challenges} and never writes a status, a message or a sentence itself.
 */
public final class ChallengeRules {

    /** The key the templates read the rules under. */
    public static final String KEY = "challenges";

    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    private static final int REMEMBERED_ANSWERS = 16;

    private static final List<String> HEADERS = List.of(
            "Bearer error=\"insufficient_user_authentication\", error_description=\"Sign in again\","
                    + " acr_values=\"urn:mfa urn:hardware\", max_age=\"300\"",
            "Bearer realm=\"orders\", error=\"insufficient_scope\", scope=\"orders:read orders:write\"",
            "Bearer realm=orders, error=invalid_token, max_age=60",
            "bEaReR ERROR=\"insufficient_scope\", Scope=\"a\"",
            "Basic realm=\"files\", Bearer error=\"insufficient_scope\", scope=\"a\"",
            "Negotiate, Basic realm=\"files\"",
            "Negotiate YIIB/a+b==, Bearer error=\"invalid_token\"",
            "Bearer realm=\"a \\\"quoted\\\" name, with a comma\", error=\"invalid_token\"",
            "Bearer realm = \"spaced\" ,, error = invalid_token",
            "Bearer realm=\"no commas\" error=\"invalid_token\" scope=\"a b\"",
            "Bearer error=\"first\", error=\"second\"",
            "Bearer error=\"\", scope=\"a\"",
            "Bearer max_age=\"soon\"",
            "Bearer max_age=\"-1\"",
            "Bearer max_age=\"4000000000\"",
            "Bearer error=\"never closed, scope=a",
            "Bearer error=\"ends with a backslash\\",
            "Bearer @ error=\"invalid_token\"",
            "error=\"no scheme\", Bearer scope=\"a\"",
            "=\"stray\", Bearer scope=\"a\"",
            "Bearer",
            " , ,",
            "");

    /**
     * One header of the parser tests and what every SDK reads from it.
     *
     * @param header the header value
     * @param expected one text per challenge, joined by a semicolon, each the scheme, the realm, the error,
     *     the description, the scope, the acr_values and the max_age joined by a bar, a dash for an absent one
     */
    public record Case(String header, String expected) {

        /** The header as a double-quoted literal; it holds nothing that any of the languages interpolates. */
        public String headerLiteral() {
            return literal(header);
        }

        /** The expected text as a double-quoted literal. */
        public String expectedLiteral() {
            return literal(expected);
        }

        private static String literal(String text) {
            return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
        }
    }

    /**
     * The headers the parser tests of every SDK read.
     *
     * @return the cases, with the expected result of {@link AuthenticationChallenge#parse}
     */
    public List<Case> cases() {
        return HEADERS.stream().map(header -> new Case(header, summary(header))).toList();
    }

    private static String summary(String header) {
        return AuthenticationChallenge.parse(header).stream()
                .map(challenge -> String.join("|",
                        challenge.scheme(),
                        orDash(challenge.parameters().get("realm")),
                        orDash(challenge.parameters().get("error")),
                        orDash(challenge.parameters().get("error_description")),
                        orDash(challenge.parameters().get("scope")),
                        orDash(challenge.parameters().get("acr_values")),
                        orDash(challenge.maxAge())))
                .collect(Collectors.joining(";"));
    }

    private static String orDash(@Nullable Object value) {
        return value == null ? "-" : value.toString();
    }

    /** The status of a refused credential, whose challenge the callback answers. */
    public int unauthorizedStatus() {
        return UNAUTHORIZED;
    }

    /** The status of a credential that is not enough, whose challenge the callback answers. */
    public int forbiddenStatus() {
        return FORBIDDEN;
    }

    /** How many answered challenges an authenticator remembers for the calls that were under way. */
    public int rememberedAnswers() {
        return REMEMBERED_ANSWERS;
    }

    /** The error text of a 2xx answer of the authorization server that is not a JSON object. */
    public String notAnObjectMessage() {
        return "The authorization server did not answer with a JSON object";
    }

    /** The paragraph of the documentation that opens the section on step-up authentication. */
    public String stepUpText() {
        return "An API can refuse a call and say what would make it succeed: `insufficient_user_authentication` asks"
                + " the user to sign in again, with a stronger method or more recently (RFC 9470), and"
                + " `insufficient_scope` asks for a token with more scopes (RFC 6750). Set a challenge callback on the"
                + " authenticator to answer it. The callback is given the challenge of the `WWW-Authenticate` header, the"
                + " description of the call and a client for the authorization server. When it returns an authenticator, the"
                + " SDK sends the call once more with those credentials and keeps them for later calls. When it returns"
                + " nothing, the caller gets the error of the API.";
    }

    /** The paragraph that closes the section on step-up authentication: the limits of the callback. */
    public String limitsText() {
        return "Calls that meet the same challenge at the same time wait for one run of the callback and share its"
                + " answer, and the time it takes does not count against the timeout of the call. An error it raises"
                + " reaches the caller. A call is sent again once at most, and never when its body can be sent only once or"
                + " when it carries its own `Authorization` header. When the API later refuses the new credentials with"
                + " 401 and the callback returns nothing, the authenticator goes back to its own. The callback must not"
                + " use the client it answers for.";
    }

    /** The paragraph of the documentation that opens the section on CIBA. */
    public String cibaText() {
        return "With CIBA the user approves a sign-in on another device, such as a phone, while the call waits. The SDK"
                + " has no authenticator for it, because an OpenAPI document cannot describe it, but a challenge callback"
                + " is enough to build one. The callback below asks the authorization server to contact the user, then"
                + " polls the token endpoint at the pace the server sets and returns the new token. Set it on the"
                + " authenticator as in the section above. The client it is given"
                + " posts forms over the transport of the SDK, with its proxy, TLS and timeout settings, sends each form"
                + " once and raises the OAuth 2 server error for a refusal. The recipe waits through the call, so a test"
                + " can replace the wait.";
    }
}
