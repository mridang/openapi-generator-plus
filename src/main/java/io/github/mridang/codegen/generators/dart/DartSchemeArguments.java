package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;

/** The arguments a Dart scheme authenticator passes to the runtime class of its kind. */
final class DartSchemeArguments {

    /** The files the wrapper imports. */
    static final SchemeArguments IMPORTS = SchemeArguments.builder()
            .kind(SchemeKind.BASIC, "basic_authenticator.dart")
            .kind(SchemeKind.DIGEST, "digest_authenticator.dart")
            .kind(SchemeKind.BEARER, "dart:async", "bearer_authenticator.dart")
            .kind(SchemeKind.API_KEY, "api_key_authenticator.dart", "api_key_location.dart")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "oauth2_client_credentials_authenticator.dart")
            .kind(SchemeKind.PASSWORD, "oauth2_password_authenticator.dart")
            .kind(SchemeKind.AUTHORIZATION_CODE, "oauth2_authorization_code_authenticator.dart")
            .kind(SchemeKind.IMPLICIT, "oauth2_implicit_authenticator.dart")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "oauth2_device_authorization_authenticator.dart")
            .kind(SchemeKind.OPENID_CONNECT, "openid_connect_authenticator.dart")
            .build();

    /** The named parameters of the wrapper's constructor. */
    static final SchemeArguments SIGNATURE = SchemeArguments.builder()
            .kind(SchemeKind.BASIC, "required String host, String? username, String? password, ",
                    "(String username, String password) Function()? credentialsProvider, Map<String, String>? environment")
            .kind(SchemeKind.DIGEST, "required String host, String? username, String? password, ",
                    "Map<String, String>? environment")
            .kind(SchemeKind.BEARER, "required String host, String? token, ",
                    "FutureOr<String> Function()? tokenProvider, Map<String, String>? environment")
            .kind(SchemeKind.API_KEY, "required String host, String? apiKey, String Function()? apiKeyProvider, ",
                    "Map<String, String>? environment")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "required String host, String? clientId, String? clientSecret, ",
                    "Map<String, String>? environment")
            .kind(SchemeKind.PASSWORD, "required String host, String? clientId, String? clientSecret, ",
                    "String? username, String? password, Map<String, String>? environment")
            .kind(SchemeKind.AUTHORIZATION_CODE, "required String host, String? clientId, String? clientSecret, ",
                    "String? redirectUri, Map<String, String>? environment")
            .kind(SchemeKind.IMPLICIT, "required String host, String? clientId, Map<String, String>? environment")
            .kind(SchemeKind.DEVICE_AUTHORIZATION,
                    "required String host, String? clientId, Map<String, String>? environment")
            .kind(SchemeKind.OPENID_CONNECT, "required String host, String? clientId, String? clientSecret, ",
                    "String? redirectUri, Map<String, String>? environment")
            .build();

    /** The arguments of the runtime class; an absent refresh URL leaves the runtime's own default. */
    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> DartModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)))
            .keyLiteral(name -> "'" + DartModelDescriptor.DESCRIPTOR.stringBody(name) + "'")
            .location(in -> NamingConvention.CAMEL_CASE.apply(in != null ? in.toLowerCase(Locale.ROOT) : "header"))
            .scopes(BetterDartCodegen::formatDartScopes)
            .kind(SchemeKind.BASIC, "host: host, username: username, password: password, ",
                    "credentialsProvider: credentialsProvider, environment: environment")
            .kind(SchemeKind.DIGEST, "host: host, username: username, password: password, environment: environment")
            .kind(SchemeKind.BEARER, "host: host, token: token, tokenProvider: tokenProvider, environment: environment")
            .kind(SchemeKind.API_KEY, "host: host, keyParamName: {keyParamName}",
                    ", apiKey: apiKey, apiKeyProvider: apiKeyProvider, location: ApiKeyLocation.{location}",
                    ", environment: environment")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host: host, clientId: clientId, clientSecret: clientSecret",
                    ", tokenUrl: {tokenUrl}, scopes: {scopes}, environment: environment")
            .kind(SchemeKind.PASSWORD, "host: host, clientId: clientId, clientSecret: clientSecret, tokenUrl: {tokenUrl}",
                    ", refreshUrl: {refreshUrl}",
                    ", username: username, password: password, scopes: {scopes}, environment: environment")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host: host, clientId: clientId, clientSecret: clientSecret, ",
                    "authorizationUrl: {authorizationUrl}, tokenUrl: {tokenUrl}, redirectUri: redirectUri, scopes: {scopes}",
                    ", refreshUrl: {refreshUrl}",
                    ", environment: environment")
            .kind(SchemeKind.IMPLICIT, "host: host, clientId: clientId, authorizationUrl: {authorizationUrl}",
                    ", scopes: {scopes}, environment: environment")
            .kind(SchemeKind.DEVICE_AUTHORIZATION,
                    "host: host, clientId: clientId, deviceAuthorizationUrl: {authorizationUrl}",
                    ", tokenUrl: {tokenUrl}, scopes: {scopes}, refreshUrl: {refreshUrl|null}, environment: environment")
            .kind(SchemeKind.OPENID_CONNECT, "host: host, openIdConnectUrl: {openIdConnectUrl}",
                    ", clientId: clientId, clientSecret: clientSecret, redirectUri: redirectUri, scopes: []",
                    ", environment: environment")
            .build();

    private DartSchemeArguments() {
    }
}
