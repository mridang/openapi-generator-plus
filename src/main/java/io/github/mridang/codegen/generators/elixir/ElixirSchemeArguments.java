package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import java.util.Locale;

/** The arguments a Elixir scheme authenticator passes to the runtime class of its kind. */
final class ElixirSchemeArguments {

    /**
     * The refresh URL is the {@code refresh_url} keyword option, written without brackets, which is the form
     * mix format settles on; the positional parameters end at the scopes list.
     */
    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(ElixirModelDescriptor.DESCRIPTOR::stringLiteral)
            .keyLiteral(ElixirModelDescriptor.DESCRIPTOR::stringLiteral)
            .location(in -> in != null ? in.toLowerCase(Locale.ROOT) : "header")
            .scopes(BetterElixirCodegen::formatElixirScopes)
            .kind(SchemeKind.BASIC, "host", "username", "password")
            .kind(SchemeKind.DIGEST, "host", "username", "password")
            .kind(SchemeKind.BEARER, "host", "token")
            .kind(SchemeKind.API_KEY, "host", "{keyParamName}", "api_key", ":{location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host", "client_id", "client_secret", "{tokenUrl}", "{scopes}")
            .kind(SchemeKind.PASSWORD, "host", "client_id", "client_secret", "{tokenUrl}", "username", "password",
                    "{scopes}", "refresh_url: {refreshUrl}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host", "client_id", "client_secret", "{authorizationUrl}",
                    "{tokenUrl}", "redirect_uri", "{scopes}", "refresh_url: {refreshUrl}")
            .kind(SchemeKind.IMPLICIT, "host", "client_id", "{authorizationUrl}", "{scopes}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "host", "client_id", "{authorizationUrl}", "{tokenUrl}", "{scopes}",
                    "refresh_url: {refreshUrl}")
            .kind(SchemeKind.OPENID_CONNECT, "host", "{openIdConnectUrl}", "client_id", "client_secret", "redirect_uri",
                    "{scopes}")
            .build();

    private ElixirSchemeArguments() {
    }
}
