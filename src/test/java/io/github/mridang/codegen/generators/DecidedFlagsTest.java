package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.samskivert.mustache.Mustache;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecidedFlagsTest {

  /** A view with one flag of each kind a decided view answers with. */
  public static final class View {
    public boolean yes() {
      return true;
    }

    public Boolean no() {
      return false;
    }

    public Object text() {
      return "set";
    }

    public Object empty() {
      return "";
    }

    @javax.annotation.Nullable
    public Object nothing() {
      return null;
    }
  }

  @Test
  void aFlagThatIsSetIsABlockOfOneItem() {
    final Map<String, List<Boolean>> when = DecidedFlags.when(new View());
    assertEquals(List.of(true), when.get("yes"));
    assertEquals(List.of(true), when.get("text"));
    assertEquals(List.of(), when.get("no"));
    assertEquals(List.of(), when.get("empty"));
    assertEquals(List.of(), when.get("nothing"));
  }

  @Test
  void theNegatedBlocksAreTheOppositeOfTheFlag() {
    final Map<String, List<Boolean>> unless = DecidedFlags.unless(new View());
    assertEquals(List.of(), unless.get("yes"));
    assertEquals(List.of(true), unless.get("no"));
    assertEquals(List.of(true), unless.get("nothing"));
  }

  @Test
  void aNameTheViewHasNoFlagOfFailsTheRender() {
    assertThrows(IllegalArgumentException.class, () -> DecidedFlags.when(new View()).get("typo"));
  }

  @Test
  void aTemplateReadsTheBlocksByName() {
    final Map<String, Object> data =
        Map.of("when", DecidedFlags.when(new View()), "unless", DecidedFlags.unless(new View()));
    assertEquals(
        "a-b",
        Mustache.compiler()
            .compile("{{#when.yes}}a{{/when.yes}}{{#when.no}}x{{/when.no}}-{{#unless.no}}b{{/unless.no}}")
            .execute(data));
  }

  /** A second view, so that a flag can come from either of two. */
  public static final class Other {
    public boolean other() {
      return true;
    }

    public boolean yes() {
      return true;
    }
  }

  @Test
  void aFlagCanComeFromEitherOfSeveralViews() {
    final Map<String, List<Boolean>> when = DecidedFlags.when(new View(), new Other());
    assertEquals(List.of(true), when.get("other"));
    assertEquals(List.of(true), when.get("text"));
  }

  @Test
  void aFlagOnTwoViewsIsRefused() {
    assertThrows(
        IllegalArgumentException.class, () -> DecidedFlags.when(new View(), new Other()).get("yes"));
  }

  @Test
  void aMapAnswersByKeyAndAnAbsentKeyIsNotSet() {
    final Map<String, Object> data = Map.of("hasFoo", true, "hasBar", false);
    assertEquals(List.of(true), DecidedFlags.when(data).get("hasFoo"));
    assertEquals(List.of(), DecidedFlags.when(data).get("hasBar"));
    assertEquals(List.of(), DecidedFlags.when(data).get("absent"));
    assertEquals(List.of(true), DecidedFlags.unless(data).get("absent"));
    assertEquals(List.of(true), DecidedFlags.when(new View(), data).get("yes"));
  }

  @Test
  void aViewThatIsNullIsLeftOut() {
    assertEquals(List.of(true), DecidedFlags.when(null, new View()).get("yes"));
  }

  @Test
  void aFunctionAnswersByKey() {
    final java.util.function.Function<String, Object> lookup = key -> "hasFoo".equals(key);
    assertEquals(List.of(true), DecidedFlags.when(lookup).get("hasFoo"));
    assertEquals(List.of(), DecidedFlags.when(lookup).get("hasBar"));
    assertEquals(List.of(true), DecidedFlags.unless(lookup).get("hasBar"));
  }

  @Test
  void aValueIsABlockOfThatValueOrNone() {
    final Map<String, Object> data = Map.of("name", "x");
    assertEquals(List.of("x"), DecidedFlags.value(data).get("name"));
    assertEquals(List.of(), DecidedFlags.value(data).get("absent"));
    assertEquals(List.of(false), DecidedFlags.value(new View()).get("no"));
    assertEquals(List.of(), DecidedFlags.value(new View()).get("nothing"));
  }

  @Test
  void aFlagIsLookedUpOncePerClassAndName() {
    final View view = new View();
    assertSame(DecidedFlags.flagOf(view, "yes"), DecidedFlags.flagOf(new View(), "yes"));
    assertNull(DecidedFlags.flagOf(view, "absent"));
    assertNull(DecidedFlags.flagOf(view, "absent"));
  }
}
