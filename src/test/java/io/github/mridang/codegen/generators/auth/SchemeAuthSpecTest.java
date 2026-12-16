package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SchemeAuthSpecTest {

  private static SchemeAuthSpec spec() {
    return new SchemeAuthSpec(
        "sso", "Sso", "Password", "OAuth2PasswordAuthenticator", true, List.of("host"),
        null, null, null, null, null, null, null);
  }

  @Test
  void theKindFollowsTheBaseClass() {
    assertEquals(SchemeKind.PASSWORD, spec().kind());
  }

  @Test
  void theClassNameJoinsSchemeAndFlow() {
    assertEquals("SsoPasswordAuthenticator", spec().className());
  }

  @Test
  void theFileStemIsTheClassNameInSnakeCase() {
    assertEquals("sso_password_authenticator", spec().fileStem());
  }

  @Test
  void anAdditionalFlowIsNotPrimary() {
    assertTrue(spec().isPrimary());
    assertFalse(spec().asAdditional().isPrimary());
  }
}
