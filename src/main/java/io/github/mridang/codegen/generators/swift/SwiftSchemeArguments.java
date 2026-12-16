package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;

/** The arguments a Swift scheme authenticator passes to the runtime class of its kind. */
final class SwiftSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> SwiftModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)))
            .keyLiteral(name -> "\"" + BetterSwiftCodegen.escapeSwiftString(name) + "\"")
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
}
