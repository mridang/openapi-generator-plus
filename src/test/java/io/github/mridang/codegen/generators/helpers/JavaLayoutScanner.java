package io.github.mridang.codegen.generators.helpers;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the layout a generator class writes for a template: a string that spans lines or starts with an
 * indentation. Java decides words and lists; the line breaks and the indentation belong in the template.
 *
 * <p>A string of line breaks and comment markers alone ({@code "\\n/// "}) is no layout: it keeps the
 * lines of a description inside their comment, which no template can do.
 */
public final class JavaLayoutScanner {

  private static final Pattern TOKEN =
      Pattern.compile("(?s)/\\*.*?\\*/|//[^\\n]*|\"\"\"|\"((?:[^\"\\\\\\n]|\\\\.)*)\"|'(?:[^'\\\\]|\\\\.)*'");

  private JavaLayoutScanner() {}

  /**
   * The findings of a source tree that the reviewed list does not name, and the entries of the list
   * that match nothing any more.
   *
   * @param root the source directory of the generators
   * @param reviewed one entry a line: the file, a tab, the literal as written or {@code *} for the whole
   *     file, a tab, the reason; {@code #} starts a comment
   */
  public static List<String> problems(Path root, List<String> reviewed) throws IOException {
    final TreeSet<String> found = new TreeSet<>();
    try (Stream<Path> files = Files.walk(root)) {
      for (final Path file : files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList())) {
        final String name = root.relativize(file).toString().replace('\\', '/');
        layouts(read(file)).forEach(literal -> found.add(name + "\t" + literal));
      }
    }
    final List<String> problems = new ArrayList<>();
    for (final String line : reviewed) {
      if (line.isBlank() || line.startsWith("#")) {
        continue;
      }
      final int first = line.indexOf('\t');
      final int second = line.indexOf('\t', first + 1);
      if (first < 0 || second < 0 || line.substring(second).isBlank()) {
        problems.add("an entry needs a file, a literal and a reason: " + line);
        continue;
      }
      final String entry = line.substring(0, second);
      final boolean used = entry.endsWith("\t*")
          ? found.removeIf(finding -> finding.startsWith(entry.substring(0, entry.length() - 1)))
          : found.remove(entry);
      if (!used) {
        problems.add("a stale entry: " + entry);
      }
    }
    problems.addAll(found);
    return problems;
  }

  /**
   * The strings of one source file that hold layout, as they are written; a text block is {@code \"\"\"}.
   *
   * @param source the text of a Java file
   */
  public static List<String> layouts(String source) {
    final List<String> layouts = new ArrayList<>();
    final Matcher token = TOKEN.matcher(source);
    int from = 0;
    while (token.find(from)) {
      from = token.end();
      if (token.group().equals("\"\"\"")) {
        layouts.add("\"\"\"");
        from = Math.max(from, source.indexOf("\"\"\"", from) + 3);
      } else if (token.group(1) != null && layout(token.group(1))) {
        layouts.add(token.group(1));
      }
    }
    return layouts;
  }

  private static boolean layout(String written) {
    final String text = written.replace("\\\\", "\\_").replace("\\n", "\n").replace("\\t", "\t");
    if (text.startsWith("  ") || text.startsWith("\t") || text.contains("\n  ") || text.contains("\n\t")) {
      return true;
    }
    return text.indexOf('\n') >= 0 && !text.replace("\\r", "").matches("[\\s/*?]*");
  }

  private static String read(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
