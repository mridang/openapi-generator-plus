package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EnumKindsTest {

  @Test
  @DisplayName("an integer enum with negative members resolves to INTEGER, not a string enum")
  void integerEnumWithNegativeMembersIsInteger() {
    assertEquals(
        EnumValueKind.INTEGER,
        EnumKinds.resolve("integer", List.of(-1, 0, 1)));
  }

  @Test
  @DisplayName("an integer schema holding a fraction is a number enum")
  void integerSchemaWithAFractionIsNumber() {
    assertEquals(
        EnumValueKind.NUMBER,
        EnumKinds.resolve("integer", List.of(1, 2.5)));
  }

  @Test
  @DisplayName("a number schema is a number enum even when every value is whole")
  void numberSchemaIsNumberWhenWhole() {
    assertEquals(
        EnumValueKind.NUMBER,
        EnumKinds.resolve("number", List.of(1, 2)));
  }

  @Test
  @DisplayName("a boolean schema is a boolean enum, and a string value under it is a string")
  void booleanSchemaResolvesToBoolean() {
    assertEquals(
        EnumValueKind.BOOLEAN,
        EnumKinds.resolve("boolean", List.of(true)));
    assertEquals(
        EnumValueKind.STRING,
        EnumKinds.resolve("boolean", List.of("true")));
  }

  @Test
  @DisplayName("a string schema is a string enum whatever its values look like")
  void stringSchemaStaysAString() {
    assertEquals(
        EnumValueKind.STRING,
        EnumKinds.resolve("string", List.of("1", "2")));
  }

  @Test
  @DisplayName("without a type the values decide: booleans, whole numbers, numbers, else strings")
  void untypedValuesDecideTheKind() {
    assertEquals(
        EnumValueKind.BOOLEAN,
        EnumKinds.resolve(null, List.of(true, false)));
    assertEquals(
        EnumValueKind.INTEGER,
        EnumKinds.resolve(null, List.of(-1, 0, 1)));
    assertEquals(
        EnumValueKind.NUMBER,
        EnumKinds.resolve(null, List.of(0.5, 2)));
    assertEquals(
        EnumValueKind.STRING,
        EnumKinds.resolve(null, List.of(1, "two")));
    assertEquals(
        EnumValueKind.STRING,
        EnumKinds.resolve(null, List.of()));
  }

  @Test
  @DisplayName("a null member is ignored, and an empty typed enum takes its type's kind")
  void nullMembersAndEmptyValuesFollowTheType() {
    assertEquals(
        EnumValueKind.INTEGER,
        EnumKinds.resolve("integer", java.util.Arrays.asList(null, 1)));
    assertEquals(
        EnumValueKind.INTEGER,
        EnumKinds.resolve("integer", List.of()));
  }
}
