package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;

/** The arguments a Go scheme authenticator passes to the runtime class of its kind. */
final class GoSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> GoModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)))
            .keyLiteral(name -> "\"" + GoModelDescriptor.DESCRIPTOR.stringBody(name) + "\"")
            .location(in -> NamingConvention.PASCAL_CASE.apply(in != null ? in.toLowerCase(Locale.ROOT) : "header"))
            .scopes(BetterGoCodegen::formatGoScopes)
            .kind(SchemeKind.BASIC, "host", "username", "password")
            .kind(SchemeKind.DIGEST, "host", "username", "password")
            .kind(SchemeKind.BEARER, "host", "token")
            .kind(SchemeKind.API_KEY, "host", "{keyParamName}", "apiKey", "ApiKeyLocation{location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host", "clientId", "clientSecret", "{tokenUrl}", "{scopes}")
            .kind(SchemeKind.PASSWORD, "host", "clientId", "clientSecret", "{tokenUrl}", "username", "password",
                    "{scopes}", "{refreshUrl|\"\"}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host", "clientId", "clientSecret", "{authorizationUrl}", "{tokenUrl}",
                    "redirectUri", "{scopes}", "{refreshUrl|\"\"}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "host", "clientId", "{authorizationUrl}", "{tokenUrl}", "{scopes}",
                    "{refreshUrl|\"\"}")
            .kind(SchemeKind.IMPLICIT, "host", "clientId", "{authorizationUrl}", "{scopes}")
            .kind(SchemeKind.OPENID_CONNECT, "host", "{openIdConnectUrl}", "clientId", "clientSecret", "redirectUri",
                    "nil")
            .build();

    private GoSchemeArguments() {
    }
}
