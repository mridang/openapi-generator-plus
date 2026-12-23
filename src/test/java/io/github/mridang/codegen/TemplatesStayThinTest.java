package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.helpers.JavaLayoutScanner;
import io.github.mridang.codegen.generators.helpers.LogiclessTemplates;
import io.github.mridang.codegen.generators.helpers.ThinBaseline;
import io.github.mridang.codegen.generators.helpers.ThinTemplateScanner;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The rule that a template prints decided values and decides nothing, as a ratchet. Every {@code
 * templates/<lang>/**.mustache} is scanned by {@link ThinTemplateScanner}; the violations are
 * compared with the checked-in baseline, so a template can get thinner and never thicker.
 *
 * <p>The test prints the violation total per language, so progress is visible. To lock in an
 * improvement run with {@code -Dthin.update=true}: the baseline is rewritten, and only when no
 * template got worse. The vocabulary is {@code src/test/resources/thin-templates/vocabulary.txt}.
 */
public class TemplatesStayThinTest {

  private static final Path TEMPLATES_DIR = Paths.get("src/main/resources/templates");
  private static final Path VOCABULARY = Paths.get("src/test/resources/thin-templates/vocabulary.txt");
  private static final Path BASELINE = Paths.get("src/test/resources/thin-templates/baseline.tsv");

  @Test
  void noTemplateGetsThickerThanItsBaseline() throws IOException {
    final ThinTemplateScanner scanner = ThinTemplateScanner.fromVocabulary(VOCABULARY);
    final Map<String, Map<String, Integer>> current = scanner.scanTree(TEMPLATES_DIR);
    final boolean update = Boolean.getBoolean("thin.update");
    if (update && !Files.exists(BASELINE)) {
      Files.write(BASELINE, ThinBaseline.format(current), StandardCharsets.UTF_8);
    }
    final Map<String, Map<String, Integer>> baseline =
        ThinBaseline.parse(Files.readAllLines(BASELINE, StandardCharsets.UTF_8));

    printSummary(baseline, current);
    printOptionalBlocks(scanner);

    final List<ThinBaseline.Finding> worse = ThinBaseline.worse(baseline, current);
    assertTrue(worse.isEmpty(), explain(worse));

    if (update) {
      Files.write(BASELINE, ThinBaseline.format(ThinBaseline.lowered(baseline, current)), StandardCharsets.UTF_8);
    }
  }

  @Test
  void everyVocabularyLineNamesASectionOfATemplate() throws IOException {
    final Set<String> opened = new HashSet<>();
    for (final String text : templateTexts().values()) {
      opened.addAll(ThinTemplateScanner.openedNames(text));
    }
    final List<String> stale =
        ThinTemplateScanner.staleLines(Files.readAllLines(VOCABULARY, StandardCharsets.UTF_8), opened);
    assertTrue(
        stale.isEmpty(),
        "The vocabulary lists a name a template could branch on unseen. Remove the line:\n  "
            + String.join("\n  ", stale));
  }

  @Test
  void finishedTemplatesStayLogicless() throws IOException {
    final List<String> problems =
        LogiclessTemplates.problems(Paths.get("src/test/resources/thin-templates/logicless"), TEMPLATES_DIR);
    assertTrue(
        problems.isEmpty(),
        "A template that is marked finished is not logicless. Make the decision in Java and hand the"
            + " template a value or a list (see \"Logicless templates\" in generators/AGENTS.md):\n  "
            + String.join("\n  ", problems));
  }

  @Test
  void everyTemplateIsMarkedFinished() throws IOException {
    final List<String> unfinished =
        LogiclessTemplates.unfinished(Paths.get("src/test/resources/thin-templates/logicless"), TEMPLATES_DIR);
    assertTrue(
        unfinished.isEmpty(),
        "Every template is logicless. Add a `template <path>` line for each new file to"
            + " src/test/resources/thin-templates/logicless/<lang>.txt:\n  "
            + String.join("\n  ", unfinished));
  }

  /**
   * The engine leaves the line break after a partial that is the first tag of another partial, so an empty
   * one prints a blank line there. The template that includes the outer partial opens the inner one instead.
   */
  @Test
  void noPartialOpensWithAPartial() throws IOException {
    final Map<String, String> texts = templateTexts();
    final Set<String> included = new HashSet<>();
    texts.forEach(
        (path, text) -> {
          final String language = path.substring(0, path.indexOf('/') + 1);
          ThinTemplateScanner.partials(text).forEach(name -> included.add(language + name + ".mustache"));
        });
    final List<String> found =
        texts.entrySet().stream()
            .filter(entry -> included.contains(entry.getKey()) && entry.getValue().startsWith("{{>"))
            .map(Map.Entry::getKey)
            .toList();
    assertTrue(found.isEmpty(), "Move the first partial to the template that includes the file:\n  " + String.join("\n  ", found));
  }

  @Test
  void noGeneratorClassWritesLayoutForATemplate() throws IOException {
    final List<String> problems =
        JavaLayoutScanner.problems(
            Paths.get("src/main/java/io/github/mridang/codegen/generators"),
            Files.readAllLines(
                Paths.get("src/test/resources/thin-templates/java-layout.tsv"), StandardCharsets.UTF_8));
    assertTrue(
        problems.isEmpty(),
        "A generator class writes a line break or an indentation. Hand the template a word or a list and"
            + " write the lines there (see \"Logicless templates\" in generators/AGENTS.md):\n  "
            + String.join("\n  ", problems));
  }

  private static Map<String, String> templateTexts() throws IOException {
    final Map<String, String> texts = new TreeMap<>();
    try (Stream<Path> files = Files.walk(TEMPLATES_DIR)) {
      for (final Path file : files.filter(p -> p.toString().endsWith(".mustache")).toList()) {
        texts.put(
            TEMPLATES_DIR.relativize(file).toString().replace('\\', '/'),
            Files.readString(file, StandardCharsets.UTF_8));
      }
    }
    return texts;
  }

  private static void printOptionalBlocks(ThinTemplateScanner scanner) throws IOException {
    final Map<String, Long> blocks = new TreeMap<>();
    templateTexts()
        .forEach((path, text) -> blocks.merge(path.substring(0, path.indexOf('/')), scanner.optionalBlocks(text), Long::sum));
    System.out.println("Optional blocks behind a flag (D321): " + blocks);
  }

  private static void printSummary(
      Map<String, Map<String, Integer>> baseline, Map<String, Map<String, Integer>> current) {
    final Map<String, Integer> was = ThinBaseline.totalsByLanguage(baseline);
    final Map<String, Integer> now = ThinBaseline.totalsByLanguage(current);
    final StringBuilder sb = new StringBuilder("\nThin templates: violations per language\n");
    sb.append(String.format("%-8s %10s %10s%n", "lang", "baseline", "now"));
    int totalWas = 0;
    int totalNow = 0;
    for (final String lang : was.keySet()) {
      final int w = was.get(lang);
      final int n = now.getOrDefault(lang, 0);
      totalWas += w;
      totalNow += n;
      sb.append(String.format("%-8s %10d %10d%n", lang, w, n));
    }
    sb.append(String.format("%-8s %10d %10d%n", "total", totalWas, totalNow));
    if (totalNow < totalWas) {
      sb.append("Thinner than the baseline: run with -Dthin.update=true to lock it in.\n");
    }
    System.out.print(sb);
  }

  private static String explain(List<ThinBaseline.Finding> worse) throws IOException {
    final StringBuilder sb =
        new StringBuilder(
            "Templates got thicker than the thin-templates baseline. Move the decision into the"
                + " Java decided view and print it, or (reviewed) add the name to vocabulary.txt:\n");
    for (final ThinBaseline.Finding f : worse) {
      final String text = Files.readString(TEMPLATES_DIR.resolve(f.path()), StandardCharsets.UTF_8);
      sb.append("  ").append(f.describe(ThinBaseline.lineOf(text, f.key()))).append('\n');
    }
    return sb.toString();
  }
}
