package io.github.mridang.codegen.generators.helpers;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Checks the templates that are marked finished against the logicless rule: a template holds variables,
 * partials that are finished themselves, and loops over lists that Java prepared, and nothing else. The
 * finished templates and the loops they may open are listed per language in {@code
 * src/test/resources/thin-templates/logicless/<lang>.txt}.
 */
public final class LogiclessTemplates {

  private static final Pattern COMMENT = Pattern.compile("\\{\\{!.*?}}", Pattern.DOTALL);
  private static final Pattern TAG = Pattern.compile("\\{\\{\\s*([#^>=])\\s*([^}\\s]*)");

  private static final Pattern FLAG_ACCESSOR = Pattern.compile("List<Boolean>\\s+(\\w+)\\(\\)");
  private static final Pattern FLAG_KEY = Pattern.compile("\"(\\w+)\",\\s*(?:OptionalBlock\\.)?when\\(");

  private LogiclessTemplates() {}

  /**
   * What is wrong with one template.
   *
   * @param path the template, relative to the templates directory
   * @param text its source
   * @param finished the templates marked finished
   * @param loops the section names a finished template may open
   * @return one message per tag that breaks the rule, empty when none does
   */
  public static List<String> problems(String path, String text, Set<String> finished, Set<String> loops) {
    final List<String> problems = new ArrayList<>();
    final String language = path.substring(0, path.indexOf('/') + 1);
    final Matcher m = TAG.matcher(COMMENT.matcher(text).replaceAll(""));
    while (m.find()) {
      final String kind = m.group(1);
      final String name = m.group(2);
      if ("^".equals(kind)) {
        problems.add(path + ": inverted section {{^" + name + "}}");
      } else if ("=".equals(kind)) {
        problems.add(path + ": the delimiters are changed, so the template cannot be checked");
      } else if ("#".equals(kind) && !loops.contains(name) && !decidedLoop(name)) {
        problems.add(path + ": section {{#" + name + "}} is not a listed loop over a prepared list");
      } else if (">".equals(kind) && !finished.contains(language + name + ".mustache")) {
        problems.add(path + ": partial {{>" + name + "}} is not marked finished");
      }
    }
    return problems;
  }

  /**
   * A loop over a decided view, which is shared Java with unit tests, needs no entry in a list. Whether a
   * flag of such a view may stand where it does is the rule of {@link ThinTemplateScanner} (D325).
   */
  private static boolean decidedLoop(String name) {
    final int last = name.lastIndexOf('.');
    final String head = last < 0 ? "" : name.substring(0, last);
    final String parent = head.substring(head.lastIndexOf('.') + 1);
    if ("unless".equals(parent) || "clientUnless".equals(parent)) {
      return false;
    }
    return name.startsWith("decided.")
        || name.startsWith("vendorExtensions.decided.")
        || "when".equals(parent)
        || "opt".equals(parent);
  }

  /**
   * The names a generator class hands over as a one-item list of a yes or no: the accessors that return a
   * {@code List<Boolean>} and the keys that hold the result of {@code OptionalBlock.when}.
   *
   * @param source the text of the class
   * @return the names, sorted
   */
  public static Set<String> flagLists(String source) {
    final Set<String> names = new TreeSet<>();
    for (final Pattern pattern : List.of(FLAG_ACCESSOR, FLAG_KEY)) {
      final Matcher m = pattern.matcher(source);
      while (m.find()) {
        names.add(m.group(1));
      }
    }
    return names;
  }

  /**
   * The flags that one language hands over as a list and that a template opens around one line, or inside
   * another flag (D490).
   *
   * @param generator the directory of the generator classes of the language
   * @param templates the directory of its templates
   * @return one message per section that breaks the rule
   * @throws IOException when a class or a template cannot be read
   */
  public static List<String> misusedFlagLists(Path generator, Path templates) throws IOException {
    final Set<String> flags = new TreeSet<>();
    for (final String source : texts(generator, ".java").values()) {
      flags.addAll(flagLists(source));
    }
    final List<String> problems = new ArrayList<>();
    texts(templates, ".mustache")
        .forEach((path, text) -> ThinTemplateScanner.misusedFlagLists(text, flags)
            .forEach(name -> problems.add(templates.getFileName() + "/" + path + ": {{#" + name + "}}")));
    return problems;
  }

  private static Map<String, String> texts(Path directory, String suffix) throws IOException {
    final Map<String, String> texts = new TreeMap<>();
    try (Stream<Path> found = Files.walk(directory)) {
      for (final Path file : found.filter(p -> p.toString().endsWith(suffix)).toList()) {
        texts.put(directory.relativize(file).toString().replace('\\', '/'),
            Files.readString(file, StandardCharsets.UTF_8));
      }
    }
    return texts;
  }

  /**
   * The templates that no language's list marks finished.
   *
   * @param lists the directory of the per-language lists
   * @param templates the templates directory
   * @return the unmarked templates, relative to the templates directory and sorted
   * @throws IOException when a list or the templates directory cannot be read
   */
  public static List<String> unfinished(Path lists, Path templates) throws IOException {
    final Set<String> finished = new HashSet<>();
    try (Stream<Path> found = Files.list(lists)) {
      for (final Path file : found.filter(p -> p.toString().endsWith(".txt")).collect(Collectors.toList())) {
        for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          if (line.startsWith("template ")) {
            finished.add(line.substring(9).trim());
          }
        }
      }
    }
    try (Stream<Path> found = Files.walk(templates)) {
      return found
          .filter(p -> p.toString().endsWith(".mustache"))
          .map(p -> templates.relativize(p).toString().replace('\\', '/'))
          .filter(path -> !finished.contains(path))
          .sorted()
          .collect(Collectors.toList());
    }
  }

  /**
   * What is wrong with all the finished templates, language by language.
   *
   * @param lists the directory of the per-language lists
   * @param templates the templates directory
   * @return one message per problem
   * @throws IOException when a list or a template cannot be read
   */
  public static List<String> problems(Path lists, Path templates) throws IOException {
    final List<Path> files = new ArrayList<>();
    try (Stream<Path> found = Files.list(lists)) {
      found.filter(p -> p.toString().endsWith(".txt")).sorted().forEach(files::add);
    }
    final List<String> problems = new ArrayList<>();
    for (final Path file : files) {
      final Set<String> finished = new HashSet<>();
      final Set<String> loops = new HashSet<>();
      for (final String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
        if (line.startsWith("template ")) {
          finished.add(line.substring(9).trim());
        } else if (line.startsWith("loop ")) {
          loops.add(line.substring(5).trim());
        }
      }
      final Set<String> opened = new HashSet<>();
      finished.stream().sorted().forEach(path -> {
        try {
          final String text = Files.readString(templates.resolve(path), StandardCharsets.UTF_8);
          opened.addAll(ThinTemplateScanner.openedNames(text));
          problems.addAll(problems(path, text, finished, loops));
        } catch (IOException e) {
          throw new UncheckedIOException(e);
        }
      });
      loops.stream()
          .filter(loop -> !opened.contains(loop))
          .sorted()
          .forEach(loop -> problems.add(file.getFileName() + ": `loop " + loop + "` is listed and no template opens it"));
    }
    return problems;
  }
}
