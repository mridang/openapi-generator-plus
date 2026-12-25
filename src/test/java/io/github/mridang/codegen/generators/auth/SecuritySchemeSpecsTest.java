package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class SecuritySchemeSpecsTest {

  private final SecuritySchemeSpecs specs = new SecuritySchemeSpecs(name -> null);

  private static SecurityScheme http(String scheme) {
    return new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme(scheme);
  }

  private SchemeKind kindOf(SecurityScheme scheme) {
    return Objects.requireNonNull(specs.primary("a", scheme)).kind();
  }

  @Test
  void httpSchemesMapToTheirKind() {
    assertEquals(SchemeKind.BASIC, kindOf(http("Basic")));
    assertEquals(SchemeKind.BEARER, kindOf(http("bearer")));
    assertEquals(SchemeKind.DIGEST, kindOf(http("digest")));
  }

  @Test
  void anUnsupportedHttpSchemeGetsNoAuthenticator() {
    assertNull(specs.primary("a", http("hoba"), false));
    assertEquals(List.of(), specs.all("a", http("hoba")));
  }

  @Test
  void anApiKeyKeepsItsNameAndLocation() {
    final SchemeAuthSpec spec =
        Objects.requireNonNull(specs.primary(
            "key",
            new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.QUERY)
                .name("api_key")));
    assertEquals(SchemeKind.API_KEY, spec.kind());
    assertEquals("api_key", spec.keyParamName());
    assertEquals(List.of("host", "apiKey"), spec.paramNames());
  }

  @Test
  void everyOAuthFlowGetsAnAuthenticatorAndTheFirstIsPrimary() {
    final SecurityScheme scheme =
        new SecurityScheme()
            .type(SecurityScheme.Type.OAUTH2)
            .flows(
                new OAuthFlows()
                    .implicit(new OAuthFlow().authorizationUrl("https://a"))
                    .clientCredentials(new OAuthFlow().tokenUrl("https://t")));
    final List<SchemeAuthSpec> all = specs.all("sso", scheme);
    assertEquals(
        List.of(SchemeKind.CLIENT_CREDENTIALS, SchemeKind.IMPLICIT),
        all.stream().map(SchemeAuthSpec::kind).collect(Collectors.toList()));
    assertEquals(
        List.of(true, false),
        all.stream().map(SchemeAuthSpec::isPrimary).collect(Collectors.toList()));
  }

  @Test
  void openIdConnectKeepsItsDiscoveryUrl() {
    final SchemeAuthSpec spec =
        Objects.requireNonNull(specs.primary(
            "oidc",
            new SecurityScheme()
                .type(SecurityScheme.Type.OPENIDCONNECT)
                .openIdConnectUrl("https://d")));
    assertEquals(SchemeKind.OPENID_CONNECT, spec.kind());
    assertEquals("https://d", spec.openIdConnectUrl());
  }
}
