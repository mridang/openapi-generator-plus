package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.helpers.ModelOutputRules;
import io.github.mridang.codegen.generators.helpers.ModelOutputRules.Language;
import com.google.common.base.Splitter;
import io.swagger.v3.core.util.Json;
import java.io.IOException;
import java.io.InputStream;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Checks the model files the real generator writes for the shape matrix, in all twelve languages,
 * without Docker: the formatter is skipped, as the benchmark runner does with {@code skipFormatter}.
 *
 * <p>Three rules, each applied to every model file and reported with the row marker of the shape
 * that produced it:
 *
 * <ol>
 *   <li>{@code declared-type}, {@code declared-member}, {@code file-name}: a declared name matches
 *       its language's identifier grammar and is not a reserved word.
 *   <li>{@code undeclared-type}: a type a model names is declared in the output, imported, or a
 *       builtin of the language.
 *   <li>{@code bare-container}: a container word that takes type arguments carries them.
 * </ol>
 *
 * <p>The per-language rules are data in {@link ModelOutputRules}. A generation that throws is a
 * {@code generation} violation, not a failure of the test, so one language that crashes does not hide
 * the others. The check reports and passes unless the system property {@code shapeMatrix.strict} is
 * true, which is how the shared generator refactor turns it into a failing gate.
 */
class AbstractBetterCodegenOutputTest {

  /** The number of examples printed per rule and language. */
  private static final int EXAMPLES = 2;

  private static final Pattern MARKER = Pattern.compile("\\[matrix row \\d+ feature \\d+ slot \\d+ name \\d+\\]");

  private static final Pattern STRING_LITERAL = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'");

  private static final Pattern CAPITALISED = Pattern.compile("\\b[A-Z][A-Za-z0-9_]*(?:-[A-Za-z0-9_]+)*\\b");

  private static final String IDENTIFIER = "[A-Za-z_$][A-Za-z0-9_$]*";

  private static final Pattern FILE_STEM = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]*");

  @SuppressWarnings("NullAway.Init") // JUnit assigns the temporary directory before any test
  @TempDir
  static Path dir;

  /** One finding: the rule, where it is, the name, and the row marker of its shape. */
  private static final class Violation {

    private final String rule;
    private final String where;
    private final String token;
    private final String marker;

    Violation(String rule, String where, String token, String marker) {
      this.rule = rule;
      this.where = where;
      this.token = token;
      this.marker = marker;
    }

    @Override
    public String toString() {
      return rule + " " + where + " '" + token + "' " + marker;
    }
  }

  /** The model files of one language, read once, with the names they declare. */
  private static final class Output {

    private final Map<Path, List<String>> files = new LinkedHashMap<>();
    private final Set<String> declared = new HashSet<>();
    private final Set<String> imported = new HashSet<>();
  }

  @Test
  void theGeneratedModelsUseDeclarableNamesAndDeclaredTypes() throws IOException {
    Path spec = dir.resolve("shape-matrix-31.json");
    Files.createDirectories(dir);
    Files.writeString(
        spec, Json.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(
            ShapeMatrixGenerator.build(ShapeMatrixGenerator.Version.V31).document()),
        StandardCharsets.UTF_8);
    String title = BenchmarkRunner.title(spec.toString());

    Map<String, List<Violation>> found = new LinkedHashMap<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      Path out = dir.resolve(language.name);
      List<Violation> violations = new ArrayList<>();
      try {
        Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, title));
        props.put("skipFormatter", "true");
        ClientGenerator.generateClient(language.name + "-plus", props, out, spec.toString());
        violations.addAll(check(language, out));
      } catch (RuntimeException | IOException e) {
        String reason = e.getMessage() == null ? e.getClass().getName() : e.getMessage();
        violations.add(new Violation("generation", language.name, Splitter.on('\n').split(reason).iterator().next(), "none"));
      }
      found.put(language.name, violations);
    }

    print(found);
    if (Boolean.getBoolean("shapeMatrix.strict")) {
      long total = found.values().stream().mapToLong(List::size).sum();
      assertEquals(0L, total, "model output violations, see the summary above");
    }
  }

  /** Runs the three rules over one language's model files. */
  private static List<Violation> check(Language language, Path out) throws IOException {
    Output output = read(language, out);
    List<String> reserved = reserved(language.name);
    List<Violation> violations = new ArrayList<>();
    if (output.files.isEmpty()) {
      violations.add(new Violation("no-models", language.name, "models", "none"));
      return violations;
    }
    for (Map.Entry<Path, List<String>> entry : output.files.entrySet()) {
      String where = out.relativize(entry.getKey()).toString();
      String marker = "none";
      List<String> lines = entry.getValue();
      String stem = stem(entry.getKey().getFileName().toString(), language.extension);
      if (!FILE_STEM.matcher(stem).matches() || reserved.contains(stem)) {
        violations.add(new Violation("file-name", where, stem, marker));
      }
      for (int i = 0; i < lines.size(); i++) {
        String line = lines.get(i);
        Matcher mark = MARKER.matcher(line);
        if (mark.find()) {
          marker = mark.group();
        }
        String at = where + ":" + (i + 1);
        Matcher type = Pattern.compile(language.typeDeclaration).matcher(line);
        while (isCode(language, line) && type.find()) {
          for (String name : Splitter.on('.').split(type.group(1))) {
            if (!name.matches(language.typeGrammar) || reserved.contains(name)) {
              violations.add(new Violation("declared-type", at, name, marker));
            }
          }
        }
        if (isCode(language, line) && !language.memberDeclaration.equals("(?!)")) {
          Matcher member = Pattern.compile(language.memberDeclaration).matcher(line);
          while (member.find()) {
            String name = member.group(1);
            if (!name.matches(IDENTIFIER) || reserved.contains(name)) {
              violations.add(new Violation("declared-member", at, name, marker));
            }
          }
        }
        if (isCode(language, line)) {
          String code = STRING_LITERAL.matcher(line).replaceAll("\"\"");
          Matcher names = CAPITALISED.matcher(code);
          while (names.find()) {
            String name = names.group();
            if (names.start() > 0 && code.charAt(names.start() - 1) == '.') {
              continue;
            }
            if (!output.declared.contains(name)
                && !output.imported.contains(name)
                && !language.builtins.contains(name)
                && !reserved.contains(name)) {
              violations.add(new Violation("undeclared-type", at, name, marker));
            }
          }
          if (!language.containers.isEmpty()) {
            String bare = "(?<![\\w.])(?:" + String.join("|", language.containers) + ")(?![\\w.])";
            Matcher container = Pattern.compile(bare).matcher(code);
            while (container.find()) {
              int end = container.end();
              char next = end < code.length() ? code.charAt(end) : ' ';
              if (language.containerOpeners.indexOf(next) < 0 && next != '(' && next != '.') {
                violations.add(new Violation("bare-container", at, container.group(), marker));
              }
            }
          }
        }
      }
    }
    return violations;
  }

  /** Reads the model files and collects the names they declare and import. */
  private static Output read(Language language, Path out) throws IOException {
    Output output = new Output();
    if (!Files.exists(out)) {
      return output;
    }
    try (Stream<Path> paths = Files.walk(out)) {
      for (Path file : paths.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
        Path parent = file.getParent();
        if (parent == null
            || !parent.getFileName().toString().equalsIgnoreCase("models")
            || !file.getFileName().toString().endsWith(language.extension)) {
          continue;
        }
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        output.files.put(file, lines);
        output.declared.add(stem(file.getFileName().toString(), language.extension));
        for (String line : lines) {
          Matcher type = Pattern.compile(language.typeDeclaration).matcher(line);
          while (isCode(language, line) && type.find()) {
            for (String name : Splitter.on('.').split(type.group(1))) {
              output.declared.add(name);
            }
          }
          if (isCode(language, line) && !language.memberDeclaration.equals("(?!)")) {
            Matcher member = Pattern.compile(language.memberDeclaration).matcher(line);
            while (member.find()) {
              output.declared.add(member.group(1));
            }
          }
          if (line.matches(language.importLine + ".*")) {
            Matcher names = CAPITALISED.matcher(line);
            while (names.find()) {
              output.imported.add(names.group());
            }
            for (String word : Splitter.on(Pattern.compile("[^A-Za-z0-9_]+")).split(line)) {
              if (!word.isEmpty()) {
                output.imported.add(word);
              }
            }
          }
        }
      }
    }
    return output;
  }

  /** A line of code, as opposed to a comment or an import, which carries no type reference. */
  private static boolean isCode(Language language, String line) {
    String trimmed = line.trim();
    return !trimmed.isEmpty()
        && !trimmed.matches(language.commentLine + ".*")
        && !trimmed.matches(language.importLine + ".*");
  }

  private static String stem(String fileName, String extension) {
    return fileName.endsWith(extension)
        ? fileName.substring(0, fileName.length() - extension.length())
        : fileName;
  }

  /** The reserved words of one language, from its resource file. */
  private static List<String> reserved(String language) throws IOException {
    String resource = "/reserved-words/" + language + ".txt";
    TreeSet<String> words = new TreeSet<>();
    try (InputStream in = ShapeMatrixGenerator.class.getResourceAsStream(resource)) {
      if (in == null) {
        throw new IllegalStateException("missing reserved-word resource " + resource);
      }
      try (BufferedReader reader =
          new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
        String line;
        while ((line = reader.readLine()) != null) {
          String word = line.trim();
          if (!word.isEmpty() && !word.startsWith("#")) {
            words.add(word);
          }
        }
      }
    }
    return new ArrayList<>(words);
  }

  /** Prints the per-language summary: counts by rule, then the first examples of each rule. */
  private static void print(Map<String, List<Violation>> found) {
    StringBuilder out = new StringBuilder("\nShape matrix model output, per language\n");
    for (Map.Entry<String, List<Violation>> entry : found.entrySet()) {
      Map<String, Long> byRule = entry.getValue().stream()
          .collect(Collectors.groupingBy(v -> v.rule, TreeMap::new, Collectors.counting()));
      out.append(entry.getKey()).append(": ").append(entry.getValue().size()).append(" violations");
      out.append(byRule.isEmpty() ? "\n" : " " + byRule + "\n");
      Map<String, Integer> shown = new HashMap<>();
      for (Violation v : entry.getValue()) {
        int n = shown.merge(v.rule, 1, Integer::sum);
        if (n <= EXAMPLES) {
          out.append("    ").append(v).append('\n');
        }
      }
    }
    System.out.println(out);
  }
}
