package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;

/** The arguments a Swift scheme authenticator passes to the runtime class of its kind. */
final class SwiftSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> SwiftModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)))
            .keyLiteral(name -> "\"" + SwiftModelDescriptor.DESCRIPTOR.stringBody(name) + "\"")
            .location(in -> "." + NamingConvention.CAMEL_CASE.apply(in != null ? in.toLowerCase(Locale.ROOT) : "header"))
            .scopes(BetterSwiftCodegen::formatSwiftScopes)
            .kind(SchemeKind.BASIC, "host: host, username: username, password: password")
            .kind(SchemeKind.DIGEST, "host: host, username: username, password: password")
            .kind(SchemeKind.BEARER, "host: host, token: token")
            .kind(SchemeKind.API_KEY, "host: host, keyParamName: {keyParamName}, apiKey: apiKey, location: {location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS,
                    "host: host, clientID: clientId, clientSecret: clientSecret, tokenURL: {tokenUrl}, scopes: {scopes}")
            .kind(SchemeKind.PASSWORD,
                    "host: host, clientID: clientId, clientSecret: clientSecret, tokenURL: {tokenUrl}",
                    ", username: username, password: password, scopes: {scopes}",
                    ", refreshURL: {refreshUrl}")
            .kind(SchemeKind.AUTHORIZATION_CODE,
                    "host: host, clientID: clientId, clientSecret: clientSecret, authorizationURL: {authorizationUrl}",
                    ", tokenURL: {tokenUrl}, redirectURI: redirectUri, scopes: {scopes}",
                    ", refreshURL: {refreshUrl}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION,
                    "host: host, clientID: clientId, deviceAuthorizationURL: {authorizationUrl}",
                    ", tokenURL: {tokenUrl}, scopes: {scopes}",
                    ", refreshURL: {refreshUrl}")
            .kind(SchemeKind.IMPLICIT,
                    "host: host, clientID: clientId, authorizationURL: {authorizationUrl}, scopes: {scopes}")
            .kind(SchemeKind.OPENID_CONNECT,
                    "host: host, openIDConnectURL: {openIdConnectUrl}, clientID: clientId, clientSecret: clientSecret",
                    ", redirectURI: redirectUri, scopes: []")
            .build();

    private SwiftSchemeArguments() {
    }

    /**
     * Adds what the logicless scheme authenticator template prints to the context of one scheme: the
     * parameters of its initializer as rows with their types and defaults, the call to its base class,
     * the override and throws keywords, and its code blocks as lists of no items or one.
     *
     * @param ctx the context of the scheme, as the shared generator built it
     * @param spec the scheme
     */
    static void decide(Map<String, Object> ctx, SchemeAuthSpec spec) {
        final boolean environmentBacked = Boolean.TRUE.equals(ctx.get("hasEnvVars"));
        final List<String> names = spec.paramNames();
        final List<Map<String, Object>> parameters = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            final String name = names.get(i);
            final boolean optional = environmentBacked && !"host".equals(name);
            parameters.add(Map.of(
                    "name", name,
                    "typeText", optional ? "String?" : "String",
                    "defaultText", optional ? " = nil" : "",
                    "separator", i == names.size() - 1 ? "" : ", "));
        }
        final boolean validates = spec.kind().validatesCredentials();
        // Basic, Bearer, API-key and Digest initializers validate their credentials and
        // throw ConfigurationException; the scheme subclass rethrows. A credential that can
        // come from the environment can be missing, which throws too.
        ctx.put("parameters", parameters);
        ctx.put("superInit", (validates ? "try " : "") + "super.init(" + SUPER.joined(spec) + ")");
        ctx.put("environmentBacked", OptionalBlock.when(environmentBacked));
        ctx.put("explicitOnly", OptionalBlock.when(!environmentBacked));
        ctx.put("schemeDeprecations", OptionalBlock.when(Boolean.TRUE.equals(ctx.get("schemeDeprecated"))));
        ctx.put("metadataUrls", OptionalBlock.of(Boolean.TRUE.equals(ctx.get("hasOAuth2MetadataUrl"))
                ? SwiftModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(ctx.get("oauth2MetadataUrl")))
                : null));
        ctx.put("revocationUrls", OptionalBlock.of(ctx.get("revocationUrlLiteral")));
        /* Basic, Bearer and Digest take the same argument labels as their base class, so the
           initializer of the scheme class overrides the base one. */
        ctx.put("overrideKeyword", spec.kind() == SchemeKind.BASIC
                || spec.kind() == SchemeKind.BEARER
                || spec.kind() == SchemeKind.DIGEST ? "override " : "");
        ctx.put("bearers", OptionalBlock.when(spec.kind() == SchemeKind.BEARER));
        ctx.put("throwsClause", validates || environmentBacked ? " throws" : "");
    }
}
