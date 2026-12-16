package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

class SchemeKindTest {

  @Test
  void everyKindIsFoundByItsBaseClass() {
    for (final SchemeKind kind : SchemeKind.values()) {
      assertEquals(kind, SchemeKind.ofBaseClass(kind.baseClass()));
    }
  }

  @Test
  void anUnknownBaseClassIsRefused() {
    assertThrows(IllegalArgumentException.class, () -> SchemeKind.ofBaseClass("Hoba"));
  }

  @Test
  void onlyTheStaticCredentialKindsValidateAtConstruction() {
    final EnumSet<SchemeKind> validating = EnumSet.noneOf(SchemeKind.class);
    for (final SchemeKind kind : SchemeKind.values()) {
      if (kind.validatesCredentials()) {
        validating.add(kind);
      }
    }
    assertEquals(
        EnumSet.of(SchemeKind.BASIC, SchemeKind.BEARER, SchemeKind.DIGEST, SchemeKind.API_KEY),
        validating);
  }
}
