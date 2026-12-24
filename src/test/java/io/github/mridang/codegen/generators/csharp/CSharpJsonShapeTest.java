package io.github.mridang.codegen.generators.csharp;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@DisplayName("how a decoded C# model is built")
class CSharpJsonShapeTest {
  private static final String SPEC = """
      openapi: 3.0.3
      info: {title: Shapes, version: 1.0.0}
      paths:
        /foods:
          get:
            operationId: listFoods
            responses:
              '200':
                description: ok
                content:
                  application/json:
                    schema: {type: array, items: {$ref: '#/components/schemas/Food'}}
      components:
        schemas:
          Food:
            type: object
            required: [kind]
            properties:
              kind: {type: string}
              grade: {type: string, enum: [low, high], default: low}
            discriminator:
              propertyName: kind
              mapping: {dry: '#/components/schemas/Dry'}
          Dry:
            allOf:
              - $ref: '#/components/schemas/Food'
              - type: object
                properties:
                  weight: {type: integer}
          Counts:
            type: object
            properties:
              label: {type: string}
            additionalProperties: {type: integer, nullable: true}
      """;

  private static Path generate(Path dir) throws IOException {
    final Path spec = dir.resolve("spec.yaml");
    Files.write(spec, SPEC.getBytes(StandardCharsets.UTF_8));
    final Path out = dir.resolve("out");
    ProbeGenerator.generate(
        "csharp-plus", Map.of("skipFormatter", "true", "packageName", "Acme"), out, spec.toString());
    return out;
  }

  private static String read(Path out, String name) throws IOException {
    try (var files = Files.walk(out)) {
      return Files.readString(files.filter(file -> file.endsWith(name)).findFirst().orElseThrow());
    }
  }

  @Test
  @DisplayName("each init accessor belongs to the record that declares it, an inherited one to its base")
  void bindsAccessorsToTheDeclaringRecord(@TempDir Path dir) throws IOException {
    final String shapes = read(generate(dir), "ModelShapes.cs");
    assertThat(shapes)
        .contains("private static extern void SetKind(global::Acme.Models.Food model, string value);")
        .contains("private static extern void SetWeight(global::Acme.Models.Dry model, long? value);")
        .contains("[typeof(global::Acme.Models.Dry)] = ShapeDry,")
        .contains("\"grade\" => (model, value) => SetGrade((global::Acme.Models.Food)model, "
            + "(global::Acme.Models.Food.GradeEnum?)value!),")
        .doesNotContain("NewFood()");
  }

  @Test
  @DisplayName("a typed dictionary of undeclared properties is filled through the raw one")
  void convertsTypedAdditionalProperties(@TempDir Path dir) throws IOException {
    assertThat(read(generate(dir), "ModelShapes.cs"))
        .contains("SetAdditionalPropertiesWire(global::Acme.Models.Counts model")
        .contains("ObjectSerializer.TypedAdditionalProperties<long?>(");
  }

  @Test
  @DisplayName("the context names the models, their nested enums and the types of the operations")
  void namesEveryTypeInTheContext(@TempDir Path dir) throws IOException {
    assertThat(read(generate(dir), "ModelJsonContext.cs"))
        .contains("[JsonSerializable(typeof(global::Acme.Models.Dry), TypeInfoPropertyName = \"DryJson\")]")
        .contains("[JsonSerializable(typeof(global::Acme.Models.Food.GradeEnum?), "
            + "TypeInfoPropertyName = \"NullableFoodGradeEnumJson\")]")
        .contains("[JsonSerializable(typeof(global::System.Collections.Generic.List<global::Acme.Models.Food>), "
            + "TypeInfoPropertyName = \"ListFoodJson\")]");
  }

  @Test
  @DisplayName("the project is marked safe for Native AOT and carries no list of types for the trimmer")
  void marksTheProjectAotCompatible(@TempDir Path dir) throws IOException {
    final Path out = generate(dir);
    assertThat(read(out, "Acme.csproj")).contains("<IsAotCompatible>true</IsAotCompatible>")
        .doesNotContain("ILLink");
    assertThat(read(out, ".editorconfig")).doesNotContain("IL2026").doesNotContain("IL3050");
  }
}
