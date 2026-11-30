package io.github.mridang.codegen.spec.parity;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;

/**
 * The behaviour id of every test of one generated SDK, read from the test's metadata in the
 * test sources. A test name is a plain sentence; the catalogue id sits beside it in the idiom of
 * the language, and that is the only place this index reads it from:
 *
 * <ul>
 *   <li>java, kotlin: {@code @Tag("transport014")}
 *   <li>csharp: {@code [Trait("bhv", "transport014")]}
 *   <li>php: {@code test('...', ...)->group('transport014')}
 *   <li>python: {@code @pytest.mark.bhv("transport014")}
 *   <li>dart: {@code test('...', tags: ['transport014'], ...)}
 *   <li>elixir: {@code @tag bhv: "transport014"}
 *   <li>node, go, swift: a {@code // bhv: transport014} line above the test
 *   <li>rust: a {@code bhv: transport014} block comment above the test, since the generated
 *       library source allows no line comment and its unit tests live there
 *   <li>ruby: a {@code # bhv: transport014} line above the test
 * </ul>
 *
 * <p>The runners do not write that metadata into their JUnit reports, so a reported test is
 * matched to its declaration by name: both are lower-cased and stripped of every character that
 * is not a letter or digit, and the declaration whose name ends the reported name (the runners
 * prefix it with the class, suite or describe block) gives the id. When two declarations match,
 * the longer name wins, then the one whose enclosing class, suite or describe block the report
 * names, then the one whose file it names, then the one matched by the kind of name the runner
 * reported (a display name for a sentence, the identifier for a single word); a tie between two
 * different ids is reported as
 * ambiguous rather than guessed. A wrong pick cannot pass silently: it leaves one id missing and
 * another duplicated, and both fail the comparison.
 */
public final class TestIdIndex {

  /** Matches a catalogue id: lower-case letters, then exactly three digits. */
  private static final String ID = "([a-z]+\\d{3})";

  private static final String STRING = "\"((?:[^\"\\\\]|\\\\.)*)\"";

  private static final Pattern PLACEHOLDER =
      Pattern.compile("%[sdifjopc#]|\\$\\{[^}]*\\}|\\$\\w+|#\\{[^}]*\\}");

  private static final Pattern LITERAL = Pattern.compile("([\"'`])((?:\\\\.|(?!\\1).)*)\\1");

  private static final Set<String> SKIPPED_DIRECTORIES =
      Set.of(
          "node_modules", "vendor", ".out", "build", "target", "deps", "_build", ".dart_tool",
          ".build", "bin", "obj", ".gradle", ".git", ".pytest", ".venv");

  /** One test declaration and the names a runner may report it under. */
  static final class Entry {
    private final String id;
    private final List<String> keys;
    private final List<String> scopes;
    private final Set<String> displays;
    private final boolean exactScope;

    Entry(String id, List<String> keys, List<String> scopes) {
      this(id, keys, scopes, Set.of(), false);
    }

    Entry(
        String id,
        List<String> keys,
        List<String> scopes,
        Set<String> displays,
        boolean exactScope) {
      this.id = id;
      this.keys = List.copyOf(keys);
      this.scopes = List.copyOf(scopes);
      this.displays = Set.copyOf(displays);
      this.exactScope = exactScope;
    }

    /**
     * Whether the test may only match a report from its own enclosing class: a JVM test declared
     * in a nested class is not the same test as a method of that name in a sibling class.
     */
    boolean exactScope() {
      return exactScope;
    }

    /** The keys that come from a display name rather than the declared identifier. */
    Set<String> displays() {
      return displays;
    }

    String id() {
      return id;
    }

    List<String> keys() {
      return keys;
    }

    List<String> scopes() {
      return scopes;
    }
  }

  /** How one language marks a test with its id and names it. */
  private static final class Style {
    private final List<String> extensions;
    private final Pattern metadata;
    private final boolean nameBefore;
    private final Pattern declaration;
    private final List<Pattern> displays;
    private final Pattern scope;

    Style(
        List<String> extensions,
        Pattern metadata,
        boolean nameBefore,
        Pattern declaration,
        List<Pattern> displays,
        Pattern scope) {
      this.extensions = extensions;
      this.metadata = metadata;
      this.nameBefore = nameBefore;
      this.declaration = declaration;
      this.displays = displays;
      this.scope = scope;
    }

    List<String> extensions() {
      return extensions;
    }

    Pattern metadata() {
      return metadata;
    }

    boolean nameBefore() {
      return nameBefore;
    }

    Pattern declaration() {
      return declaration;
    }

    List<Pattern> displays() {
      return displays;
    }

    Pattern scope() {
      return scope;
    }
  }

  /** A declaration that matches a reported name, and how well. */
  private static final class Candidate {
    private final Entry entry;
    private final int scoped;
    private final int length;
    private final int display;

    Candidate(Entry entry, int scoped, int length, int display) {
      this.entry = entry;
      this.scoped = scoped;
      this.length = length;
      this.display = display;
    }

    int display() {
      return display;
    }

    Entry entry() {
      return entry;
    }

    int scoped() {
      return scoped;
    }

    int length() {
      return length;
    }
  }

  /** The languages whose reports name a test by its class's binary name, see {@link #lookup}. */
  private static final Set<String> JVM = Set.of("java", "kotlin");

  private static final Pattern JVM_SCOPE = Pattern.compile("\\b(?:class|object|struct)\\s+(\\w+)");

  private static final Map<String, Style> STYLES =
      Map.ofEntries(
          Map.entry(
              "java",
              new Style(
                  List.of(".java"),
                  Pattern.compile("@Tag\\(\"" + ID + "\"\\)"),
                  false,
                  Pattern.compile("\\bvoid\\s+(\\w+)\\s*\\("),
                  List.of(displayName()),
                  JVM_SCOPE)),
          Map.entry(
              "kotlin",
              new Style(
                  List.of(".kt"),
                  Pattern.compile("@Tag\\(\"" + ID + "\"\\)"),
                  false,
                  Pattern.compile("\\bfun\\s+(\\w+)\\s*\\("),
                  List.of(displayName()),
                  JVM_SCOPE)),
          Map.entry(
              "csharp",
              new Style(
                  List.of(".cs"),
                  Pattern.compile("\\[Trait\\(\"bhv\",\\s*\"" + ID + "\"\\)\\]"),
                  false,
                  Pattern.compile("\\b(?:void|Task)\\s+(\\w+)\\s*\\("),
                  List.of(Pattern.compile("DisplayName\\s*=\\s*" + STRING)),
                  JVM_SCOPE)),
          Map.entry(
              "swift",
              new Style(
                  List.of(".swift"),
                  Pattern.compile("// bhv: " + ID + "\\b"),
                  false,
                  Pattern.compile("\\bfunc\\s+(\\w+)\\s*\\("),
                  List.of(Pattern.compile("@Test\\(\\s*" + STRING)),
                  JVM_SCOPE)),
          Map.entry(
              "go",
              new Style(
                  List.of("_test.go"),
                  Pattern.compile("// bhv: " + ID + "\\b"),
                  false,
                  Pattern.compile("\\bfunc\\s+(\\w+)\\s*\\("),
                  List.of(),
                  Pattern.compile("^package\\s+(\\w+)", Pattern.MULTILINE))),
          Map.entry(
              "rust",
              new Style(
                  List.of(".rs"),
                  Pattern.compile("/\\* bhv: " + ID + " \\*/"),
                  false,
                  Pattern.compile("\\bfn\\s+(\\w+)\\s*[(<]"),
                  List.of(),
                  Pattern.compile("\\bmod\\s+(\\w+)\\s*\\{"))),
          Map.entry(
              "python",
              new Style(
                  List.of(".py"),
                  Pattern.compile("@pytest\\.mark\\.bhv\\(\"" + ID + "\"\\)"),
                  false,
                  Pattern.compile("\\bdef\\s+(\\w+)\\s*\\("),
                  List.of(),
                  Pattern.compile("^\\s*class\\s+(\\w+)", Pattern.MULTILINE))),
          Map.entry(
              "elixir",
              new Style(
                  List.of(".exs", ".ex"),
                  Pattern.compile("@tag bhv: \"" + ID + "\""),
                  false,
                  Pattern.compile("\\btest\\s+" + STRING),
                  List.of(),
                  Pattern.compile("\\bdescribe\\s+" + STRING))),
          Map.entry(
              "ruby",
              new Style(
                  List.of(".rb"),
                  Pattern.compile("# bhv: " + ID + "\\b"),
                  false,
                  Pattern.compile(
                      "\\b(?:(?:it|test)\\s*\\(?\\s*(?:'((?:[^'\\\\]|\\\\.)*)'|" + STRING
                          + ")|def\\s+(\\w+))"),
                  List.of(),
                  Pattern.compile("\\b(?:describe\\s+['\"]?([\\w:' ]+)|class\\s+(\\w+))"))),
          Map.entry(
              "node",
              new Style(
                  List.of(".ts", ".js", ".mts", ".mjs"),
                  Pattern.compile("// bhv: " + ID + "\\b"),
                  false,
                  Pattern.compile(
                      "(?:\\b(?:test|it)(?:\\.\\w+)*|\\))\\(\\s*([\"'`])((?:\\\\.|(?!\\1).)*)\\1"),
                  List.of(),
                  Pattern.compile("\\bdescribe(?:\\.\\w+)*\\(\\s*([\"'`])((?:\\\\.|(?!\\1).)*)\\1"))),
          Map.entry(
              "php",
              new Style(
                  List.of(".php"),
                  Pattern.compile("->group\\('" + ID + "'\\)"),
                  true,
                  Pattern.compile("\\b(?:test|it)\\(\\s*'((?:[^'\\\\]|\\\\.)*)'"),
                  List.of(),
                  Pattern.compile("\\bdescribe\\(\\s*'((?:[^'\\\\]|\\\\.)*)'"))),
          Map.entry(
              "dart",
              new Style(
                  List.of(".dart"),
                  Pattern.compile("\\btags:\\s*\\['" + ID + "'\\]"),
                  true,
                  Pattern.compile(
                      "\\btest\\(\\s*((?:(?:'(?:[^'\\\\]|\\\\.)*'|\"(?:[^\"\\\\]|\\\\.)*\")\\s*)+),\\s*tags:"),
                  List.of(),
                  Pattern.compile("\\bgroup\\(\\s*'((?:[^'\\\\]|\\\\.)*)'"))));

  private final List<Entry> entries;

  TestIdIndex(List<Entry> entries) {
    this.entries = List.copyOf(entries);
  }

  /** An index with no tests: every reported name reads as having no id. */
  public static TestIdIndex empty() {
    return new TestIdIndex(List.of());
  }

  private static Pattern displayName() {
    return Pattern.compile(
        "@DisplayName\\(\\s*((?:\"(?:[^\"\\\\]|\\\\.)*\"\\s*\\+?\\s*)+),?\\s*\\)");
  }

  /** The number of tests that carry an id. */
  public int size() {
    return entries.size();
  }

  /**
   * Reads every test source of the SDK under {@code root}.
   *
   * @param language the short language id
   * @param root the generated SDK
   */
  public static TestIdIndex scan(String language, Path root) {
    Style style = STYLES.get(language);
    if (style == null || !Files.isDirectory(root)) {
      return empty();
    }
    List<Entry> entries = new ArrayList<>();
    try (Stream<Path> files = Files.walk(root)) {
      for (Path file :
          files
              .filter(Files::isRegularFile)
              .filter(p -> !skipped(root, p))
              .filter(p -> style.extensions().stream().anyMatch(p.toString()::endsWith))
              .sorted()
              .collect(Collectors.toList())) {
        String text = Files.readString(file);
        entries.addAll(read(language, fileStem(file), text));
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return new TestIdIndex(entries);
  }

  private static boolean skipped(Path root, Path file) {
    for (Path part : root.relativize(file)) {
      if (SKIPPED_DIRECTORIES.contains(part.toString())) {
        return true;
      }
    }
    return false;
  }

  private static String fileStem(Path file) {
    String name = file.getFileName().toString();
    int dot = name.indexOf('.');
    return dot > 0 ? name.substring(0, dot) : name;
  }

  /** The tests of one source file. */
  static List<Entry> read(String language, String fileStem, String text) {
    Style style = STYLES.get(language);
    if (style == null) {
      return List.of();
    }
    List<Entry> entries = new ArrayList<>();
    List<Integer> starts = new ArrayList<>();
    List<String> before = new ArrayList<>();
    if (style.nameBefore()) {
      Matcher declaration = style.declaration().matcher(text);
      while (declaration.find()) {
        starts.add(declaration.start());
        before.add(joinLiterals(firstGroup(declaration)));
      }
    }
    Matcher metadata = style.metadata().matcher(text);
    while (metadata.find()) {
      String id = metadata.group(1);
      List<String> names = new ArrayList<>();
      Set<String> displayNames = new TreeSet<>();
      int at;
      if (style.nameBefore()) {
        int index = -1;
        for (int i = 0; i < starts.size() && starts.get(i) < metadata.start(); i++) {
          index = i;
        }
        if (index < 0) {
          continue;
        }
        names.add(before.get(index));
        at = starts.get(index);
      } else {
        Matcher declaration = style.declaration().matcher(text);
        if (!declaration.find(metadata.end())) {
          continue;
        }
        names.add(firstGroup(declaration));
        at = declaration.start();
        int from =
            Math.max(
                boundaryBefore(text, metadata.start()),
                previousDeclarationEnd(style.declaration(), text, metadata.start()));
        for (Pattern display : style.displays()) {
          Matcher m = display.matcher(text);
          m.region(from, at);
          while (m.find()) {
            String shown = joinLiterals(m.group(1));
            names.add(shown);
            displayNames.add(key(shown));
          }
        }
      }
      List<String> keys = new ArrayList<>();
      for (String name : names) {
        String key = key(name);
        if (!key.isEmpty() && !keys.contains(key)) {
          keys.add(key);
        }
      }
      List<String> scopes = new ArrayList<>();
      String scope = nearestScope(style.scope(), text, at);
      scopes.add(scope == null ? "" : BehaviourId.squash(scope));
      scopes.add(BehaviourId.squash(fileStem));
      entries.add(new Entry(id, keys, scopes, displayNames, JVM.contains(language)));
    }
    return entries;
  }

  /**
   * The squashed name, with {@code *} where the runner substitutes a value: a format placeholder
   * of a table test ({@code %s}, {@code %d}, {@code %j}) or an interpolation ({@code $value},
   * {@code ${value}}, {@code #{value}}).
   */
  static String key(String name) {
    List<String> parts = new ArrayList<>();
    for (String part : PLACEHOLDER.split(name, -1)) {
      parts.add(BehaviourId.squash(part));
    }
    String key = String.join("*", parts);
    return key.replaceAll("\\*+", "*").replaceAll("^\\*$", "");
  }

  /**
   * How many characters of a declared name the end of the reported name matches, or -1 when the
   * reported name does not end with it.
   */
  static int matchLength(String reported, String key) {
    if (key.indexOf('*') < 0) {
      return reported.endsWith(key) ? key.length() : -1;
    }
    StringBuilder pattern = new StringBuilder();
    int length = 0;
    for (String part : key.split("\\*", -1)) {
      if (pattern.length() > 0) {
        pattern.append("[a-z0-9]*");
      }
      pattern.append(Pattern.quote(part));
      length += part.length();
    }
    return Pattern.compile(pattern + "$").matcher(reported).find() ? length : -1;
  }

  /** The first non-null group of the match. */
  private static String firstGroup(Matcher m) {
    for (int g = m.groupCount(); g >= 1; g--) {
      String value = m.group(g);
      if (value != null && !(value.length() == 1 && "\"'`".contains(value))) {
        return value;
      }
    }
    return m.group();
  }

  /** The text of a run of string literals joined with {@code +} or adjacency, or the text itself. */
  private static String joinLiterals(String text) {
    Matcher m = LITERAL.matcher(text);
    StringBuilder joined = new StringBuilder();
    boolean any = false;
    while (m.find()) {
      joined.append(m.group(2));
      any = true;
    }
    return any ? joined.toString() : text;
  }

  /**
   * Where the declaration of the test before position {@code at} ends, or 0. A Kotlin test with an
   * expression body ({@code fun a() = helper()}) has no brace or semicolon to end it, so the
   * annotations of the next test start no later than this.
   */
  private static int previousDeclarationEnd(Pattern declaration, String text, int at) {
    Matcher m = declaration.matcher(text);
    m.region(0, at);
    int end = 0;
    while (m.find()) {
      end = m.end();
    }
    return end;
  }

  /** Where the annotation block holding position {@code at} starts. */
  private static int boundaryBefore(String text, int at) {
    for (int i = at - 1; i >= 0; i--) {
      char c = text.charAt(i);
      if (c == '}' || c == ';' || c == '{') {
        return i + 1;
      }
    }
    return 0;
  }

  @Nullable
  private static String nearestScope(Pattern scope, String text, int at) {
    Matcher m = scope.matcher(text);
    m.region(0, at);
    @Nullable String found = null;
    while (m.find()) {
      found = firstGroup(m);
    }
    return found;
  }

  /**
   * The id of a test as its runner reported it, or empty when no declaration matches (a test
   * with no id), or when two declarations with different ids match equally well.
   *
   * @param suite the class, suite or file the runner reported the test under
   * @param name the reported name of the test
   */
  public Lookup lookup(String suite, String name) {
    String bare = ParityIdComparison.withoutInputValues(name);
    String reported = BehaviourId.squash(bare);
    boolean sentence = bare.trim().contains(" ");
    String context = BehaviourId.squash(suite + " " + name);
    List<Candidate> candidates = new ArrayList<>();
    for (Entry entry : entries) {
      if (entry.exactScope() && !fromClass(entry, suite)) {
        continue;
      }
      int best = -1;
      int display = 0;
      for (String key : entry.keys()) {
        int length = matchLength(reported, key);
        boolean kind =
            sentence ? entry.displays().contains(key) : key.equals(entry.keys().get(0));
        int shown = kind ? 1 : 0;
        if (length > best || (length == best && shown > display)) {
          best = length;
          display = shown;
        }
      }
      if (best < 0) {
        continue;
      }
      int scoped = 0;
      for (int i = 0; i < entry.scopes().size(); i++) {
        String scope = entry.scopes().get(i);
        if (!scope.isEmpty() && context.contains(scope)) {
          scoped += i == 0 ? 2 : 1;
        }
      }
      candidates.add(new Candidate(entry, scoped, best, display));
    }
    if (candidates.isEmpty()) {
      return Lookup.NONE;
    }
    Comparator<Candidate> rank =
        Comparator.comparingInt(Candidate::length)
            .thenComparingInt(Candidate::scoped)
            .thenComparingInt(Candidate::display);
    Candidate top = candidates.stream().max(rank).orElseThrow();
    Set<String> tied = new TreeSet<>();
    for (Candidate c : candidates) {
      if (rank.compare(c, top) == 0) {
        tied.add(c.entry().id());
      }
    }
    if (tied.size() > 1) {
      return new Lookup(Optional.empty(), List.copyOf(tied));
    }
    return new Lookup(Optional.of(top.entry().id()), List.of());
  }

  /**
   * Whether the class a JVM report names is the class the declaration sits in. The reported suite
   * is the binary name of the test's class, {@code Outer$Inner}; only its last segment is the
   * declaring class, so a method of {@code Inner} never takes the id of a method of {@code Other}.
   */
  private static boolean fromClass(Entry entry, String suite) {
    String declared = entry.scopes().get(0);
    String name = suite.trim();
    String simple = name.substring(Math.max(name.lastIndexOf('$'), name.lastIndexOf('.')) + 1);
    if (declared.isEmpty() || simple.isEmpty()) {
      return true;
    }
    return BehaviourId.squash(simple).equals(declared);
  }

  /** The id a reported test resolved to, or the ids it could not choose between. */
  public static final class Lookup {
    static final Lookup NONE = new Lookup(Optional.empty(), List.of());

    private final Optional<String> id;
    private final List<String> ambiguous;

    Lookup(Optional<String> id, List<String> ambiguous) {
      this.id = id;
      this.ambiguous = List.copyOf(ambiguous);
    }

    /** The id, empty when no test or more than one test matched. */
    public Optional<String> id() {
      return id;
    }

    /** The ids of the tests that matched equally well, empty unless the name is ambiguous. */
    public List<String> ambiguous() {
      return ambiguous;
    }
  }

}
