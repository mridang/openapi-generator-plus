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
      assertFalse(row[0] == 1 && row[1] == 1, "a forbidden pair was placed in " + Arrays.toString(row));
    }
    assertEquals(3, array.requiredPairs());
    assertEquals(1, array.forbiddenPairs());
    assertEquals(0, CoveringArray.uncoveredPairs(domains, noBoth, array.rows()));
  }

  @Test
  void aSingleRowCoversTwoParametersWithOneValueEach() {
    CoveringArray array = CoveringArray.build(new int[] {1, 1}, (a, va, b, vb) -> true);
    assertEquals(1, array.rows().size());
    assertEquals(Arrays.asList(0, 0), Arrays.asList(array.rows().get(0)[0], array.rows().get(0)[1]));
  }

  @Test
  void theSameDomainsAndConstraintGiveTheSameRows() {
    int[] domains = {5, 4, 3, 2};
    CoveringArray.Constraint skew = (a, va, b, vb) -> !(a == 0 && va == 3 && b == 2);
    List<int[]> first = CoveringArray.build(domains, skew).rows();
    List<int[]> second = CoveringArray.build(domains, skew).rows();
    assertEquals(first.size(), second.size());
    for (int i = 0; i < first.size(); i++) {
      assertTrue(Arrays.equals(first.get(i), second.get(i)), "row " + i + " changed");
    }
  }

  @Test
  void aRowCountOfTwoLargeParametersIsNoSmallerThanTheirProduct() {
    CoveringArray array = CoveringArray.build(new int[] {4, 5}, (a, va, b, vb) -> true);
    assertTrue(array.rows().size() >= 20);
    assertEquals(0, CoveringArray.uncoveredPairs(new int[] {4, 5}, (a, va, b, vb) -> true, array.rows()));
  }

  @Test
  void aPairThatNoRowCanHoldFailsLoudlyInsteadOfBeingDropped() {
    // Parameter 0 may pair with 1 and with 2, but parameters 1 and 2 may never share a row, so a
    // row holding the pair (0, 0) with 1 has no value left for parameter 2.
    CoveringArray.Constraint noOneTwo = (a, va, b, vb) -> !(a == 1 && b == 2);
    assertThrows(
        IllegalStateException.class,
        () -> CoveringArray.build(new int[] {1, 1, 1}, noOneTwo));
  }
}
