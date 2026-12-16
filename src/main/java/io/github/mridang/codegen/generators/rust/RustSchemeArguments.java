package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;

/** The arguments a Rust scheme authenticator passes to the runtime class of its kind. */
final class RustSchemeArguments {

    /** The wrapper's own parameters, each as {@code name:type}. */
    static final SchemeArguments PARAMETERS = SchemeArguments.builder()
            .kind(SchemeKind.BASIC, "host:&str", "username:&str", "password:&str")
            .kind(SchemeKind.BEARER, "host:&str", "token:&str")
            .kind(SchemeKind.DIGEST, "host:&str", "username:&str", "password:&str")
            .kind(SchemeKind.API_KEY, "host:&str", "api_key:&str")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host:&str", "client_id:&str", "client_secret:&str")
            .kind(SchemeKind.PASSWORD, "host:&str", "client_id:&str", "client_secret:&str", "username:&str",
                    "password:&str")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host:&str", "client_id:&str", "client_secret:&str",
                    "redirect_uri:&str")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "host:&str", "client_id:&str")
            .kind(SchemeKind.IMPLICIT, "host:&str", "client_id:&str")
            .kind(SchemeKind.OPENID_CONNECT, "host:&str", "client_id:&str", "client_secret:&str", "redirect_uri:&str")
            .build();

    /** The arguments of the runtime class. An empty refresh URL means "fall back to the token URL". */
    static final SchemeArguments SUPER = SchemeArguments.builder()
            .nonNullLiteral(RustModelDescriptor.DESCRIPTOR::stringLiteral)
            .keyLiteral(RustModelDescriptor.DESCRIPTOR::stringLiteral)
            .location(in -> NamingConvention.PASCAL_CASE.apply(in != null ? in.toLowerCase(Locale.ROOT) : "header"))
            .scopes(BetterRustCodegen::formatRustScopes)
            .kind(SchemeKind.BASIC, "host", "username", "password")
            .kind(SchemeKind.BEARER, "host", "token")
            .kind(SchemeKind.DIGEST, "host", "username", "password")
            .kind(SchemeKind.API_KEY, "host", "{keyParamName}", "api_key", "ApiKeyLocation::{location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS, "host", "client_id", "client_secret", "{tokenUrl}", "{scopes}")
            .kind(SchemeKind.PASSWORD, "host", "client_id", "client_secret", "{tokenUrl}", "username", "password",
                    "{scopes}", "{refreshUrl|\"\"}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host", "client_id", "client_secret", "{authorizationUrl}",
                    "{tokenUrl}", "redirect_uri", "{scopes}", "{refreshUrl|\"\"}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION, "host", "client_id", "{authorizationUrl}", "{tokenUrl}", "{scopes}",
                    "{refreshUrl|\"\"}")
            .kind(SchemeKind.IMPLICIT, "host", "client_id", "{authorizationUrl}", "{scopes}")
            .kind(SchemeKind.OPENID_CONNECT, "host", "{openIdConnectUrl}", "client_id", "client_secret", "redirect_uri",
                    "vec![]")
            .build();

    private RustSchemeArguments() {
    }
}
