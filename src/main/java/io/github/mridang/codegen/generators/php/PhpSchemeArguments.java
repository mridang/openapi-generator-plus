package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;

/** The arguments a PHP scheme authenticator passes to the runtime class of its kind. */
final class PhpSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .nonNullLiteral(BetterPHPCodegen::toPhpStringLiteral)
            .keyLiteral(BetterPHPCodegen::toPhpStringLiteral)
            .scopes(BetterPHPCodegen::formatPhpScopes)
            .kind(SchemeKind.BASIC, "$host", "$username", "$password")
            .kind(SchemeKind.DIGEST, "$host", "$username", "$password")
            .kind(SchemeKind.BEARER, "$host", "$token")
            .kind(SchemeKind.API_KEY, "$host", "{keyParamName}", "$apiKey", "ApiKeyLocation::{location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "$host", "$clientId", "$clientSecret", "{tokenUrl}", "{scopes}")
            .kind(SchemeKind.PASSWORD, "$host", "$clientId", "$clientSecret", "{tokenUrl}", "$username", "$password",
                    "{scopes}", "{refreshUrl|null}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "$host", "$clientId", "$clientSecret", "{authorizationUrl}",
                    "{tokenUrl}", "$redirectUri", "{scopes}", "{refreshUrl|null}")
            .kind(SchemeKind.IMPLICIT, "$host", "$clientId", "{authorizationUrl}", "{scopes}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "$host", "$clientId", "{authorizationUrl}", "{tokenUrl}", "{scopes}",
                    "{refreshUrl|null}")
            .kind(SchemeKind.OPENID_CONNECT, "$host", "{openIdConnectUrl}", "$clientId", "$clientSecret",
                    "$redirectUri", "[]")
            .build();

    private PhpSchemeArguments() {
    }
}
