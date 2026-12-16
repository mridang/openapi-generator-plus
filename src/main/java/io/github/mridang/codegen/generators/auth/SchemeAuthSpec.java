package io.github.mridang.codegen.generators.auth;

import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * Language-agnostic descriptor for a single OpenAPI security scheme.
 * Built once by {@link SecuritySchemeSpecs} and handed to each language to print.
 */
public final class SchemeAuthSpec {
    private final String schemeName;
    private final String schemeClass;
    private final String oauthSuffix;
    private final String baseClass;
    private final boolean isOAuth;
    private final List<String> paramNames;
    @Nullable private final String keyParamName;
    @Nullable private final String keyIn;
    @Nullable private final String tokenUrl;
    @Nullable private final String authorizationUrl;
    @Nullable private final String refreshUrl;
    @Nullable private final String openIdConnectUrl;
    @Nullable private final Map<String, String> scopes;
    private final boolean primary;

    public SchemeAuthSpec(String schemeName, String schemeClass, String oauthSuffix,
            String baseClass, boolean isOAuth, List<String> paramNames,
            @Nullable String keyParamName, @Nullable String keyIn,
            @Nullable String tokenUrl, @Nullable String authorizationUrl,
            @Nullable String refreshUrl, @Nullable String openIdConnectUrl,
            @Nullable Map<String, String> scopes) {
        this(schemeName, schemeClass, oauthSuffix, baseClass, isOAuth, paramNames,
                keyParamName, keyIn, tokenUrl, authorizationUrl, refreshUrl, openIdConnectUrl,
                scopes, true);
    }

    private SchemeAuthSpec(String schemeName, String schemeClass, String oauthSuffix,
            String baseClass, boolean isOAuth, List<String> paramNames,
            @Nullable String keyParamName, @Nullable String keyIn,
            @Nullable String tokenUrl, @Nullable String authorizationUrl,
            @Nullable String refreshUrl, @Nullable String openIdConnectUrl,
            @Nullable Map<String, String> scopes, boolean primary) {
        this.primary = primary;
        this.schemeName = schemeName;
        this.schemeClass = schemeClass;
        this.oauthSuffix = oauthSuffix;
        this.baseClass = baseClass;
        this.isOAuth = isOAuth;
        this.paramNames = List.copyOf(paramNames);
        this.keyParamName = keyParamName;
        this.keyIn = keyIn;
        this.tokenUrl = tokenUrl;
        this.authorizationUrl = authorizationUrl;
        this.refreshUrl = refreshUrl;
        this.openIdConnectUrl = openIdConnectUrl;
        this.scopes = scopes != null ? Collections.unmodifiableMap(new LinkedHashMap<>(scopes)) : null;
    }

    /**
     * Whether this is the scheme's primary authenticator. A scheme with several OAuth2 flows
     * has one primary authenticator (its first flow, the one the client takes as the credential
     * for the scheme) and one more for each further flow (#91). Registrations that describe the
     * scheme as a whole (the client credentials, the per-scheme tests, the metadata) use only
     * the primary one; the additional classes are written alone.
     */
    public boolean isPrimary() {
        return primary;
    }

    /** This spec as an additional flow's authenticator: the same class, not the scheme's primary. */
    public SchemeAuthSpec asAdditional() {
        return new SchemeAuthSpec(schemeName, schemeClass, oauthSuffix, baseClass, isOAuth,
                paramNames, keyParamName, keyIn, tokenUrl, authorizationUrl, refreshUrl,
                openIdConnectUrl, scopes, false);
    }

    public String schemeName() { return schemeName; }
    public String schemeClass() { return schemeClass; }
    public String oauthSuffix() { return oauthSuffix; }
    public String baseClass() { return baseClass; }
    public boolean isOAuth() { return isOAuth; }
    public List<String> paramNames() { return paramNames; }
    @Nullable public String keyParamName() { return keyParamName; }
    @Nullable public String keyIn() { return keyIn; }
    @Nullable public String tokenUrl() { return tokenUrl; }
    @Nullable public String authorizationUrl() { return authorizationUrl; }
    @Nullable public String refreshUrl() { return refreshUrl; }
    @Nullable public String openIdConnectUrl() { return openIdConnectUrl; }
    @Nullable public Map<String, String> scopes() { return scopes; }

    /** What the authenticator does, decided once from its base class. */
    public SchemeKind kind() {
        return SchemeKind.ofBaseClass(baseClass);
    }

    /** The name of the generated authenticator class. */
    public String className() {
        return schemeClass + oauthSuffix + "Authenticator";
    }

    /** The snake_case stem of the file and module that hold the generated class. */
    public String fileStem() {
        return NamingConvention.SNAKE_CASE.apply(className());
    }
}
