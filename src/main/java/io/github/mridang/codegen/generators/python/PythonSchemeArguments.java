package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;

/** The arguments a Python scheme authenticator passes to the runtime class of its kind. */
final class PythonSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> "\"" + PythonModelDescriptor.DESCRIPTOR.stringBody(String.valueOf(url), '"') + "\"")
            .keyLiteral(name -> "\"" + PythonModelDescriptor.DESCRIPTOR.stringBody(name, '"') + "\"")
            .scopes(BetterPythonCodegen::formatPythonScopes)
            .kind(SchemeKind.BASIC, "host", "username", "password")
            .kind(SchemeKind.DIGEST, "host", "username", "password")
            .kind(SchemeKind.BEARER, "host", "token")
            .kind(SchemeKind.API_KEY, "host", "{keyParamName}", "api_key", "ApiKeyLocation.{location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host", "client_id", "client_secret", "{tokenUrl}", "{scopes}")
            .kind(SchemeKind.PASSWORD, "host", "client_id", "client_secret", "{tokenUrl}", "username", "password",
                    "{scopes}", "{refreshUrl|None}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host", "client_id", "client_secret", "{authorizationUrl}",
                    "{tokenUrl}", "redirect_uri", "{scopes}", "{refreshUrl|None}")
            .kind(SchemeKind.IMPLICIT, "host", "client_id", "{authorizationUrl}", "{scopes}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "host", "client_id", "{authorizationUrl}", "{tokenUrl}", "{scopes}",
                    "{refreshUrl|None}")
            .kind(SchemeKind.OPENID_CONNECT, "host", "{openIdConnectUrl}", "client_id", "client_secret", "redirect_uri",
                    "[]")
            .build();

    private PythonSchemeArguments() {
    }
}
