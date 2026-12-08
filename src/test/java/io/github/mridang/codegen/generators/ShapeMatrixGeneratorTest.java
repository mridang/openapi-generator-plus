package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Row;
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
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShapeMatrixGeneratorTest {

  /** The required pairs of a 3.1 document: every pair of values, less the 15 refused ones. */
  private static final long REQUIRED_PAIRS_3_1 = 3621;

  /** The required pairs of a 3.2 document: the 3.1 count plus the 4 new slots, less refusals. */
  private static final long REQUIRED_PAIRS_3_2 = 3953;

  /** The JSON pointer of the example object of the 3.2 example operation. */
  private static final String EXAMPLE =
      "/paths/~1examples~1values/get/responses/200/content/application~1json/examples";

  @TempDir static Path dir;

  /** Each version is built and parsed once: the build and the parse are the slow part. */
  private static final Map<Version, Fixture> FIXTURES = new EnumMap<>(Version.class);

  /** One build, its JSON as written, and the parsed model of the file it was written to. */
  private record Fixture(
      Built built, JsonNode written, JsonNode parsed, SwaggerParseResult result) {}

  @Test
  void theThreeOnePointOneDocumentParsesWithoutMessages() {
    assertParsesCleanly(Version.V31);
  }

  @Test
  void theThreeTwoDocumentParsesWithoutMessagesThroughTheParserExtension() {
    assertParsesCleanly(Version.V32);
  }

  @Test
  void everyInternalReferenceResolvesInBothDocuments() {
    for (Version version : Version.values()) {
      JsonNode written = fixture(version).written();
      List<String> references = new ArrayList<>();
      collectReferences(written, references);
      assertFalse(references.isEmpty(), version + " has no reference");
      for (String reference : references) {
        assertFalse(
            written.at(reference.substring(1)).isMissingNode(),
            version + " has a dangling reference " + reference);
      }
    }
  }

  @Test
  void everyRequiredPairOfTheCoveringArrayIsInSomeRowOfBothVersions() {
    for (Version version : Version.values()) {
      Built built = fixture(version).built();
      long uncovered =
          CoveringArray.uncoveredPairs(
              ShapeMatrixDimensions.domains(built.slots()),
              ShapeMatrixGenerator.constraintFor(built.slots()),
              built.rows());
      assertEquals(0, uncovered, version + " has required pairs no row holds");
    }
  }

  @Test
  void theRequiredAndRefusedPairsAreCountedOnTheRealMatrix() {
    Built v31 = fixture(Version.V31).built();
    Built v32 = fixture(Version.V32).built();
    assertEquals(REQUIRED_PAIRS_3_1, v31.requiredPairs());
    assertEquals(REQUIRED_PAIRS_3_2, v32.requiredPairs());
    assertEquals(ShapeMatrixDimensions.REJECTED_SLOTS_3_1, v31.forbiddenPairs());
    assertEquals(ShapeMatrixDimensions.REJECTED_SLOTS_3_1, v32.forbiddenPairs());
  }

  @Test
  void everyRowIsWrittenAndIsInTheParsedModelWithItsFeatureFacts() {
    for (Version version : Version.values()) {
      Fixture fixture = fixture(version);
      for (Placement placement : fixture.built().placements()) {
        assertPlacement(version, placement, fixture);
      }
    }
  }

  @Test
  void theSameBuildGivesTheSameDocument() throws IOException {
    for (Version version : Version.values()) {
      String first = Json.mapper().writeValueAsString(fixture(version).built().document());
      String second =
          Json.mapper().writeValueAsString(ShapeMatrixGenerator.build(version).document());
      assertEquals(first, second, version + " changed between two builds");
    }
  }

  @Test
  void everyReservedWordOfTheTwelveLanguagesIsAPropertyName() throws IOException {
    Set<String> words = ShapeMatrixGenerator.reservedWords();
    assertTrue(words.contains("class"));
    assertTrue(words.contains("select"));
    Set<String> properties = new TreeSet<>();
    JsonNode schemas = fixture(Version.V31).written().at("/components/schemas");
    Iterator<String> names = schemas.fieldNames();
    while (names.hasNext()) {
      String name = names.next();
      if (name.startsWith("ReservedWordFields")) {
        schemas.get(name).get("properties").fieldNames().forEachRemaining(properties::add);
      }
    }
    assertFalse(properties.isEmpty(), "no ReservedWordFields object was written");
    for (String word : words) {
      assertTrue(properties.contains(word), "reserved word is not a property name: " + word);
    }
  }

  @Test
  void theThreeTwoDocumentCarriesEveryConstructTheParserExtensionSupports() {
    Fixture fixture = fixture(Version.V32);
    JsonNode written = fixture.written();
    JsonNode parsed = fixture.parsed();
    assertEquals(ShapeMatrixGenerator.SELF, written.at("/$self").asText());
    assertEquals("nav", written.at("/tags/0/kind").asText());
    assertEquals("nav", parsed.at("/tags/0/x-oas32-kind").asText());
    assertEquals("shapes", written.at("/tags/1/parent").asText());
    assertEquals("shapes", parsed.at("/tags/1/x-oas32-parent").asText());
    assertFalse(written.at("/components/mediaTypes/MatrixStream/itemSchema").isMissingNode());
    assertEquals(
        ShapeMatrixGenerator.MEDIA_TYPE_REF,
        written
            .at("/paths/~1mediatypes~1stream/get/responses/200/content/application~1jsonl/$ref")
            .asText());
    assertEquals("x", parsed.at(EXAMPLE + "/data/value/id").asText());
    assertEquals("x", parsed.at(EXAMPLE + "/serialized/value/id").asText());
    assertEquals(
        "#/components/pathItems/MatrixPathItems",
        written.at("/paths/~1fixed~1path-items/$ref").asText());
    assertEquals(
        "#/components/parameters/MatrixLimit",
        written.at("/paths/~1fixed~1parameters/get/parameters/0/$ref").asText());
    for (Placement placement : fixture.built().placements()) {
      assertConstructOf(placement, written);
    }
  }

  @Test
  void theThreeOnePointOneDocumentHasNoThreeTwoKeyword() {
    JsonNode written = fixture(Version.V31).written();
    for (String keyword :
        List.of(
            "$self",
            "itemSchema",
            "querystring",
            "additionalOperations",
            "mediaTypes",
            "pathItems")) {
      assertTrue(written.findValues(keyword).isEmpty(), "the 3.1 document has " + keyword);
    }
  }

  @Test
  void theDocTextCarriesTheCharactersThatBreakEscaping() {
    assertTrue(ShapeMatrixDimensions.DOC.contains("*/"));
    assertTrue(ShapeMatrixDimensions.DOC.contains("`"));
    assertFalse(ShapeMatrixDimensions.DOC.isEmpty());
  }

  private static void assertParsesCleanly(Version version) {
    SwaggerParseResult result = fixture(version).result();
    assertTrue(result.getMessages().isEmpty(), "parser messages: " + result.getMessages());
    OpenAPI openAPI = result.getOpenAPI();
    assertEquals("Shape Matrix API", openAPI.getInfo().getTitle());
    assertTrue(openAPI.getComponents().getSchemas().containsKey("AnchorModel"));
  }

  private static void assertPlacement(Version version, Placement placement, Fixture fixture) {
    Row row = placement.row();
    String label = "row " + row.index() + " (" + row + ") in " + version;
    assertFalse(
        fixture.written().at(placement.rootPointer()).isMissingNode(), label + " has no root");
    assertFalse(
        fixture.written().at(placement.featurePointer()).isMissingNode(),
        label + " has no feature");
    String[] parsedAt = parsedPointers(placement);
    JsonNode parsedRoot = fixture.parsed().at(parsedAt[0]);
    JsonNode parsedFeature = fixture.parsed().at(parsedAt[1]);
    assertFalse(parsedRoot.isMissingNode(), label + " is missing from the parsed model");
    assertFalse(
        parsedFeature.isMissingNode(), label + " feature is missing from the parsed model");
    Set<String> rootFacts = ShapeMatrixGenerator.facts(parsedRoot);
    assertTrue(
        rootFacts.containsAll(row.slot().rootFacts()),
        () -> label + " root facts " + rootFacts);
    Set<String> facts = ShapeMatrixGenerator.facts(parsedFeature);
    List<String> expected = row.expectedFacts(version == Version.V32);
    assertTrue(
        facts.containsAll(expected),
        () -> label + " expected " + expected + " but has " + facts);
    JsonNode described = row.nullable() ? parsedFeature.at("/anyOf/0") : parsedFeature;
    String doc = row.escaped() ? ShapeMatrixDimensions.DOC : ShapeMatrixGenerator.PLAIN_DOC;
    assertEquals(doc, described.path("description").asText(), label + " description");
    assertWireForm(version, row, parsedRoot, label);
  }

  /**
   * The JSON pointers where the parser writes a placement's root and feature. A query method or an
   * additional operation becomes a path key with its method after a space, its operation under
   * post. A querystring parameter becomes a query parameter with its schema. A streamed item is
   * read as the media type's schema.
   */
  private static String[] parsedPointers(Placement placement) {
    String root = placement.rootPointer();
    String feature = placement.featurePointer();
    return switch (placement.row().slot()) {
      case QUERY_METHOD -> relocated(root, "/query", " QUERY", feature);
      case ADDITIONAL_OPERATION ->
          relocated(root, "/additionalOperations/REPORT", " REPORT", feature);
      case QUERYSTRING_PARAMETER -> new String[] {root, root + "/parameters/0/schema"};
      case STREAMED_ITEM -> new String[] {root, feature.replace("/itemSchema", "/schema")};
      default -> new String[] {root, feature};
    };
  }

  /** The parsed root and feature of an operation that the extension moves under a method key. */
  private static String[] relocated(String root, String suffix, String method, String feature) {
    String parsedRoot = root.substring(0, root.length() - suffix.length()) + method + "/post";
    return new String[] {parsedRoot, parsedRoot + feature.substring(root.length())};
  }

  /** The 3.2 settings that the parsed model keeps as extensions: a querystring and a cookie. */
  private static void assertWireForm(Version version, Row row, JsonNode parsedRoot, String label) {
    if (row.slot() == Slot.QUERYSTRING_PARAMETER) {
      assertEquals("querystring", parsedRoot.at("/parameters/0/x-oas32-in").asText(), label);
    }
    if (version == Version.V32 && row.slot() == Slot.COOKIE_PARAMETER) {
      assertEquals("cookie", parsedRoot.at("/parameters/0/x-oas32-style").asText(), label);
    }
  }

  /** The 3.2 construct a placement's slot stands for, as written in the document. */
  private static void assertConstructOf(Placement placement, JsonNode written) {
    String root = placement.rootPointer();
    switch (placement.row().slot()) {
      case QUERY_METHOD -> assertTrue(root.endsWith("/query"), root);
      case ADDITIONAL_OPERATION ->
          assertTrue(root.contains("/additionalOperations/REPORT"), root);
      case QUERYSTRING_PARAMETER ->
          assertEquals("querystring", written.at(root + "/parameters/0/in").asText(), root);
      case COOKIE_PARAMETER ->
          assertEquals("cookie", written.at(root + "/parameters/0/style").asText(), root);
      case STREAMED_ITEM ->
          assertTrue(placement.featurePointer().endsWith("/itemSchema"), root);
      default -> {
        // Every other slot is a 3.1 construct; the placement checks cover it.
      }
    }
  }

  /** Every internal $ref, and every discriminator mapping value, of a written document. */
  private static void collectReferences(JsonNode node, List<String> references) {
    JsonNode reference = node.get("$ref");
    if (reference != null && reference.isTextual() && reference.asText().startsWith("#/")) {
      references.add(reference.asText());
    }
    JsonNode discriminator = node.get("discriminator");
    if (discriminator != null && discriminator.get("mapping") != null) {
      discriminator.get("mapping").forEach(target -> references.add(target.asText()));
    }
    node.forEach(child -> collectReferences(child, references));
  }

  /** The fixture of a version, built, written, parsed and kept, once per test class run. */
  private static synchronized Fixture fixture(Version version) {
    return FIXTURES.computeIfAbsent(version, ShapeMatrixGeneratorTest::load);
  }

  private static Fixture load(Version version) {
    try {
      Built built = ShapeMatrixGenerator.build(version);
      JsonNode written = Json.mapper().valueToTree(built.document());
      Path spec = dir.resolve("matrix-" + label(version) + ".json");
      Json.mapper().writerWithDefaultPrettyPrinter().writeValue(spec.toFile(), built.document());
      SwaggerParseResult result = parse(spec);
      JsonNode parsed = Json.mapper().valueToTree(result.getOpenAPI());
      return new Fixture(built, written, parsed, result);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static SwaggerParseResult parse(Path spec) {
    ParseOptions options = new ParseOptions();
    options.setResolve(true);
    return new OpenAPIParser().readLocation(spec.toString(), null, options);
  }

  private static String label(Version version) {
    return version == Version.V31 ? "3.1" : "3.2";
  }
}
