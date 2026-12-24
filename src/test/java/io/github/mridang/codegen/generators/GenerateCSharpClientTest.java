package io.github.mridang.codegen.generators;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

class GenerateCSharpClientTest {

  private static final Path OUTPUT_DIR =
      Path.of("src/spec/resources/generated/csharp").toAbsolutePath();

  @Test
  @ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ_WRITE)
  void theGoldenCSharpClientIsRegeneratedFromThePetstoreSpec() throws IOException {
    ClientGenerator.generateClient(
        "csharp-plus", Map.of("packageName", "PetstoreClient", "sourceFolder", "src"), OUTPUT_DIR);
  }

  /**
   * A query/header/form/cookie parameter declared {@code deprecated: true} in the
   * spec must surface that signal on the per-operation Options class field, not
   * just on operations and model properties. The fixture op {@code
   * findPetsByStatus} has a {@code status} query parameter marked deprecated, so
   * its generated {@code FindPetsByStatusOptions.Status} field must surface that
   * signal, mirroring the operation (api.mustache) and model-property
   * (model.mustache) deprecation idioms.
   *
   * <p>The deprecation is rendered as an XML-doc {@code <remarks>} note rather
   * than the enforced {@code [Obsolete]} attribute. {@code [Obsolete]} is
   * compile-enforced: the generated {@code PetApi} reads {@code options.Status}
   * internally to build the request, and the build/static-analysis specs
   * compile with {@code dotnet build --warnaserror}, which escalates {@code
   * CS0618} to a hard error ({@code .editorconfig}'s {@code severity = none}
   * does not override {@code --warnaserror}). The doc note surfaces the
   * deprecation in IntelliSense while compiling cleanly, placing C# in the
   * doc-comment cohort (Go/Python/Ruby/Elixir).
   *
   * <p>The type is intentionally left untouched ({@code string?}): {@code status}
   * has {@code allowEmptyValue: true} and must still accept an empty value — only
   * the deprecation marker is added.
   *
   * <p>Asserts against the committed golden tree (the same output the {@code
   * generate} test rewrites). A READ lock on the shared resource orders it after
   * {@code generate}'s READ_WRITE regeneration.
   */
  @Test
  @ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ)
  void deprecatedParamStatusIsMarkedDeprecatedInOptions() throws IOException {
    final String options =
        Files.readString(
            OUTPUT_DIR.resolve("src/PetstoreClient/Api/Options/FindPetsByStatusOptions.cs"));

    // The Status field must carry the C# doc-comment deprecation note (not
    // [Obsolete], which the generated PetApi's self-consumption turns into a
    // CS0618 error under `dotnet build --warnaserror`) and keep its nullable
    // string type (allowEmptyValue must still accept an empty value).
    assertThat(options)
        .as("deprecated query param `status` must be marked deprecated in the Options class")
        .contains("/// <remarks>This parameter is deprecated.</remarks>")
        .contains("public string? Status { get; init; }");
  }

  /**
   * An anyOf union is the base of its variants, and a record can inherit only from a record
   * (CS8864), so the union must be emitted as a record. The golden for TreatmentRecord, an anyOf
   * of two object schemas, must therefore be a record, not a class.
   */
  @Test
  @ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ)
  void anyOfUnionIsARecordSoItsVariantsCanInheritIt() throws IOException {
    final String union =
        Files.readString(OUTPUT_DIR.resolve("src/PetstoreClient/Models/TreatmentRecord.cs"));

    assertThat(union)
        .as("an anyOf union must be a record so a record variant can inherit it")
        .contains("public record TreatmentRecord")
        .doesNotContain("public class TreatmentRecord");
  }

  /**
   * A record would print its members as its string form, so the union keeps the class name that a
   * class prints (the public behaviour of ToString does not change with the record move).
   */
  @Test
  @ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ)
  void anyOfUnionPrintsTheValuesItHoldsAsItsStringForm() throws IOException {
    final String union =
        Files.readString(OUTPUT_DIR.resolve("src/PetstoreClient/Models/TreatmentRecord.cs"));

    assertThat(union)
        .as("the union overrides ToString to print the values it holds (D23, #773)")
        .contains("public override string ToString()")
        .contains("(MatchedInstances={(global::PetstoreClient.ObjectSerializer.Describe(")
        .doesNotContain("return base.ToString() ?? string.Empty;");
  }
}
