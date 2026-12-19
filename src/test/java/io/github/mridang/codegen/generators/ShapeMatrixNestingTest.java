package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ShapeMatrixNesting.Form;
import io.github.mridang.codegen.generators.ShapeMatrixNesting.Kind;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ShapeMatrixNestingTest {

  /**
   * The allowed chains counted by hand: 8 of depth one, 53 of depth two (five kinds hold any of
   * the eight, nullable holds the seven that are not nullable, a discriminated union holds three)
   * and 339 of depth three (five kinds hold any of the 53, nullable holds the 46 that do not start
   * with a nullable, a discriminated union holds the 14 that start with allOf or a discriminated
   * union).
   */
  private static final int CHAINS = 8 + 53 + 339;

  @Test
  void everyAllowedChainOfOneToThreeWrappersIsListedOnce() {
    List<List<Kind>> chains = ShapeMatrixNesting.chains();
    assertEquals(CHAINS, chains.size());
    assertEquals(CHAINS, new HashSet<>(chains).size());
    assertEquals(8, chains.stream().filter(c -> c.size() == 1).count());
    assertEquals(53, chains.stream().filter(c -> c.size() == 2).count());
    assertEquals(339, chains.stream().filter(c -> c.size() == 3).count());
  }

  @Test
  void aNullableNeverHoldsANullableAndADiscriminatedUnionHoldsOnlyObjects() {
    assertFalse(ShapeMatrixNesting.allowed(List.of(Kind.NULLABLE, Kind.NULLABLE)));
    assertFalse(ShapeMatrixNesting.allowed(List.of(Kind.ARRAY, Kind.NULLABLE, Kind.NULLABLE)));
    assertFalse(ShapeMatrixNesting.allowed(List.of(Kind.DISCRIMINATED_MAPPED, Kind.ARRAY)));
    assertFalse(ShapeMatrixNesting.allowed(List.of(Kind.DISCRIMINATED_UNMAPPED, Kind.ONE_OF)));
    assertFalse(ShapeMatrixNesting.allowed(List.of()));
    assertFalse(
        ShapeMatrixNesting.allowed(List.of(Kind.MAP, Kind.MAP, Kind.MAP, Kind.MAP)));
    assertTrue(ShapeMatrixNesting.allowed(List.of(Kind.DISCRIMINATED_MAPPED, Kind.ALL_OF)));
    assertTrue(
        ShapeMatrixNesting.allowed(
            List.of(Kind.ONE_OF, Kind.DISCRIMINATED_UNMAPPED, Kind.DISCRIMINATED_MAPPED)));
  }

  @Test
  void everyChainIsWrittenInlineAndReferencedUnderItsOwnName() {
    Map<String, Object> schemas = ShapeMatrixNesting.schemas();
    Set<String> names = new HashSet<>();
    for (List<Kind> chain : ShapeMatrixNesting.chains()) {
      for (Form form : Form.values()) {
        String name = ShapeMatrixNesting.name(form, chain);
        assertTrue(names.add(name), name + " is a duplicate");
        assertNotNull(schemas.get(name), name);
      }
    }
    assertEquals(
        "NestRefAllOfOneOfArray",
        ShapeMatrixNesting.name(
            Form.REFERENCED, List.of(Kind.ALL_OF, Kind.ONE_OF, Kind.ARRAY)));
  }

  @Test
  void aReferencedChainReferencesTheNextWrapperAndAnInlineChainHoldsItInside() {
    Map<String, Object> schemas = ShapeMatrixNesting.schemas();
    List<Kind> chain = List.of(Kind.ARRAY, Kind.NULLABLE);
    Map<String, Object> referenced = child(schemas, ShapeMatrixNesting.name(Form.REFERENCED, chain));
    assertEquals(
        "#/components/schemas/NestRefNullable", child(referenced, "items").get("$ref"));
    Map<String, Object> items =
        child(child(schemas, ShapeMatrixNesting.name(Form.INLINE, chain)), "items");
    assertTrue(items.containsKey("anyOf"));
    assertFalse(items.containsKey("$ref"));
  }

  @Test
  void aMappedDiscriminatorMapsItsSiblingAndOnlyAReferencedInner() {
    Map<String, Object> schemas = ShapeMatrixNesting.schemas();
    List<Kind> chain = List.of(Kind.DISCRIMINATED_MAPPED);
    Map<String, Object> referenced =
        child(child(schemas, ShapeMatrixNesting.name(Form.REFERENCED, chain)), "discriminator");
    assertEquals(Set.of("sibling1", "inner1"), child(referenced, "mapping").keySet());
    Map<String, Object> inline =
        child(child(schemas, ShapeMatrixNesting.name(Form.INLINE, chain)), "discriminator");
    assertEquals(Set.of("sibling1"), child(inline, "mapping").keySet());
    Object members = child(schemas, ShapeMatrixNesting.name(Form.INLINE, chain)).get("oneOf");
    List<?> variants = assertInstanceOf(List.class, members);
    Map<?, ?> sibling = assertInstanceOf(Map.class, variants.get(1));
    assertEquals("#/components/schemas/NestSibling1", sibling.get("$ref"));
  }

  @Test
  void noTwoInlineChainsWriteTheSameLeaf() {
    Map<String, Object> schemas = ShapeMatrixNesting.schemas();
    Map<String, Object> array =
        child(
            child(schemas, ShapeMatrixNesting.name(Form.INLINE, List.of(Kind.ARRAY))), "items");
    Map<String, Object> map =
        child(
            child(schemas, ShapeMatrixNesting.name(Form.INLINE, List.of(Kind.MAP))),
            "additionalProperties");
    assertTrue(child(array, "properties").containsKey("fromNestInlineArray"));
    assertTrue(child(map, "properties").containsKey("fromNestInlineMap"));
    assertFalse(array.equals(map));
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> child(Map<String, Object> parent, String key) {
    Object value = parent.get(key);
    assertNotNull(value, key);
    return (Map<String, Object>) value;
  }
}
