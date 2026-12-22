package io.github.mridang.codegen.spec.parity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Compares the test suites of the languages that ran against the behaviour catalogue, by id.
 * Every test carries a behaviour id in its metadata (see {@link TestIdIndex}); each language must cover
 * every catalogue behaviour exactly once (a {@code multi} behaviour any number of times), unless
 * the exceptions file excuses it. A test that the runner skipped does not cover its behaviour, so
 * the reason of a skip has to be written in the exceptions file. The comparison covers only the languages present, so a subset
 * run is judged against the same catalogue.
 */
public final class ParityIdComparison {

  private static final int SAMPLE = 20;

  /**
   * The argument list a runner appends to a parameterised test's display name: the first
   * parenthesis that opens a {@code name: value} list (or an empty one) and runs to the end of the
   * name. Quotes are not tracked, so an escaped quote or a value the runner truncated with an
   * ellipsis cannot unbalance it, and a parenthesis inside the display name (no {@code word:}
   * follows it) is left alone.
   */
  private static final Pattern ARGUMENTS = Pattern.compile("(?s)\\((?:\\)|\\w+:.*\\))$");

  private static final Logger LOG = LoggerFactory.getLogger(ParityIdComparison.class);

  /**
   * Whether missing behaviours, duplicate ids and tests without an id fail the comparison. While
   * the standardisation of the suites is open (issue 121) they are only logged so the build stays
   * green; unknown ids, stale exceptions, unreadable reports and empty suites always fail. Set to
   * true when issue 121 is closed.
   */
  public static final boolean STRICT = true;

  private ParityIdComparison() {}

  /** The problems that fail the spec, empty when every language matches the catalogue. */
  public static List<String> compare(
      Map<String, ParitySummary> present,
      TestCatalogue catalogue,
      TestCatalogueExceptions exceptions) {
    return compare(present, catalogue, exceptions, true);
  }

  /**
   * As {@link #compare(Map, TestCatalogue, TestCatalogueExceptions)}; when {@code strict} is false
   * missing behaviours, duplicate ids and tests without an id are logged and do not fail.
   */
  public static List<String> compare(
      Map<String, ParitySummary> present,
      TestCatalogue catalogue,
      TestCatalogueExceptions exceptions,
      boolean strict) {
    List<String> problems = new ArrayList<>();
    for (ParitySummary summary : present.values()) {
      String language = summary.language();
      for (String error : summary.errors()) {
        problems.add(language + ": " + error);
      }
      if (summary.total() == 0) {
        problems.add(language + ": the reports hold zero tests");
      }
      check(language, summary, catalogue, exceptions, problems, strict);
    }
    for (String language : TestCatalogueExceptions.LANGUAGES) {
      for (String id : exceptions.idsOf(language)) {
        if (!TestCatalogueExceptions.UNNUMBERED.equals(id) && !catalogue.contains(id)) {
          problems.add(
              language + ": exception for " + id + " names an id that is not in the catalogue");
        }
      }
    }
    return problems;
  }

  /**
   * The name of one test without the input values of a parameterised run. A test that runs once
   * per input ({@code Name(status: 400)}, {@code name with data set "#1"}, {@code name [case]},
   * {@code name #2}) is reported by the runners as one row per input, but it is one test, so the
   * rows must not count as duplicates of the same behaviour.
   */
  static String withoutInputValues(String name) {
    String base = name.trim();
    int dataSet = base.indexOf(" with data set ");
    if (dataSet >= 0) {
      base = base.substring(0, dataSet);
    }
    base = base.replaceAll("\\s+#\\d+$", "");
    base = base.replaceFirst("^(test_\\w+)\\[.*]$", "$1");
    base = base.replaceFirst("^([^/\\s]*Test[^/\\s]*)/.*$", "$1");
    base = base.replaceFirst("(?<=\\S)\\[\\d+]$", "");
    base = base.replaceFirst("(?<=\\S)\\[[^\\[\\]]*]$", "");
    base = base.replaceFirst("^test_\\d+_", "test_");
    base = base.replaceFirst("^([\\w.$]+)\\(.*$", "$1");
    Matcher arguments = ARGUMENTS.matcher(base);
    if (arguments.find()) {
      base = base.substring(0, arguments.start());
    }
    if (base.endsWith("]")) {
      int open = base.lastIndexOf(" [");
      if (open > 0) {
        base = base.substring(0, open);
      }
    }
    return base.trim();
  }

  private static void check(
      String language,
      ParitySummary summary,
      TestCatalogue catalogue,
      TestCatalogueExceptions exceptions,
      List<String> problems,
      boolean strict) {
    SortedMap<String, List<String>> byId = new TreeMap<>();
    Set<String> covered = new HashSet<>(summary.ids().values());
    List<String> unnumbered = new ArrayList<>();
    for (String reported : summary.names()) {
      String name = ParitySummary.nameOf(reported);
      String suite = ParitySummary.suiteOf(reported);
      Optional.ofNullable(summary.ids().get(reported))
          .or(() -> Optional.ofNullable(summary.skipped().get(reported)))
          .ifPresentOrElse(
              id -> {
                List<String> tests = byId.computeIfAbsent(id, k -> new ArrayList<>());
                String test = described(suite, withoutInputValues(name));
                if (!tests.contains(test)) {
                  tests.add(test);
                }
              },
              () -> unnumbered.add(described(suite, name)));
    }

    List<String> missing = new ArrayList<>();
    for (TestCatalogue.Behaviour behaviour : catalogue.all()) {
      if (belongsToAnotherLanguage(behaviour.id(), language)) {
        continue;
      }
      boolean has = covered.contains(behaviour.id());
      boolean excepted = exceptions.allows(language, behaviour.id());
      if (!has && !excepted) {
        String skippedOnly = byId.containsKey(behaviour.id()) ? " (its only test was skipped)" : "";
        missing.add(behaviour.id() + " - " + behaviour.promise() + skippedOnly);
      } else if (has && excepted) {
        problems.add(
            language
                + ": stale exception "
                + behaviour.id()
                + " ("
                + exceptions.reason(language, behaviour.id())
                + "): the language covers it, remove the line from"
                + " test-catalogue-exceptions.txt");
      }
    }
    softReport(strict, problems, language, "missing behaviours (add a test carrying the id in its metadata)", missing);

    SortedSet<String> unknown = new TreeSet<>();
    SortedSet<String> foreign = new TreeSet<>();
    List<String> duplicates = new ArrayList<>();
    for (Map.Entry<String, List<String>> entry : byId.entrySet()) {
      if (!catalogue.contains(entry.getKey())) {
        unknown.add(entry.getKey() + " (" + String.join(", ", entry.getValue()) + ")");
      } else if (belongsToAnotherLanguage(entry.getKey(), language)) {
        foreign.add(entry.getKey() + " (" + String.join(", ", entry.getValue()) + ")");
      } else if (entry.getValue().size() > 1 && !catalogue.get(entry.getKey()).multi()) {
        duplicates.add(entry.getKey() + " in " + String.join(", ", entry.getValue()));
      }
    }
    report(problems, language, "unknown ids, not in the catalogue", new ArrayList<>(unknown));
    report(
        problems,
        language,
        "ids of another language (give a behaviour that languages share an id of a shared area)",
        new ArrayList<>(foreign));
    softReport(
        strict,
        problems,
        language,
        "duplicate ids (mark the catalogue line '| multi' if intended)",
        duplicates);

    boolean allowed = exceptions.allows(language, TestCatalogueExceptions.UNNUMBERED);
    if (!unnumbered.isEmpty() && !allowed) {
      softReport(strict, problems, language, "tests without a behaviour id", unnumbered);
    } else if (unnumbered.isEmpty() && allowed) {
      problems.add(
          language
              + ": stale exception "
              + TestCatalogueExceptions.UNNUMBERED
              + ": every test carries an id, remove the line from test-catalogue-exceptions.txt");
    }
  }

  /** A test as the problems name it: its name, then the suite it ran under when known. */
  private static String described(String suite, String name) {
    return suite.isEmpty() ? name : name + " in " + suite;
  }

  private static void softReport(
      boolean strict, List<String> problems, String language, String what, List<String> items) {
    if (strict) {
      report(problems, language, what, items);
    } else if (!items.isEmpty()) {
      LOG.warn("{}: {} ({}), not failing while issue 121 is open", language, what, items.size());
    }
  }

  private static void report(
      List<String> problems, String language, String what, List<String> items) {
    if (items.isEmpty()) {
      return;
    }
    StringBuilder line = new StringBuilder(language + ": " + what + " (" + items.size() + "):");
    for (int i = 0; i < items.size() && i < SAMPLE; i++) {
      line.append("\n  ").append(items.get(i));
    }
    if (items.size() > SAMPLE) {
      line.append("\n  ... and ").append(items.size() - SAMPLE).append(" more");
    }
    problems.add(line.toString());
  }

  /**
   * A behaviour id of the form {@code lang<language><nnn>}, for example {@code langjava001}, is a
   * test that only makes sense in that one language (its own idioms or tooling), so every other
   * language is neither missing it nor expected to except it, and none may carry it.
   */
  static boolean belongsToAnotherLanguage(String id, String language) {
    java.util.regex.Matcher m = java.util.regex.Pattern.compile("^lang([a-z]+?)\\d{3}$").matcher(id);
    return m.matches() && !m.group(1).equals(language);
  }
}
