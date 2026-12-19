package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SensitiveValuesTest {

  @Test
  @DisplayName("the type, accessor and placeholder are the same in every SDK")
  void sharedNames() {
    assertEquals("SecretString", SensitiveValues.TYPE_NAME);
    assertEquals("expose", SensitiveValues.ACCESSOR);
    assertEquals("***", SensitiveValues.PLACEHOLDER);
  }

  @Test
  @DisplayName("every always-sensitive header is sensitive in any letter case")
  void alwaysSensitiveHeaders() {
    for (final String name :
        List.of(
            "Authorization",
            "PROXY-AUTHORIZATION",
            "cookie",
            "Set-Cookie",
            "WWW-Authenticate",
            "proxy-authenticate")) {
      assertTrue(SensitiveValues.isSensitiveHeader(name, List.of()), name);
    }
  }

  @Test
  @DisplayName("a header whose name contains key, token or secret is sensitive")
  void wordHeaders() {
    assertTrue(SensitiveValues.isSensitiveHeader("X-Api-Key", List.of()));
    assertTrue(SensitiveValues.isSensitiveHeader("X-Auth-Token", List.of()));
    assertTrue(SensitiveValues.isSensitiveHeader("X-Client-SECRET", List.of()));
  }

  @Test
  @DisplayName("an ordinary header is not sensitive")
  void ordinaryHeaders() {
    assertFalse(SensitiveValues.isSensitiveHeader("Accept", List.of()));
    assertFalse(SensitiveValues.isSensitiveHeader("Content-Type", List.of()));
  }

  @Test
  @DisplayName("a name the spec or caller adds is sensitive in any letter case")
  void extraNames() {
    assertFalse(SensitiveValues.isSensitiveHeader("X-Session", List.of()));
    assertTrue(SensitiveValues.isSensitiveHeader("x-session", List.of("X-Session")));
    assertTrue(SensitiveValues.isSensitiveHeader("X-Session", List.of("x-session")));
  }

  @Test
  @DisplayName("a missing header name is not sensitive and a null extra list is accepted")
  void nullInputs() {
    assertFalse(SensitiveValues.isSensitiveHeader(null, List.of()));
    assertTrue(SensitiveValues.isSensitiveHeader("Authorization", null));
    assertFalse(SensitiveValues.isSensitiveHeader("Accept", null));
  }

  @Test
  @DisplayName("only format password marks a value as a secret, not writeOnly alone")
  void secretFormat() {
    assertTrue(SensitiveValues.isSecretFormat("password"));
    assertFalse(SensitiveValues.isSecretFormat("byte"));
    assertFalse(SensitiveValues.isSecretFormat(null));
  }

  @Test
  @DisplayName("the SecretString template ships for each language that has it")
  void secretTemplatesExist() {
    for (final String lang :
        List.of(
            "java", "kotlin", "csharp", "dart", "python", "ruby", "php", "node", "go", "rust",
            "swift", "elixir")) {
      final String path = "/templates/" + lang + "/secret_string.mustache";
      assertNotNull(getClass().getResource(path), path);
    }
  }

  @Test
  void theAccessorIsCapitalisedOnlyWhereTheLanguageCapitalisesPublicMethods() {
    assertEquals("Expose", SensitiveValues.accessorFor("csharp"));
    assertEquals("Expose", SensitiveValues.accessorFor("go"));
    assertEquals("expose", SensitiveValues.accessorFor("java"));
    assertEquals("expose", SensitiveValues.accessorFor("elixir"));
  }

  @Test
  void theTemplateRowsListEveryAlwaysSensitiveNameAndWord() {
    assertEquals(
        java.util.List.of(
            "authorization", "cookie", "proxy-authenticate", "proxy-authorization", "set-cookie",
            "www-authenticate"),
        SensitiveValues.headerNameRows().stream().map(r -> (String) r.get("name")).collect(java.util.stream.Collectors.toList()));
    assertEquals(
        java.util.List.of("key", "secret", "token"),
        SensitiveValues.headerWordRows().stream().map(r -> (String) r.get("word")).collect(java.util.stream.Collectors.toList()));
    assertEquals(", ", SensitiveValues.headerWordRows().get(0).get("comma"));
    assertEquals("|", SensitiveValues.headerWordRows().get(1).get("pipe"));
    assertEquals(" ", SensitiveValues.headerNameRows().get(0).get("space"));
    assertEquals(" || ", SensitiveValues.headerWordRows().get(0).get("or"));
    assertEquals("", SensitiveValues.headerWordRows().get(2).get("comma"));
    assertEquals("", SensitiveValues.headerWordRows().get(2).get("or"));
  }
}
