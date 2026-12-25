package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;

/** The arguments a TypeScript scheme authenticator passes to the runtime class of its kind. */
final class NodeSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> NodeModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)))
            .keyLiteral(name -> name)
            .scopes(BetterNodeCodegen::formatNodeScopes)
            .credential((field, names) -> BetterNodeCodegen.oauthArg(names, field))
            .env((field, names) -> NodeModelDescriptor.DESCRIPTOR.stringLiteral(BetterNodeCodegen.envName(names, field)))
            .kind(SchemeKind.BASIC, "host",
                    "resolveCredential(username, {env:username}, 'Basic auth username')",
                    "resolveCredential(password, {env:password}, 'Basic auth password')")
            .kind(SchemeKind.DIGEST, "host",
                    "resolveCredential(username, {env:username}, 'Digest username')",
                    "resolveCredential(password, {env:password}, 'Digest password')")
            .kind(SchemeKind.BEARER, "host",
                    "typeof token === 'function' ? token : resolveCredential(token, {env:token}, 'Bearer token')")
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
                    "{credential:clientSecret}", "{credential:redirectUri}", "[]")
            .build();

    private NodeSchemeArguments() {
    }
}
