package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.samskivert.mustache.Mustache;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OptionalBlockTest {

    private static String render(Object block) {
        return Mustache.compiler().compile("a{{#b}} with {{{.}}}{{/b}}").execute(Map.of("b", block));
    }

    @Test
    void aMissingValuePrintsNothing() {
        assertEquals("a", render(OptionalBlock.of(null)));
    }

    @Test
    void aPresentValueIsPrintedOnce() {
        assertEquals("a with Item", render(OptionalBlock.of("Item")));
    }

    @Test
    void anEmptyTextIsStillAValue() {
        assertEquals(List.of(""), OptionalBlock.of(""));
    }

    @Test
    void aBlockOfTextIsOneItemOrNone() {
        assertEquals(List.of(true), OptionalBlock.when(true));
        assertEquals(List.of(), OptionalBlock.when(false));
    }

    @Test
    void aValueIsSetUnlessItIsNothingFalseOrEmpty() {
        assertEquals(false, OptionalBlock.isSet(null));
        assertEquals(false, OptionalBlock.isSet(false));
        assertEquals(false, OptionalBlock.isSet(""));
        assertEquals(false, OptionalBlock.isSet(List.of()));
        assertEquals(true, OptionalBlock.isSet(true));
        assertEquals(true, OptionalBlock.isSet("x"));
        assertEquals(true, OptionalBlock.isSet(List.of(1)));
        assertEquals(true, OptionalBlock.isSet(0));
        assertEquals(true, OptionalBlock.isSet(Map.of()));
    }

  /** A form of a language's syntax is a piece of one line; its line break belongs in the template (#563). */
  @Test
  void aFormIsOnePieceOfALine() {
    assertEquals(
        java.util.Map.of("declare", java.util.List.of("a: A,"), "server", java.util.List.of()),
        OptionalBlock.lines(java.util.Map.of("declare", "a: A,", "server", "")));
    assertEquals(" options={}", OptionalBlock.oneLine("format", " options={}"));
    for (final String layout : java.util.List.of("\n  a,", "a,\n", "    a,", "\ta")) {
      org.junit.jupiter.api.Assertions.assertThrows(
          IllegalArgumentException.class, () -> OptionalBlock.oneLine("declare", layout));
      org.junit.jupiter.api.Assertions.assertThrows(
          IllegalArgumentException.class, () -> new PresenceSyntax().form("declare", "*", layout));
    }
  }
}
