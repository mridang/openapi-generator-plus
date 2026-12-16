package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.auth.SchemeArguments;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import io.github.mridang.codegen.generators.NamingConvention;
import java.util.Locale;

/** The arguments a C# scheme authenticator passes to the runtime class of its kind. */
final class CSharpSchemeArguments {

    static final SchemeArguments SUPER = SchemeArguments.builder()
            .literal(url -> "new Uri(" + CSharpModelDescriptor.DESCRIPTOR.stringLiteral(String.valueOf(url)) + ")")
            .keyLiteral(name -> "\"" + BetterCSharpCodegen.escapeStringLiteralBody(name) + "\"")
            .location(in -> NamingConvention.PASCAL_CASE.apply(in != null ? in.toLowerCase(Locale.ROOT) : "header"))
            .scopes(BetterCSharpCodegen::formatCSharpScopes)
            .credential((field, names) -> BetterCSharpCodegen.credential(names, field))
            .kind(SchemeKind.BASIC, "host, {credential:username}, {credential:password}")
            .kind(SchemeKind.DIGEST, "host, {credential:username}, {credential:password}")
            .kind(SchemeKind.BEARER, "host, {credential:token}")
            .kind(SchemeKind.API_KEY, "host, {keyParamName}, {credential:apiKey}, ApiKeyLocation.{location}")
            .kind(SchemeKind.CLIENT_CREDENTIALS,
                    "host, {credential:clientId}, {credential:clientSecret}, {tokenUrl}, {scopes}")
            .kind(SchemeKind.PASSWORD, "host, {credential:clientId}, {credential:clientSecret}, {tokenUrl}, ",
                    "{credential:username}, {credential:password}, {scopes}, {refreshUrl|null}")
            .kind(SchemeKind.AUTHORIZATION_CODE, "host, {credential:clientId}, {credential:clientSecret}, ",
                    "{authorizationUrl}, {tokenUrl}, {credential:redirectUri}, {scopes}, {refreshUrl|null}")
            .kind(SchemeKind.IMPLICIT, "host, {credential:clientId}, {authorizationUrl}, {scopes}")
            .kind(SchemeKind.DEVICE_AUTHORIZATION,
                    "host, {credential:clientId}, {authorizationUrl}, {tokenUrl}, {scopes}, {refreshUrl|null}")
            .kind(SchemeKind.OPENID_CONNECT, "host, {openIdConnectUrl}, {credential:clientId}, ",
                    "{credential:clientSecret}, {credential:redirectUri}, []")
            .build();

    private CSharpSchemeArguments() {
    }
}
