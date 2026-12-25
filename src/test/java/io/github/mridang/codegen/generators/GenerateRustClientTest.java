package io.github.mridang.codegen.generators;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

class GenerateRustClientTest {

  private static final Path OUTPUT_DIR =
      Path.of("src/spec/resources/generated/rust").toAbsolutePath();

  @Test
  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ_WRITE)
  void generatesTheRustClientFromThePetstoreSpec() throws IOException {
    ClientGenerator.generateClient("rust-plus", Map.of("packageName", "petstore"), OUTPUT_DIR);
  }

  /**
   * A query/header/form/cookie parameter declared {@code deprecated: true} in the
   * spec must surface that signal on the per-operation Options struct field, not
   * just on operations and model properties. The fixture op {@code
   * findPetsByStatus} has a {@code status} query parameter marked deprecated, so
   * its generated {@code FindPetsByStatusOptions.status} field must carry the Rust
   * deprecation attribute with its message, mirroring the operation
   * (api.mustache) and model-property (model.mustache) deprecation idioms.
   *
   * <p>The type is intentionally left untouched ({@code Option<String>}): {@code
   * status} has {@code allowEmptyValue: true} and must still accept an empty value
   * — only the deprecation marker is added.
   *
   * <p>Asserts against the committed golden tree (the same output the {@code
   * generate} test rewrites). A READ lock on the shared resource orders it after
   * {@code generate}'s READ_WRITE regeneration.
   */
  @Test
  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
  void deprecatedParamStatusIsMarkedDeprecatedInOptions() throws IOException {
    final String options =
        Files.readString(
            OUTPUT_DIR.resolve("src/api/options/find_pets_by_status_options.rs"));

    // The status field must carry the Rust deprecation attribute.
    assertThat(options)
        .as("deprecated query param `status` must be marked deprecated in the Options struct")
        .contains(
            "    #[deprecated(note = \"This parameter is deprecated.\")]\n    pub status: Option<String>")
        .contains("    #[deprecated(note = \"This parameter is deprecated.\")]\n    pub fn status(")
        .doesNotContain("#[deprecated]");
  }

  /**
   * Issue #625: a deprecated operation says so in its compiler warning, like the other SDKs with a
   * native marker, and the attribute comes after the whole doc block instead of splitting it.
   */
  @Test
  @ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
  void aDeprecatedOperationCarriesItsMessageAfterTheDocBlock() throws IOException {
    for (final String api : List.of("adoptions_api.rs", "pet_api.rs")) {
      final String source = Files.readString(OUTPUT_DIR.resolve("src/api").resolve(api));
      assertThat(source)
          .as(api)
          .containsPattern("#\\[deprecated\\(\\s*note = \"This operation is deprecated\\. Listing by status moved")
          .doesNotContain("#[deprecated]")
          .doesNotContainPattern("#\\[deprecated[^\n]*\n\\s*///");
    }
  }

  /**
   * The probe spec's only security scheme is a bearer token. The OAuth2 errors
   * belong to the root error hierarchy, so they must be generated anyway; the
   * authenticator tests, by contrast, must follow the schemes the spec declares,
   * which only works when they are registered after the spec has been read.
   */
  @Test
  void oauth2ErrorsAndSchemeTestsFollowTheSpec() throws IOException {
    final Path out = Path.of("build", "probe-schemes", "rust-plus").toAbsolutePath();
    if (Files.exists(out)) {
      try (Stream<Path> walk = Files.walk(out)) {
        walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
      }
    }
    ProbeGenerator.generate(
        "rust-plus",
        Map.of("packageName", "probe", "generateTests", "true", "skipFormatter", "true"),
        out);

    assertThat(out.resolve("src/errors/oauth2_server_exception.rs")).exists();
    assertThat(out.resolve("src/errors/oauth2_token_exception.rs")).exists();
    assertThat(out.resolve("tests/bearer_authenticator_test.rs")).exists();
    assertThat(out.resolve("tests/basic_authenticator_test.rs")).doesNotExist();
    assertThat(out.resolve("tests/api_key_authenticator_test.rs")).doesNotExist();
    assertThat(out.resolve("tests/oauth2_token_manager_test.rs")).doesNotExist();
    assertThat(out.resolve("tests/openid_connect_authenticator_test.rs")).doesNotExist();
  }
}
