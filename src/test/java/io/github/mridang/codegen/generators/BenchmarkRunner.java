package io.github.mridang.codegen.generators;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.parser.OpenAPIParser;
import java.util.HashMap;
import org.openapitools.codegen.config.GlobalSettings;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Generates one SDK from an arbitrary OpenAPI document, for etc/benchmarks/run.sh. Run once per
 * language: {@code BenchmarkRunner <language> <spec-file> <output-dir> [models]}. Exits non-zero when
 * generation throws, so the caller records a crash. With {@code models} only the models and the
 * supporting files are generated, and the formatter is skipped so every compiler error is the
 * generator's own (etc/benchmarks/run.sh models).
 *
 * <p>The package, module and project names come from the document's {@code info.title}, never
 * from a fixture: a Train Travel API produces {@code train_travel_api} and {@code TrainTravelApi},
 * so no name of the petstore fixture reaches another spec's SDK.
 */
public final class BenchmarkRunner {

  private BenchmarkRunner() {}

  public static void main(String[] args) throws IOException {
    if (args.length != 3 && !(args.length == 4 && "models".equals(args[3]))) {
      System.err.println("usage: BenchmarkRunner <language> <spec-file> <output-dir> [models]");
      System.exit(2);
    }
    String language = args[0];
    Map<String, Object> props;
    try {
      props = properties(language, title(args[1]));
    } catch (IllegalArgumentException e) {
      System.err.println(e.getMessage());
      System.exit(2);
      return;
    }
    if (args.length == 4) {
      selectModelsOnly();
      props = modelsOnly(props);
    }
    ClientGenerator.generateClient(
        language + "-plus", props, Path.of(args[2]).toAbsolutePath(), args[1]);
  }

  /**
   * Selects the models and every supporting file, and nothing else. Both globals are comma-separated
   * lists of names when set, so an empty value means all of them; a value such as "true" would name
   * one model or file called "true" and write none.
   */
  static void selectModelsOnly() {
    GlobalSettings.setProperty("models", "");
    GlobalSettings.setProperty("supportingFiles", "");
  }

  /**
   * The options of a models-only run: the same options, with the formatter skipped so the compiler
   * sees the text the templates wrote.
   */
  static Map<String, Object> modelsOnly(Map<String, Object> properties) {
    Map<String, Object> options = new HashMap<>(properties);
    options.put("skipFormatter", "true");
    return options;
  }

  /** The document's title, or a fallback when it declares none. */
  static String title(String specPath) {
    // The title is read before any generator class loads, so the YAML limit the generator raises
    // is not in force yet: a spec over 3 MB (Asana) would fail here first.
    AbstractBetterCodegen.raiseYamlCodePointLimit();
    // OpenAPIParser tries every registered parser extension, so an OpenAPI 3.2 document is read
    // by OpenApi32ParserExtension exactly as the generator reads it; OpenAPIV3Parser alone is not.
    SwaggerParseResult result =
        new OpenAPIParser().readLocation(specPath, List.of(), new ParseOptions());
    OpenAPI openAPI = result.getOpenAPI();
    if (openAPI == null) {
      // The parser returns no document for an invalid spec and says why in its messages, so the
      // reason is reported instead of a null document reaching the generator. It returns no message
      // list at all when it fails outright, so that case still names a reason.
      final List<String> messages =
          result.getMessages() == null ? List.of() : result.getMessages();
      final String reason =
          messages.isEmpty() ? "the parser read no document" : String.join("; ", messages);
      throw new IllegalArgumentException("cannot parse " + specPath + ": " + reason);
    }
    if (openAPI.getInfo() == null || openAPI.getInfo().getTitle() == null) {
      throw new IllegalArgumentException("cannot read info.title from " + specPath);
    }
    return openAPI.getInfo().getTitle();
  }

  /**
   * The options a benchmark run passes for {@code language}, with every name derived from the
   * document's title.
   */
  static Map<String, Object> properties(String language, String title) {
    List<String> words = words(title);
    String snake = join(words, "_");
    String kebab = join(words, "-");
    String flat = join(words, "");
    String pascal = words.stream().map(BenchmarkRunner::capitalise).collect(Collectors.joining());
    switch (language) {
      case "java":
      case "kotlin":
        return Map.of(
            "modelPackage", "com.example." + flat + ".models",
            "apiPackage", "com.example." + flat + ".api",
            "invokerPackage", "com.example." + flat);
      case "csharp":
        return Map.of("packageName", pascal, "sourceFolder", "src");
      case "php":
        return Map.of("invokerPackage", pascal);
      case "python":
        return Map.of("packageName", snake, "projectName", kebab);
      case "ruby":
        return Map.of(
            "gemName", snake,
            "moduleName", pascal + "::Client",
            "clientClassName", pascal);
      case "node":
        return Map.of("npmName", kebab);
      case "dart":
        return Map.of(
            "packageName", snake,
            "repositoryUrl", "https://git.example.com/acme/" + kebab + ".git",
            "homepageUrl", "https://acme.example.com/" + kebab,
            "documentationUrl", "https://docs.example.com/" + kebab,
            "issueTrackerUrl", "https://git.example.com/acme/" + kebab + "/issues",
            "authors", "Acme Platform Team");
      case "go":
        return Map.of("packageName", flat);
      case "rust":
        return Map.of("packageName", snake);
      case "swift":
        return Map.of("packageName", pascal);
      case "elixir":
        return Map.of(
            "packageName", snake,
            "moduleName", pascal,
            "repositoryUrl", "https://example.com/acme/" + kebab,
            "homepageUrl", "https://example.com/" + kebab,
            "documentationUrl", "https://example.com/" + kebab + "/docs",
            "issueTrackerUrl", "https://example.com/acme/" + kebab + "/issues",
            "authors", "Ada Lovelace, Grace Hopper");
      default:
        throw new IllegalArgumentException("unknown language: " + language);
    }
  }

  /** The lower-case alphanumeric words of a title, in order. */
  static List<String> words(String title) {
    return Arrays.stream(title.toLowerCase(Locale.ROOT).split("[^a-z0-9]+"))
        .filter(word -> !word.isEmpty())
        .collect(Collectors.toList());
  }

  private static String join(List<String> words, String separator) {
    return String.join(separator, words);
  }

  private static String capitalise(String word) {
    return Character.toUpperCase(word.charAt(0)) + word.substring(1);
  }
}
