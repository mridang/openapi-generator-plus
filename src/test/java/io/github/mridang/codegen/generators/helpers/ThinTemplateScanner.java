package io.github.mridang.codegen.generators.helpers;

import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.MustacheException;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.DecidedConstraints;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.files.DecidedServer;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedErrorRow;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Counts the logic a mustache template carries, so that the rule "a template prints decided values
 * and decides nothing" can be checked as a number.
 *
 * <p>A template is parsed with JMustache and walked with a {@link Mustache.Visitor}. Each section
 * ({@code {{#x}}}) and inverted section ({@code {{^x}}}) is a violation unless its name is in the
 * closed vocabulary: a loop separator, a field of the decided view (read by reflection from {@link
 * DecidedModel} and the classes nested in it), or a name the reviewed vocabulary file lists. Every
 * other name is counted as {@code section:<name>}. A lambda section outside the lambda whitelist is
 * counted as {@code lambda:<name>}. A template that cannot be parsed is counted as {@code
 * unparseable}.
 */
public final class ThinTemplateScanner {

  /** The vocabulary kinds a name can be listed under. */
  private static final Set<String> KINDS =
      Set.of("separator", "collection", "text", "project", "lambda");

  private final Set<String> decided;
  private final Set<String> allowed;
  private final Set<String> lambdas;

  private ThinTemplateScanner(Set<String> decided, Set<String> allowed, Set<String> lambdas) {
    this.decided = decided;
    this.allowed = allowed;
    this.lambdas = lambdas;
  }

  /**
   * Builds a scanner from the reviewed vocabulary file. Each non-blank, non-comment line is {@code
   * <kind> <name>}, where kind is one of separator, collection, text, project or lambda.
   */
  public static ThinTemplateScanner fromVocabulary(Path vocabulary) throws IOException {
    return fromVocabularyLines(Files.readAllLines(vocabulary, StandardCharsets.UTF_8));
  }

  /** As {@link #fromVocabulary(Path)}, from the lines of the file. */
  public static ThinTemplateScanner fromVocabularyLines(List<String> lines) {
    final Set<String> allowed = new HashSet<>();
    final Set<String> lambdas = new HashSet<>();
    for (final String raw : lines) {
      final String line = raw.strip();
      if (line.isEmpty() || line.startsWith("#")) {
        continue;
      }
      final int gap = line.indexOf(' ');
      final String kind = gap < 0 ? line : line.substring(0, gap);
      final String name = gap < 0 ? "" : line.substring(gap + 1).strip();
      if (name.isEmpty() || name.indexOf(' ') >= 0 || !KINDS.contains(kind)) {
        throw new IllegalArgumentException("Bad vocabulary line: " + raw);
      }
      if (kind.equals("lambda")) {
        lambdas.add(name);
      } else {
        allowed.add(name);
      }
    }
    return new ThinTemplateScanner(decidedNames(), allowed, lambdas);
  }

  /**
   * The names of the decided view: every public no-argument accessor, public field and record
   * component of {@link DecidedModel}, {@link DecidedTuple}, {@link DecidedParameter}, {@link
   * DecidedResponseHeaders}, {@link DecidedOperationView}, {@link DecidedArgumentSlot} and the classes
   * nested in them. A
   * {@code getX} or {@code isX} accessor counts as {@code x} as well, because mustache reads both.
   */
  public static Set<String> decidedNames() {
    final Set<String> names = new HashSet<>();
    final List<Class<?>> todo = new ArrayList<>(List.of(
            DecidedModel.class,
            DecidedTuple.class,
            DecidedParameter.class,
            DecidedResponseHeaders.class,
            DecidedOperationView.class,
            DecidedArgumentSlot.class,
            DecidedCall.class,
            DecidedClient.class,
            DecidedServer.class,
            DecidedErrorRow.class,
            DecidedConstraints.class));
    final Set<Class<?>> seen = new HashSet<>();
    while (!todo.isEmpty()) {
      final Class<?> c = todo.remove(todo.size() - 1);
      if (!seen.add(c)) {
        continue;
      }
      todo.addAll(List.of(c.getDeclaredClasses()));
      for (final Method m : c.getMethods()) {
        if (m.getParameterCount() != 0
            || Modifier.isStatic(m.getModifiers())
            || m.getDeclaringClass() == Object.class
            || m.getReturnType() == void.class) {
          continue;
        }
        final String n = m.getName();
        names.add(n);
        for (final String prefix : new String[] {"get", "is"}) {
          if (n.startsWith(prefix) && n.length() > prefix.length()) {
            names.add(
                Character.toLowerCase(n.charAt(prefix.length())) + n.substring(prefix.length() + 1));
          }
        }
      }
      for (final Field f : c.getFields()) {
        if (!Modifier.isStatic(f.getModifiers())) {
          names.add(f.getName());
        }
      }
    }
    return names;
  }

  /** Counts the violations of one template text: key to number of occurrences, sorted by key. */
  public Map<String, Integer> scan(String template) {
    final Map<String, Integer> counts = new TreeMap<>();
    final Mustache.Compiler compiler =
        Mustache.compiler().defaultValue("").withLoader(name -> new StringReader(""));
    try {
      compiler
          .compile(template)
          .visit(
              new Mustache.Visitor() {
                @Override
                public void visitText(String text) {}

                @Override
                public void visitVariable(String name) {}

                @Override
                public boolean visitInclude(String name) {
                  return false;
                }

                @Override
                public boolean visitSection(String name) {
                  count(name, counts);
                  return true;
                }

                @Override
                public boolean visitInvertedSection(String name) {
                  count(name, counts);
                  return true;
                }
              });
    } catch (MustacheException e) {
      counts.merge("unparseable", 1, Integer::sum);
    }
    return counts;
  }

  private void count(String name, Map<String, Integer> counts) {
    violation(name).ifPresent(key -> counts.merge(key, 1, Integer::sum));
  }

  /** The violation key of one section name, empty when the name is in the vocabulary. */
  Optional<String> violation(String name) {
    if (name.startsWith("lambda.")) {
      final String lambda = name.substring("lambda.".length());
      return lambdas.contains(lambda) ? Optional.empty() : Optional.of("lambda:" + lambda);
    }
    if (name.equals(".") || name.equals("this") || name.startsWith("-")) {
      return Optional.empty();
    }
    if (name.equals("vendorExtensions.decided") || name.equals("decided")) {
      return Optional.empty();
    }
    String path = name;
    if (path.startsWith("vendorExtensions.decided.")) {
      path = path.substring("vendorExtensions.decided.".length());
    } else if (path.startsWith("vendorExtensions.decidedCall.")) {
      path = path.substring("vendorExtensions.decidedCall.".length());
    } else if (path.startsWith("decided.")) {
      path = path.substring("decided.".length());
    } else if (path.startsWith("vendorExtensions.decidedChecks.")) {
      path = path.substring("vendorExtensions.decidedChecks.".length());
    } else if (path.startsWith("decidedGroup.")) {
      path = path.substring("decidedGroup.".length());
    } else if (path.startsWith("decidedSlot.")) {
      path = path.substring("decidedSlot.".length());
    }
    if (allowed.contains(name) || allowed.contains(path)) {
      return Optional.empty();
    }
    if (!path.startsWith("vendorExtensions.")) {
      final String head = path.contains(".") ? path.substring(0, path.indexOf('.')) : path;
      if (decided.contains(head)) {
        return Optional.empty();
      }
    }
    return Optional.of("section:" + name);
  }

  /** Scans every template under a language directory: relative path to violation counts. */
  public Map<String, Map<String, Integer>> scanTree(Path templatesRoot) throws IOException {
    final Map<String, Map<String, Integer>> result = new TreeMap<>();
    final List<Path> files;
    try (Stream<Path> walk = Files.walk(templatesRoot)) {
      files =
          walk.filter(p -> p.getFileName().toString().endsWith(".mustache"))
              .sorted()
              .collect(Collectors.toList());
    }
    for (final Path p : files) {
      final Map<String, Integer> counts =
          scan(Files.readString(p, StandardCharsets.UTF_8));
      if (!counts.isEmpty()) {
        result.put(templatesRoot.relativize(p).toString().replace('\\', '/'), counts);
      }
    }
    return result;
  }
}
