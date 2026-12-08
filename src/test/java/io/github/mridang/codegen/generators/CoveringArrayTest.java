package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class CoveringArrayTest {

  @Test
  void everyPairOfAnUnconstrainedArrayIsInSomeRow() {
    int[] domains = {3, 2, 4};
    CoveringArray.Constraint all = (a, va, b, vb) -> true;
    CoveringArray array = CoveringArray.build(domains, all);
    assertEquals(3 * 2 + 3 * 4 + 2 * 4, array.requiredPairs());
    assertEquals(0, array.forbiddenPairs());
    assertEquals(0, CoveringArray.uncoveredPairs(domains, all, array.rows()));
  }

  @Test
  void aForbiddenPairIsNeverPlacedAndIsCounted() {
    int[] domains = {2, 2};
    CoveringArray.Constraint noBoth = (a, va, b, vb) -> !(va == 1 && vb == 1);
    CoveringArray array = CoveringArray.build(domains, noBoth);
    for (int[] row : array.rows()) {
      assertFalse(
          row[0] == 1 && row[1] == 1,
          "a forbidden pair was placed in " + Arrays.toString(row));
    }
    assertEquals(3, array.requiredPairs());
    assertEquals(1, array.forbiddenPairs());
    assertEquals(0, CoveringArray.uncoveredPairs(domains, noBoth, array.rows()));
  }

  @Test
  void aSingleRowCoversTwoParametersWithOneValueEach() {
    CoveringArray array = CoveringArray.build(new int[] {1, 1}, (a, va, b, vb) -> true);
    assertEquals(1, array.rows().size());
    assertEquals(
        Arrays.asList(0, 0),
        Arrays.asList(array.rows().get(0)[0], array.rows().get(0)[1]));
  }

  @Test
  void theSameDomainsAndConstraintGiveTheSameRows() {
    int[] domains = {5, 4, 3, 2};
    // Forbids one pair only: parameter 0 at 3 with parameter 2 at 2. Forbidding parameter 0 at 3
    // with every value of parameter 2 would leave no row for it, which the builder reports instead.
    CoveringArray.Constraint skew = (a, va, b, vb) -> !(a == 0 && va == 3 && b == 2 && vb == 2);
    List<int[]> first = CoveringArray.build(domains, skew).rows();
    List<int[]> second = CoveringArray.build(domains, skew).rows();
    assertEquals(first.size(), second.size());
    for (int i = 0; i < first.size(); i++) {
      assertTrue(Arrays.equals(first.get(i), second.get(i)), "row " + i + " changed");
    }
  }

  @Test
  void aRowCountOfTwoLargeParametersIsNoSmallerThanTheirProduct() {
    int[] domains = {4, 5};
    CoveringArray.Constraint all = (a, va, b, vb) -> true;
    CoveringArray array = CoveringArray.build(domains, all);
    assertTrue(array.rows().size() >= 20);
    assertEquals(0, CoveringArray.uncoveredPairs(domains, all, array.rows()));
  }

  @Test
  void aDroppedRowLeavesItsPairsUncovered() {
    int[] domains = {2, 2};
    CoveringArray.Constraint all = (a, va, b, vb) -> true;
    List<int[]> rows = List.of(new int[] {0, 0}, new int[] {1, 1});
    assertEquals(2, CoveringArray.uncoveredPairs(domains, all, rows));
  }

  @Test
  void aPairThatNoRowCanHoldFailsLoudlyInsteadOfBeingDropped() {
    // The constraint refuses every pair of parameter 1 with parameter 2, so no row can hold both.
    // Building the row for the pair (parameter 0, parameter 1) leaves no value for parameter 2,
    // because parameter 2 may not share a row with parameter 1 whatever its value is.
    CoveringArray.Constraint noOneTwo = (a, va, b, vb) -> !(a == 1 && b == 2);
    assertThrows(
        IllegalStateException.class,
        () -> CoveringArray.build(new int[] {1, 1, 1}, noOneTwo));
  }
}
