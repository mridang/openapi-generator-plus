package io.github.mridang.codegen.generators.files;

import java.util.EnumSet;
import java.util.Set;

/**
 * The facts a planned file can depend on. A file is written when every condition on its row holds;
 * a condition that is a union of facts (any OAuth2 flow or OpenID Connect) is named here once, so no
 * language combines facts itself.
 */
public enum FileCondition {
    /** The golden test tree is generated (generateTests). */
    TESTS,
    /** The spec-independent unit tests are generated (generateTests or generateUnitTests). */
    UNIT_TESTS,
    /** An optional nullable property of a JSON PATCH body holds three states (threeStateOptional). */
    THREE_STATE,
    /** The quickstart example is generated (generateExamples). */
    EXAMPLES,
    /** A security scheme is HTTP basic. */
    BASIC,
    /** A security scheme is HTTP bearer. */
    BEARER,
    /** A security scheme is an API key. */
    API_KEY,
    /** A security scheme is HTTP digest. */
    DIGEST,
    /** A security scheme declares the client credentials flow. */
    CLIENT_CREDENTIALS,
    /** A security scheme declares the password flow. */
    PASSWORD,
    /** A security scheme declares the authorization code flow. */
    AUTHORIZATION_CODE,
    /** A security scheme declares the implicit flow. */
    IMPLICIT,
    /** A security scheme declares the device authorization flow. */
    DEVICE_AUTHORIZATION,
    /** A security scheme is OpenID Connect. */
    OPENID_CONNECT,
    /** At least one credential field of a scheme defaults from an environment variable. */
    SCHEME_ENV_VARS,
    /** Any OAuth2 flow or OpenID Connect. */
    ANY_OAUTH_OR_OPENID,
    /** A flow that authenticates the client at the token endpoint: client credentials or password. */
    CLIENT_AUTHENTICATED_FLOW,
    /** HTTP basic, HTTP bearer or an API key. */
    ANY_STATIC_SCHEME,
    /** HTTP basic, HTTP bearer, an API key, any OAuth2 flow or OpenID Connect. */
    ANY_SCHEME;

    /** Adds the union conditions that follow from the given facts and returns the closed set. */
    public static Set<FileCondition> close(Set<FileCondition> facts) {
        final EnumSet<FileCondition> closed = EnumSet.noneOf(FileCondition.class);
        closed.addAll(facts);
        if (closed.contains(TESTS)) {
            closed.add(UNIT_TESTS);
        }
        if (closed.contains(CLIENT_CREDENTIALS)
                || closed.contains(PASSWORD)
                || closed.contains(AUTHORIZATION_CODE)
                || closed.contains(IMPLICIT)
                || closed.contains(DEVICE_AUTHORIZATION)
                || closed.contains(OPENID_CONNECT)) {
            closed.add(ANY_OAUTH_OR_OPENID);
        }
        if (closed.contains(CLIENT_CREDENTIALS) || closed.contains(PASSWORD)) {
            closed.add(CLIENT_AUTHENTICATED_FLOW);
        }
        if (closed.contains(BASIC) || closed.contains(BEARER) || closed.contains(API_KEY)) {
            closed.add(ANY_STATIC_SCHEME);
        }
        if (closed.contains(ANY_STATIC_SCHEME) || closed.contains(ANY_OAUTH_OR_OPENID)) {
            closed.add(ANY_SCHEME);
        }
        return closed;
    }
}
