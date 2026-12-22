package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Feature;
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
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShapeMatrixGeneratorTest {

  /**
   * The required pairs of a 3.1 document: the sum over every two parameters of the product of their
   * domains (72 features, 26 slots, 14 name styles and four flags), less the 15 refused pairs.
   */
  private static final long REQUIRED_PAIRS_3_1 = 4149;

  /**
   * The required pairs of a 3.2 document: the same sum with 30 slots (124 values in all), less the
   * 15 refused pairs.
   */
  private static final long REQUIRED_PAIRS_3_2 = 4525;

  /** The JSON pointer of the example object of the 3.2 example operation. */
  private static final String EXAMPLE =
      "/paths/~1examples~1values/get/responses/200/content/application~1json/examples";

  /** The JSON pointer of the 3.2 example operation's 200 response. */
  private static final String EXAMPLE_RESPONSE = "/paths/~1examples~1values/get/responses/200";

  /** The reserved identifiers of the twelve languages, which the name styles index. */
  private static final List<String> RESERVED = reservedIdentifiers();

  @SuppressWarnings("NullAway.Init") // JUnit assigns the temporary directory before any test
  @TempDir
  static Path dir;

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
        int[] decoded = assertPlacement(version, placement, fixture, built.slots());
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
  void theThreeTwoDocumentResolvesARelativeReferenceAgainstItsSelfAndMakesItLocal() {
    Fixture fixture = fixture(Version.V32);
    String pointer =
        "/paths/~1fixed~1self-relative/get/responses/200/content/application~1json/schema";
    assertEquals(
        ShapeMatrixGenerator.SELF_RELATIVE_REF,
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
  void theThreeTwoAuditShapesAreReadAsTheirConstructs() {
    JsonNode parsed = fixture(Version.V32).parsed();
    String body = "/post/requestBody/content/multipart~1mixed";
    assertEquals("array", parsed.at("/paths/~1audit~1tuple" + body + "/schema/type").asText());
    assertTrue(parsed.at("/paths/~1audit~1parts" + body + "/x-oas32-ordered").asBoolean());
    assertEquals(
        "#/components/schemas/AnchorModel",
        parsed.at("/paths/~1audit~1form/get/parameters/0/schema/$ref").asText());
    assertEquals(
        "x", parsed.at("/paths/~1audit~1example/get/parameters/0/examples/north/value/id").asText());
    assertEquals(
        "#/components/schemas/AnchorModel",
        parsed.at("/components/schemas/AuditSelfMapped/discriminator/mapping/anchor").asText());
    assertEquals(
        "AuditOther",
        parsed
            .at("/components/schemas/AuditHolder/properties/pet/x-oas32-defaultMapping")
            .asText());
    assertEquals(
        "auditPathAgainQuery",
        parsed.at("/paths/~1audit~1path-again QUERY/post/operationId").asText());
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
  void everyNameCoincidenceKindWritesBothOfItsCollidingPartsInBothDocuments() {
    assertEquals(10, ShapeMatrixGenerator.NAME_COINCIDENCES.size());
    for (Version version : Version.values()) {
      JsonNode written = fixture(version).written();
      Set<String> operationIds = new TreeSet<>();
      written
          .at("/paths")
          .forEach(
              item ->
                  item.forEach(
                      op -> {
                        if (op.has("operationId")) {
                          operationIds.add(op.get("operationId").asText());
                        }
                      }));
      ShapeMatrixGenerator.NAME_COINCIDENCES.forEach(
          (kind, parts) -> {
            assertFalse(parts.isEmpty(), kind);
            for (String part : parts) {
              boolean present =
                  !written.at("/components/schemas/" + part).isMissingNode()
                      || operationIds.contains(part)
                      || !written.at("/paths").path(part).isMissingNode();
              assertTrue(present, version + " " + kind + " has no part " + part);
            }
          });
    }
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
  void theFixedBlockWritesTheGapSevenAndNineteenShapesInBothDocuments() {
    for (Version version : Version.values()) {
      JsonNode written = fixture(version).written();
      assertEquals(
          "#/components/schemas/FixedRc7Union",
          written.at("/components/schemas/FixedRc7Parent/allOf/0/$ref").asText(),
          version + " FixedRc7Parent");
      assertEquals(
          "kind",
          written.at("/components/schemas/FixedRc7VariantA/discriminator/propertyName").asText(),
          version + " FixedRc7VariantA discriminator");
      assertEquals(
          "#/components/schemas/AnchorPrimitive",
          written.at("/components/schemas/FixedRc6Holder/properties/shortProperty/$ref").asText(),
          version + " FixedRc6Holder short property");
    }
  }

  @Test
  void theNestingDimensionIsWrittenInBothDocumentsAndLeavesTheRowsAlone() {
    for (Version version : Version.values()) {
      JsonNode written = fixture(version).written();
      for (Map.Entry<String, Object> entry : ShapeMatrixNesting.schemas().entrySet()) {
        assertTrue(
            written.at("/components/schemas/" + entry.getKey()).isObject(),
            version + " " + entry.getKey());
      }
      assertEquals(
          "#/components/schemas/NestRefOneOfArray",
          written.at("/components/schemas/NestRefAllOfOneOfArray/allOf/0/$ref").asText(),
          version + " NestRefAllOfOneOfArray");
      assertEquals(
          "array",
          written.at("/components/schemas/NestInlineAllOfOneOfArray/allOf/0/oneOf/0/type").asText(),
          version + " NestInlineAllOfOneOfArray");
    }
    assertEquals(1875, fixture(Version.V31).built().rows().size());
  }

  @Test
  void theRealSpecShapesAreWrittenInBothDocuments() {
    for (Version version : Version.values()) {
      JsonNode schemas = fixture(version).written().at("/components/schemas");
      assertEquals(
          2,
          schemas.at("/RealUnionInAllOf/allOf/0/oneOf").size(),
          version + " union inside an allOf");
      assertEquals(
          2,
          schemas.at("/RealUnionPropertyInAllOf/properties/item/allOf/0/oneOf").size(),
          version + " union property wrapped in allOf");
      assertEquals(
          "object",
          schemas.at("/RealInlineObjectInAllOf/allOf/1/type").asText(),
          version + " inline object in allOf");
      for (String property : List.of("metadata", "tags", "details", "state")) {
        assertTrue(
            schemas
                .at("/RealInlineWrappedProperties/allOf/1/properties/" + property + "/allOf/1")
                .has("description"),
            version + " wrapped " + property);
      }
      assertEquals(
          "object",
          schemas
              .at(
                  "/RealInlineArrayItemInAllOf/allOf/1/properties/registrants/items/allOf/0/type")
              .asText(),
          version + " inline array item in allOf");
      assertEquals(
          "object",
          schemas.at("/RealInlineArrayItemInAllOf/allOf/1/properties/entries/items/type").asText(),
          version + " inline array item object in allOf");
      assertEquals(
          "array", schemas.at("/RealArrayInAllOf/allOf/0/type").asText(), version + " array");
      assertEquals(
          "type",
          schemas.at("/RealRestriction/discriminator/propertyName").asText(),
          version + " discriminator without a mapping on a parent");
      assertEquals(
          "#/components/schemas/RealRestriction",
          schemas.at("/RealWeeklyRestriction/allOf/0/$ref").asText(),
          version + " child of a discriminated parent");
      assertEquals(
          "#/components/schemas/RealJobAction",
          schemas.at("/RealAnyAction/discriminator/mapping/process_automation").asText(),
          version + " mapping to an allOf child");
      assertEquals(
          "kind",
          schemas.at("/RealDiscriminatedChild/discriminator/propertyName").asText(),
          version + " discriminator on a child of a union");
      assertEquals(
          "#/components/schemas/RealDiscriminatedChild",
          schemas.at("/RealUnionOfDiscriminatedChild/oneOf/0/$ref").asText(),
          version + " union of a discriminated child");
      assertEquals(
          "first",
          schemas.at("/RealRequiredInChild/allOf/1/required/0").asText(),
          version + " required in the child of allOf");
      assertEquals(
          "integer",
          schemas.at("/RealRequiredRedeclaredInChild/allOf/1/properties/first/type").asText(),
          version + " redeclared and required in the child of allOf");
      assertEquals(
          0, schemas.at("/RealEmptyBodyUnion/oneOf/0").size(), version + " empty member");
      assertEquals(
          "#/components/schemas/RealEmptyObject",
          schemas.at("/RealEmptyObjectMappedUnion/discriminator/mapping/empty").asText(),
          version + " mapping to an empty variant");
      assertEquals(
          "#/components/schemas/AnchorModel",
          schemas.at("/RealMappingOutsideOneOf/discriminator/mapping/outside").asText(),
          version + " mapping outside the union");
      assertEquals(
          "string", schemas.at("/RealStringWithProperties/type").asText(), version + " string");
      assertTrue(
          schemas.at("/RealStringWithProperties/properties/paypal").isObject(),
          version + " string with properties");
      JsonNode symbols = schemas.at("/RealSymbolEnum/enum");
      assertEquals(
          ShapeMatrixGenerator.SYMBOL_ENUM_VALUES.size(), symbols.size(), version + " symbols");
      for (int i = 0; i < symbols.size(); i++) {
        assertEquals(
            ShapeMatrixGenerator.SYMBOL_ENUM_VALUES.get(i),
            symbols.get(i).asText(),
            version + " " + i);
      }
      assertTrue(
          schemas.at("/RealSymbolEnumHolder/properties").has("$template"),
          version + " property named with a leading $");
      assertEquals(
          "anyOf",
          schemas.at("/RealAnyOfInOneOf/oneOf/0").fieldNames().next(),
          version + " anyOf in oneOf");
      for (String slot : List.of("array/items", "map/additionalProperties")) {
        JsonNode members =
            schemas.at("/RealNullableUnionHolder/properties/" + slot + "/oneOf");
        assertEquals(
            "null", members.get(2).get("type").asText(), version + " nullable union " + slot);
      }
      assertEquals(
          "#/components/schemas/RealRestriction/properties/type",
          schemas.at("/RealRefInsideComponent/properties/type/$ref").asText(),
          version + " reference inside a component");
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

  @Test
  void theGapShapesAreWrittenInBothDocuments() {
    for (Version version : Version.values()) {
      JsonNode w = fixture(version).written();
      String schemas = "/components/schemas/";
      String anchorFree = "#/components/schemas/AnchorFreeObject";
      assertEquals(
          anchorFree,
          w.at(schemas + "GapAAnyOfFreeOrArray/anyOf/1/items/$ref").asText(),
          version + " gap A anyOf of a free-form reference and its array");
      assertEquals(
          "binary",
          w.at(schemas + "GapABinaryOrBinaryArray/oneOf/1/items/format").asText(),
          version + " gap A binary beside its array");
      assertEquals(
          "#/components/schemas/AnchorEnum-2",
          w.at(schemas + "GapAEnumArrayOrBoolean/oneOf/0/items/$ref").asText(),
          version + " gap A array of a suffixed enum beside a boolean enum");
      assertEquals(
          "kind",
          w.at(schemas + "GapBDiscriminatedAllOfParent/allOf/1/discriminator/propertyName")
              .asText(),
          version + " gap B discriminated variants under an allOf parent");
      assertEquals(
          "#/components/schemas/AnchorDiscriminated-2",
          w.at(schemas + "GapBAllOfSuffixedUnion/allOf/0/$ref").asText(),
          version + " gap B allOf of one reference to a suffixed union");
      assertEquals(
          "#/components/schemas/AnchorFormatted",
          w.at(schemas + "GapBFormattedAliasInContainers/properties/map/additionalProperties/$ref")
              .asText(),
          version + " gap B formatted alias as a map value beside its direct use");
      assertEquals(
          1,
          w.at(schemas + "GapCIntegerEnum/enum/0").asInt(),
          version + " gap C integer enum component");
      assertEquals(
          "2.5",
          w.at(schemas + "GapCNumberEnum/enum/1").asText(),
          version + " gap C number enum component");
      assertTrue(
          w.at(schemas + "GapCNullableEnumWithNull/enum/2").isNull(),
          version + " gap C string enum that holds null");
      assertEquals(
          "#/components/schemas/GapCIntegerEnum",
          w.at(schemas + "GapCNullableIntegerEnumRef/properties/level/anyOf/0/$ref").asText(),
          version + " gap C nullable integer enum reference");
      assertEquals(
          "null",
          w.at(schemas + "GapDNullBranch/oneOf/1/type").asText(),
          version + " gap D oneOf with a null branch");
      assertEquals(
          1,
          w.at(schemas + "GapDSingleBranchProperty/properties/only/oneOf").size(),
          version + " gap D single-branch oneOf as a property");
      assertEquals(
          1,
          w.at(schemas + "GapDSingleBranchItems/items/oneOf").size(),
          version + " gap D single-branch oneOf as an array item");
      assertEquals(
          1,
          w.at(schemas + "GapDSingleBranchMap/additionalProperties/anyOf").size(),
          version + " gap D single-branch anyOf as a map value");
      assertEquals(
          "string",
          w.at(schemas + "GapEArrayOfArrayOfMap/items/items/additionalProperties/type").asText(),
          version + " gap E array of array of map");
      assertEquals(
          "#/components/schemas/AnchorModel",
          w.at(schemas + "GapEMapOfArrayOfRef/additionalProperties/items/$ref").asText(),
          version + " gap E map of array of reference");
      assertEquals(
          "integer",
          w.at(schemas + "GapEMapOfMapOfArray/additionalProperties/additionalProperties/items/type")
              .asText(),
          version + " gap E map of map of array");
      assertEquals(
          "#/components/schemas/GapFSelfUnion",
          w.at(schemas + "GapFSelfUnion/oneOf/0/$ref").asText(),
          version + " gap F union that names itself");
      assertEquals(
          "#/components/schemas/GapFArrayOfSelfUnion",
          w.at(schemas + "GapFArrayOfSelfUnion/oneOf/1/items/$ref").asText(),
          version + " gap F array of the union inside it");
      assertEquals(
          "#/components/schemas/GapFMapOfSelfUnion",
          w.at(schemas + "GapFMapOfSelfUnion/oneOf/1/additionalProperties/$ref").asText(),
          version + " gap F map of the union inside it");
      JsonNode tagsDefault = w.at(schemas + "GapGContainerDefaults/properties/tags/default");
      assertTrue(
          tagsDefault.isArray() && tagsDefault.isEmpty(),
          version + " gap G empty array default on a container property");
      assertEquals(
          "#/components/schemas/" + ShapeMatrixGenerator.LONG_NAME_OVER_255,
          w.at(schemas + "GapGLongNameHolder/properties/long/$ref").asText(),
          version + " gap G name over 255 characters");
      assertEquals(
          "#/components/schemas/gap-case-widget",
          w.at(schemas + "GapGCaseHolder/properties/hyphen/$ref").asText(),
          version + " gap G components that collide once case is converted");
      assertEquals(
          "Shared Inline Title",
          w.at(schemas + "GapGDuplicateTitles/properties/second/title").asText(),
          version + " gap G duplicate inline title");
    }
  }

  @Test
  void theJsonSchemaShapesAreWrittenAndReadInBothDocuments() {
    for (Version version : Version.values()) {
      JsonNode w = fixture(version).written();
      JsonNode parsed = fixture(version).parsed();
      String schemas = "/components/schemas/";
      assertEquals(
          "#/components/schemas/AnchorModel",
          w.at(schemas + "JsRefSiblings/$ref").asText(),
          version + " keywords beside a reference");
      assertTrue(w.at(schemas + "JsRefSiblings/properties").has("bark"), version + " siblings");
      assertEquals(
          "integer",
          w.at(schemas + "JsUnevaluatedTyped/unevaluatedProperties/type").asText(),
          version + " typed unevaluated properties");
      assertTrue(
          w.at(schemas + "JsUnevaluatedPatterns/unevaluatedProperties").isBoolean(),
          version + " closed unevaluated properties");
      assertTrue(w.at(schemas + "JsAnything").isBoolean(), version + " boolean schema");
      assertTrue(parsed.at(schemas + "JsAnything").isObject(), version + " boolean schema read");
      assertFalse(
          w.at("/paths/~1json-schema~1shapes/delete").has("responses"),
          version + " operation without responses");
      assertTrue(
          w.at("/paths/~1json-schema~1binary/post/requestBody/content/application~1octet-stream")
              .isEmpty(),
          version + " binary body without a schema");
    }
  }

  @Test
  void theThreeTwoPathItemNamesItsSchemeByUriAndUsesAResponseWithoutADescription() {
    Fixture fixture = fixture(Version.V32);
    assertTrue(
        fixture
            .written()
            .at("/components/pathItems/MatrixPathItems/get/security/0")
            .has("#/components/securitySchemes/matrixLogin"));
    assertTrue(
        fixture
            .parsed()
            .at("/components/pathItems/MatrixPathItems/get/security/0")
            .has("matrixLogin"));
    assertEquals(
        ShapeMatrixGenerator.DONE_SUMMARY,
        fixture.written().at("/components/responses/MatrixDone/summary").asText());
    assertFalse(fixture.written().at("/components/responses/MatrixDone").has("description"));
  }

  @Test
  void aConstRowWithoutItsConstFailsThePlacementCheck() {
    assertRejectsMutation(Feature.CONST, node -> node.remove("const"));
  }

  @Test
  void aStringRowWithAFormatFailsThePlacementCheck() {
    assertRejectsMutation(Feature.STRING, node -> node.put("format", "date"));
  }

  private static void assertParsesCleanly(Version version) {
    Fixture fixture = fixture(version);
    SwaggerParseResult result = fixture.result();
    assertTrue(result.getMessages().isEmpty(), "parser messages: " + result.getMessages());
    JsonNode warnings = fixture.parsed().path(OpenApi32ParserExtension.LOADER_WARNINGS);
    assertTrue(warnings.isMissingNode(), version + " dropped constructs: " + warnings);
    OpenAPI openAPI = result.getOpenAPI();
    assertEquals("Shape Matrix API", openAPI.getInfo().getTitle());
    assertTrue(openAPI.getComponents().getSchemas().containsKey("AnchorModel"));
  }

  /**
   * Checks one placement against the parsed document and returns the covering-array values the
   * document shows for it. The values are read back from the row marker, the modifiers from the
   * parsed feature, and each read value is checked against the document where it is written.
   */
  private static int[] assertPlacement(
      Version version, Placement placement, Fixture fixture, List<Slot> slots) {
    int[] values = decodeValues(placement, fixture, slots);
    Row row = ShapeMatrixDimensions.rowOf(placement.row().index(), values, slots);
    String label = "row " + row.index() + " (" + row + ") in " + version;
    String[] parsedAt = parsedPointers(placement);
    assertFalse(
        fixture.written().at(placement.rootPointer()).isMissingNode(), label + " has no root");
    assertFalse(
        fixture.written().at(placement.featurePointer()).isMissingNode(),
        label + " has no feature");
    JsonNode parsedRoot = fixture.parsed().at(parsedAt[0]);
    JsonNode parsedFeature = fixture.parsed().at(parsedAt[1]);
    assertFalse(parsedRoot.isMissingNode(), label + " is missing from the parsed model");
    assertFalse(
        parsedFeature.isMissingNode(), label + " feature is missing from the parsed model");
    assertNameInModel(row, placement, fixture, parsedRoot, label);
    assertSlotShape(row, placement, parsedRoot, label);
    Set<String> rootFacts = ShapeMatrixGenerator.facts(parsedRoot);
    assertTrue(
        rootFacts.containsAll(row.slot().rootFacts()),
        () -> label + " root facts " + rootFacts);
    assertFeatureFacts(version, row, parsedFeature, label);
    assertWireForm(version, row, parsedRoot, label);
    return values;
  }

  /**
   * The covering-array values of a placement, as the parsed document shows them. The feature, the
   * slot and the name style come from the row marker at the end of the feature's description; the
   * four modifiers come from the parsed feature. The marker is found where the feature is, so a
   * document that loses it, or moves it, fails here.
   */
  @SuppressWarnings("EnumOrdinal") // the marker and the value array are both indexed by ordinal
  private static int[] decodeValues(Placement placement, Fixture fixture, List<Slot> slots) {
    String label = "row " + placement.row().index();
    JsonNode parsedFeature = fixture.parsed().at(parsedPointers(placement)[1]);
    boolean nullable = parsedFeature.has("anyOf") && !parsedFeature.has("description");
    JsonNode described = nullable ? parsedFeature.at("/anyOf/0") : parsedFeature;
    String description = described.path("description").asText();
    int[] marker = ShapeMatrixGenerator.readMarker(description);
    assertNotNull(marker, label + " has no row marker in its description: " + description);
    assertEquals(placement.row().index(), marker[0], label + " marker names another row");
    assertTrue(marker[1] < Feature.values().length, label + " marker names no feature");
    assertTrue(
        marker[3] < ShapeMatrixDimensions.NameStyle.values().length,
        label + " marker names no name style");
    int slot = slots.indexOf(Slot.values()[marker[2]]);
    assertTrue(slot >= 0, label + " marker names a slot this version does not have");
    String plain = ShapeMatrixGenerator.withoutMarker(description);
    boolean escaped = ShapeMatrixDimensions.DOC.equals(plain);
    assertTrue(
        escaped || ShapeMatrixGenerator.PLAIN_DOC.equals(plain),
        label + " has a description that is neither text: " + plain);
    int[] values = new int[7];
    values[ShapeMatrixDimensions.FEATURE] = marker[1];
    values[ShapeMatrixDimensions.SLOT] = slot;
    values[ShapeMatrixDimensions.NAME] = marker[3];
    values[ShapeMatrixDimensions.NULLABLE] = nullable ? 1 : 0;
    values[ShapeMatrixDimensions.DEFAULTED] = described.has("default") ? 1 : 0;
    values[ShapeMatrixDimensions.DEPRECATED] =
        described.path("deprecated").asBoolean(false) ? 1 : 0;
    values[ShapeMatrixDimensions.ESCAPED] = escaped ? 1 : 0;
    return values;
  }

  /**
   * Checks the name of a placement against the style the marker names. The document must carry the
   * styled name, or that name made unique the way the generator makes names unique. A component
   * key, a property key, a parameter name and an operationId are each read from the place the
   * parser puts them.
   */
  private static void assertNameInModel(
      Row row, Placement placement, Fixture fixture, JsonNode parsedRoot, String label) {
    String name = placement.name();
    String styled = ShapeMatrixGenerator.styledName(RESERVED, row.name(), row.index());
    assertTrue(
        name.equals(styled) || name.startsWith(styled + "_r"),
        () -> label + " is named " + name + ", which is not its style " + styled);
    switch (row.slot()) {
      case PROPERTY_REQUIRED, PROPERTY_OPTIONAL, PROPERTY_READ_ONLY, PROPERTY_WRITE_ONLY ->
          assertTrue(parsedRoot.at("/properties").has(name), label + " has no property " + name);
      case QUERY_REQUIRED,
          QUERY_OPTIONAL,
          PATH_PARAMETER,
          HEADER_PARAMETER,
          COOKIE_PARAMETER,
          QUERYSTRING_PARAMETER ->
          assertEquals(name, parsedRoot.at("/parameters/0/name").asText(), label + " parameter");
      case REQUEST_BODY_JSON,
          REQUEST_BODY_FORM,
          REQUEST_BODY_MULTIPART,
          RESPONSE_BODY,
          WEBHOOK_PAYLOAD,
          STREAMED_ITEM,
          QUERY_METHOD,
          ADDITIONAL_OPERATION ->
          assertEquals(name, parsedRoot.at("/operationId").asText(), label + " operationId");
      default ->
          assertTrue(
              fixture.parsed().at("/components/schemas").has(name),
              label + " has no component " + name);
    }
  }

  /**
   * Checks that the parsed feature sits where the marker's slot puts it. Each slot has its own
   * shape: an item of an array, a value of a map, a member of a union or an allOf, a parameter, a
   * media type under a body or a response, a webhook, a streamed item, a query method or an
   * additional operation. A row whose marker names one slot but whose feature sits in another
   * fails.
   */
  private static void assertSlotShape(
      Row row, Placement placement, JsonNode parsedRoot, String label) {
    String root = parsedPointers(placement)[0];
    String feature = parsedPointers(placement)[1];
    String name = placement.name();
    switch (row.slot()) {
      case COMPONENT_ROOT -> assertEquals(root, feature, label + " is not its own component");
      case PROPERTY_REQUIRED -> {
        assertTrue(requiredNames(parsedRoot).contains(name), label + " is not required");
        assertEquals(root + ShapeMatrixGenerator.pointer("properties", name), feature, label);
      }
      case PROPERTY_OPTIONAL -> {
        assertFalse(requiredNames(parsedRoot).contains(name), label + " is required");
        assertEquals(root + ShapeMatrixGenerator.pointer("properties", name), feature, label);
      }
      case PROPERTY_READ_ONLY, PROPERTY_WRITE_ONLY ->
          assertEquals(root + ShapeMatrixGenerator.pointer("properties", name), feature, label);
      case ARRAY_ITEM -> {
        assertEquals("array", parsedRoot.path("type").asText(), label);
        assertEquals(root + "/items", feature, label);
      }
      case NESTED_ARRAY_ITEM -> {
        assertEquals("array", parsedRoot.at("/items/type").asText(), label);
        assertEquals(root + "/items/items", feature, label);
      }
      case MAP_VALUE -> {
        assertEquals("object", parsedRoot.path("type").asText(), label);
        assertEquals(root + "/additionalProperties", feature, label);
      }
      case NESTED_MAP_VALUE -> {
        assertEquals("object", parsedRoot.at("/additionalProperties/type").asText(), label);
        assertEquals(root + "/additionalProperties/additionalProperties", feature, label);
      }
      case ONE_OF_INLINE -> {
        assertTrue(parsedRoot.path("oneOf").isArray(), label);
        assertEquals(root + "/oneOf/0", feature, label);
      }
      case ONE_OF_REFERENCED -> {
        assertEquals(
            ShapeMatrixDimensions.SCHEMA_REF + name,
            parsedRoot.at("/oneOf/0/$ref").asText(),
            label);
        assertEquals(ShapeMatrixGenerator.pointer("components", "schemas", name), feature, label);
      }
      case ANY_OF_INLINE -> {
        assertTrue(parsedRoot.path("anyOf").isArray(), label);
        assertEquals(root + "/anyOf/0", feature, label);
      }
      case ANY_OF_REFERENCED -> {
        assertEquals(
            ShapeMatrixDimensions.SCHEMA_REF + name,
            parsedRoot.at("/anyOf/0/$ref").asText(),
            label);
        assertEquals(ShapeMatrixGenerator.pointer("components", "schemas", name), feature, label);
      }
      case ALL_OF_INLINE -> {
        assertTrue(parsedRoot.path("allOf").isArray(), label);
        assertEquals(root + "/allOf/0", feature, label);
      }
      case ALL_OF_REFERENCED -> {
        assertEquals(
            ShapeMatrixDimensions.SCHEMA_REF + name,
            parsedRoot.at("/allOf/0/$ref").asText(),
            label);
        assertEquals(ShapeMatrixGenerator.pointer("components", "schemas", name), feature, label);
      }
      case DISCRIMINATOR_CHILD -> {
        assertEquals(
            ShapeMatrixDimensions.SCHEMA_REF + "AnchorCatA",
            parsedRoot.at("/allOf/0/$ref").asText(),
            label);
        assertEquals(root + "/allOf/1", feature, label);
      }
      case QUERY_REQUIRED -> {
        assertParameter(parsedRoot, "query", true, label);
        assertEquals(root + "/parameters/0/schema", feature, label);
      }
      case QUERY_OPTIONAL -> {
        assertParameter(parsedRoot, "query", false, label);
        assertEquals(root + "/parameters/0/schema", feature, label);
      }
      case PATH_PARAMETER -> {
        assertParameter(parsedRoot, "path", true, label);
        assertEquals(root + "/parameters/0/schema", feature, label);
      }
      case HEADER_PARAMETER -> {
        assertParameter(parsedRoot, "header", false, label);
        assertEquals(root + "/parameters/0/schema", feature, label);
      }
      case COOKIE_PARAMETER -> {
        assertParameter(parsedRoot, "cookie", false, label);
        assertEquals(root + "/parameters/0/schema", feature, label);
      }
      case QUERYSTRING_PARAMETER -> assertEquals(root + "/parameters/0/schema", feature, label);
      case REQUEST_BODY_JSON ->
          assertBodySchema(parsedRoot, "application/json", root, feature, label);
      case REQUEST_BODY_FORM ->
          assertBodySchema(parsedRoot, "application/x-www-form-urlencoded", root, feature, label);
      case REQUEST_BODY_MULTIPART ->
          assertBodySchema(parsedRoot, "multipart/form-data", root, feature, label);
      case RESPONSE_BODY -> {
        assertTrue(parsedRoot.at("/responses/200/content").has("application/json"), label);
        assertEquals(
            root + ShapeMatrixGenerator.pointer(
                "responses", "200", "content", "application/json", "schema"),
            feature,
            label);
      }
      case WEBHOOK_PAYLOAD -> {
        assertTrue(root.startsWith("/webhooks/"), label);
        assertBodySchema(parsedRoot, "application/json", root, feature, label);
      }
      case STREAMED_ITEM ->
          assertEquals(
              root
                  + ShapeMatrixGenerator.pointer(
                      "responses", "200", "content", "text/event-stream", "schema"),
              feature,
              label);
      case QUERY_METHOD -> {
        assertTrue(root.endsWith(" QUERY/post"), label);
        assertBodySchema(parsedRoot, "application/json", root, feature, label);
      }
      case ADDITIONAL_OPERATION -> {
        assertTrue(root.endsWith(" REPORT/post"), label);
        assertEquals(
            root + ShapeMatrixGenerator.pointer(
                "responses", "200", "content", "application/json", "schema"),
            feature,
            label);
      }
      default -> throw new AssertionError(label + " has no shape check for " + row.slot());
    }
  }

  private static void assertBodySchema(
      JsonNode parsedRoot, String mediaType, String root, String feature, String label) {
    assertTrue(
        parsedRoot.at("/requestBody/content").has(mediaType), label + " has no " + mediaType);
    assertEquals(
        root + ShapeMatrixGenerator.pointer("requestBody", "content", mediaType, "schema"),
        feature,
        label);
  }

  /**
   * Checks the facts of the parsed feature. Each fact the row's feature and modifiers expect must
   * be in the feature. A fact that starts with {@code !} must be absent from the described schema,
   * the feature itself or the schema inside its nullable wrapper.
   */
  private static void assertFeatureFacts(
      Version version, Row row, JsonNode parsedFeature, String label) {
    JsonNode described = row.nullable() ? parsedFeature.at("/anyOf/0") : parsedFeature;
    Set<String> facts = ShapeMatrixGenerator.facts(parsedFeature);
    Set<String> describedFacts = ShapeMatrixGenerator.facts(described);
    for (String expected : row.expectedFacts(version == Version.V32)) {
      if (expected.startsWith("!")) {
        String key = expected.substring(1);
        assertFalse(
            hasFact(describedFacts, key),
            () -> label + " has " + key + " but must not: " + describedFacts);
      } else {
        assertTrue(
            facts.contains(expected), () -> label + " expected " + expected + " but has " + facts);
      }
    }
  }

  /** True when a fact is the key itself or the key with a value after a colon. */
  private static boolean hasFact(Set<String> facts, String key) {
    for (String fact : facts) {
      if (fact.equals(key) || fact.startsWith(key + ":")) {
        return true;
      }
    }
    return false;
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
      case ADDITIONAL_OPERATION -> assertTrue(root.contains("/additionalOperations/REPORT"), root);
      case QUERYSTRING_PARAMETER ->
          assertEquals("querystring", written.at(root + "/parameters/0/in").asText(), root);
      case COOKIE_PARAMETER ->
          assertEquals("cookie", written.at(root + "/parameters/0/style").asText(), root);
      case STREAMED_ITEM -> assertTrue(placement.featurePointer().endsWith("/itemSchema"), root);
      default -> {
        // Every other slot is a 3.1 construct; the placement checks cover it.
      }
    }
  }

  /**
   * Writes a mutated copy of the parsed model, with the mutation applied to the feature of the
   * first non-nullable row that holds the feature, and expects the placement check to fail. The
   * check must bite, or the facts it reads prove nothing.
   */
  private static void assertRejectsMutation(Feature feature, Consumer<ObjectNode> mutation) {
    Fixture fixture = fixture(Version.V31);
    Placement placement =
        fixture.built().placements().stream()
            .filter(p -> p.row().feature() == feature && !p.row().nullable())
            .findFirst()
            .orElseThrow(() -> new AssertionError("no row holds " + feature));
    JsonNode copy = fixture.parsed().deepCopy();
    mutation.accept((ObjectNode) copy.at(parsedPointers(placement)[1]));
    Fixture mutated = new Fixture(fixture.built(), fixture.written(), copy, fixture.result());
    assertThrows(
        AssertionError.class,
        () -> assertPlacement(Version.V31, placement, mutated, fixture.built().slots()));
  }

  /** Every internal $ref, and every discriminator mapping value, of a written document. */
  private static void collectReferences(JsonNode node, List<String> references) {
    JsonNode reference = node.get("$ref");
    if (reference != null && reference.isTextual() && reference.asText().startsWith("#/")) {
      references.add(reference.asText());
    }
    JsonNode discriminator = node.get("discriminator");
    if (discriminator != null && discriminator.get("mapping") != null) {
      // A mapping value is a reference, also to the document's own URI, or the name of a component.
      discriminator.get("mapping").forEach(target -> {
        int hash = target.asText().indexOf('#');
        references.add(hash < 0 ? "#/components/schemas/" + target.asText() : target.asText().substring(hash));
      });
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

  private static List<String> reservedIdentifiers() {
    try {
      return ShapeMatrixGenerator.reservedIdentifiers();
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
