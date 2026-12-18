package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FileConditionTest {

  @Test
  void testsImplyUnitTests() {
    assertEquals(
        EnumSet.of(FileCondition.TESTS, FileCondition.UNIT_TESTS),
        FileCondition.close(Set.of(FileCondition.TESTS)));
  }

  @Test
  void unitTestsDoNotImplyTests() {
    assertEquals(
        EnumSet.of(FileCondition.UNIT_TESTS), FileCondition.close(Set.of(FileCondition.UNIT_TESTS)));
  }

  @Test
  void aStaticSchemeClosesToTheStaticUnions() {
    for (final FileCondition scheme : new FileCondition[] {FileCondition.BASIC, FileCondition.BEARER, FileCondition.API_KEY}) {
    assertEquals(
        EnumSet.of(scheme, FileCondition.ANY_STATIC_SCHEME, FileCondition.ANY_SCHEME),
        FileCondition.close(Set.of(scheme)));
    }
  }

  @Test
  void aTokenFlowClosesToTheOAuthUnions() {
    for (final FileCondition flow : new FileCondition[] {FileCondition.AUTHORIZATION_CODE, FileCondition.IMPLICIT, FileCondition.DEVICE_AUTHORIZATION, FileCondition.OPENID_CONNECT}) {
    assertEquals(
        EnumSet.of(flow, FileCondition.ANY_OAUTH_OR_OPENID, FileCondition.ANY_SCHEME),
        FileCondition.close(Set.of(flow)));
    }
  }

  @Test
  void aClientAuthenticatedFlowAlsoNeedsTheClientAuthMethod() {
    for (final FileCondition flow : new FileCondition[] {FileCondition.CLIENT_CREDENTIALS, FileCondition.PASSWORD}) {
    assertEquals(
        EnumSet.of(
            flow,
            FileCondition.ANY_OAUTH_OR_OPENID,
            FileCondition.CLIENT_AUTHENTICATED_FLOW,
            FileCondition.ANY_SCHEME),
        FileCondition.close(Set.of(flow)));
    }
  }

  @Test
  void digestAloneClosesToItself() {
    assertEquals(
        EnumSet.of(FileCondition.DIGEST), FileCondition.close(Set.of(FileCondition.DIGEST)));
  }
}
