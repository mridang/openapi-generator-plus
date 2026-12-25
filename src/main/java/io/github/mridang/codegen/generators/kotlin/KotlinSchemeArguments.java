package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;

/** The arguments a Kotlin scheme authenticator passes to the runtime class of its kind. */
final class KotlinSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> KotlinModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)))
            .keyLiteral(name -> "\"" + KotlinModelDescriptor.DESCRIPTOR.stringBody(name) + "\"")
            .scopes(BetterKotlinCodegen::formatKotlinScopes)
            .credential(BetterKotlinCodegen::resolvedCredential)
            .env((field, names) -> "\"" + names.get(field) + "\"")
            .kind(SchemeKind.BASIC, "host", "username", "password", "{env:username}", "{env:password}")
            .kind(SchemeKind.DIGEST, "host", "username", "password", "{env:username}", "{env:password}")
            .kind(SchemeKind.BEARER, "host", "token?.takeIf { it.isNotEmpty() }", "tokenProvider", "{env:token}")
            .kind(SchemeKind.API_KEY, "host", "{keyParamName}", "apiKey", "ApiKeyLocation.{location}", "apiKeyProvider",
                    "{env:apiKey}")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host", "{credential:clientId}", "{credential:clientSecret}",
                    "{tokenUrl}", "{scopes}")
            .kind(SchemeKind.PASSWORD, "host", "{credential:clientId}", "{credential:clientSecret}", "{tokenUrl}",
                    "{credential:username}", "{credential:password}", "{scopes}", "{refreshUrl|null}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host", "{credential:clientId}", "{credential:clientSecret}",
                    "{authorizationUrl}", "{tokenUrl}", "{credential:redirectUri}", "{scopes}", "{refreshUrl|null}")
            .kind(SchemeKind.IMPLICIT, "host", "{credential:clientId}", "{authorizationUrl}", "{scopes}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "host", "{credential:clientId}", "{authorizationUrl}", "{tokenUrl}",
                    "{scopes}", "{refreshUrl|null}")
            .kind(SchemeKind.OPENID_CONNECT, "host", "{openIdConnectUrl}", "{credential:clientId}",
                    "{credential:clientSecret}", "{credential:redirectUri}", "listOf()")
            .build();

    private KotlinSchemeArguments() {
    }
}
