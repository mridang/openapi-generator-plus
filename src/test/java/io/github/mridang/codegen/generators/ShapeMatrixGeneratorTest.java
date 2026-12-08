package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Slot;
import io.github.mridang.codegen.generators.ShapeMatrixGenerator.Built;
import io.github.mridang.codegen.generators.ShapeMatrixGenerator.Placement;
import io.github.mridang.codegen.generators.ShapeMatrixGenerator.Version;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShapeMatrixGeneratorTest {

  @Test
  void theThreeOnePointOneDocumentParsesWithoutMessages(@TempDir Path dir) throws IOException {
    SwaggerParseResult result = parse(write(dir, "3.1"));
    assertTrue(result.getMessages().isEmpty(), "parser messages: " + result.getMessages());
    assertEquals("Shape Matrix API", result.getOpenAPI().getInfo().getTitle());
  }

  @Test
  void theThreeTwoDocumentParsesWithoutMessagesThroughTheParserExtension(@TempDir Path dir)
      throws IOException {
    SwaggerParseResult result = parse(write(dir, "3.2"));
    assertTrue(result.getMessages().isEmpty(), "parser messages: " + result.getMessages());
    OpenAPI openAPI = result.getOpenAPI();
    assertEquals("Shape Matrix API", openAPI.getInfo().getTitle());
    assertTrue(openAPI.getComponents().getSchemas().containsKey("AnchorModel"));
  }

  @Test
  void everyRequiredPairOfTheCoveringArrayIsInSomeRowOfBothVersions() throws IOException {
    for (Version version : Version.values()) {
      Built built = ShapeMatrixGenerator.build(version);
      long uncovered =
          CoveringArray.uncoveredPairs(
              ShapeMatrixDimensions.domains(built.slots()),
              ShapeMatrixGenerator.constraintFor(built.slots()),
              built.rows());
      assertEquals(0, uncovered, version + " has required pairs no row holds");
    }
  }

  @Test
  void everyRowIsWrittenAndIsInTheParsedModelWithItsFeatureFacts(@TempDir Path dir)
      throws IOException {
    for (Version version : Version.values()) {
      Built built = ShapeMatrixGenerator.build(version);
      SwaggerParseResult result = parse(write(dir, label(version)));
      JsonNode written = Json.mapper().valueToTree(built.document());
      JsonNode parsed = Json.mapper().valueToTree(result.getOpenAPI());
      for (Placement placement : built.placements()) {
        assertPlacement(version, placement, written, parsed);
      }
    }
  }

  private static void assertPlacement(
      Version version, Placement placement, JsonNode written, JsonNode parsed) {
    String row = "row " + placement.row().index() + " (" + placement.row() + ") in " + version;
    assertFalse(written.at(placement.rootPointer()).isMissingNode(), row + " has no root");
    assertFalse(written.at(placement.featurePointer()).isMissingNode(), row + " has no feature");
    Slot slot = placement.row().slot();
    if (!slot.parsedVisible()) {
      return;
    }
    JsonNode parsedRoot = parsed.at(parsedPointer(placement.rootPointer()));
    JsonNode parsedFeature = parsed.at(parsedPointer(placement.featurePointer()));
    assertFalse(parsedRoot.isMissingNode(), row + " is missing from the parsed model");
    assertFalse(parsedFeature.isMissingNode(), row + " feature is missing from the parsed model");
    Set<String> rootFacts = ShapeMatrixGenerator.facts(parsedRoot);
    assertTrue(rootFacts.containsAll(slot.rootFacts()), () -> row + " root facts " + rootFacts);
    Set<String> facts = ShapeMatrixGenerator.facts(parsedFeature);
    assertTrue(
        facts.containsAll(placement.row().expectedFacts()),
        () -> row + " expected " + placement.row().expectedFacts() + " but has " + facts);
  }

  /** A streamed item is read by the parser as the media type's schema. */
  private static String parsedPointer(String pointer) {
    return pointer.replace("/itemSchema", "/schema");
  }

  @Test
  void theSameBuildGivesTheSameDocument() throws IOException {
    for (Version version : Version.values()) {
      String first = Json.mapper().writeValueAsString(ShapeMatrixGenerator.build(version).document());
      String second = Json.mapper().writeValueAsString(ShapeMatrixGenerator.build(version).document());
      assertEquals(first, second, version + " changed between two builds");
    }
  }

  @Test
  void everyReservedWordOfTheTwelveLanguagesIsAPropertyName() throws IOException {
    Set<String> words = ShapeMatrixGenerator.reservedWords();
    assertTrue(words.contains("class"));
    assertTrue(words.contains("select"));
    String json = Json.mapper().writeValueAsString(ShapeMatrixGenerator.build(Version.V31).document());
    for (String word : words) {
      assertTrue(json.contains("\"" + word + "\""), "missing reserved word " + word);
    }
  }

  @Test
  void theThreeTwoDocumentCarriesEveryConstructTheParserExtensionSupports() throws IOException {
    String json =
        Json.mapper().writeValueAsString(ShapeMatrixGenerator.build(Version.V32).document());
    for (String construct :
        new String[] {
          "\"$self\"",
          "\"querystring\"",
          "\"cookie\"",
          "\"itemSchema\"",
          "\"query\"",
          "\"additionalOperations\"",
          "\"mediaTypes\"",
          "\"kind\"",
          "\"parent\"",
          "\"serializedValue\"",
          "\"dataValue\"",
          "\"oauth2MetadataUrl\"",
          "\"deviceAuthorization\""
        }) {
      assertTrue(json.contains(construct), "missing 3.2 construct " + construct);
    }
    assertFalse(
        Json.mapper()
            .writeValueAsString(ShapeMatrixGenerator.build(Version.V31).document())
            .contains("\"itemSchema\""));
  }

  @Test
  void theDocTextCarriesTheCharactersThatBreakEscaping() {
    assertTrue(ShapeMatrixDimensions.DOC.contains("*/"));
    assertTrue(ShapeMatrixDimensions.DOC.contains("`"));
    assertFalse(ShapeMatrixDimensions.DOC.isEmpty());
  }

  private static SwaggerParseResult parse(Path spec) {
    ParseOptions options = new ParseOptions();
    options.setResolve(false);
    return new OpenAPIParser().readLocation(spec.toString(), null, options);
  }

  private static Path write(Path dir, String label) throws IOException {
    Path spec = dir.resolve("matrix-" + label + ".json");
    ShapeMatrixGenerator.main(new String[] {label, spec.toString()});
    assertTrue(Files.size(spec) > 0);
    return spec;
  }

  private static String label(Version version) {
    return version == Version.V31 ? "3.1" : "3.2";
  }
}
