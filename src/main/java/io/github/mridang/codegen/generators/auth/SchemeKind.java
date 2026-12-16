package io.github.mridang.codegen.generators.auth;

/** The kinds of authenticator a security scheme can get, and what each kind implies. */
public enum SchemeKind {
    BASIC("BasicAuthenticator", true),
    BEARER("BearerAuthenticator", true),
    DIGEST("DigestAuthenticator", true),
    API_KEY("ApiKeyAuthenticator", true),
    CLIENT_CREDENTIALS("OAuth2ClientCredentialsAuthenticator", false),
    PASSWORD("OAuth2PasswordAuthenticator", false),
    AUTHORIZATION_CODE("OAuth2AuthorizationCodeAuthenticator", false),
    IMPLICIT("OAuth2ImplicitAuthenticator", false),
    DEVICE_AUTHORIZATION("OAuth2DeviceAuthorizationAuthenticator", false),
    OPENID_CONNECT("OpenIdConnectAuthenticator", false);

    private final String baseClass;
    private final boolean validatesCredentials;

    SchemeKind(String baseClass, boolean validatesCredentials) {
        this.baseClass = baseClass;
        this.validatesCredentials = validatesCredentials;
    }

    /** The runtime class a scheme's authenticator of this kind extends or wraps. */
    public String baseClass() {
        return baseClass;
    }

    /**
     * Whether the runtime class rejects bad credentials when it is constructed, so constructing it
     * can fail. The OAuth2 and OpenID Connect classes only fail when they fetch a token.
     */
    public boolean validatesCredentials() {
        return validatesCredentials;
    }

    /** The kind whose runtime class is {@code baseClass}. */
    public static SchemeKind ofBaseClass(String baseClass) {
        for (final SchemeKind kind : values()) {
            if (kind.baseClass.equals(baseClass)) {
                return kind;
            }
        }
        throw new IllegalArgumentException("No authenticator kind extends " + baseClass);
    }
}
