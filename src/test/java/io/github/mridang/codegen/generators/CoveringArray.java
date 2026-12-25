package io.github.mridang.codegen.generators;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;

/**
 * A deterministic pairwise (2-wise) covering array over parameters with small finite domains.
 *
 * <p>Every pair of values of two different parameters that a {@link Constraint} allows appears in
 * at least one row. The builder is greedy and has no randomness: it visits the pairs in a fixed
 * order, starts a row from the first pair not yet covered, and fills each other parameter with the
 * value that covers the most still-uncovered pairs with the values already placed, the lowest value
 * winning a tie. The same domains and constraint always give the same rows, so the matrix built
 * from it is the same on every run.
 *
 * <p>A pair the constraint forbids is never placed in a row and is not counted as required. The
 * builder reports how many pairs it forbade, so a constraint that drops more than it should shows
 * up in a test.
 */
final class CoveringArray {

  /**
   * Decides whether two values may share a row. Called with the lower parameter index first, and
   * the builder never asks about a pair of one parameter with itself.
   */
  @FunctionalInterface
  interface Constraint {
    boolean allows(int paramA, int valueA, int paramB, int valueB);
  }

  private final List<int[]> rows;
  private final long requiredPairs;
  private final long forbiddenPairs;

  private CoveringArray(List<int[]> rows, long requiredPairs, long forbiddenPairs) {
    this.rows = rows;
    this.requiredPairs = requiredPairs;
    this.forbiddenPairs = forbiddenPairs;
  }

  /** The rows; each row holds one value index per parameter. */
  List<int[]> rows() {
    return rows;
  }

  /** The number of pairs the constraint allowed, and so required to appear. */
  long requiredPairs() {
    return requiredPairs;
  }

  /** The number of pairs the constraint forbade. */
  long forbiddenPairs() {
    return forbiddenPairs;
  }

  /**
   * Builds the covering array.
   *
   * @param domains the number of values of each parameter; every value is 0 to its count minus one
   * @param constraint which pairs of values may share a row
   * @return the rows covering every allowed pair
   * @throws IllegalStateException when an allowed pair has no row, which means the constraint
   *     leaves no value for some parameter once the pair is placed
   */
  static CoveringArray build(int[] domains, Constraint constraint) {
    int n = domains.length;
    int[] offset = new int[n];
    int total = 0;
    for (int p = 0; p < n; p++) {
      offset[p] = total;
      total += domains[p];
    }
    boolean[][] covered = new boolean[total][total];
    List<int[]> rows = new ArrayList<>();
    long required = 0;
    long forbidden = 0;
    for (int p = 0; p < n; p++) {
      for (int q = p + 1; q < n; q++) {
        for (int a = 0; a < domains[p]; a++) {
          for (int b = 0; b < domains[q]; b++) {
            if (!constraint.allows(p, a, q, b)) {
              forbidden++;
              continue;
            }
            required++;
            if (covered[offset[p] + a][offset[q] + b]) {
              continue;
            }
            int[] row = seed(domains, offset, covered, constraint, p, a, q, b);
            if (row == null) {
              throw new IllegalStateException(
                  "no row holds parameter "
                      + p
                      + "="
                      + a
                      + " with parameter "
                      + q
                      + "="
                      + b
                      + "; the constraint leaves no value for a parameter in between");
            }
            markCovered(row, offset, covered, constraint);
            rows.add(row);
          }
        }
      }
    }
    return new CoveringArray(rows, required, forbidden);
  }

  /**
   * The number of allowed pairs that no row holds. Zero for a covering array; a test calls it on
   * the rows it emitted, so a row that was lost or changed shows up. The rows are read once into a
   * table, so the cost is the rows times the square of the parameter count, not the pairs times
   * the rows.
   */
  static long uncoveredPairs(int[] domains, Constraint constraint, List<int[]> rows) {
    int n = domains.length;
    int[] offset = new int[n];
    int total = 0;
    for (int p = 0; p < n; p++) {
      offset[p] = total;
      total += domains[p];
    }
    boolean[][] held = new boolean[total][total];
    for (int[] row : rows) {
      for (int p = 0; p < n; p++) {
        for (int q = p + 1; q < n; q++) {
          held[offset[p] + row[p]][offset[q] + row[q]] = true;
          held[offset[q] + row[q]][offset[p] + row[p]] = true;
        }
      }
    }
    long uncovered = 0;
    for (int p = 0; p < n; p++) {
      for (int q = p + 1; q < n; q++) {
        for (int a = 0; a < domains[p]; a++) {
          for (int b = 0; b < domains[q]; b++) {
            if (constraint.allows(p, a, q, b) && !held[offset[p] + a][offset[q] + b]) {
              uncovered++;
            }
          }
        }
      }
    }
    return uncovered;
  }

  /** Starts a row with the pair placed, then fills the other parameters greedily. */
  @Nullable
  private static int[] seed(
      int[] domains,
      int[] offset,
      boolean[][] covered,
      Constraint constraint,
      int p,
      int a,
      int q,
      int b) {
    int n = domains.length;
    int[] row = new int[n];
    Arrays.fill(row, -1);
    row[p] = a;
    row[q] = b;
    for (int r = 0; r < n; r++) {
      if (row[r] >= 0) {
        continue;
      }
      int best = -1;
      int bestScore = -1;
      for (int v = 0; v < domains[r]; v++) {
        if (!compatible(constraint, row, r, v)) {
          continue;
        }
        int score = 0;
        for (int x = 0; x < n; x++) {
          if (x != r && row[x] >= 0 && !covered[offset[r] + v][offset[x] + row[x]]) {
            score++;
          }
        }
        if (score > bestScore) {
          bestScore = score;
          best = v;
        }
      }
      if (best < 0) {
        return null;
      }
      row[r] = best;
    }
    return row;
  }

  /** True when value {@code v} of parameter {@code r} may share the row with every placed value. */
  private static boolean compatible(Constraint constraint, int[] row, int r, int v) {
    for (int x = 0; x < row.length; x++) {
      if (x == r || row[x] < 0) {
        continue;
      }
      boolean ok =
          x < r
              ? constraint.allows(x, row[x], r, v)
              : constraint.allows(r, v, x, row[x]);
      if (!ok) {
        return false;
      }
    }
    return true;
  }

  private static void markCovered(
      int[] row, int[] offset, boolean[][] covered, Constraint constraint) {
    for (int p = 0; p < row.length; p++) {
      for (int q = p + 1; q < row.length; q++) {
        int u = offset[p] + row[p];
        int w = offset[q] + row[q];
        if (constraint.allows(p, row[p], q, row[q])) {
          covered[u][w] = true;
          covered[w][u] = true;
        }
      }
    }
  }
}
