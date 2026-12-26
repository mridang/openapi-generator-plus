package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.helpers.GeneratedReferenceChecker;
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
 * the others. The rules {@code file-name}, {@code declared-type}, {@code declared-member},
 * {@code generation} and {@code bare-container} fail the build. {@code undeclared-type} is reported
 * only, unless the system property {@code shapeMatrix.strict} is true.
 */
class AbstractBetterCodegenOutputTest {

  /** The number of examples printed per rule and language. */
  private static final int EXAMPLES = 2;

  /**
   * Words that are statement keywords and also reserved words. The member heuristics of
   * {@link ModelOutputRules} capture them from statements ({@code else:}, {@code def self.x},
   * {@code case let}, {@code for (final v in}), where they are not declared names, so a hit on
   * one of them is not a declared member. {@code left}, {@code right} and {@code type} are
   * contextual keywords that a language allows as a name.
   */
  private static final Set<String> STATEMENT_WORDS =
      Set.of("case", "else", "elif", "self", "let", "in", "is", "for", "if", "while", "try",
          "except", "finally", "with", "as", "mod", "left", "right", "type");

  /** A type test or cast written before a container word, as in {@code x instanceof Set}. */
  private static final Pattern TYPE_TEST = Pattern.compile("(?:instanceof|\\bis!?|\\bas)\\s+$");

  private static final Pattern MARKER = Pattern.compile("\\[matrix row \\d+ feature \\d+ slot \\d+ name \\d+\\]");

  private static final Pattern STRING_LITERAL = Pattern.compile("\"(?:[^\"\\\\]|\\\\.)*\"|'(?:[^'\\\\]|\\\\.)*'|`[^`]*`");

  private static final Pattern CAPITALISED = Pattern.compile("\\b[A-Z][A-Za-z0-9_]*(?:-[A-Za-z0-9_]+)*\\b");

  private static final Pattern WORD = Pattern.compile("\\b[A-Za-z_]\\w*\\b");

  /** The languages whose single quotes hold a text; in the others they hold one character. */
  private static final Set<String> QUOTES_TEXT = Set.of("php", "python", "ruby", "node", "dart", "elixir");

  /** The languages whose line comments start with a hash; PHP has the other two kinds of comment as well. */
  private static final Set<String> HASH_COMMENTS = Set.of("python", "ruby", "elixir", "php");

  /** A name a Go file takes from the models package, which holds constants and functions besides types. */
  private static final Pattern GO_MODEL = Pattern.compile("\\bmodels\\.([A-Z]\\w*)");

  /**
   * The uses of a library name that is also the name of a petstore model or helper, in the unit tests of each
   * language. Each is written as the library is used, so the petstore's own class of that name is still found.
   */
  private static final Map<String, String> LIBRARY_USE = Map.ofEntries(
      Map.entry("csharp", "\\bTask\\b|\\.Token\\b|\\bFile\\.|ActivityKind\\.Client\\b"),
      Map.entry("elixir", "\\bFile\\."),
      Map.entry("go", "\\.Type\\b|\\bType:|http\\.Client\\b"),
      Map.entry("java", "@Tag\\b|api\\.Tag\\b|\\bVersion\\b|java\\.io\\.File\\b|Flow\\.Subscription\\b"),
      Map.entry("kotlin", "@Tag\\b|api\\.Tag\\b|Dispatchers\\.Default\\b"),
      Map.entry("node", "\\bObject\\b"),
      Map.entry("php", "Psr\\\\Http\\\\Client\\\\|\\bClientInterface\\b"),
      Map.entry("python", "\\blogging\\.Handler\\b"),
      Map.entry("ruby", "\\bFile\\b|Docker::Network\\b"),
      Map.entry("rust", "\\bOutput\\s*=|::Network\\b|\\bDefault\\b|::File\\b|::Client\\b|log::Metadata\\b"),
      Map.entry("swift", "\\bTask\\b|Logger\\.Metadata\\b"));

  /** A type declaration, in any of the twelve languages, or a Go function: the test files of a Go package share both. */
  private static final Pattern DECLARED_TYPE = Pattern.compile(
      "\\b(?:class|interface|enum|record|struct|trait|protocol|object|type|module|defmodule|actor|typealias)\\s+"
          + "(?:class\\s+)?(?:[A-Za-z]\\w*\\.)*([A-Z]\\w*)|(?m)^func ([a-z]\\w*)\\(");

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
    // The clean rules fail the build. undeclared-type stays report-only, because its capitalised-word
    // heuristic also reads type names that a language provides without a declaration; it fails only
    // under -DshapeMatrix.strict=true.
    boolean strict = Boolean.getBoolean("shapeMatrix.strict");
    long total = found.values().stream()
        .flatMap(List::stream)
        .filter(v -> strict || !v.rule.equals("undeclared-type"))
        .count();
    assertEquals(0L, total, "model output violations, see the summary above");
  }

  /**
   * The document {@code special-text/openapi.yaml} puts a quote, a dollar, a brace and an ampersand into every
   * kind of text that ends up in a string literal: the request path, the server URLs and their variables, the
   * default base URL, a response header name, a discriminator name and its mapping values. Each language
   * must print each text as the literal that evaluates to it (#583, #594).
   */
  @Test
  void aTextOfTheDocumentIsOneLiteralInEveryLanguage() throws IOException {
    Path spec = Path.of("src/test/resources/special-text/openapi.yaml").toAbsolutePath();
    List<String> texts = List.of(
        "/users/$count/o'k/{id}",
        "https://alt.example/$x/{zone}/o'k?a=1&b=2",
        "https://fixed.example/$x/o'k?a=1&b=2",
        "https://api.example/$v/e'u/o'k",
        "https://api.example/$v/{re$gion}/o'k",
        "re$gion",
        "X-R&D'$x",
        "@type",
        "k$i'n\"d&{}",
        "l'e$f\"t&",
        "s'u$b\"&",
        "x-k&y'$x");
    List<String> missing = new ArrayList<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      Path out = dir.resolve("special-" + language.name);
      Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Special Text"));
      props.put("skipFormatter", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, out, spec.toString());
      String source = sources(out, language.name.equals("ruby") ? ".rb" : language.extension);
      for (String text : texts) {
        // Ruby lists the API key headers as words, which hold every character but a space and a bracket.
        String printed = language.name.equals("ruby") && text.startsWith("x-k") ? "%w[" + text + "]" : literal(language.name, text);
        if (!source.contains(printed)) {
          missing.add(language.name + " " + printed);
        }
        String raw = quote(language.name) + text + quote(language.name);
        if (!raw.equals(literal(language.name, text)) && source.contains(raw)) {
          missing.add(language.name + " prints raw " + raw);
        }
      }
    }
    assertEquals(List.of(), missing);
  }

  /**
   * The document {@code special-text/documentation.yaml} puts {@code &}, {@code <}, quotes, a backtick and an
   * equals sign into every text a person writes: the info object, tags, servers, summaries, descriptions, links,
   * enum values, defaults and names. No HTML entity may reach any file (D41, #596); only the numeric
   * reference of a character XML reserves is allowed, in the XML of a C# doc comment.
   */
  @Test
  void noHtmlEntityReachesAnyFileOfAnyLanguage() throws IOException {
    Path spec = Path.of("src/test/resources/special-text/documentation.yaml").toAbsolutePath();
    Pattern entity = Pattern.compile("&(?:amp|lt|gt|quot|apos|#(?!38;|60;|34;)\\d+|#x[0-9A-Fa-f]+);");
    List<String> found = new ArrayList<>();
    List<String> manifests = new ArrayList<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      Path out = dir.resolve("entities-" + language.name);
      Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Special Text"));
      props.put("skipFormatter", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, out, spec.toString());
      try (Stream<Path> files = Files.walk(out)) {
        for (Path file : files.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
          String name = file.toString();
          String text = Files.readString(file);
          for (String line : Splitter.on('\n').split(text)) {
            if (entity.matcher(line).find()) {
              found.add(out.relativize(file) + ": " + line.strip());
            }
          }
          if (name.endsWith("package.json") || name.endsWith("composer.json") || name.endsWith("docfx.json")) {
            Json.mapper().readTree(text);
            manifests.add(file.getFileName().toString());
          }
          if (text.contains("Cats") && file.equals(out.resolve("README.md"))) {
            String heading = Splitter.on('\n').split(text).iterator().next();
            assertEquals("# Cats & Dogs \\<API> `x`='y' SDK", heading, language.name);
            manifests.add("README.md " + language.name);
          }
        }
      }
    }
    assertEquals(List.of(), found);
    assertEquals(15, manifests.size(), manifests.toString());
  }

  /**
   * One document with a tuple as a response, the items of an array, a nested property, a map value, an
   * {@code allOf} member's property, a parameter and a component gives the same source files when it
   * declares OpenAPI 3.1 as when it declares 3.2, in every language (#679).
   */
  @Test
  void aTupleIsTheSameTypeInA31AndA32Document() throws IOException {
    String document = """
        openapi: VERSION
        info: {title: Special Text, version: 1.0.0}
        servers: [{url: 'https://api.example'}]
        paths:
          /position:
            get:
              operationId: getPosition
              parameters:
                - {name: near, in: query, schema: {type: array, prefixItems: [{type: number}, {type: number}]}}
                - {name: range, in: query, schema: {$ref: '#/components/schemas/Range'}}
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema: {type: array, prefixItems: [{type: number, title: latitude}, {type: number, title: longitude}]}
          /track:
            get:
              operationId: getTrack
              responses:
                '200':
                  description: ok
                  content:
                    application/json:
                      schema: {$ref: '#/components/schemas/Track'}
        components:
          schemas:
            Range: {type: array, prefixItems: [{type: string}, {type: boolean}]}
            Track:
              allOf:
                - type: object
                  properties:
                    start: {type: array, prefixItems: [{type: string}, {type: number}]}
                - type: object
                  properties:
                    points:
                      type: array
                      items: {type: array, prefixItems: [{type: boolean}, {type: number}]}
                    marks:
                      type: object
                      additionalProperties: {type: array, prefixItems: [{type: number}, {type: boolean}]}
                    leg:
                      type: object
                      properties:
                        end: {type: array, prefixItems: [{type: boolean}, {type: string}]}
        """;
    List<String> different = new ArrayList<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      List<String> written = new ArrayList<>();
      for (String version : List.of("3.1.0", "3.2.0")) {
        Path spec = dir.resolve("tuples-" + version + ".yaml");
        Files.writeString(spec, document.replace("VERSION", version));
        Path out = dir.resolve("tuples-" + version + "-" + language.name);
        Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Special Text"));
        props.put("skipFormatter", "true");
        ClientGenerator.generateClient(language.name + "-plus", props, out, spec.toString());
        written.add(sources(out, language.name.equals("ruby") ? ".rb" : language.extension));
      }
      List<String> older = Splitter.on('\n').splitToList(written.get(0));
      List<String> newer = Splitter.on('\n').splitToList(written.get(1));
      for (int i = 0; i < Math.max(older.size(), newer.size()); i++) {
        String line = i < older.size() ? older.get(i) : "no line";
        String other = i < newer.size() ? newer.get(i) : "no line";
        if (!line.equals(other)) {
          different.add(language.name + " 3.1 [" + line.strip() + "] 3.2 [" + other.strip() + "]");
          break;
        }
      }
    }
    assertEquals(List.of(), different);
  }

  /**
   * The client type takes its name from the {@code clientClassName} option, so an example or a sentence of a
   * document that names it by the default names a type that does not exist (#606). The clients of other libraries
   * ({@code http.Client}, {@code reqwest::Client}) keep their names.
   */
  @Test
  void everyDocumentNamesTheClientTypeByItsOption() throws IOException {
    Path spec = Path.of("src/test/resources/special-text/openapi.yaml").toAbsolutePath();
    Pattern byDefault = Pattern.compile("(?<!http\\.)(?<!::)(?<![A-Za-z\\\\])Client"
        + "(?:Behaviour|Protocol|Interface)?(?:\\.\\w|::\\w|\\(|[,)]? \\{|, error)");
    List<String> found = new ArrayList<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      Path out = dir.resolve("client-name-" + language.name);
      Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Special Text"));
      props.put("clientClassName", "Harbour");
      props.put("skipFormatter", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, out, spec.toString());
      for (String document : List.of("README.md", "SKILLS.md")) {
        for (String line : Splitter.on('\n').split(Files.readString(out.resolve(document)))) {
          Matcher named = byDefault.matcher(line);
          while (named.find()) {
            found.add(language.name + "/" + document + ": " + named.group());
          }
        }
      }
    }
    assertEquals(List.of(), found);
  }

  /**
   * The calls of these languages hand the runtime the name of the operation with its class. A template that reads a
   * key the generator no longer sets prints an empty text, which every language compiles.
   */
  @Test
  void everyCallCarriesTheNameOfItsOperation() throws IOException {
    Path spec = Path.of("src/test/resources/special-text/openapi.yaml").toAbsolutePath();
    Pattern named = Pattern.compile("[\"']UsersApi(?:\\.|::)count_?users[\"']", Pattern.CASE_INSENSITIVE);
    List<String> unnamed = new ArrayList<>();
    Set<String> qualified = Set.of("csharp", "dart", "kotlin", "ruby", "rust");
    for (Language language : ModelOutputRules.LANGUAGES.stream().filter(l -> qualified.contains(l.name)).toList()) {
      Path out = dir.resolve("call-name-" + language.name);
      Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Special Text"));
      props.put("skipFormatter", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, out, spec.toString());
      String extension = language.name.equals("ruby") ? ".rb" : language.extension;
      if (!named.matcher(sources(out, extension)).find()) {
        unnamed.add(language.name);
      }
    }
    assertEquals(List.of(), unnamed);
  }

  /**
   * The petstore tests read the root error, the environment prefix and the packages from the options. A default typed
   * by hand passes only while the fixture is generated with that default (#533).
   */
  @Test
  void theTestsNameNothingByTheDefaultOfAnOption() throws IOException {
    Pattern byDefault = Pattern.compile(
        "(?<![A-Za-z])OpenAPIException(?!\\()|SWAGGER_PETSTORE_OPEN|com\\.example\\.petstore|PetstoreClient");
    List<String> found = new ArrayList<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      Path out = dir.resolve("options-" + language.name);
      Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Harbour"));
      props.put("errorPrefix", "Mooring");
      props.put("envVarPrefix", "MOORING");
      props.put("skipFormatter", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, out);
      Matcher typed = byDefault.matcher(sources(out, language.extension));
      while (typed.find()) {
        found.add(language.name + ": " + typed.group());
      }
    }
    assertEquals(List.of(), found);
  }

  /**
   * The unit tests that {@code generateUnitTests} writes for any document name only what that document generates
   * (#637). A name counts when a file of the petstore output with the whole test tree declares it and no file of the
   * unit test output does, so a helper of the petstore suite and a class behind a condition are both found. The
   * tests inside the Rust crate are unit tests as well, and every document gets them (#720).
   */
  @Test
  void theUnitTestsNameOnlyWhatTheirDocumentDeclares() throws IOException {
    Path spec = dir.resolve("one-server.yaml");
    Files.writeString(spec, """
        openapi: 3.0.3
        info: {title: Ledger, version: 1.0.0}
        servers: [{url: 'https://ledger.example.org'}]
        paths:
          /entries:
            get:
              operationId: listEntries
              tags: [ledger]
              responses:
                '200':
                  description: ok
                  content: {application/json: {schema: {$ref: '#/components/schemas/Entry'}}}
        components:
          schemas:
            Entry: {type: object, properties: {id: {type: string}}}
        """);
    Pattern server = Pattern.compile("(?i)(?:\\bservers?(?:\\.|::)all(?:\\(\\))?\\[|\\bserver_?)([1-9])\\b");
    List<String> found = new ArrayList<>();
    for (Language language : ModelOutputRules.LANGUAGES) {
      Path full = dir.resolve("full-" + language.name);
      Map<String, Object> props = new HashMap<>(BenchmarkRunner.properties(language.name, "Ledger"));
      props.put("skipFormatter", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, full);
      Path unit = dir.resolve("unit-" + language.name);
      props.put("generateUnitTests", "true");
      ClientGenerator.generateClient(language.name + "-plus", props, unit, spec.toString());
      // Ruby is listed by its signature files, and an Elixir test is a script.
      List<String> extensions = switch (language.name) {
        case "ruby" -> List.of(".rb");
        case "elixir" -> List.of(".ex", ".exs");
        default -> List.of(language.extension);
      };
      StringBuilder every = new StringBuilder();
      StringBuilder own = new StringBuilder();
      for (String extension : extensions) {
        every.append(sources(full, extension));
        own.append(sources(unit, extension));
      }
      String output = own.toString();
      Set<String> missing = declared(every.toString());
      missing.removeAll(declared(output));
      missing.removeAll(Set.of("Error", "Thread", "Ledger"));
      GeneratedReferenceChecker.check(language.name + "-plus", unit)
          .forEach(problem -> found.add(language.name + ": " + problem));
      try (Stream<Path> files = Files.walk(unit)) {
        for (Path file : files.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
          String path = unit.relativize(file).toString().toLowerCase(java.util.Locale.ROOT);
          if (extensions.stream().noneMatch(path::endsWith)) {
            continue;
          }
          String text = Files.readString(file);
          if (path.contains("test") && language.name.equals("elixir") && text.isBlank()) {
            found.add(language.name + "/" + unit.relativize(file) + ": the unit test is written empty");
          }
          int inCrate = language.name.equals("rust") ? text.indexOf("#[cfg(test)]") : -1;
          if (!path.contains("test") && inCrate < 0) {
            continue;
          }
          String code = code(language.name, path.contains("test") ? text : text.substring(inCrate));
          code = Pattern.compile(LIBRARY_USE.getOrDefault(language.name, "(?!)")).matcher(code).replaceAll("''");
          Matcher word = WORD.matcher(code);
          Set<String> named = new TreeSet<>();
          while (word.find()) {
            if (missing.contains(word.group())) {
              named.add(word.group());
            }
          }
          Matcher model = GO_MODEL.matcher(code);
          while (language.name.equals("go") && model.find()) {
            if (!Pattern.compile("(?m)^\\s*(?:type |func |var |const )?" + model.group(1) + "\\b").matcher(output).find()) {
              named.add(model.group());
            }
          }
          Matcher later = server.matcher(code);
          while (later.find()) {
            named.add(later.group());
          }
          named.forEach(name -> found.add(language.name + "/" + unit.relativize(file) + ": " + name));
        }
      }
    }
    assertEquals(List.of(), found);
  }

  /**
   * The code of a source file: each comment and each text is replaced by an empty text. One expression reads both,
   * from left to right, so a quote inside a comment starts no text and a slash inside a text starts no comment.
   */
  private static String code(String language, String source) {
    boolean hash = HASH_COMMENTS.contains(language);
    boolean slash = !hash || language.equals("php");
    List<String> parts = new ArrayList<>();
    if (slash) {
      parts.add("/\\*[\\s\\S]*?\\*/");
    }
    parts.add("\"\"\"[\\s\\S]*?\"\"\"|'''[\\s\\S]*?'''");
    if (language.equals("rust") || language.equals("swift")) {
      parts.add("#+\"[\\s\\S]*?\"#+");
    }
    if (language.equals("go") || language.equals("node")) {
      parts.add("`[^`]*`");
    }
    parts.add("\"(?:[^\"\\\\\\n]++|\\\\.)*+\"");
    parts.add(QUOTES_TEXT.contains(language)
        ? "'(?:[^'\\\\\\n]++|\\\\.)*+'" : "'(?:\\\\.[^'\\n]{0,8}|[^'\\\\\\n])'");
    if (hash) {
      parts.add("#(?!\\[).*");
    }
    if (slash) {
      parts.add("//.*");
    }
    return Pattern.compile(String.join("|", parts)).matcher(source).replaceAll("''");
  }

  /** One petstore name in code, after a line comment, a quote in a comment and a comment start in a text. */
  @Test
  void theCodeOfAFileIsWhatIsLeftWithoutItsCommentsAndTexts() {
    String source = "// don't name Pet\nurl(\"http://Pet\"); /* Pet */ use(Pet); // Pet\n";
    for (String language : List.of("csharp", "dart", "go", "java", "kotlin", "node", "rust", "swift")) {
      assertEquals("''\nurl(''); '' use(Pet); ''\n", code(language, source), language);
    }
    for (String language : List.of("elixir", "php", "python", "ruby")) {
      assertEquals("''\nurl('') + use(Pet) ''\n",
          code(language, "# don't name Pet\nurl(\"#Pet\") + use(Pet) # Pet\n"), language);
    }
  }

  private static Set<String> declared(String text) {
    Set<String> names = new TreeSet<>();
    Matcher type = DECLARED_TYPE.matcher(text);
    while (type.find()) {
      names.add(type.group(1) == null ? type.group(2) : type.group(1));
    }
    return names;
  }

  /** The literal of {@code text} as a person writes it in the language, without the generator's own escaping. */
  private static String literal(String language, String text) {
    String quote = quote(language);
    String body = text.replace(quote, "\\" + quote);
    boolean interpolates = language.equals("kotlin") || language.equals("dart");
    return quote + (interpolates ? body.replace("$", "\\$") : body) + quote;
  }

  private static String quote(String language) {
    return Set.of("php", "python", "ruby", "node", "dart").contains(language) ? "'" : "\"";
  }

  private static String sources(Path root, String extension) throws IOException {
    StringBuilder all = new StringBuilder();
    try (Stream<Path> files = Files.walk(root)) {
      for (Path file : files.filter(Files::isRegularFile).sorted().collect(Collectors.toList())) {
        if (file.toString().endsWith(extension)) {
          all.append(Files.readString(file)).append('\n');
        }
      }
    }
    return all.toString();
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
      if (!FILE_STEM.matcher(stem).matches() || (reserved.contains(stem) && !STATEMENT_WORDS.contains(stem))) {
        violations.add(new Violation("file-name", where, stem, marker));
      }
      for (int i = 0; i < lines.size(); i++) {
        String line = lines.get(i);
        Matcher mark = MARKER.matcher(line);
        if (mark.find()) {
          marker = mark.group();
        }
        String at = where + ":" + (i + 1);
        Matcher type = Pattern.compile(language.typeDeclaration)
            .matcher(STRING_LITERAL.matcher(line).replaceAll("\"\""));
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
            if (!name.matches(IDENTIFIER) || (reserved.contains(name) && !STATEMENT_WORDS.contains(name) && !language.name.equals("php"))) {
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
              String before = code.substring(0, container.start());
              boolean typeTest = TYPE_TEST.matcher(before).find();
              boolean memberName = code.substring(end).matches("\\s*\\{\\s*get.*|\\??:.*");
              if (language.containerOpeners.indexOf(next) < 0
                  && next != '(' && next != '.' && next != ':' && !typeTest && !memberName) {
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
