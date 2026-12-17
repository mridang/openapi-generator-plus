package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecidedServerTest {

  private static DecidedServer of(Map<String, Object> values) {
    Map<String, Object> data = new HashMap<>(values);
    DecidedServer.attach(data);
    return (DecidedServer) java.util.Objects.requireNonNull(data.get("decided"));
  }

  private static DecidedServer variable(Map<String, Object> values) {
    Map<String, Object> data = new HashMap<>(values);
    DecidedServer.attachVariable(data, "string", "Region", ".value");
    return (DecidedServer) java.util.Objects.requireNonNull(data.get("decided"));
  }

  @Test
  void aServerWithoutDetailsIsNeitherDescribedNamedNorTemplated() {
    DecidedServer server = of(Map.of());
    assertFalse(server.serverDescribed());
    assertFalse(server.serverNamed());
    assertFalse(server.serverTemplated());
    assertFalse(server.variantDescribed());
  }

  @Test
  void anEmptyDescriptionStillDescribesTheServer() {
    assertTrue(of(Map.of("serverDescription", "")).serverDescribed());
  }

  @Test
  void aServerIsNamedAndTemplatedByItsData() {
    DecidedServer server = of(Map.of("serverName", "eu", "hasVariables", true));
    assertTrue(server.serverNamed());
    assertTrue(server.serverTemplated());
  }

  @Test
  void aVariantIsDescribedByTheDecidedFlag() {
    assertTrue(of(Map.of("hasDescription", true)).variantDescribed());
  }

  @Test
  void aFreeVariableIsTextReadAsItIs() {
    DecidedServer free = variable(Map.of("hasEnumValues", false));
    assertFalse(free.variableEnumerated());
    assertEquals("string", free.variableType());
    assertEquals("", free.variableValueSuffix());
    assertEquals(List.of(), free.variableAdmittedValues());
  }

  @Test
  void anEnumeratedVariableTakesItsEnum() {
    DecidedServer region =
        variable(Map.of("hasEnumValues", true, "varEnumValues", List.of("eu"), "varDescription", "r"));
    assertTrue(region.variableEnumerated());
    assertTrue(region.variableDescribed());
    assertEquals("Region", region.variableType());
    assertEquals(".value", region.variableValueSuffix());
    assertEquals(List.of("eu"), region.variableAdmittedValues());
  }

  @Test
  void theDeclaredEnumsAndMembersAreThoseOfTheData() {
    assertEquals(List.of("a"), of(Map.of("serverEnums", List.of("a"))).serverDeclaredEnums());
    assertEquals(List.of("b"), of(Map.of("enumValues", List.of("b"))).variableMembers());
  }
}
