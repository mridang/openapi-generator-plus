package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import io.swagger.v3.core.util.Json31;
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

  /**
   * The required pairs of a 3.1 document: the sum over every two parameters of the product of their
   * domains (71 features, 26 slots, 14 name styles and four flags), less the 15 refused pairs.
   */
  private static final long REQUIRED_PAIRS_3_1 = 4101;

  /**
   * The required pairs of a 3.2 document: the same sum with 30 slots (123 values in all), less the
   * 15 refused pairs.
   */
  private static final long REQUIRED_PAIRS_3_2 = 4473;

  /** The JSON pointer of the example object of the 3.2 example operation. */
  private static final String EXAMPLE =
      "/paths/~1examples~1values/get/responses/200/content/application~1json/examples";

  /** The JSON pointer of the 3.2 example operation's 200 response. */
  private static final String EXAMPLE_RESPONSE = "/paths/~1examples~1values/get/responses/200";

  @TempDir static Path dir;

  /** Each version is built and parsed once: the build and the parse are the slow part. */
  private static final Map<Version, Fixture> FIXTURES = new EnumMap<>(Version.class);

  /** One build, its JSON as written, and the parsed model of the file it was written to. */
  private static final class Fixture {

    private final Built built;
    private final JsonNode written;
    private final JsonNode parsed;
    private final SwaggerParseResult result;

    Fixture(Built built, JsonNode written, JsonNode parsed, SwaggerParseResult result) {
      this.built = built;
      this.written = written;
      this.parsed = parsed;
      this.result = result;
    }

    Built built() {
      return built;
    }

    JsonNode written() {
      return written;
    }

    JsonNode parsed() {
      return parsed;
    }

    SwaggerParseResult result() {
      return result;
    }
  }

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
  void everyRowIsPlacedOnceAtItsIndexAndEveryRequiredPairIsInTheParsedDocument() {
    for (Version version : Version.values()) {
      Fixture fixture = fixture(version);
      Built built = fixture.built();
      assertEquals(
          built.rows().size(),
          built.placements().size(),
          version + " has a row that was not placed");
      List<int[]> observed = new ArrayList<>();
      for (int i = 0; i < built.placements().size(); i++) {
        Placement placement = built.placements().get(i);
        assertEquals(i, placement.row().index(), version + " placed a row out of order");
        assertPlacement(version, placement, fixture);
        int[] decoded = decodeValues(placement, fixture, built.slots());
        assertArrayEquals(
            placement.row().values(built.slots()),
            decoded,
            version + " row " + i + " is read back as a different row");
        observed.add(decoded);
      }
      long uncovered =
          CoveringArray.uncoveredPairs(
              ShapeMatrixDimensions.domains(built.slots()),
              ShapeMatrixGenerator.constraintFor(built.slots()),
              observed);
      assertEquals(0, uncovered, version + " has required pairs no parsed row holds");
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
  void theThreeTwoDocumentKeepsItsSelfTagKindAndParent() {
    Fixture fixture = fixture(Version.V32);
    JsonNode written = fixture.written();
    JsonNode parsed = fixture.parsed();
    assertEquals(ShapeMatrixGenerator.SELF, written.at("/$self").asText());
    assertEquals("nav", written.at("/tags/0/kind").asText());
    assertEquals("nav", parsed.at("/tags/0/x-oas32-kind").asText());
    assertEquals("shapes", written.at("/tags/1/parent").asText());
    assertEquals("shapes", parsed.at("/tags/1/x-oas32-parent").asText());
  }

  @Test
  void theThreeTwoDocumentReadsItsExamplesAndItsMediaTypeReference() {
    Fixture fixture = fixture(Version.V32);
    JsonNode written = fixture.written();
    JsonNode parsed = fixture.parsed();
    assertFalse(written.at("/components/mediaTypes/MatrixStream/itemSchema").isMissingNode());
    assertEquals(
        ShapeMatrixGenerator.MEDIA_TYPE_REF,
        written.at("/paths/~1mediatypes~1stream/get/responses/200/content/application~1jsonl/$ref")
            .asText());
    assertEquals("x", parsed.at(EXAMPLE + "/data/value/id").asText());
    assertEquals("x", parsed.at(EXAMPLE + "/serialized/value/id").asText());
  }

  @Test
  void theThreeTwoDocumentWritesAResponseSummaryThatTheParserDrops() {
    Fixture fixture = fixture(Version.V32);
    assertEquals(
        ShapeMatrixGenerator.EXAMPLE_SUMMARY,
        fixture.written().at(EXAMPLE_RESPONSE + "/summary").asText());
    assertTrue(fixture.parsed().at(EXAMPLE_RESPONSE + "/summary").isMissingNode());
  }

  @Test
  void theThreeTwoDocumentReferencesItsOwnAbsoluteUrlAndMakesItLocal() {
    Fixture fixture = fixture(Version.V32);
    String pointer =
        "/paths/~1fixed~1self-reference/get/responses/200/content/application~1json/schema";
    assertEquals(
        ShapeMatrixGenerator.SELF + "#/components/schemas/AnchorModel",
        fixture.written().at(pointer + "/$ref").asText());
    assertEquals(
        "#/components/schemas/AnchorModel", fixture.parsed().at(pointer + "/$ref").asText());
  }

  @Test
  void theThreeTwoReferencedPathItemGivesItsQueryAndItsAdditionalOperationToTheDocument() {
    Fixture fixture = fixture(Version.V32);
    assertEquals(
        "fixedPathItemQuery",
        fixture.written().at("/components/pathItems/MatrixPathItems/query/operationId").asText());
    assertEquals(
        "fixedPathItemReport",
        fixture
            .written()
            .at("/components/pathItems/MatrixPathItems/additionalOperations/REPORT/operationId")
            .asText());
    assertEquals(
        "fixedPathItemQuery",
        fixture.parsed().at("/paths/~1fixed~1path-items QUERY/post/operationId").asText());
    assertEquals(
        "fixedPathItemReport",
        fixture.parsed().at("/paths/~1fixed~1path-items REPORT/post/operationId").asText());
  }

  @Test
  void theThreeTwoComponentParameterIsAQuerystringAndIsReferenced() {
    Fixture fixture = fixture(Version.V32);
    assertEquals(
        "querystring",
        fixture.written().at("/components/parameters/MatrixQueryString/in").asText());
    assertEquals(
        "#/components/parameters/MatrixQueryString",
        fixture
            .written()
            .at("/paths/~1fixed~1querystring-components/get/parameters/0/$ref")
            .asText());
    assertEquals(
        "querystring",
        fixture
            .parsed()
            .at("/components/parameters/MatrixQueryString/x-oas32-in")
            .asText());
  }

  @Test
  void theThreeTwoPlacementsAreWrittenAsTheirConstructs() {
    Fixture fixture = fixture(Version.V32);
    for (Placement placement : fixture.built().placements()) {
      assertConstructOf(placement, fixture.written());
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
    assertFalse(
        written.findValuesAsText("in").contains("querystring"),
        "the 3.1 document has a querystring location");
  }

  @Test
  void theDocTextIsWrittenVerbatimWhereItIsUsed() {
    JsonNode written = fixture(Version.V31).written();
    assertEquals(
        ShapeMatrixDimensions.DOC,
        written.at("/components/schemas/CaseFields/description").asText());
    assertEquals(ShapeMatrixDimensions.DOC, written.at("/info/description").asText());
    assertTrue(written.at("/components/schemas/CaseFields/description").asText().contains("*/"));
  }

  @Test
  void theFixedBlockWritesEveryMultiFeatureShapeInBothDocuments() {
    for (Version version : Version.values()) {
      JsonNode written = fixture(version).written();
      assertEquals(
          "kind",
          written.at("/components/schemas/FixedRc3Discriminated/discriminator/propertyName")
              .asText(),
          version + " FixedRc3Discriminated");
      assertEquals(
          "#/components/schemas/AnchorCatA",
          written.at("/components/schemas/FixedRc3Discriminated/oneOf/0/$ref").asText(),
          version + " FixedRc3Discriminated sibling");
      assertEquals(
          "#/components/schemas/FixedRc4Single",
          written.at("/components/schemas/FixedRc4Chain/allOf/0/$ref").asText(),
          version + " FixedRc4Chain");
      assertTrue(
          written.at("/components/schemas/FixedRc14Alias/properties/set/uniqueItems").asBoolean(),
          version + " FixedRc14Alias set");
      assertEquals(
          "#/components/schemas/AnchorPrimitive",
          written
              .at(
                  "/components/schemas/FixedRc14Alias/properties/arrayOfMaps/items"
                      + "/additionalProperties/$ref")
              .asText(),
          version + " FixedRc14Alias array of maps");
      assertEquals(
          "#/components/schemas/AnchorPrimitive",
          written
              .at(
                  "/components/schemas/FixedRc14Alias/properties/mapOfArrays/additionalProperties"
                      + "/items/$ref")
              .asText(),
          version + " FixedRc14Alias map of arrays");
      assertEquals(
          "#/components/schemas/AnchorInteger",
          written.at("/components/schemas/FixedRc14Alias/properties/integer/$ref").asText(),
          version + " FixedRc14Alias integer alias");
      assertEquals(
          "#/components/schemas/AnchorFormatted",
          written.at("/components/schemas/FixedRc14Alias/properties/formatted/$ref").asText(),
          version + " FixedRc14Alias formatted alias");
      assertTrue(
          written.at("/components/schemas/FixedRc15Set/uniqueItems").asBoolean(),
          version + " FixedRc15Set");
      assertEquals(
          "#/components/schemas/FixedRc15Enum",
          written.at("/components/schemas/FixedRc15Set/items/$ref").asText(),
          version + " FixedRc15Set items");
      assertTrue(
          written.at("/components/schemas/FixedRc15Enum/properties/flag/enum/0").asBoolean(),
          version + " FixedRc15Enum flag");
      assertEquals(
          "#/components/schemas/AnchorPrimitive",
          written
              .at("/components/schemas/FixedRc14Alias/properties/map/additionalProperties/$ref")
              .asText(),
          version + " FixedRc14Alias map value");
      assertTrue(
          written.at("/components/schemas/AnchorAnyOf/anyOf").isArray(),
          version + " AnchorAnyOf");
      assertTrue(
          written.at("/components/schemas/AnchorPlainOneOf/oneOf").isArray(),
          version + " AnchorPlainOneOf");
    }
  }

  @Test
  void theTwoDiscriminatorVariantsHaveDifferentEnumValuesInBothDocuments() {
    for (Version version : Version.values()) {
      Fixture fixture = fixture(version);
      assertEquals(
          "a",
          fixture.written().at("/components/schemas/AnchorCatA/properties/kind/enum/0").asText(),
          version + " AnchorCatA written");
      assertEquals(
          "b",
          fixture.written().at("/components/schemas/AnchorCatB/properties/kind/enum/0").asText(),
          version + " AnchorCatB written");
      assertEquals(
          "a",
          fixture.parsed().at("/components/schemas/AnchorCatA/properties/kind/enum/0").asText(),
          version + " AnchorCatA parsed");
      assertEquals(
          "b",
          fixture.parsed().at("/components/schemas/AnchorCatB/properties/kind/enum/0").asText(),
          version + " AnchorCatB parsed");
    }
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
    assertNameInModel(placement, fixture, parsedRoot, label);
    assertSlotLocation(placement, parsedRoot, label);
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
   * Checks the name the row's style gave against the parsed model. A component key, a property key,
   * a parameter name and an operationId are each read from the place the parser puts them. A name
   * must start with its style, so a generator that writes one name for every row fails here.
   */
  private static void assertNameInModel(
      Placement placement, Fixture fixture, JsonNode parsedRoot, String label) {
    String name = placement.name();
    assertTrue(
        name.startsWith(placement.styled()),
        () -> label + " is named " + name + ", which is not its style " + placement.styled());
    switch (placement.row().slot()) {
      case PROPERTY_REQUIRED:
      case PROPERTY_OPTIONAL:
      case PROPERTY_READ_ONLY:
      case PROPERTY_WRITE_ONLY:
        assertTrue(parsedRoot.at("/properties").has(name), label + " has no property " + name);
        break;
      case QUERY_REQUIRED:
      case QUERY_OPTIONAL:
      case PATH_PARAMETER:
      case HEADER_PARAMETER:
      case COOKIE_PARAMETER:
      case QUERYSTRING_PARAMETER:
        assertEquals(name, parsedRoot.at("/parameters/0/name").asText(), label + " parameter");
        break;
      case REQUEST_BODY_JSON:
      case REQUEST_BODY_FORM:
      case REQUEST_BODY_MULTIPART:
      case RESPONSE_BODY:
      case WEBHOOK_PAYLOAD:
      case STREAMED_ITEM:
      case QUERY_METHOD:
      case ADDITIONAL_OPERATION:
        assertEquals(name, parsedRoot.at("/operationId").asText(), label + " operationId");
        break;
      default:
        assertTrue(
            fixture.parsed().at("/components/schemas").has(name),
            label + " has no component " + name);
        break;
    }
  }

  /**
   * The place a parameter or property slot holds, as the parser wrote it. A parameter must say its
   * location and its required flag, so a path row written as a header fails, and a property must
   * be in the required list of its holder only when its slot says so.
   */
  private static void assertSlotLocation(Placement placement, JsonNode parsedRoot, String label) {
    switch (placement.row().slot()) {
      case QUERY_REQUIRED:
        assertParameter(parsedRoot, "query", true, label);
        break;
      case QUERY_OPTIONAL:
        assertParameter(parsedRoot, "query", false, label);
        break;
      case PATH_PARAMETER:
        assertParameter(parsedRoot, "path", true, label);
        break;
      case HEADER_PARAMETER:
        assertParameter(parsedRoot, "header", false, label);
        break;
      case COOKIE_PARAMETER:
        assertParameter(parsedRoot, "cookie", false, label);
        break;
      case PROPERTY_REQUIRED:
        assertTrue(
            requiredNames(parsedRoot).contains(placement.name()), label + " is not required");
        break;
      case PROPERTY_OPTIONAL:
        assertFalse(requiredNames(parsedRoot).contains(placement.name()), label + " is required");
        break;
      default:
        // The other slots have no location or required flag to read back.
        break;
    }
  }

  private static void assertParameter(
      JsonNode parsedRoot, String location, boolean required, String label) {
    JsonNode parameter = parsedRoot.at("/parameters/0");
    assertEquals(location, parameter.path("in").asText(), label + " location");
    assertEquals(required, parameter.path("required").asBoolean(false), label + " required");
  }

  /** The names in the required list of a schema, empty when it has none. */
  private static Set<String> requiredNames(JsonNode schema) {
    Set<String> names = new TreeSet<>();
    schema.path("required").forEach(name -> names.add(name.asText()));
    return names;
  }

  /**
   * The covering-array values of a placement as the parsed model shows them. The slot is read back
   * by {@link #assertSlotLocation} and the feature by its facts, and the name by {@link
   * #assertNameInModel}, so those three values are carried over from the row. The four modifiers
   * are read back from the parsed feature: nullable is an anyOf wrapper with no description of its
   * own, and the other three are keys of the described schema, which is the wrapped one when the
   * feature is nullable.
   */
  private static int[] decodeValues(Placement placement, Fixture fixture, List<Slot> slots) {
    int[] values = placement.row().values(slots);
    JsonNode parsedFeature = fixture.parsed().at(parsedPointers(placement)[1]);
    boolean nullable = parsedFeature.has("anyOf") && !parsedFeature.has("description");
    JsonNode described = nullable ? parsedFeature.at("/anyOf/0") : parsedFeature;
    values[ShapeMatrixDimensions.NULLABLE] = nullable ? 1 : 0;
    values[ShapeMatrixDimensions.DEFAULTED] = described.has("default") ? 1 : 0;
    values[ShapeMatrixDimensions.DEPRECATED] =
        described.path("deprecated").asBoolean(false) ? 1 : 0;
    values[ShapeMatrixDimensions.ESCAPED] =
        ShapeMatrixDimensions.DOC.equals(described.path("description").asText()) ? 1 : 0;
    return values;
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
    switch (placement.row().slot()) {
      case QUERY_METHOD:
        return relocated(root, "/query", " QUERY", feature);
      case ADDITIONAL_OPERATION:
        return relocated(root, "/additionalOperations/REPORT", " REPORT", feature);
      case QUERYSTRING_PARAMETER:
        return new String[] {root, root + "/parameters/0/schema"};
      case STREAMED_ITEM:
        return new String[] {root, feature.replace("/itemSchema", "/schema")};
      default:
        return new String[] {root, feature};
    }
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
      case QUERY_METHOD:
        assertTrue(root.endsWith("/query"), root);
        break;
      case ADDITIONAL_OPERATION:
        assertTrue(root.contains("/additionalOperations/REPORT"), root);
        break;
      case QUERYSTRING_PARAMETER:
        assertEquals("querystring", written.at(root + "/parameters/0/in").asText(), root);
        break;
      case COOKIE_PARAMETER:
        assertEquals("cookie", written.at(root + "/parameters/0/style").asText(), root);
        break;
      case STREAMED_ITEM:
        assertTrue(placement.featurePointer().endsWith("/itemSchema"), root);
        break;
      default:
        // Every other slot is a 3.1 construct; the placement checks cover it.
        break;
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
      // The 3.0 mapper drops $ref siblings, type arrays, exclusiveMinimum and examples, so the
      // parsed side is read through the 3.1 mapper, as SpecWarnings does.
      JsonNode parsed = Json31.mapper().valueToTree(result.getOpenAPI());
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
