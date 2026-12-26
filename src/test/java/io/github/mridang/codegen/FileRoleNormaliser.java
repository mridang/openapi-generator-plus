package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import io.github.mridang.codegen.generators.MediaTypeVariants;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Turns a path inside a committed golden SDK into a canonical role key, so the file layouts of the
 * twelve languages can be compared with each other. {@code object_serializer.py},
 * {@code ObjectSerializer.java} and {@code object-serializer.ts} all become {@code objectserializer}.
 */
final class FileRoleNormaliser {

  /** What a file in a golden SDK is for. */
  enum Kind {
    /** A source file named by a role; whether it is core is decided by how many languages have it. */
    SOURCE,
    /** A model, API or options file named after something in the fixture spec. */
    PER_SPEC,
    /** A test, fixture or spec file; covered by the test parity check. */
    TEST,
    /** A manifest, build, lint or documentation file listed per language with a reason. */
    MANIFEST,
    /** A package entry point (module index) that every language spells differently. */
    PACKAGE_INDEX,
    /** A type declaration companion file such as Ruby's RBS signatures. */
    TYPE_DECLARATION,
    /**
     * A shipped example program under {@code examples/} ({@code src/examples/} in the JVM
     * languages), emitted when {@code generateExamples} is on and built by {@code make examples}.
     */
    EXAMPLE,
    /** A file that fits no other kind. */
    UNKNOWN
  }

  /** The result of classifying one path. */
  static final class Classified {
    final Kind kind;
    final String role;
    final String reason;

    Classified(Kind kind, String role, String reason) {
      this.kind = kind;
      this.role = role;
      this.reason = reason;
    }
  }

  /** The names in the fixture spec that per-spec files are matched against. */
  static final class SpecNames {
    final Set<String> schemas = new HashSet<>();
    /** The API groups: the top-level tags, each of which gets one API file per language. */
    final Set<String> groups = new HashSet<>();
    final Set<String> tags = new HashSet<>();
    final Set<String> operations = new HashSet<>();

    private static void hoistedFromNestedAllOf(String owner, JsonNode node, int depth, SpecNames names) {
      for (JsonNode member : node.path("allOf")) {
        if (depth >= 1) {
          for (Map.Entry<String, JsonNode> property : member.path("properties").properties()) {
            JsonNode value = property.getValue();
            if (value.path("properties").isObject()) {
              names.schemas.add(roleName(owner + property.getKey()));
            }
            if (value.path("items").path("properties").isObject()
                || value.path("items").has("allOf")) {
              names.schemas.add(roleName(owner + property.getKey() + "Item"));
            }
          }
        }
        hoistedFromNestedAllOf(owner, member, depth + 1, names);
      }
    }

    static SpecNames read(File yaml) throws IOException {
      JsonNode root = new YAMLMapper().readTree(yaml);
      SpecNames names = new SpecNames();
      Set<String> written = new HashSet<>();
      root.path("components").path("schemas").fieldNames()
          .forEachRemaining(schema -> written.add(roleName(schema)));
      Set<String> seen = new HashSet<>();
      Iterator<String> schemaNames = root.path("components").path("schemas").fieldNames();
      while (schemaNames.hasNext()) {
        String schema = schemaNames.next();
        names.schemas.add(roleName(schema));
        // of two schemas whose keys give one name, the second takes the suffix 2
        if (!seen.add(roleName(schema))) {
          names.schemas.add(roleName(schema) + "2");
        }
        // a schema named like an SDK type takes the Model suffix (D253)
        names.schemas.add(roleName(schema) + "model");
        // a digit-leading name takes the Model prefix, and the inline value of a map (of maps) is a
        // model named after the schema and its value, once per level
        JsonNode body = root.path("components").path("schemas").path(schema);
        if (body.path("additionalProperties").isObject()) {
          String prefix = Character.isDigit(schema.charAt(0)) ? "model" : "";
          names.schemas.add(prefix + roleName(schema) + "value");
          names.schemas.add(prefix + roleName(schema) + "valuevalue");
        }
        // a union whose inline object member is titled like the union itself gets that member as
        // a second model of the same name, which takes the suffix 2
        for (JsonNode member : body.path("oneOf")) {
          if (member.isObject() && member.has("title") && body.has("title")
              && member.get("title").asText().equals(body.get("title").asText())) {
            names.schemas.add(roleName(schema) + "2");
          }
        }
        // an inline oneOf, anyOf, allOf or prefixItems (tuple) property becomes a model named after
        // the schema and property (D188 hoists an inline tuple into <Owner><Property>); when a
        // written component already has that name, the inline one takes the suffix 2 (D255)
        for (Map.Entry<String, JsonNode> property :
            root.path("components").path("schemas").path(schema).path("properties").properties()) {
          // an inline object property with members of its own becomes a model named after the
          // schema and the property (AccessRefusal.error is AccessRefusalError)
          if (property.getValue().path("type").asText("").equals("object")
              && property.getValue().path("properties").isObject()) {
            names.schemas.add(roleName(schema + property.getKey()));
          }
          // the inline enum of a map property's values becomes a model named after the schema, the
          // property and Value (Quota.roles is QuotaRolesValue)
          if (property.getValue().path("additionalProperties").path("enum").isArray()) {
            names.schemas.add(roleName(schema + property.getKey() + "Value"));
          }
          if (property.getValue().has("anyOf") || property.getValue().has("oneOf")
              || property.getValue().has("allOf") || property.getValue().has("prefixItems")) {
            String inline = roleName(schema + property.getKey());
            names.schemas.add(written.contains(inline) ? inline + "2" : inline);
          }
        }
      }
      // an inline object property or array item inside an allOf nested in an allOf is hoisted into a
      // model named <Owner><Property> or <Owner><Property>Item (D283)
      root.path("components").path("schemas").properties().forEach(
          schema -> hoistedFromNestedAllOf(schema.getKey(), schema.getValue(), 0, names));
      for (JsonNode tag : root.path("tags")) {
        names.groups.add(roleName(tag.path("name").asText()));
        names.tags.add(roleName(tag.path("name").asText()));
      }
      for (JsonNode declared : root.path("paths")) {
        // A path item may be a $ref to components.pathItems; its operations are the spec's too.
        JsonNode path = declared;
        String ref = declared.path("$ref").asText("");
        if (ref.startsWith("#/components/pathItems/")) {
          path = root.path("components").path("pathItems")
              .path(ref.substring("#/components/pathItems/".length()));
        }
        for (JsonNode operation : path) {
          if (operation.isObject() && operation.has("operationId")) {
            String operationId = roleName(operation.get("operationId").asText());
            // an operation identifier that differs from an earlier one only in case takes the
            // number 0, so its options file is <operation>0Options
            if (!names.operations.add(operationId)) {
              names.operations.add(operationId + "0");
            }
            // inline request and response bodies become models named after the operation
            // an inline object parameter schema becomes a model named after the operation and
            // the parameter (getWorkspace's `window` is GetWorkspaceWindowParameter)
            for (JsonNode parameter : operation.path("parameters")) {
              JsonNode schema = parameter.path("schema");
              if (schema.path("type").asText("").equals("object")
                  && schema.path("properties").isObject()) {
                names.schemas.add(
                    operationId + roleName(parameter.path("name").asText()) + "parameter");
              }
            }
            names.schemas.add(operationId + "request");
            names.schemas.add(operationId + "response");
            // an inline composed schema of a parameter becomes a model named after the operation
            // and the parameter, <operation><parameter>Parameter (ProbeHealthProbeParameter)
            for (JsonNode parameter : operation.path("parameters")) {
              JsonNode schema = parameter.path("schema");
              if (parameter.has("name")
                  && (schema.has("oneOf") || schema.has("anyOf") || schema.has("allOf"))) {
                names.schemas.add(
                    operationId + roleName(parameter.get("name").asText()) + "parameter");
              }
            }
            for (String variant : mediaTypeVariantOperationIds(root, operation)) {
              names.operations.add(roleName(variant));
            }
            for (String variant : responseVariantOperationIds(root, operation)) {
              names.operations.add(roleName(variant));
            }
          }
          // an operation tag the document does not declare still gets its own API group, unless
          // the operation is internal and generates no API
          for (JsonNode tag : operation.path("tags")) {
            names.tags.add(roleName(tag.asText()));
            if (!operation.path("x-internal").asBoolean(false)) {
              names.groups.add(roleName(tag.asText()));
            }
          }
        }
      }
      return names;
    }

    /**
     * The raw operation identifiers of the response variants of one operation (D294): each success
     * media type but the primary one whose schema differs from the primary one and that an SDK reads
     * (JSON, or a string or binary body), for an operation with at most one request media type.
     */
    private static List<String> responseVariantOperationIds(JsonNode root, JsonNode operation) {
      List<String> variants = new ArrayList<>();
      JsonNode body = operation.path("requestBody");
      String bodyRef = body.path("$ref").asText("");
      if (bodyRef.startsWith("#/components/requestBodies/")) {
        body = root.path("components").path("requestBodies")
            .path(bodyRef.substring("#/components/requestBodies/".length()));
      }
      if (body.path("content").size() > 1) {
        return variants;
      }
      java.util.Map<String, JsonNode> declared = new java.util.LinkedHashMap<>();
      operation.path("responses").properties().forEach(entry -> {
        if (!entry.getKey().startsWith("2")) {
          return;
        }
        JsonNode response = entry.getValue();
        String ref = response.path("$ref").asText("");
        if (ref.startsWith("#/components/responses/")) {
          response = root.path("components").path("responses")
              .path(ref.substring("#/components/responses/".length()));
        }
        response.path("content").properties().forEach(media -> declared.putIfAbsent(
            MediaTypeVariants.bareType(media.getKey()), media.getValue().path("schema")));
      });
      if (declared.size() < 2) {
        return variants;
      }
      List<String> types = new ArrayList<>(declared.keySet());
      int primary = MediaTypeVariants.primaryIndex(types);
      List<String> suffixes = MediaTypeVariants.suffixes(types);
      for (int i = 0; i < types.size(); i++) {
        String type = types.get(i);
        JsonNode schema = java.util.Objects.requireNonNull(declared.get(type));
        boolean readable = MediaTypeVariants.isJson(type)
            || (!type.equals("text/event-stream") && !type.startsWith("multipart/")
                && !type.endsWith("xml") && !type.endsWith("x-www-form-urlencoded")
                && (schema.isMissingNode() || "string".equals(schema.path("type").asText(""))));
        if (i != primary && readable && !schema.equals(declared.get(types.get(primary)))) {
          variants.add(operation.get("operationId").asText() + MediaTypeVariants.rawSuffix(suffixes.get(i)));
        }
      }
      return variants;
    }

    /**
     * The raw operation identifiers of the media-type variants of one operation, derived with the
     * generator's own naming ({@link MediaTypeVariants}): every declared request media type except
     * the plain one gets the operation identifier plus its suffix. Empty when the body declares at
     * most one type.
     */
    private static List<String> mediaTypeVariantOperationIds(JsonNode root, JsonNode operation) {
      JsonNode body = operation.path("requestBody");
      String ref = body.path("$ref").asText("");
      if (ref.startsWith("#/components/requestBodies/")) {
        body = root.path("components").path("requestBodies")
            .path(ref.substring("#/components/requestBodies/".length()));
      }
      List<String> types = new ArrayList<>();
      body.path("content").fieldNames().forEachRemaining(types::add);
      List<String> variants = new ArrayList<>();
      if (types.size() <= 1) {
        return variants;
      }
      String operationId = operation.get("operationId").asText();
      List<String> suffixes = MediaTypeVariants.suffixes(types);
      int plain = MediaTypeVariants.primaryIndex(types);
      for (int i = 0; i < types.size(); i++) {
        if (i != plain) {
          variants.add(operationId + MediaTypeVariants.rawSuffix(suffixes.get(i)));
        }
      }
      return variants;
    }
  }

  /** Where each language keeps its library source, longest prefix first. */
  private static final Map<String, List<String>> SOURCE_ROOTS = new LinkedHashMap<>();

  /** Segments that mark a test, fixture or spec folder. */
  private static final Set<String> TEST_FOLDERS =
      new HashSet<>(Arrays.asList("test", "tests", "spec", "testdata", "fixtures"));

  /** Names that are the package entry point of a folder in some language. */
  private static final Set<String> PACKAGE_INDEX_NAMES =
      new HashSet<>(Arrays.asList("init", "index", "mod", "lib", "petstoreclient"));

  /**
   * Per language: a configuration file that exists only to build the examples, emitted with them
   * when {@code generateExamples} is on (node type-checks {@code examples/} with its own tsconfig).
   */
  private static final Map<String, Set<String>> EXAMPLE_CONFIGS = new LinkedHashMap<>();

  static {
    EXAMPLE_CONFIGS.put("node", new HashSet<>(Arrays.asList("tsconfig.examples.json")));
  }

  /** Per language: a file name that is the same role as another name in the other languages. */
  private static final Map<String, Map<String, String>> ALIASES = new LinkedHashMap<>();

  /** Per language: a path relative to the language folder, and why the file is allowed. */
  private static final Map<String, Map<String, String>> MANIFESTS = new LinkedHashMap<>();

  static {
    SOURCE_ROOTS.put("csharp", Arrays.asList("src/PetstoreClient/"));
    SOURCE_ROOTS.put("dart", Arrays.asList("lib/src/", "lib/"));
    SOURCE_ROOTS.put("elixir", Arrays.asList("lib/petstore_client/", "lib/"));
    SOURCE_ROOTS.put("go", Arrays.asList("pkg/"));
    SOURCE_ROOTS.put("java", Arrays.asList("src/main/java/com/example/petstore/"));
    SOURCE_ROOTS.put(
        "kotlin",
        Arrays.asList(
            "src/main/kotlin/com/example/petstore/", "src/jvmMain/kotlin/com/example/petstore/"));
    SOURCE_ROOTS.put("node", Arrays.asList("src/"));
    SOURCE_ROOTS.put("php", Arrays.asList("lib/"));
    SOURCE_ROOTS.put("python", Arrays.asList("petstore_client/"));
    SOURCE_ROOTS.put("ruby", Arrays.asList("lib/petstore/client/", "lib/"));
    SOURCE_ROOTS.put("rust", Arrays.asList("src/"));
    SOURCE_ROOTS.put("swift", Arrays.asList("Sources/PetstoreClient/"));

    Map<String, String> rubyAliases = new LinkedHashMap<>();
    rubyAliases.put("petstore", "client");
    ALIASES.put("ruby", rubyAliases);
    Map<String, String> csharpAliases = new LinkedHashMap<>();
    csharpAliases.put("notimplementedstatus", "notimplemented");
    csharpAliases.put("notimplementedstatusexception", "notimplementedexception");
    ALIASES.put("csharp", csharpAliases);

    Map<String, String> shared = new LinkedHashMap<>();
    shared.put(".editorconfig", "editor settings shared by every language");
    shared.put(".gitattributes", "marks the code written from the document as generated");
    shared.put(".gitignore", "ignore rules of the generated project");
    shared.put(".openapi-generator/DEV-DEPENDENCIES", "marker the generator writes next to the SDK");
    shared.put("Makefile", "the one entry point for build, lint and test commands");
    shared.put("README.md", "usage documentation of the SDK");
    shared.put("SKILLS.md", "agent skill file shipped with every SDK");
    shared.put("REFERENCE.md", "a call of every operation, shipped with every SDK (D970)");
    for (String language : SOURCE_ROOTS.keySet()) {
      MANIFESTS.put(language, new LinkedHashMap<>(shared));
    }
    manifest("csharp", ".config/dotnet-tools.json", "pins the dotnet tools (formatter) of the project");
    manifest("csharp", "PetstoreClient.Test.csproj", "the dotnet test project file");
    manifest("csharp", "docfx.json", "docfx API documentation build configuration");
    manifest("csharp", "index.md", "docfx documentation landing page");
    manifest("csharp", "toc.yml", "docfx documentation table of contents");
    manifest("csharp", "xunit.runner.json", "xunit runner configuration");
    manifest("csharp", "src/PetstoreClient/PetstoreClient.csproj", "the dotnet library project file");
    manifest("dart", "analysis_options.yaml", "dart analyzer and lint configuration");
    manifest("dart", "dart_test.yaml", "declares the behaviour ids the tests carry as tags");
    manifest("dart", "pubspec.yaml", "dart package manifest");
    manifest("elixir", ".credo.exs", "credo lint configuration");
    manifest("elixir", ".formatter.exs", "mix format configuration");
    manifest("elixir", "coveralls.json", "coverage tool configuration");
    manifest("elixir", "mix.exs", "mix project manifest");
    manifest("go", ".golangci.yml", "golangci-lint configuration");
    manifest("go", "go.mod", "go module manifest");
    manifest("go", "go.sum", "go module checksums");
    manifest("java", "pom.xml", "maven project manifest");
    manifest("java", "checkstyle-suppressions.xml", "checkstyle suppressions for generated code");
    manifest(
        "java",
        "src/main/resources/META-INF/native-image/com/example/petstore/reflect-config.json",
        "GraalVM native-image reflection configuration");
    manifest("kotlin", "build.gradle.kts", "gradle build script");
    manifest("kotlin", "settings.gradle.kts", "gradle settings");
    manifest("kotlin", "gradle.properties", "gradle properties");
    manifest("kotlin", "detekt.yml", "detekt lint configuration");
    manifest(
        "kotlin",
        "src/jvmMain/resources/META-INF/proguard/com.example.petstore.pro",
        "rules R8 and ProGuard read from the jar");
    manifest("node", ".prettierignore", "prettier ignore rules");
    manifest("node", ".prettierrc.json", "prettier configuration");
    manifest("node", "eslint.config.js", "eslint configuration");
    manifest("node", "jest.config.mjs", "jest configuration");
    manifest("node", "package.json", "npm package manifest");
    manifest("node", "tsconfig.json", "typescript compiler configuration");
    manifest("node", "tsconfig.jest.json", "typescript configuration for the tests");
    manifest("node", "typedoc.json", "typedoc API documentation configuration");
    manifest("php", ".php-cs-fixer.dist.php", "php-cs-fixer configuration");
    manifest("php", "composer.json", "composer package manifest");
    manifest("php", "phpcs.xml", "phpcs lint configuration");
    manifest("php", "phpdoc.dist.xml", "phpdoc API documentation configuration");
    manifest("php", "phpstan.neon", "phpstan configuration");
    manifest("php", "phpunit.xml", "phpunit configuration");
    manifest("php", "rector.php", "rector configuration");
    manifest("python", "pyproject.toml", "python project manifest");
    manifest("python", "conftest.py", "pytest fixtures shared by the tests");
    manifest("python", "petstore_client/py.typed", "PEP 561 marker that the package ships types");
    manifest("ruby", ".rubocop.yml", "rubocop configuration");
    manifest("ruby", ".yardopts", "yard API documentation options");
    manifest("ruby", "Gemfile", "bundler dependency manifest");
    manifest("ruby", "Rakefile", "rake tasks");
    manifest("ruby", "Steepfile", "steep type checker configuration");
    manifest("ruby", "petstore_client.gemspec", "gem specification");
    manifest("rust", ".config/nextest/default.toml", "nextest runner configuration");
    manifest("rust", "Cargo.toml", "cargo package manifest");
    manifest("rust", "clippy.toml", "clippy lint configuration");
    manifest("rust", "deny.toml", "cargo-deny licence and advisory configuration");
    manifest("rust", "rustfmt.toml", "rustfmt configuration");
    manifest("swift", ".swift-format", "swift-format configuration");
    manifest("swift", ".swiftlint.yml", "swiftlint configuration");
    manifest("swift", "Package.swift", "swift package manifest");
  }

  private static void manifest(String language, String path, String reason) {
    Map<String, String> files = MANIFESTS.get(language);
    if (files == null) {
      throw new IllegalArgumentException("unknown language " + language);
    }
    files.put(path, reason);
  }

  private final String language;
  private final SpecNames spec;
  private final List<String> roots;
  private final Map<String, String> manifests;

  FileRoleNormaliser(String language, SpecNames spec) {
    List<String> languageRoots = SOURCE_ROOTS.get(language);
    Map<String, String> languageManifests = MANIFESTS.get(language);
    if (languageRoots == null || languageManifests == null) {
      throw new IllegalArgumentException("unknown language " + language);
    }
    this.language = language;
    this.spec = spec;
    this.roots = languageRoots;
    this.manifests = languageManifests;
  }

  /** The languages this normaliser knows. */
  static List<String> languages() {
    return Collections.unmodifiableList(new ArrayList<>(SOURCE_ROOTS.keySet()));
  }

  /** Lower-cases a name and drops every separator, so snake, kebab, camel and Pascal agree. */
  static String roleName(String name) {
    return io.github.mridang.codegen.generators.model.NamePipeline.latinised(name)
        .replaceAll("[^A-Za-z0-9]", "")
        .toLowerCase(Locale.ROOT);
  }

  /** Classifies a path relative to the language folder. */
  Classified classify(String path) {
    String[] segments = path.split("/", -1);
    String file = segments[segments.length - 1];

    String manifestReason = manifests.get(path);
    if (manifestReason != null) {
      return new Classified(Kind.MANIFEST, roleName(file), manifestReason);
    }
    if (isTest(segments)) {
      return new Classified(Kind.TEST, baseName(file), "under a test folder or named as a test");
    }
    if (path.startsWith("examples/")
        || path.startsWith("src/examples/")
        || EXAMPLE_CONFIGS.getOrDefault(language, Collections.emptySet()).contains(path)) {
      return new Classified(Kind.EXAMPLE, baseName(file), "shipped example program");
    }
    if (path.endsWith(".rbs") || path.startsWith("sig/") || path.endsWith(".rbi")) {
      return new Classified(Kind.TYPE_DECLARATION, baseName(file), "type declaration companion");
    }
    String relative = null;
    for (String root : roots) {
      if (path.startsWith(root)) {
        relative = path.substring(root.length());
        break;
      }
    }
    if (relative == null) {
      return new Classified(Kind.UNKNOWN, baseName(file), "outside the source root and not a manifest");
    }
    String[] parts = relative.split("/", -1);
    String name = baseName(parts[parts.length - 1]);
    String alias = ALIASES.getOrDefault(language, Collections.emptyMap()).get(name);
    if (alias != null) {
      name = alias;
    }
    String zone = "";
    for (int i = 0; i < parts.length - 1; i++) {
      String folder = parts[i].toLowerCase(Locale.ROOT);
      if (folder.equals("models") || folder.equals("errors") || folder.equals("options")) {
        zone = folder;
      }
    }
    if (PACKAGE_INDEX_NAMES.contains(name)) {
      return new Classified(Kind.PACKAGE_INDEX, name, "package entry point");
    }
    if (name.endsWith("options") && spec.operations.contains(stripSuffix(name, "options"))) {
      return new Classified(Kind.PER_SPEC, "options:" + name, "options of one operation");
    }
    if (isServerOfOperation(name)) {
      return new Classified(Kind.PER_SPEC, "server:" + name, "server choice of one operation");
    }
    if (name.endsWith("api") && spec.tags.contains(stripSuffix(name, "api"))) {
      return new Classified(Kind.PER_SPEC, "api:" + name, "API of one tag");
    }
    if (zone.equals("models")) {
      String model = spec.schemas.contains(name) ? name : stripPrefix(name, "model");
      if (spec.schemas.contains(model)) {
        return new Classified(Kind.PER_SPEC, "model:" + model, "model of one schema");
      }
      if (name.endsWith("enum")) {
        for (String schema : spec.schemas) {
          if (name.startsWith(schema)) {
            return new Classified(Kind.PER_SPEC, "enum:" + name, "inline enum of one schema");
          }
        }
      }
      return new Classified(Kind.UNKNOWN, "model:" + name, "model that is not a schema of the spec");
    }
    if (zone.equals("errors")) {
      String error = name;
      if (error.endsWith("exception") && error.length() > "exception".length()) {
        error = stripSuffix(error, "exception");
      }
      if (error.endsWith("error") && error.length() > "error".length()) {
        error = stripSuffix(error, "error");
      }
      return new Classified(Kind.SOURCE, "error:" + error, "error type");
    }
    return new Classified(Kind.SOURCE, name, "source file");
  }

  /** Whether a file is a server choice of one operation; PHP emits one per operation. */
  private boolean isServerOfOperation(String name) {
    for (String operation : spec.operations) {
      if (name.startsWith(operation + "server")) {
        return true;
      }
    }
    return false;
  }

  private boolean isTest(String[] segments) {
    for (int i = 0; i < segments.length - 1; i++) {
      if (TEST_FOLDERS.contains(segments[i].toLowerCase(Locale.ROOT))) {
        return true;
      }
    }
    String file = segments[segments.length - 1];
    return file.endsWith("_test.go");
  }

  /** The role name of a file name: no extension, no separators, no case, no C# interface prefix. */
  private String baseName(String file) {
    String stem = file;
    int dot = file.lastIndexOf('.');
    if (dot > 0) {
      stem = file.substring(0, dot);
    }
    if (language.equals("csharp") && stem.matches("I[A-Z][a-z].*")) {
      stem = stem.substring(1);
    }
    return roleName(stem);
  }

  /** The word list of a file stem, whatever its case style: ObjectSerializer gives object, serializer. */
  static List<String> words(String stem) {
    List<String> words = new ArrayList<>();
    for (String chunk : stem.split("[^A-Za-z0-9]+", -1)) {
      for (String word : chunk.split("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])", -1)) {
        if (!word.isEmpty()) {
          words.add(word.toLowerCase(Locale.ROOT));
        }
      }
    }
    return words;
  }

  /** The file name a language would use for the words of a sample file, in its own style. */
  static String expectedFileName(String language, String sampleStem) {
    List<String> words = words(sampleStem);
    String style = STYLES.get(language);
    if (style == null) {
      throw new IllegalArgumentException("unknown language " + language);
    }
    StringBuilder name = new StringBuilder();
    String separator = style.equals("kebab") ? "-" : style.equals("snake") ? "_" : "";
    for (int i = 0; i < words.size(); i++) {
      String word = words.get(i);
      if (i > 0) {
        name.append(separator);
      }
      boolean capital = style.equals("pascal");
      name.append(capital ? Character.toUpperCase(word.charAt(0)) + word.substring(1) : word);
    }
    return name.toString() + EXTENSIONS.get(language);
  }

  private static final Map<String, String> STYLES = new LinkedHashMap<>();
  private static final Map<String, String> EXTENSIONS = new LinkedHashMap<>();

  static {
    String[][] table = {
      {"csharp", "pascal", ".cs"}, {"dart", "snake", ".dart"}, {"elixir", "snake", ".ex"},
      {"go", "snake", ".go"}, {"java", "pascal", ".java"}, {"kotlin", "pascal", ".kt"},
      {"node", "kebab", ".ts"}, {"php", "pascal", ".php"}, {"python", "snake", ".py"},
      {"ruby", "snake", ".rb"}, {"rust", "snake", ".rs"}, {"swift", "pascal", ".swift"}
    };
    for (String[] row : table) {
      STYLES.put(row[0], row[1]);
      EXTENSIONS.put(row[0], row[2]);
    }
  }

  private static String stripSuffix(String name, String suffix) {
    return name.substring(0, name.length() - suffix.length());
  }

  private static String stripPrefix(String name, String prefix) {
    return name.startsWith(prefix) ? name.substring(prefix.length()) : name;
  }
}
