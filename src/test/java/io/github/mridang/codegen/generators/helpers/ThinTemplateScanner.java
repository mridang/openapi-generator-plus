package io.github.mridang.codegen.generators.helpers;

import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.files.DecidedViews;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.operation.DecidedArgumentSlot;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import io.github.mridang.codegen.generators.operation.DecidedResponseHeaders;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/**
 * Counts the logic a mustache template carries, so that the rule "a template prints decided values
 * and decides nothing" can be checked as a number.
 *
 * <p>The template is read as a tree of sections. A section is allowed to stay when it is one of:
 *
 * <ul>
 *   <li>a scope: {@code {{#decided}}} or {@code {{#vendorExtensions.decided}}};
 *   <li>a whitelisted lambda;
 *   <li>a loop: a section (not inverted) over a list, which is either an accessor of the decided view
 *       that returns a collection or a name the vocabulary lists as {@code collection};
 *   <li>an optional block: a flag (a name under {@code when} or {@code clientWhen}, or one the
 *       vocabulary lists as {@code flag}) around several lines or a partial, outside every other flag;
 *   <li>an optional value: a name under {@code opt} whose body prints the value or holds a partial;
 *   <li>a separator: {@code -first}, {@code -last} or {@code -index} around literal text only;
 *   <li>a gate: a section (not inverted) on a known name, whose body holds no section or partial and
 *       prints exactly one value, in a template that has no inverted section of the same name.
 * </ul>
 *
 * <p>Everything else is a violation. {@code flag:<name>} is a flag that chooses one line or a part of
 * a line, a flag that is negated, or a flag inside another one (D325). The other keys are {@code branch:<name>} for a known name
 * used to choose between texts (an inverted section, an else pair, a nested condition, text with no
 * value or with several values, or a dotted path into a decided value such as {@code shape.list}),
 * {@code section:<name>} for a name that is neither decided nor in the vocabulary, and {@code
 * lambda:<name>} for a lambda outside the whitelist. A template whose sections do not nest is counted
 * as {@code unparseable}.
 *
 * <p>A name is known when it is in the vocabulary, when it is a path into one of the decided views,
 * or when it is a bare accessor of a decided view read inside a decided scope or loop. A bare name
 * outside a decided scope is not known only because some view has an accessor of that name.
 */
public final class ThinTemplateScanner {

  /** The vocabulary kinds a name can be listed under. */
  private static final Set<String> KINDS =
      Set.of("separator", "collection", "flag", "text", "project", "lambda");

  private static final List<String> DECIDED_ROOTS =
      List.of(
          "vendorExtensions.decided.",
          "decidedDoc.",
          "decidedSlot.",
          "decided.");
  private static final Set<String> SET_FLAGS = Set.of("clientWhen", "when");
  private static final Set<String> NEGATED_FLAGS = Set.of("clientUnless", "unless");
  private static final String OPTIONAL_VALUE = "opt";
  private static final Pattern FLAG_NAME = Pattern.compile("(?:.*\\.)?(?:has|no|any|not|non|with)[A-Z]\\w*");
  private static final Set<String> SCOPES = Set.of("decided", "vendorExtensions.decided");

  private final Set<String> decided;
  private final Set<String> decidedLists;
  private final Set<String> names;
  private final Set<String> collections;
  private final Set<String> flags;
  private final Set<String> separators;
  private final Set<String> lambdas;

  private ThinTemplateScanner(Map<String, Set<String>> vocabulary) {
    this.decided = decidedNames();
    this.decidedLists = decidedListNames();
    this.collections = vocabulary.getOrDefault("collection", Set.of());
    this.flags = vocabulary.getOrDefault("flag", Set.of());
    this.separators = vocabulary.getOrDefault("separator", Set.of());
    this.lambdas = vocabulary.getOrDefault("lambda", Set.of());
    this.names = new HashSet<>(vocabulary.getOrDefault("text", Set.of()));
    this.names.addAll(vocabulary.getOrDefault("project", Set.of()));
    this.names.addAll(this.collections);
  }

  /**
   * Builds a scanner from the reviewed vocabulary file. Each non-blank, non-comment line is {@code
   * <kind> <name>}, where kind is one of separator, collection, flag, text, project or
   * lambda. A name that reads as a flag, such as {@code hasServers}, is refused as a collection.
   */
  public static ThinTemplateScanner fromVocabulary(Path vocabulary) throws IOException {
    return fromVocabularyLines(Files.readAllLines(vocabulary, StandardCharsets.UTF_8));
  }

  /** As {@link #fromVocabulary(Path)}, from the lines of the file. */
  public static ThinTemplateScanner fromVocabularyLines(List<String> lines) {
    final Map<String, Set<String>> vocabulary = new HashMap<>();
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
      if ("collection".equals(kind) && FLAG_NAME.matcher(name).matches()) {
        throw new IllegalArgumentException("A name that reads as a flag is listed as a flag: " + raw);
      }
      vocabulary.computeIfAbsent(kind, k -> new HashSet<>()).add(name);
    }
    return new ThinTemplateScanner(vocabulary);
  }

  /**
   * What is stale in the vocabulary: a name listed twice, or one that no template opens as a section.
   *
   * @param vocabulary the lines of the vocabulary file
   * @param opened the names the templates open as sections
   * @return one message per stale line
   */
  public static List<String> staleLines(List<String> vocabulary, Set<String> opened) {
    final List<String> stale = new ArrayList<>();
    final Set<String> seen = new HashSet<>();
    for (final String raw : vocabulary) {
      final String line = raw.strip();
      if (line.isEmpty() || line.startsWith("#")) {
        continue;
      }
      final String name = line.substring(line.indexOf(' ') + 1).strip();
      if (!seen.add(name)) {
        stale.add(line + ": listed twice");
      } else if (!opened.contains(line.startsWith("lambda ") ? "lambda." + name : name)) {
        stale.add(line + ": no template opens it");
      }
    }
    return stale;
  }

  /** The names a template opens as sections, inverted ones included. */
  public static Set<String> openedNames(String template) {
    return tags(template).stream()
        .filter(tag -> tag.kind() == '#' || tag.kind() == '^')
        .map(Tag::name)
        .collect(Collectors.toSet());
  }

  /** How many optional blocks a template holds: the sections on a flag that the rule lets stay. */
  public long optionalBlocks(String template) {
    return tags(template).stream().filter(tag -> tag.kind() == '#' && isFlag(tag.name())).count();
  }

  /**
   * The names of the decided view: every public no-argument accessor, public field and record
   * component of {@link DecidedModel}, {@link DecidedTuple}, {@link DecidedParameter}, {@link
   * DecidedResponseHeaders}, {@link DecidedOperationView}, {@link DecidedArgumentSlot} and the classes
   * nested in them. A
   * {@code getX} or {@code isX} accessor counts as {@code x} as well, because mustache reads both.
   */
  public static Set<String> decidedNames() {
    return accessorNames(false);
  }

  /** The names of {@link #decidedNames()} that some view answers with a collection. */
  public static Set<String> decidedListNames() {
    return accessorNames(true);
  }

  private static Set<String> accessorNames(boolean listsOnly) {
    final Set<String> names = new HashSet<>();
    final List<Class<?>> todo = new ArrayList<>(List.of(
            DecidedModel.class,
            DecidedTuple.class,
            DecidedParameter.class,
            DecidedResponseHeaders.class,
            DecidedOperationView.class,
            DecidedArgumentSlot.class,
            DecidedClient.class,
            DecidedViews.class));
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
            || m.getReturnType() == void.class
            || (listsOnly && !Collection.class.isAssignableFrom(m.getReturnType()))) {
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
        if (!Modifier.isStatic(f.getModifiers())
            && (!listsOnly || Collection.class.isAssignableFrom(f.getType()))) {
          names.add(f.getName());
        }
      }
    }
    return names;
  }

  /** One section of a template, or a value or partial tag inside one. */
  private static final class Node {
    private final char kind;
    private final String name;
    private final List<Node> children = new ArrayList<>();
    private final int from;
    private int to;
    private boolean spansLines;

    Node(char kind, String name, int from) {
      this.kind = kind;
      this.name = name;
      this.from = from;
    }

    boolean section() {
      return kind == '#' || kind == '^';
    }
  }

  private static final char VALUE = 'v';

  /** Counts the violations of one template text: key to number of occurrences, sorted by key. */
  public Map<String, Integer> scan(String template) {
    final Map<String, Integer> counts = new TreeMap<>();
    final Node root = parse(template);
    if (root == null) {
      counts.put("unparseable", 1);
      return counts;
    }
    final Set<String> inverted = new HashSet<>();
    collectInverted(root, inverted);
    walk(root, false, false, inverted, counts);
    return counts;
  }

  /**
   * One tag of a template.
   *
   * @param kind the sigil of the tag, or {@code v} for a value written with two or three braces
   * @param name what the tag names, without the white space around it
   */
  record Tag(char kind, String name) {}

  /**
   * A tag with its place in the text.
   *
   * @param tag the tag
   * @param from where the tag starts
   * @param to where the text after it starts
   */
  private record Placed(Tag tag, int from, int to) {}

  /**
   * The tags of a template in order, read as the template engine reads them: a tag that meets an
   * opening brace before it closes is text, and the search starts again at that brace. Code of the
   * generated language such as {@code [][]byte{{}, x}} is therefore no tag. A comment is the one tag
   * that may hold an opening brace.
   */
  static List<Tag> tags(String template) {
    return placed(template).stream().map(Placed::tag).collect(Collectors.toList());
  }

  private static List<Placed> placed(String template) {
    final List<Placed> tags = new ArrayList<>();
    int at = template.indexOf("{{");
    while (at >= 0) {
      final boolean triple = template.startsWith("{", at + 2);
      final int body = at + (triple ? 3 : 2);
      final int close = template.indexOf(triple ? "}}}" : "}}", body);
      final int brace = template.indexOf('{', body);
      final boolean comment = template.startsWith("!", body);
      if (close < 0) {
        at = brace < 0 ? -1 : template.indexOf("{{", brace);
      } else if (!comment && brace >= 0 && brace < close) {
        at = template.startsWith("{", brace + 1) ? brace : template.indexOf("{{", brace + 1);
      } else {
        final int end = close + (triple ? 3 : 2);
        tags.add(new Placed(tag(template.substring(body, close).strip(), triple), at, end));
        at = template.indexOf("{{", end);
      }
    }
    return tags;
  }

  private static Tag tag(String text, boolean triple) {
    final char sigil = text.isEmpty() || triple ? VALUE : text.charAt(0);
    return switch (sigil) {
      case '#', '^', '/', '>', '!', '=' -> new Tag(sigil, text.substring(1).strip());
      case '&' -> new Tag(VALUE, text.substring(1).strip());
      default -> new Tag(VALUE, text);
    };
  }

  @Nullable
  private static Node parse(String template) {
    final Node root = new Node('#', "", 0);
    final Deque<Node> open = new ArrayDeque<>();
    open.push(root);
    for (final Placed placed : placed(template)) {
      final Tag tag = placed.tag();
      final Node top = java.util.Objects.requireNonNull(open.peek());
      switch (tag.kind()) {
        case '#', '^' -> {
          final Node section = new Node(tag.kind(), tag.name(), placed.to());
          top.children.add(section);
          open.push(section);
        }
        case '/' -> {
          if (open.size() < 2 || !top.name.equals(tag.name())) {
            return null;
          }
          top.to = placed.from();
          top.spansLines = spansLines(template.substring(top.from, placed.from()));
          open.pop();
        }
        case '!', '=' -> {}
        default -> top.children.add(new Node(tag.kind(), tag.name(), placed.to()));
      }
    }
    return open.size() == 1 ? root : null;
  }

  /** Whether a body is more than one line, the line breaks beside its own tags left out. */
  private static boolean spansLines(String body) {
    int from = 0;
    int to = body.length();
    while (from < to && body.charAt(from) == '\n') {
      from++;
    }
    while (to > from && body.charAt(to - 1) == '\n') {
      to--;
    }
    return body.substring(from, to).indexOf('\n') >= 0;
  }

  private static void collectInverted(Node node, Set<String> inverted) {
    for (final Node child : node.children) {
      if (child.kind == '^') {
        inverted.add(child.name);
      }
      collectInverted(child, inverted);
    }
  }

  private void walk(
      Node node, boolean inDecided, boolean inFlag, Set<String> inverted, Map<String, Integer> counts) {
    for (final Node child : node.children) {
      if (!child.section()) {
        continue;
      }
      final boolean flag = isFlag(child.name) || isOptionalValue(child.name);
      (flag ? flagViolation(child, inFlag) : violation(child, inDecided, inverted)).ifPresent(key -> counts.merge(key, 1, Integer::sum));
      walk(child, inDecided || isDecidedPath(child.name), inFlag || flag, inverted, counts);
    }
  }

  /**
   * A flag may only add a block of several lines, which Java never writes, or a partial. One line is a
   * text Java decides, a negated flag is half of an if and an else, and a flag inside another one is a
   * condition the template composes.
   */
  private static Optional<String> flagViolation(Node section, boolean inFlag) {
    final boolean partial = holds(section, '>', null);
    final boolean allowed =
        isOptionalValue(section.name)
            ? partial || holds(section, VALUE, ".")
            : !NEGATED_FLAGS.contains(parent(section.name)) && (partial || section.spansLines);
    return section.kind == '#' && !inFlag && allowed
        ? Optional.empty()
        : Optional.of("flag:" + section.name);
  }

  /**
   * The one-item lists of a yes or no that a template opens where a flag may not stand (D490). A flag handed
   * over as a list is still a flag, so the rule of D325 holds for it: it adds several lines or a partial, and
   * never inside another flag. A body of line breaks only is layout, which stays in the template.
   *
   * @param template the text of the template
   * @param flags the names that are such a list, by the last segment
   * @return the names that break the rule, in order
   */
  public static List<String> misusedFlagLists(String template, Set<String> flags) {
    final List<String> misused = new ArrayList<>();
    final Node root = parse(template);
    if (root != null) {
      misusedFlagLists(root, false, flags, template, misused);
    }
    return misused;
  }

  private static void misusedFlagLists(
      Node node, boolean inFlag, Set<String> flags, String template, List<String> misused) {
    for (final Node child : node.children) {
      if (!child.section()) {
        continue;
      }
      final boolean listed = flags.contains(lastSegment(child.name));
      final boolean flag = listed || SET_FLAGS.contains(parent(child.name));
      if (flag) {
        final String body = template.substring(child.from, child.to).stripTrailing();
        final boolean lines = body.isEmpty() || body.substring(leadingBreaks(body)).indexOf('\n') >= 0;
        if (inFlag || !(lines || holds(child, '>', null))) {
          misused.add(child.name);
        }
      }
      misusedFlagLists(child, inFlag || flag, flags, template, misused);
    }
  }

  private static int leadingBreaks(String body) {
    int at = 0;
    while (at < body.length() && body.charAt(at) == '\n') {
      at++;
    }
    return at;
  }

  private static boolean holds(Node node, char kind, @Nullable String name) {
    return node.children.stream()
        .anyMatch(child -> (child.kind == kind && (name == null || name.equals(child.name)))
            || holds(child, kind, name));
  }

  private Optional<String> violation(Node section, boolean inDecided, Set<String> inverted) {
    final String name = section.name;
    final boolean plain = section.kind == '#';
    if (name.startsWith("lambda.")) {
      final String lambda = name.substring("lambda.".length());
      return lambdas.contains(lambda) ? Optional.empty() : Optional.of("lambda:" + lambda);
    }
    if (plain && SCOPES.contains(name)) {
      return Optional.empty();
    }
    if (separators.contains(name)) {
      final boolean literal = section.children.isEmpty();
      return literal ? Optional.empty() : Optional.of("branch:" + name);
    }
    if (!known(name, inDecided)) {
      return Optional.of("section:" + name);
    }
    if (plain && isLoop(name, inDecided)) {
      return Optional.empty();
    }
    if (plain && !inverted.contains(name) && printsOneValue(section)) {
      return Optional.empty();
    }
    return Optional.of("branch:" + name);
  }

  private static boolean isDecidedPath(String name) {
    return SCOPES.contains(name) || DECIDED_ROOTS.stream().anyMatch(name::startsWith);
  }

  private static String relative(String name) {
    for (final String root : DECIDED_ROOTS) {
      if (name.startsWith(root)) {
        return name.substring(root.length());
      }
    }
    return name;
  }

  private boolean known(String name, boolean inDecided) {
    if (name.equals(".")
        || name.equals("this")
        || names.contains(name)
        || collections.contains(name)) {
      return true;
    }
    final boolean rooted = DECIDED_ROOTS.stream().anyMatch(name::startsWith);
    if (!rooted && !inDecided) {
      return false;
    }
    final String path = relative(name);
    final int dot = path.indexOf('.');
    return decided.contains(dot < 0 ? path : path.substring(0, dot));
  }

  private boolean isLoop(String name, boolean inDecided) {
    if (collections.contains(name)) {
      return true;
    }
    if (!DECIDED_ROOTS.stream().anyMatch(name::startsWith) && !inDecided) {
      return false;
    }
    return decidedLists.contains(lastSegment(name));
  }

  /** A flag: read by name from a view, as in {@code decided.clientWhen.hasServers}, or listed as one. */
  private boolean isFlag(String name) {
    final String parent = parent(name);
    return flags.contains(name) || SET_FLAGS.contains(parent) || NEGATED_FLAGS.contains(parent);
  }

  /** A value read by name from a view, a block of the one value or none. */
  private static boolean isOptionalValue(String name) {
    return OPTIONAL_VALUE.equals(parent(name));
  }

  /** The segment before the last one of a dotted name, empty when it has none. */
  private static String parent(String name) {
    final int last = name.lastIndexOf('.');
    return last < 0 ? "" : lastSegment(name.substring(0, last));
  }

  private static String lastSegment(String name) {
    return name.substring(name.lastIndexOf('.') + 1);
  }

  private boolean printsOneValue(Node section) {
    int values = 0;
    for (final Node child : section.children) {
      if (child.kind == VALUE) {
        values++;
      } else if (child.kind == '#'
          && child.name.startsWith("lambda.")
          && lambdas.contains(child.name.substring("lambda.".length()))) {
        values +=
            (int) child.children.stream().filter(inner -> inner.kind == VALUE).count();
        if (child.children.stream().anyMatch(inner -> inner.kind != VALUE)) {
          return false;
        }
      } else {
        return false;
      }
    }
    return values == 1;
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
