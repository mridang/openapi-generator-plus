package io.github.mridang.codegen.generators.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The checked-in record of today's thin-template violations, and the ratchet over it. A line is
 * {@code <template path><TAB><violation key><TAB><count>}. A template may get better than its
 * baseline and never worse: a key the baseline does not list, or a count above it, is a failure.
 */
public final class ThinBaseline {

  private ThinBaseline() {}

  /** Parses baseline lines: template path to violation key to count. */
  public static Map<String, Map<String, Integer>> parse(List<String> lines) {
    final Map<String, Map<String, Integer>> result = new TreeMap<>();
    for (final String line : lines) {
      if (line.isBlank() || line.startsWith("#")) {
        continue;
      }
      final int first = line.indexOf('\t');
      final int last = line.lastIndexOf('\t');
      if (first < 0 || first == last) {
        throw new IllegalArgumentException("Bad baseline line: " + line);
      }
      result
          .computeIfAbsent(line.substring(0, first), k -> new TreeMap<>())
          .put(line.substring(first + 1, last), Integer.parseInt(line.substring(last + 1)));
    }
    return result;
  }

  /** Formats counts as baseline lines, sorted, with a header comment. */
  public static List<String> format(Map<String, Map<String, Integer>> counts) {
    final List<String> lines = new ArrayList<>();
    lines.add("# Thin-template baseline: template, violation key, count. It only shrinks.");
    lines.add("# Lower it with: etc/ci-local.sh gradle test --tests TemplatesStayThinTest -Dthin.update=true");
    for (final Map.Entry<String, Map<String, Integer>> t : new TreeMap<>(counts).entrySet()) {
      for (final Map.Entry<String, Integer> k : new TreeMap<>(t.getValue()).entrySet()) {
        lines.add(t.getKey() + "\t" + k.getKey() + "\t" + k.getValue());
      }
    }
    return lines;
  }

  /** One template and key whose count rose above the baseline. */
  public static final class Finding {

    private final String path;
    private final String key;
    private final int allowed;
    private final int found;

    Finding(String path, String key, int allowed, int found) {
      this.path = path;
      this.key = key;
      this.allowed = allowed;
      this.found = found;
    }

    /** The template path, relative to the templates directory. */
    public String path() {
      return path;
    }

    /** The violation key. */
    public String key() {
      return key;
    }

    /** The finding as a message; {@code line} is 0 when the tag cannot be located. */
    public String describe(int line) {
      return path
          + (line > 0 ? ":" + line : "")
          + ": "
          + (allowed == 0 ? "new violation " : "more violations of ")
          + key
          + " ("
          + allowed
          + " allowed, "
          + found
          + " found)";
    }
  }

  /** The violations that are worse than the baseline: a key it does not list, or a higher count. */
  public static List<Finding> worse(
      Map<String, Map<String, Integer>> baseline, Map<String, Map<String, Integer>> current) {
    final List<Finding> findings = new ArrayList<>();
    for (final Map.Entry<String, Map<String, Integer>> t : current.entrySet()) {
      final Map<String, Integer> allowed = baseline.getOrDefault(t.getKey(), Map.of());
      for (final Map.Entry<String, Integer> k : t.getValue().entrySet()) {
        final int was = allowed.getOrDefault(k.getKey(), 0);
        if (k.getValue() > was) {
          findings.add(new Finding(t.getKey(), k.getKey(), was, k.getValue()));
        }
      }
    }
    return findings;
  }

  /**
   * The baseline lowered to the current counts, which must not be worse than the baseline: for
   * every template and key, the smaller of the two.
   */
  public static Map<String, Map<String, Integer>> lowered(
      Map<String, Map<String, Integer>> baseline, Map<String, Map<String, Integer>> current) {
    final Map<String, Map<String, Integer>> result = new TreeMap<>();
    for (final Map.Entry<String, Map<String, Integer>> t : current.entrySet()) {
      for (final Map.Entry<String, Integer> k : t.getValue().entrySet()) {
        final int was = baseline.getOrDefault(t.getKey(), Map.of()).getOrDefault(k.getKey(), 0);
        result
            .computeIfAbsent(t.getKey(), x -> new TreeMap<>())
            .put(k.getKey(), Math.min(was, k.getValue()));
      }
    }
    return result;
  }

  /** Total violations per language (the first path segment), sorted by language. */
  public static Map<String, Integer> totalsByLanguage(Map<String, Map<String, Integer>> counts) {
    final Map<String, Integer> totals = new TreeMap<>();
    for (final Map.Entry<String, Map<String, Integer>> t : counts.entrySet()) {
      final String language = t.getKey().substring(0, Math.max(t.getKey().indexOf('/'), 0));
      for (final int n : t.getValue().values()) {
        totals.merge(language, n, Integer::sum);
      }
    }
    return totals;
  }

  /** The 1-based line of the first tag a violation key stands for, or 0 when none is found. */
  public static int lineOf(String template, String key) {
    final int colon = key.indexOf(':');
    final String name = colon < 0 ? key : key.substring(colon + 1);
    final String full = key.startsWith("lambda:") ? "lambda." + name : name;
    final Matcher m =
        Pattern.compile("\\{\\{\\s*[#^]\\s*" + Pattern.quote(full) + "\\s*\\}\\}").matcher(template);
    if (!m.find()) {
      return 0;
    }
    int line = 1;
    for (int i = 0; i < m.start(); i++) {
      if (template.charAt(i) == '\n') {
        line++;
      }
    }
    return line;
  }
}
