package io.github.mridang.codegen.generators.rust;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RustWorkspaceLayoutTest {

    private static final String SPEC =
            """
                                     openapi: 3.0.3
                                     info: {title: Split, version: '1'}
                                     paths:
                                       /owners:
                                         get:
                                           operationId: listOwners
                                           responses:
                                             '200':
                                               description: ok
                                               content:
                                                 application/json:
                                                   schema: {$ref: '#/components/schemas/Owner'}
                                             '404':
                                               description: none
                                               content:
                                                 application/json:
                                                   schema: {$ref: '#/components/schemas/Problem'}
                                     components:
                                       schemas:
                                         Owner:
                                           type: object
                                           properties:
                                             name: {type: string}
                                             since: {type: string, format: date-time}
                                             pet: {$ref: '#/components/schemas/Pet'}
                                         Pet:
                                           type: object
                                           properties:
                                             id: {type: string, format: uuid}
                                             toy: {$ref: '#/components/schemas/Toy'}
                                         Toy:
                                           type: object
                                           properties:
                                             label: {type: string}
                                         Problem:
                                           type: object
                                           properties:
                                             detail: {type: string}
                                     """;

  private static Path generate(Path work, Map<String, String> options) throws IOException {
    final Path spec = work.resolve("spec.yaml");
    Files.writeString(spec, SPEC);
    final Path out = work.resolve("out");
    final java.util.HashMap<String, Object> all = new java.util.HashMap<>(options);
    all.put("packageName", "split_sdk");
    all.put("skipFormatter", "true");
    ProbeGenerator.generate("rust-plus", all, out, spec.toString());
    return out;
  }

  @Test
  void aSpecificationThatFitsStaysOneCrate(@TempDir Path work) throws IOException {
    final Path out = generate(work, Map.of());
    assertThat(out.resolve("crates")).doesNotExist();
    assertThat(out.resolve("src/models/owner.rs")).exists();
    assertThat(Files.readString(out.resolve("Cargo.toml"))).doesNotContain("[workspace]");
  }

  @Test
  void theModuleIndexOfAOneCrateListsEveryModelInNameOrder(@TempDir Path work) throws IOException {
    final String index = Files.readString(generate(work, Map.of()).resolve("src/models/mod.rs"));
    final java.util.List<String> names = java.util.List.of("owner", "pet", "problem", "toy");
    int last = -1;
    for (final String name : names) {
      assertThat(index).contains("pub use " + name + "::*;");
      final int at = index.indexOf("mod " + name + ";");
      assertThat(at).isGreaterThan(last);
      last = at;
    }
  }

  @Test
  void aLargeSpecificationPutsItsModelsInCratesAndTheSharedModulesInACore(@TempDir Path work) throws IOException {
    final Path out = generate(work, Map.of("modelsPerCrate", "2"));

    assertThat(out.resolve("src/models/owner.rs")).doesNotExist();
    assertThat(out.resolve("src/date_time.rs")).doesNotExist();
    assertThat(out.resolve("crates/core/src/date_time.rs")).exists();
    assertThat(out.resolve("crates/core/src/object_serializer.rs")).exists();
    assertThat(out.resolve("crates/core/src/decode_path.rs")).exists();
    assertThat(out.resolve("crates/core/src/errors/api_exception.rs")).exists();
    assertThat(out.resolve("crates/core/src/errors/api_error_info.rs")).exists();
    assertThat(Files.readString(out.resolve("crates/core/src/object_serializer.rs"))).doesNotContain("pub(crate)");
    try (Stream<Path> files = Files.walk(out.resolve("crates"))) {
      assertThat(files.filter(f -> f.getFileName().toString().equals("owner.rs")).count()).isEqualTo(1);
    }

    final String root = Files.readString(out.resolve("Cargo.toml"));
    assertThat(root).contains("[workspace]").contains("members = [\"crates/*\"]")
        .contains("[dependencies.split_sdk_core]").contains("[dependencies.split_sdk_models_1]");
    final String lib = Files.readString(out.resolve("src/lib.rs"));
    assertThat(lib).contains("use split_sdk_core::date_time;").doesNotContain("mod date_time;")
        .doesNotContain("decode_path;");
    assertThat(Files.readString(out.resolve("src/models/mod.rs")))
        .contains("pub use split_sdk_models_1::*;").contains("pub use split_sdk_core::base64_serde::*;");
    assertThat(Files.readString(out.resolve("src/errors/mod.rs")))
        .contains("pub use split_sdk_core::errors::api_exception;").doesNotContain("pub mod api_exception;");
  }

  @Test
  void aModelCrateReadsTheModelsBeforeItAndTheCoreAtItsRoot(@TempDir Path work) throws IOException {
    final Path out = generate(work, Map.of("modelsPerCrate", "2"));
    final Path owner = findCrateOf(out, "owner.rs");
    final String lib = Files.readString(owner.resolve("src/lib.rs"));
    assertThat(lib).contains("pub use owner::*;").contains("pub(crate) use split_sdk_core::date_time;")
        .contains("pub(crate) use split_sdk_models_");
    assertThat(Files.readString(owner.resolve("Cargo.toml")))
        .contains("[dependencies.split_sdk_core]").contains("[dependencies]").contains("serde = ");
  }

  private static Path findCrateOf(Path out, String file) throws IOException {
    try (Stream<Path> files = Files.walk(out.resolve("crates"))) {
      final Path found = files.filter(f -> f.getFileName().toString().equals(file)).findFirst().orElseThrow();
      return java.util.Objects.requireNonNull(java.util.Objects.requireNonNull(found.getParent()).getParent());
    }
  }

  @Test
  void theModelCratesOfASplitSdkAreMarkedAsGenerated(@TempDir Path work) throws IOException {
    final Path out = generate(work, Map.of("modelsPerCrate", "2"));
    assertThat(out.resolve("crates/models_1/src")).isDirectory();
    assertThat(Files.readAllLines(out.resolve(".gitattributes")))
        .contains("crates/models_*/src/** linguist-generated=true");
  }
}
