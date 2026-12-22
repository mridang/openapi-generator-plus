package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Feature;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.NameStyle;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Row;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Slot;
import java.util.List;
import org.junit.jupiter.api.Test;

class ShapeMatrixDimensionsTest {

  @Test
  void theCataloguesHaveTheSizesTheDocumentationStates() {
    assertEquals(72, Feature.values().length);
    assertEquals(26, ShapeMatrixDimensions.slots(false).size());
    assertEquals(30, ShapeMatrixDimensions.slots(true).size());
    assertEquals(14, NameStyle.values().length);
  }

  @Test
  void aThreeOnePointOneDocumentLeavesOutTheThreeTwoSlots() {
    for (Slot slot : ShapeMatrixDimensions.slots(false)) {
      assertFalse(slot.since32(), slot + " is a 3.2 slot");
    }
    assertTrue(ShapeMatrixDimensions.slots(true).contains(Slot.STREAMED_ITEM));
  }

  @Test
  void everyFeatureHasADefaultValue() {
    for (Feature feature : Feature.values()) {
      assertNotNull(feature.defaultValue(), feature + " has no default");
      assertNotNull(feature.schema(), feature + " has no schema");
    }
  }

  @Test
  void aFeatureBuildsAFreshSchemaEachTime() {
    assertNotSame(Feature.STRING.schema(), Feature.STRING.schema());
  }

  @Test
  @SuppressWarnings("EnumOrdinal") // the matrix is indexed by ordinal, as its value arrays are
  void theOnlyRefusedPairIsAUnicodeNameAtASlotThatRejectsIt() {
    for (boolean document32 : new boolean[] {false, true}) {
      List<Slot> slots = ShapeMatrixDimensions.slots(document32);
      int refused = 0;
      for (int s = 0; s < slots.size(); s++) {
        for (int n = 0; n < NameStyle.values().length; n++) {
          boolean allowed =
              ShapeMatrixDimensions.allowed(
                  slots, ShapeMatrixDimensions.NAME, n, ShapeMatrixDimensions.SLOT, s);
          boolean unicode = NameStyle.values()[n] == NameStyle.UNICODE;
          assertEquals(
              !(unicode && slots.get(s).rejectsUnicodeNames()),
              allowed,
              slots.get(s) + " with name " + NameStyle.values()[n]);
          if (!allowed) {
            refused++;
          }
        }
      }
      assertEquals(ShapeMatrixDimensions.REJECTED_SLOTS_3_1, refused);
    }
  }

  @Test
  void theRuleIsSymmetricInItsParameterOrder() {
    List<Slot> slots = ShapeMatrixDimensions.slots(false);
    int unicode = List.of(NameStyle.values()).indexOf(NameStyle.UNICODE);
    int component = slots.indexOf(Slot.COMPONENT_ROOT);
    assertEquals(
        ShapeMatrixDimensions.allowed(
            slots, ShapeMatrixDimensions.NAME, unicode, ShapeMatrixDimensions.SLOT, component),
        ShapeMatrixDimensions.allowed(
            slots, ShapeMatrixDimensions.SLOT, component, ShapeMatrixDimensions.NAME, unicode));
  }

  @Test
  void aRowReadsEachParameterIntoItsCatalogue() {
    List<Slot> slots = ShapeMatrixDimensions.slots(false);
    int[] values = {
      List.of(Feature.values()).indexOf(Feature.ENUM_REF),
      slots.indexOf(Slot.PATH_PARAMETER),
      List.of(NameStyle.values()).indexOf(NameStyle.HYPHEN_SUFFIX),
      1,
      0,
      1,
      0
    };
    Row row = ShapeMatrixDimensions.rowOf(7, values, slots);
    assertEquals(7, row.index());
    assertEquals(Feature.ENUM_REF, row.feature());
    assertEquals(Slot.PATH_PARAMETER, row.slot());
    assertEquals(NameStyle.HYPHEN_SUFFIX, row.name());
    assertTrue(row.nullable());
    assertFalse(row.defaulted());
    assertTrue(row.deprecated());
    assertFalse(row.escaped());
  }

  @Test
  void aNullableRowExpectsItsWrapperAndItsFeatureFacts() {
    Row row =
        new Row(
            0,
            Feature.ENUM_REF,
            Slot.PROPERTY_OPTIONAL,
            NameStyle.PLAIN,
            true,
            false,
            false,
            false);
    assertTrue(
        row.expectedFacts(false).containsAll(List.of("ref:AnchorEnum", "anyOf:2", "type:null")));
    assertFalse(row.expectedFacts(false).contains("default"));
  }

  @Test
  void aTupleInAMultipartBodyIsExpectedAsAnArrayInA32Document() {
    Row row =
        new Row(
            0,
            Feature.TUPLE_PREFIX_ITEMS,
            Slot.REQUEST_BODY_MULTIPART,
            NameStyle.PLAIN,
            false,
            false,
            false,
            false);
    assertTrue(row.expectedFacts(true).contains("type:array"));
    assertFalse(row.expectedFacts(true).contains("prefixItems"));
    assertTrue(row.expectedFacts(false).contains("prefixItems"));
  }

  @Test
  void aTupleIsExpectedAsAnArrayInA31DocumentAndAnObjectInA32Document() {
    Row row =
        new Row(
            0,
            Feature.TUPLE_PREFIX_ITEMS,
            Slot.ARRAY_ITEM,
            NameStyle.PLAIN,
            false,
            false,
            false,
            false);
    assertTrue(row.expectedFacts(false).contains("type:array"));
    assertFalse(row.expectedFacts(false).contains("type:object"));
    assertTrue(row.expectedFacts(true).contains("type:object"));
    assertFalse(row.expectedFacts(true).contains("type:array"));
  }

  @Test
  void aNullTypeArrayAndAnOptionalMapHaveTheirOwnFacts() {
    assertTrue(Feature.TYPE_ARRAY_NULL.facts(false).contains("type:null"));
    assertTrue(Feature.NULLABLE_OBJECT_MAP.facts(false).contains("type:null"));
    assertTrue(Feature.NULLABLE_OBJECT_MAP.facts(false).contains("map"));
  }

  @Test
  void aRowReadsBackToTheValuesItWasBuiltFrom() {
    List<Slot> slots = ShapeMatrixDimensions.slots(true);
    int[] values = {3, 5, 2, 1, 0, 1, 0};
    Row row = ShapeMatrixDimensions.rowOf(0, values, slots);
    assertArrayEquals(values, row.values(slots));
  }
}
