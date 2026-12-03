package io.github.mridang.codegen.generators;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Generates one SDK from an arbitrary OpenAPI document, for etc/benchmarks/run.sh. Run once per
 * language with the same options the {@code Generate*ClientTest} classes use for the petstore:
 * {@code BenchmarkRunner <language> <spec-file> <output-dir>}. Exits non-zero when generation
 * throws, so the caller records a crash.
 */
public final class BenchmarkRunner {

  private BenchmarkRunner() {}

  public static void main(String[] args) throws IOException {
    if (args.length != 3) {
      System.err.println("usage: BenchmarkRunner <language> <spec-file> <output-dir>");
      System.exit(2);
    }
    String language = args[0];
    Map<String, Object> props;
    try {
      props = properties(language);
    } catch (IllegalArgumentException e) {
      System.err.println(e.getMessage());
      System.exit(2);
      return;
    }
    ClientGenerator.generateClient(
        language + "-plus", props, Path.of(args[2]).toAbsolutePath(), args[1]);
  }

  /** The options each {@code Generate*ClientTest} passes for the petstore, per language. */
  private static Map<String, Object> properties(String language) {
    switch (language) {
      case "java":
      case "kotlin":
        return Map.of(
            "modelPackage", "com.example.petstore.models",
            "apiPackage", "com.example.petstore.api",
            "invokerPackage", "com.example.petstore");
      case "csharp":
        return Map.of("packageName", "PetstoreClient", "sourceFolder", "src");
      case "php":
        return Map.of("invokerPackage", "PetstoreClient");
      case "python":
        return Map.of("packageName", "petstore_client", "projectName", "petstore-client");
      case "ruby":
        return Map.of(
            "gemName", "petstore_client",
            "moduleName", "Petstore::Client",
            "clientClassName", "Petstore");
      case "node":
        return Map.of("npmName", "petstore-client");
      case "dart":
        return Map.of(
            "packageName", "petstore_client",
            "repositoryUrl", "https://git.example.com/acme/petstore-client.git",
            "homepageUrl", "https://acme.example.com/petstore",
            "documentationUrl", "https://docs.example.com/petstore",
            "issueTrackerUrl", "https://git.example.com/acme/petstore-client/issues",
            "authors", "Acme Platform Team");
      case "go":
      case "rust":
        return Map.of("packageName", "petstore");
      case "swift":
        return Map.of("packageName", "PetstoreClient");
      case "elixir":
        return Map.of(
            "packageName", "petstore_client",
            "moduleName", "PetstoreClient",
            "repositoryUrl", "https://example.com/acme/petstore-client",
            "homepageUrl", "https://example.com/petstore",
            "documentationUrl", "https://example.com/petstore/docs",
            "issueTrackerUrl", "https://example.com/acme/petstore-client/issues",
            "authors", "Ada Lovelace, Grace Hopper");
      default:
        throw new IllegalArgumentException("unknown language: " + language);
    }
  }
}
