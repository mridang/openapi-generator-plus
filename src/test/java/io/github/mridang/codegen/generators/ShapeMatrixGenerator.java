package io.github.mridang.codegen.generators;

import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.DOC;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.SCHEMA_REF;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.list;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.obj;
import static io.github.mridang.codegen.generators.ShapeMatrixDimensions.ref;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.NameStyle;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Row;
import io.github.mridang.codegen.generators.ShapeMatrixDimensions.Slot;
import io.swagger.v3.core.util.Json;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.annotation.Nullable;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes the shape-matrix OpenAPI documents that etc/benchmarks/run.sh matrix and matrix32 generate
 * from. Run once: {@code ShapeMatrixGenerator <3.1|3.2> <output-file>}.
 *
 * <p>Each row's feature ends with a row marker in its description (see {@link #marker}): the row
 * index and the ordinals of its feature, slot and name style. The test reads the marker back from
 * the parsed document, so the rows it checks are the rows the document carries.
 *
 * <p>The rows come from {@link ShapeMatrixDimensions}, combined by the pairwise builder {@link
 * CoveringArray}, so every required pair of two dimension values appears in one row, and the same
 * build always gives the same document. Each row is one feature in one slot. A 3.1 document
 * carries the rows of the 26 slots that exist in 3.1; a 3.2 document carries the 30 slots, so it
 * also exercises the 3.2 constructs the parser extension supports: {@code $self}, {@code in:
 * querystring} (in a parameter, and in a parameter that components holds), {@code style: cookie},
 * {@code itemSchema}, the query method and an additional operation (also on a referenced path
 * item), {@code components.mediaTypes}, {@code components.pathItems}, {@code components.parameters}
 * references, a $ref to the document's own absolute $self URL, tag kind and parent, server name,
 * a response summary, and example {@code dataValue} and {@code serializedValue}.
 *
 * <p>Besides the rows, both documents carry anchor components that the features reference, and a
 * fixed block: the exact trigger shapes of the benchmark root causes and the multi-feature shapes
 * of the gap list (a union of a free-form reference and an array of it, a binary branch beside a
 * suffixed reference, a title sibling in a union with and without a discriminator, a single-branch
 * union, a union default, a union titled like its inline branch, a chain of allOf, a long component
 * name, a dotted key, a named scalar alias used directly, in items, in a set and as a map value,
 * and a form body with a required and optional fields). It also carries every reserved word of the
 * twelve languages as a property name, and the doc text that breaks escaping.
 */
public final class ShapeMatrixGenerator {

  /** The server URL both documents name. */
  static final String SERVER = "https://matrix.example.com";

  /** The document identity of the 3.2 document, read by the parser as {@code $self}. */
  static final String SELF = "https://matrix.example.com/openapi/matrix32.json";

  /** The description of a plain row. */
  static final String PLAIN_DOC = "Plain description.";

  /** The summary of the 200 response of the 3.2 example operation, which the parser drops. */
  static final String EXAMPLE_SUMMARY = "Example response summary";

  /** The summary of the reusable response of the 3.2 document, which has no description. */
  static final String DONE_SUMMARY = "Done response summary";

  /** The title that a TITLE_CLASH row gives its schema, the same as its inline branch's title. */
  static final String TRACING_TITLE = "Tracing Configuration";

  /** The component name of the long-name fixtures; 154 characters. */
  static final String LONG_NAME = "LongSegment".repeat(14);

  /** The component name of the names-over-255 fixture; 264 characters. */
  static final String LONG_NAME_OVER_255 = "LongSegment".repeat(24);

  /**
   * The dotted key of the fixed block; it repeats the segment "Shapes" and runs past 113 columns.
   */
  static final String DOTTED_NAME = "Shapes.Shapes." + "LongSegment".repeat(10);

  /** The media type of the 3.2 stream operation, a reference into components.mediaTypes. */
  static final String MEDIA_TYPE_REF = "#/components/mediaTypes/MatrixStream";

  /**
   * A relative reference that resolves against {@link #SELF} to the same document, so the 3.2
   * parser must make it local.
   */
  static final String SELF_RELATIVE_REF =
      SELF.substring(SELF.lastIndexOf('/') + 1) + "#/components/schemas/AnchorModel";

  /** The text that starts the row marker at the end of a feature's description. */
  static final String MARKER_START = " [matrix row ";

  private static final Pattern MARKER_BODY =
      Pattern.compile("^(\\d+) feature (\\d+) slot (\\d+) name (\\d+)\\]$");

  private static final String[] RESERVED_WORD_FILES = {
    "csharp-ca1716.txt",
    "csharp.txt",
    "dart.txt",
    "elixir.txt",
    "go.txt",
    "java.txt",
    "kotlin.txt",
    "node.txt",
    "php.txt",
    "python.txt",
    "ruby.txt",
    "rust.txt",
    "swift.txt"
  };

  private static final String[] BUILT_IN_TYPE_NAMES = {
    "String", "Integer", "Long", "Float", "Double", "Boolean", "Object", "Any", "Date", "DateTime",
    "Byte", "Binary", "Array", "List", "Map", "Dictionary", "Set", "Optional", "Result", "Void",
    "None", "Nil", "Enum", "Struct", "Class", "Interface", "Type", "Function", "Decimal",
    "BigInteger", "Int", "Char", "Uuid", "Tuple", "Pointer", "Unit", "Never", "Error", "Exception"
  };

  private static final String[] SDK_OWN_TYPE_NAMES = {
    "Options", "Configuration", "ApiClient", "ApiException", "ApiResponse", "Client", "Transport",
    "Serializer", "Request", "Response", "Page", "Cursor", "Retry", "Timeout", "Auth", "Token",
    "Credentials", "Redirect", "Proxy", "Model", "Problem", "Base", "Builder"
  };

  private static final String[] CASE_VARIANT_NAMES = {
    "Widget", "widget", "WIDGET", "wIdGeT", "Status", "status", "STATUS"
  };

  private static final String[] INLINE_LIKE_NAMES = {
    "InlineObject",
    "inline_object",
    "InlineResponse200",
    "inline_response_200",
    "RequestBody",
    "request_body",
    "ListStringsResponse",
    "list_strings_response"
  };

  private static final String[] CASE_FIELD_NAMES = {
    "name", "Name", "NAME", "nAmE", "_name", "name_", "__proto__", "constructor", "prototype",
    "then", "toJSON", "1st", "a-b"
  };

  private static final int FIELDS_PER_OBJECT = 100;

  private static final String ROW_PATH = "/rows/r";

  private ShapeMatrixGenerator() {}

  /** The OpenAPI version a document is written as. */
  enum Version {
    V31("3.1.0", false),
    V32("3.2.0", true);

    private final String openapi;
    private final boolean document32;

    Version(String openapi, boolean document32) {
      this.openapi = openapi;
      this.document32 = document32;
    }

    /** The version named by the command line: {@code 3.1} or {@code 3.2}. */
    static Version parse(String label) {
      if ("3.1".equals(label)) {
        return V31;
      }
      if ("3.2".equals(label)) {
        return V32;
      }
      throw new IllegalArgumentException("the version must be 3.1 or 3.2: " + label);
    }
  }

  /**
   * Where a row landed: JSON pointers into the written document, and the names the row carries.
   * The root is the component, path item operation or webhook operation the row lives in; the
   * feature is the schema the row's feature occupies (the root itself for a component root).
   *
   * <p>The styled name is the base the row's name style gives, before the name is made unique. The
   * name is what the document carries for the row: the component key of a component, the property
   * key of a property, the parameter name of a parameter, and the operationId of an operation or a
   * webhook. A test reads the name from the parsed model, so a document that drops the style fails.
   */
  static final class Placement {

    private final Row row;
    private final String rootPointer;
    private final String featurePointer;
    private final String styled;
    private final String name;

    Placement(Row row, String rootPointer, String featurePointer, String styled, String name) {
      this.row = row;
      this.rootPointer = rootPointer;
      this.featurePointer = featurePointer;
      this.styled = styled;
      this.name = name;
    }

    /** The row that was placed. */
    Row row() {
      return row;
    }

    /** The pointer of the root the row lives in, in the written document. */
    String rootPointer() {
      return rootPointer;
    }

    /** The pointer of the feature schema, in the written document. */
    String featurePointer() {
      return featurePointer;
    }

    /** The base name the row's name style gives. */
    String styled() {
      return styled;
    }

    /** The name the document carries for the row, made unique where it had to be. */
    String name() {
      return name;
    }
  }

  /**
   * A built document with its rows, the slots they use, where each row landed and the pair counts
   * of the covering array: the required pairs and the refused ones.
   */
  static final class Built {

    private final Map<String, Object> document;
    private final List<int[]> rows;
    private final List<Slot> slots;
    private final List<Placement> placements;
    private final long requiredPairs;
    private final long forbiddenPairs;

    Built(
        Map<String, Object> document,
        List<int[]> rows,
        List<Slot> slots,
        List<Placement> placements,
        long requiredPairs,
        long forbiddenPairs) {
      this.document = document;
      this.rows = rows;
      this.slots = slots;
      this.placements = placements;
      this.requiredPairs = requiredPairs;
      this.forbiddenPairs = forbiddenPairs;
    }

    /** The OpenAPI document as a map, in a fixed key order. */
    Map<String, Object> document() {
      return document;
    }

    /** The covering-array rows, each as its catalogue values. */
    List<int[]> rows() {
      return rows;
    }

    /** The slots of the document, in the order the covering array indexes them. */
    List<Slot> slots() {
      return slots;
    }

    /** Where each row landed, in row order. */
    List<Placement> placements() {
      return placements;
    }

    /** The number of required pairs of the covering array. */
    long requiredPairs() {
      return requiredPairs;
    }

    /** The number of pairs refused by the constraint. */
    long forbiddenPairs() {
      return forbiddenPairs;
    }
  }

  /** The mutable state a build writes into. */
  private static final class Emitter {
    final Map<String, Object> schemas = new LinkedHashMap<>();
    final Map<String, Object> pathItems = new LinkedHashMap<>();
    final Map<String, Object> parameters = new LinkedHashMap<>();
    final Map<String, Map<String, Object>> paths = new LinkedHashMap<>();
    final Map<String, Map<String, Object>> webhooks = new LinkedHashMap<>();
    final Set<String> used = new HashSet<>();
    final List<String> reserved;
    final boolean document32;
    final List<Placement> placements = new ArrayList<>();

    Emitter(List<String> reserved, boolean document32) {
      this.reserved = reserved;
      this.document32 = document32;
    }
  }

  public static void main(String[] args) throws IOException {
    if (args.length != 2) {
      System.err.println("usage: ShapeMatrixGenerator <3.1|3.2> <output-file>");
      System.exit(2);
    }
    Version version = Version.parse(args[0]);
    Path out = Path.of(args[1]).toAbsolutePath();
    Path parent = out.getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Json.mapper()
        .writerWithDefaultPrettyPrinter()
        .writeValue(out.toFile(), build(version).document());
  }

  /**
   * The row marker that ends a feature's description: the row index, then the ordinals of its
   * feature, its slot and its name style. The parser keeps a description on every schema, a $ref
   * included, so the test reads the row back from the parsed document.
   */
  @SuppressWarnings("EnumOrdinal") // the marker encodes the ordinals the test decodes
  static String marker(Row row) {
    return MARKER_START
        + row.index()
        + " feature "
        + row.feature().ordinal()
        + " slot "
        + row.slot().ordinal()
        + " name "
        + row.name().ordinal()
        + "]";
  }

  /**
   * Reads the row marker at the end of a description: the row index, the feature ordinal, the slot
   * ordinal and the name ordinal, in that order. Returns null when the description has no marker.
   */
  @Nullable
  static int[] readMarker(String description) {
    int start = description.lastIndexOf(MARKER_START);
    if (start < 0) {
      return null;
    }
    Matcher matcher =
        MARKER_BODY.matcher(description.substring(start + MARKER_START.length()));
    if (!matcher.matches()) {
      return null;
    }
    return new int[] {
      Integer.parseInt(matcher.group(1)),
      Integer.parseInt(matcher.group(2)),
      Integer.parseInt(matcher.group(3)),
      Integer.parseInt(matcher.group(4))
    };
  }

  /** The description without its row marker: the plain text the row was written with. */
  static String withoutMarker(String description) {
    int start = description.lastIndexOf(MARKER_START);
    return start < 0 ? description : description.substring(0, start);
  }

  /**
   * The constraint of the matrix for a list of slots. See {@link ShapeMatrixDimensions#allowed}.
   */
  static CoveringArray.Constraint constraintFor(List<Slot> slots) {
    return (a, va, b, vb) -> ShapeMatrixDimensions.allowed(slots, a, va, b, vb);
  }

  /** The whole build for one version: the covering array, the anchors, the fixed block and rows. */
  static Built build(Version version) throws IOException {
    boolean document32 = version.document32;
    List<Slot> slots = ShapeMatrixDimensions.slots(document32);
    CoveringArray array =
        CoveringArray.build(ShapeMatrixDimensions.domains(slots), constraintFor(slots));
    Emitter em = new Emitter(reservedIdentifiers(), document32);
    anchors(em);
    fixedBlock(em);
    gapShapes(em);
    nestedShapes(em);
    realSpecShapes(em);
    nameCoincidences(em);
    jsonSchemaShapes(em);
    streamAndUnionShapes(em);
    if (document32) {
      referencedComponents(em);
      constructShapes(em);
    }
    for (int i = 0; i < array.rows().size(); i++) {
      Row row = ShapeMatrixDimensions.rowOf(i, array.rows().get(i), slots);
      em.placements.add(place(em, row));
    }
    reservedWordFields(em);
    Map<String, Object> caseFields = new LinkedHashMap<>();
    for (String field : CASE_FIELD_NAMES) {
      caseFields.put(field, obj("type", "string"));
    }
    em.schemas.put(
        "CaseFields", obj("type", "object", "description", DOC, "properties", caseFields));
    return new Built(
        document(version, em),
        array.rows(),
        slots,
        em.placements,
        array.requiredPairs(),
        array.forbiddenPairs());
  }

  /** The OpenAPI document as a map, in a fixed key order. */
  private static Map<String, Object> document(Version version, Emitter em) {
    Map<String, Object> doc = new LinkedHashMap<>();
    boolean document32 = version.document32;
    if (document32) {
      doc.put("$self", SELF);
    }
    doc.put("openapi", version.openapi);
    doc.put("info", obj("title", "Shape Matrix API", "version", "1.0.0", "description", DOC));
    doc.put(
        "servers",
        list(document32 ? obj("url", SERVER, "name", "primary") : obj("url", SERVER)));
    if (document32) {
      doc.put(
          "tags",
          list(
              obj("name", "shapes", "summary", "Shapes", "kind", "nav"),
              obj("name", "shapes-child", "parent", "shapes", "kind", "nav")));
      em.paths.put("/examples/values", examplesOperation());
      em.paths.put("/mediatypes/stream", mediaTypesOperation());
    }
    doc.put("paths", em.paths);
    if (!em.webhooks.isEmpty()) {
      doc.put("webhooks", em.webhooks);
    }
    Map<String, Object> components = obj("schemas", em.schemas);
    if (document32) {
      components.put("mediaTypes", obj("MatrixStream", obj("itemSchema", ref("AnchorModel")),
          "MatrixForm", obj("schema", ref("AnchorModel"))));
      components.put("pathItems", em.pathItems);
      components.put("parameters", em.parameters);
      components.put("responses", obj("MatrixDone", obj("summary", DONE_SUMMARY)));
      components.put(
          "securitySchemes",
          obj(
              "matrixLogin",
              obj(
                  "type",
                  "oauth2",
                  "deprecated",
                  true,
                  "oauth2MetadataUrl",
                  SERVER + "/.well-known/oauth-authorization-server",
                  "flows",
                  obj(
                      "deviceAuthorization",
                      obj(
                          "deviceAuthorizationUrl",
                          SERVER + "/device",
                          "tokenUrl",
                          SERVER + "/token",
                          "scopes",
                          obj())))));
    }
    doc.put("components", components);
    return doc;
  }

  /** The 3.2 operation that shows an example's dataValue and serializedValue. */
  private static Map<String, Object> examplesOperation() {
    Map<String, Object> examples =
        obj(
            "data",
            obj("dataValue", obj("id", "x")),
            "serialized",
            obj("serializedValue", "{\"id\":\"x\"}"));
    Map<String, Object> ok =
        obj(
            "summary",
            EXAMPLE_SUMMARY,
            "description",
            "ok",
            "content",
            obj("application/json", obj("schema", ref("AnchorModel"), "examples", examples)));
    return obj("get", obj("operationId", "examplesValues", "responses", obj("200", ok)));
  }

  /** The 3.2 operation that answers with a media type referenced from components.mediaTypes. */
  private static Map<String, Object> mediaTypesOperation() {
    Map<String, Object> ok =
        obj(
            "description",
            "ok",
            "content",
            obj("application/jsonl", obj("$ref", MEDIA_TYPE_REF)));
    return obj("get", obj("operationId", "mediaTypesStream", "responses", obj("200", ok)));
  }

  /** The anchor components the features reference. They are always present in both versions. */
  private static void anchors(Emitter em) {
    component(
        em,
        "AnchorModel",
        obj(
            "type",
            "object",
            "properties",
            obj("id", obj("type", "string"), "count", obj("type", "integer", "format", "int64"))));
    component(
        em,
        "AnchorModel-2",
        obj("type", "object", "properties", obj("label", obj("type", "string"))));
    component(em, "AnchorPrimitive", obj("type", "string", "maxLength", 10));
    component(em, "AnchorInteger", obj("type", "integer"));
    component(
        em,
        "AnchorFormatted",
        obj("type", "string", "format", "uuid", "pattern", "^[0-9a-f-]+$"));
    component(em, "AnchorBoolean", obj("type", "boolean", "enum", list(true)));
    component(em, "AnchorEnum", obj("type", "string", "enum", list("alpha", "beta")));
    component(em, "AnchorEnum-2", obj("type", "string", "enum", list("Open", "open", "OPEN")));
    component(em, "AnchorFreeObject", obj("type", "object", "additionalProperties", true));
    component(
        em,
        "AnchorCatA",
        obj(
            "type",
            "object",
            "required",
            list("kind"),
            "properties",
            obj(
                "kind", obj("type", "string", "enum", list("a")),
                "a", obj("type", "string"))));
    component(
        em,
        "AnchorCatB",
        obj(
            "type",
            "object",
            "required",
            list("kind"),
            "properties",
            obj(
                "kind", obj("type", "string", "enum", list("b")),
                "b", obj("type", "integer", "format", "int64"))));
    component(
        em,
        "AnchorDiscriminated",
        obj(
            "oneOf",
            list(ref("AnchorCatA"), ref("AnchorCatB")),
            "discriminator",
            obj(
                "propertyName",
                "kind",
                "mapping",
                obj("a", SCHEMA_REF + "AnchorCatA", "b", SCHEMA_REF + "AnchorCatB"))));
    component(
        em,
        "AnchorPlainOneOf",
        obj("oneOf", list(ref("AnchorModel"), obj("type", "string"))));
    component(
        em,
        "AnchorAnyOf",
        obj("anyOf", list(ref("AnchorModel"), ref("AnchorPrimitive"))));
    component(
        em,
        "AnchorRecursive",
        obj(
            "type",
            "object",
            "properties",
            obj("value", obj("type", "string"), "next", ref("AnchorRecursive"))));
    component(
        em,
        "AnchorUnionLoopA",
        obj("oneOf", list(ref("AnchorUnionLoopB"), obj("type", "string"))));
    component(
        em,
        "AnchorUnionLoopB",
        obj("oneOf", list(ref("AnchorUnionLoopA"), obj("type", "integer"))));
    component(
        em,
        "AnchorMutualA",
        obj("type", "object", "properties", obj("b", ref("AnchorMutualB"))));
    component(
        em,
        "AnchorMutualB",
        obj("type", "object", "properties", obj("a", ref("AnchorMutualA"))));
  }

  /**
   * The exact trigger shapes of the benchmark root causes, and the multi-field form bodies. A
   * covering array only guarantees pairs, so these shapes are written out once in both versions.
   */
  private static void fixedBlock(Emitter em) {
    component(
        em,
        "FixedRc1Union",
        obj(
            "oneOf",
            list(
                ref("AnchorFreeObject"),
                obj("type", "array", "items", ref("AnchorFreeObject")))));
    component(
        em,
        "FixedRc2Binary",
        obj(
            "oneOf",
            list(obj("type", "string", "format", "binary"), ref("AnchorModel-2"))));
    component(
        em,
        "FixedRc2Array",
        obj(
            "oneOf",
            list(
                obj(
                    "type",
                    "array",
                    "items",
                    obj(
                        "oneOf",
                        list(ref("AnchorCatA"), ref("AnchorCatB")),
                        "discriminator",
                        obj("propertyName", "kind"))),
                ref("AnchorPrimitive"))));
    component(
        em,
        "FixedRc3Sibling",
        obj(
            "oneOf",
            list(
                obj("$ref", SCHEMA_REF + "AnchorModel", "title", "Content"),
                ref("AnchorPrimitive"))));
    component(
        em,
        "FixedRc3Discriminated",
        obj(
            "oneOf",
            list(
                obj("$ref", SCHEMA_REF + "AnchorCatA", "title", "Content"),
                ref("AnchorCatB")),
            "discriminator",
            obj("propertyName", "kind")));
    component(em, "FixedRc4Single", obj("allOf", list(ref("AnchorDiscriminated"))));
    component(em, "FixedRc4Chain", obj("allOf", list(ref("FixedRc4Single"))));
    component(
        em,
        "FixedRc5Holder",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "phase",
                obj("anyOf", list(ref("AnchorEnum-2"), obj("type", "null"))))));
    component(em, "FixedRc9Alias", obj("oneOf", list(ref("AnchorModel"))));
    component(
        em,
        "FixedRc10Default",
        obj(
            "oneOf",
            list(ref("AnchorModel"), ref("AnchorPrimitive")),
            "default",
            "auto"));
    component(
        em,
        "TracingConfiguration",
        obj(
            "title",
            TRACING_TITLE,
            "oneOf",
            list(
                obj("type", "string"),
                obj(
                    "type",
                    "object",
                    "title",
                    TRACING_TITLE,
                    "properties",
                    obj(
                        "workflowName", obj("type", "string"),
                        "teamKey", obj("type", "string"))))));
    component(em, "FixedRc7VariantA", discriminatedVariant("a"));
    component(em, "FixedRc7VariantB", discriminatedVariant("b"));
    component(
        em,
        "FixedRc7Union",
        obj("oneOf", list(ref("FixedRc7VariantA"), ref("FixedRc7VariantB"))));
    component(em, "FixedRc7Parent", obj("allOf", list(ref("FixedRc7Union"))));
    component(em, LONG_NAME, obj("type", "string"));
    component(
        em,
        "FixedRc6Holder",
        obj(
            "type",
            "object",
            "properties",
            obj("longProperty", ref(LONG_NAME), "shortProperty", ref("AnchorPrimitive"))));
    component(
        em,
        "FixedRc14Alias",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "direct", ref("AnchorPrimitive"),
                "items", obj("type", "array", "items", ref("AnchorPrimitive")),
                "set", obj("type", "array", "uniqueItems", true, "items", ref("AnchorPrimitive")),
                "map", obj("type", "object", "additionalProperties", ref("AnchorPrimitive")),
                "arrayOfMaps",
                    obj(
                        "type",
                        "array",
                        "items",
                        obj("type", "object", "additionalProperties", ref("AnchorPrimitive"))),
                "mapOfArrays",
                    obj(
                        "type",
                        "object",
                        "additionalProperties",
                        obj("type", "array", "items", ref("AnchorPrimitive"))),
                "integer", ref("AnchorInteger"),
                "formatted", ref("AnchorFormatted"))));
    component(
        em,
        "FixedRc15Enum",
        obj(
            "type",
            "object",
            "required",
            list("flag"),
            "properties",
            obj(
                "flag", obj("type", "boolean", "enum", list(true)),
                "ratio", obj("type", "number", "enum", list(1.5, 2.5)),
                "anchor", ref("AnchorBoolean"))));
    component(
        em,
        "FixedRc15Set",
        obj("type", "array", "uniqueItems", true, "items", ref("FixedRc15Enum")));
    component(
        em,
        DOTTED_NAME,
        obj("type", "object", "properties", obj("value", obj("type", "string"))));
    component(
        em,
        "FixedForm",
        obj(
            "type",
            "object",
            "required",
            list("name"),
            "properties",
            obj(
                "name", obj("type", "string"),
                "kind", obj("type", "string", "enum", list("alpha", "beta")),
                "count", obj("type", "integer", "format", "int32"))));
    component(
        em,
        "FixedShapes",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "rc1", ref("FixedRc1Union"),
                "rc2", ref("FixedRc2Binary"),
                "rc2Array", ref("FixedRc2Array"),
                "rc3", ref("FixedRc3Sibling"),
                "rc3Discriminated", ref("FixedRc3Discriminated"),
                "rc4", ref("FixedRc4Single"),
                "rc4Chain", ref("FixedRc4Chain"),
                "rc5", ref("FixedRc5Holder"),
                "rc6", ref("FixedRc6Holder"),
                "rc9", ref("FixedRc9Alias"),
                "rc10", ref("FixedRc10Default"),
                "rc11", ref("TracingConfiguration"),
                "rc11Loop", ref("AnchorUnionLoopA"),
                "rc14", ref("FixedRc14Alias"),
                "rc18", ref(DOTTED_NAME),
                "rc15", ref("FixedRc15Enum"),
                "rc15Set", ref("FixedRc15Set"),
                "form", ref("FixedForm"))));
    em.paths.put(
        "/fixed/shapes",
        obj(
            "get",
            obj(
                "operationId",
                "fixedShapes",
                "responses",
                obj("200", obj("description", "ok", "content", json(ref("FixedShapes")))))));
    em.paths.put(
        "/forms/mixed",
        obj(
            "post",
            obj(
                "operationId",
                "formsMixed",
                "parameters",
                list(
                    obj(
                        "name", "trace",
                        "in", "query",
                        "required", false,
                        "schema", obj("type", "string"))),
                "requestBody",
                obj(
                    "content",
                    obj(
                        "application/x-www-form-urlencoded", obj("schema", ref("FixedForm")))),
                "responses",
                obj("200", obj("description", "ok")))));
    em.paths.put(
        "/forms/mixed-multipart",
        obj(
            "post",
            obj(
                "operationId",
                "formsMixedMultipart",
                "requestBody",
                obj("content", obj("multipart/form-data", obj("schema", ref("FixedForm")))),
                "responses",
                obj("200", obj("description", "ok")))));
  }

  /**
   * The kinds of name coincidence the document writes, each with the spec parts whose generated
   * names collide (a part that collides only with a generated class, an inline model or an options
   * class stands alone): a component schema is named by its name and an operation by its operationId (or,
   * for the path-derived kind, by the path it has none for). The grammar rows cannot reach these,
   * because a row names its own parts and never another part's generated name. The test reads this
   * table back from the document; the checker reads the generated files.
   */
  static final Map<String, List<String>> NAME_COINCIDENCES = nameCoincidenceTable();

  private static Map<String, List<String>> nameCoincidenceTable() {
    Map<String, List<String>> table = new LinkedHashMap<>();
    table.put("error-class-vs-schema", List.of("CoincBlocked", "CoincBlockedError"));
    table.put("error-class-vs-inline-model", List.of("CoincDenied"));
    table.put("union-alias-vs-schema", List.of("CoincPetFood", "CoincPetFoodType"));
    table.put("options-class-vs-schema", List.of("coincSubmitTicket", "CoincSubmitTicketOptions"));
    table.put("inline-enum-vs-schema", List.of("CoincTicket", "CoincTicketStatus"));
    table.put("inline-enum-suffixed-vs-schema", List.of("CoincTicket", "CoincTicketStatusEnum"));
    table.put("inline-object-vs-schema", List.of("CoincBox", "CoincBoxItem"));
    table.put("path-derived-name-vs-schema", List.of("/coincidences/path-derived", "CoincidencesPathDerivedGet"));
    table.put("body-parameter-vs-operation", List.of("coincSubmit", "CoincSubmit"));
    table.put("operation-ids-differing-in-case", List.of("coincLookup", "CoincLookup"));
    return table;
  }

  /**
   * One minimal pair of spec parts per coincidence kind in {@link #NAME_COINCIDENCES}, written once
   * in both documents, under the Coinc prefix. Every colliding schema is reachable from the
   * operation {@code coincCarrier}, so a generator that prunes unused models still emits it.
   */
  private static void nameCoincidences(Emitter em) {
    Map<String, Object> carried = new LinkedHashMap<>();
    // error-class-vs-schema: the typed error class of CoincBlocked is CoincBlockedError.
    component(em, "CoincBlocked", obj("type", "object", "properties", obj("reason", obj("type", "string"))));
    component(em, "CoincBlockedError", obj("type", "object", "properties", obj("code", obj("type", "integer"))));
    carried.put("blockedError", ref("CoincBlockedError"));
    em.paths.put(
        "/coincidences/error-schema",
        obj(
            "get",
            obj(
                "operationId",
                "coincBlockedCheck",
                "responses",
                obj(
                    "200",
                    obj("description", "ok"),
                    "403",
                    obj("description", "blocked", "content", json(ref("CoincBlocked")))))));
    // error-class-vs-inline-model: the inline error property of CoincDenied is a model
    // CoincDeniedError, the typed error class of CoincDenied is also CoincDeniedError.
    component(
        em,
        "CoincDenied",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "error",
                obj("type", "object", "properties", obj("message", obj("type", "string"))))));
    em.paths.put(
        "/coincidences/error-inline",
        obj(
            "get",
            obj(
                "operationId",
                "coincDeniedCheck",
                "responses",
                obj(
                    "200",
                    obj("description", "ok"),
                    "403",
                    obj("description", "denied", "content", json(ref("CoincDenied")))))));
    // union-alias-vs-schema: Node names the alias of the union CoincPetFood CoincPetFoodType.
    component(
        em,
        "CoincDryFood",
        obj("type", "object", "required", list("kind"), "properties", obj("kind", obj("type", "string"))));
    component(em, "CoincWetFood", obj("type", "object", "properties", obj("water", obj("type", "integer"))));
    component(em, "CoincPetFood", obj("oneOf", list(ref("CoincDryFood"), ref("CoincWetFood"))));
    component(em, "CoincPetFoodType", obj("type", "object", "properties", obj("label", obj("type", "string"))));
    carried.put("food", ref("CoincPetFood"));
    carried.put("foodType", ref("CoincPetFoodType"));
    // options-class-vs-schema: the operation coincSubmitTicket has an options class.
    component(em, "CoincSubmitTicketOptions", obj("type", "object", "properties", obj("retries", obj("type", "integer"))));
    carried.put("submitOptions", ref("CoincSubmitTicketOptions"));
    em.paths.put(
        "/coincidences/submit-ticket",
        obj(
            "get",
            obj(
                "operationId",
                "coincSubmitTicket",
                "parameters",
                list(obj("name", "q", "in", "query", "required", false, "schema", obj("type", "string"))),
                "responses",
                ok())));
    // inline-enum-vs-schema and inline-enum-suffixed-vs-schema: the inline enum of
    // CoincTicket.status is a nested type CoincTicketStatus or CoincTicketStatusEnum.
    component(
        em,
        "CoincTicket",
        obj(
            "type",
            "object",
            "properties",
            obj("status", obj("type", "string", "enum", list("open", "closed")))));
    component(em, "CoincTicketStatus", obj("type", "object", "properties", obj("since", obj("type", "string"))));
    component(em, "CoincTicketStatusEnum", obj("type", "object", "properties", obj("until", obj("type", "string"))));
    carried.put("ticket", ref("CoincTicket"));
    carried.put("ticketStatus", ref("CoincTicketStatus"));
    carried.put("ticketStatusEnum", ref("CoincTicketStatusEnum"));
    // inline-object-vs-schema: the inline object CoincBox.item is a model CoincBoxItem.
    component(
        em,
        "CoincBox",
        obj(
            "type",
            "object",
            "properties",
            obj("item", obj("type", "object", "properties", obj("size", obj("type", "integer"))))));
    component(em, "CoincBoxItem", obj("type", "object", "properties", obj("weight", obj("type", "integer"))));
    carried.put("box", ref("CoincBox"));
    carried.put("boxItem", ref("CoincBoxItem"));
    // path-derived-name-vs-schema: an operation without an operationId is named from its path.
    component(em, "CoincidencesPathDerivedGet", obj("type", "object", "properties", obj("id", obj("type", "string"))));
    carried.put("pathDerived", ref("CoincidencesPathDerivedGet"));
    em.paths.put(
        "/coincidences/path-derived", obj("get", obj("responses", ok())));
    // body-parameter-vs-operation: the body parameter of coincSubmit is named like the method.
    component(em, "CoincSubmit", obj("type", "object", "properties", obj("note", obj("type", "string"))));
    em.paths.put(
        "/coincidences/submit",
        obj(
            "post",
            obj(
                "operationId",
                "coincSubmit",
                "requestBody",
                requestBody("application/json", ref("CoincSubmit")),
                "responses",
                ok())));
    // operation-ids-differing-in-case: two operations whose ids are one word in two cases.
    em.paths.put(
        "/coincidences/lookup-lower", obj("get", obj("operationId", "coincLookup", "responses", ok())));
    em.paths.put(
        "/coincidences/lookup-upper", obj("get", obj("operationId", "CoincLookup", "responses", ok())));
    component(em, "CoincCarrier", obj("type", "object", "properties", carried));
    em.paths.put(
        "/coincidences/carrier",
        obj(
            "get",
            obj(
                "operationId",
                "coincCarrier",
                "responses",
                obj("200", obj("description", "ok", "content", json(ref("CoincCarrier")))))));
  }

  /**
   * The shapes of the audit gaps A to G that the grammar rows cannot express: two catalogue features
   * in one union, the targeted triples of the form, alias and discriminator gaps, integer and number
   * enum components, enums that hold null, the single-branch and null-branch oneOf in more slots,
   * containers three levels deep, unions that loop through themselves, container defaults, a name
   * over 255 characters, component names that collide once case is converted, and two inline
   * objects with the same title. Each is written once in both documents, under the Gap prefix.
   */
  private static void gapShapes(Emitter em) {
    // A: two catalogue features in one union.
    component(
        em,
        "GapAAnyOfFreeOrArray",
        obj(
            "anyOf",
            list(
                ref("AnchorFreeObject"),
                obj("type", "array", "items", ref("AnchorFreeObject")))));
    component(
        em,
        "GapABinaryOrBinaryArray",
        obj(
            "oneOf",
            list(
                obj("type", "string", "format", "binary"),
                obj(
                    "type",
                    "array",
                    "items",
                    obj("type", "string", "format", "binary")))));
    component(
        em,
        "GapAEnumArrayOrBoolean",
        obj(
            "oneOf",
            list(
                obj("type", "array", "items", ref("AnchorEnum-2")),
                ref("AnchorBoolean"))));
    // B: targeted triples. The discriminated variants under an allOf parent are FixedRc7Parent,
    // the form bodies FixedForm, and the aliases FixedRc14Alias; these are the missing triples.
    component(
        em,
        "GapBDiscriminatedAllOfParent",
        obj(
            "allOf",
            list(
                ref("AnchorModel"),
                obj(
                    "oneOf",
                    list(
                        obj(
                            "type",
                            "object",
                            "required",
                            list("kind"),
                            "properties",
                            obj("kind", obj("type", "string", "enum", list("a")))),
                        obj(
                            "type",
                            "object",
                            "required",
                            list("kind"),
                            "properties",
                            obj("kind", obj("type", "string", "enum", list("b"))))),
                    "discriminator",
                    obj("propertyName", "kind")))));
    component(
        em,
        "AnchorDiscriminated-2",
        obj(
            "oneOf",
            list(ref("AnchorCatA"), ref("AnchorCatB")),
            "discriminator",
            obj("propertyName", "kind")));
    component(em, "GapBAllOfSuffixedUnion", obj("allOf", list(ref("AnchorDiscriminated-2"))));
    component(
        em,
        "GapBFormattedAliasInContainers",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "direct", ref("AnchorFormatted"),
                "items", obj("type", "array", "items", ref("AnchorFormatted")),
                "set",
                    obj("type", "array", "uniqueItems", true, "items", ref("AnchorFormatted")),
                "map", obj("type", "object", "additionalProperties", ref("AnchorFormatted")))));
    // C: integer and number enums as components, enums that hold null, nullable enum refs.
    component(em, "GapCIntegerEnum", obj("type", "integer", "enum", list(1, 2, 3)));
    component(em, "GapCNumberEnum", obj("type", "number", "enum", list(1.5, 2.5)));
    component(
        em,
        "GapCNullableEnumWithNull",
        obj("type", list("string", "null"), "enum", list("alpha", "beta", null)));
    component(
        em,
        "GapCNullableIntegerEnumRef",
        obj(
            "type",
            "object",
            "properties",
            obj("level", obj("anyOf", list(ref("GapCIntegerEnum"), obj("type", "null"))))));
    // D: a null branch, and a single-branch oneOf in the property, item and map slots.
    component(
        em,
        "GapDNullBranch",
        obj("oneOf", list(ref("AnchorModel"), obj("type", "null"))));
    component(
        em,
        "GapDSingleBranchProperty",
        obj(
            "type",
            "object",
            "properties",
            obj("only", obj("oneOf", list(ref("AnchorModel"))))));
    component(
        em,
        "GapDSingleBranchItems",
        obj("type", "array", "items", obj("oneOf", list(obj("type", "string")))));
    component(
        em,
        "GapDSingleBranchMap",
        obj(
            "type",
            "object",
            "additionalProperties",
            obj("anyOf", list(ref("AnchorPrimitive")))));
    // E: containers three levels deep.
    component(
        em,
        "GapEArrayOfArrayOfMap",
        obj(
            "type",
            "array",
            "items",
            obj(
                "type",
                "array",
                "items",
                obj("type", "object", "additionalProperties", obj("type", "string")))));
    component(
        em,
        "GapEMapOfArrayOfRef",
        obj(
            "type",
            "object",
            "additionalProperties",
            obj("type", "array", "items", ref("AnchorModel"))));
    component(
        em,
        "GapEMapOfMapOfArray",
        obj(
            "type",
            "object",
            "additionalProperties",
            obj(
                "type",
                "object",
                "additionalProperties",
                obj("type", "array", "items", obj("type", "integer")))));
    // F: unions that loop through themselves, directly and through a container.
    component(
        em,
        "GapFSelfUnion",
        obj("oneOf", list(ref("GapFSelfUnion"), obj("type", "string"))));
    component(
        em,
        "GapFArrayOfSelfUnion",
        obj(
            "oneOf",
            list(
                obj("type", "string"),
                obj("type", "array", "items", ref("GapFArrayOfSelfUnion")))));
    component(
        em,
        "GapFMapOfSelfUnion",
        obj(
            "oneOf",
            list(
                obj("type", "integer"),
                obj(
                    "type",
                    "object",
                    "additionalProperties",
                    ref("GapFMapOfSelfUnion")))));
    // G: container defaults, a name over 255 characters, case collisions, duplicate titles.
    component(
        em,
        "GapGContainerDefaults",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "tags",
                obj("type", "array", "items", obj("type", "string"), "default", list()),
                "labels",
                obj(
                    "type",
                    "object",
                    "additionalProperties",
                    obj("type", "string"),
                    "default",
                    obj()))));
    component(em, LONG_NAME_OVER_255, obj("type", "string"));
    component(
        em,
        "GapGLongNameHolder",
        obj("type", "object", "properties", obj("long", ref(LONG_NAME_OVER_255))));
    component(em, "gap_case_widget", obj("type", "object", "properties", obj("id", obj("type", "string"))));
    component(em, "GapCaseWidget", obj("type", "object", "properties", obj("id", obj("type", "integer"))));
    component(em, "gap-case-widget", obj("type", "object", "properties", obj("id", obj("type", "boolean"))));
    component(
        em,
        "GapGCaseHolder",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "lower", ref("gap_case_widget"),
                "pascal", ref("GapCaseWidget"),
                "hyphen", ref("gap-case-widget"))));
    component(
        em,
        "GapGDuplicateTitles",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "first",
                obj(
                    "type",
                    "object",
                    "title",
                    "Shared Inline Title",
                    "properties",
                    obj("x", obj("type", "string"))),
                "second",
                obj(
                    "type",
                    "object",
                    "title",
                    "Shared Inline Title",
                    "properties",
                    obj("y", obj("type", "string"))))));
  }

  /**
   * The nesting dimension: every allowed chain of allOf, oneOf, anyOf, discriminated oneOf with and
   * without a mapping, nullable, array and map to depth three, inline and referenced (see {@link
   * ShapeMatrixNesting}), written as components under the Nest prefix.
   */
  private static void nestedShapes(Emitter em) {
    for (Map.Entry<String, Object> entry : ShapeMatrixNesting.schemas().entrySet()) {
      component(em, entry.getKey(), entry.getValue());
    }
  }

  /** The enum values of RealSymbolEnum and of the enum on a property whose name starts with $. */
  static final List<String> SYMBOL_ENUM_VALUES =
      List.of("+1", "-1", "a-b", "a b", "&", "<", "", "1st", "$ref", "C++", "a/b", "@mention");

  /**
   * One component per shape the real specs failed on (PagerDuty, Box, Plaid, Zoom and Zitadel),
   * written as the reduced documents of issues #429 to #460 write them: a union inside an allOf, an
   * inline object and an inline array item inside an allOf, a discriminator on a child of a union,
   * an allOf child that makes an inherited optional property required, a oneOf member with an empty
   * body, a string with properties, enums named with symbols, an anyOf inside a oneOf, and a
   * nullable union inside a map and an array. Each is written once in both documents, under the
   * Real prefix.
   */
  private static void realSpecShapes(Emitter em) {
    Map<String, Object> inlineObject =
        obj("type", "object", "properties", obj("inlineValue", obj("type", "string")));
    // A union inside an allOf, as a member and as a property wrapped with a description (#437).
    component(
        em,
        "RealUnionInAllOf",
        obj(
            "allOf",
            list(
                obj("oneOf", list(ref("AnchorCatA"), ref("AnchorCatB"))),
                obj("type", "object", "properties", obj("shared", obj("type", "string"))))));
    component(
        em,
        "RealConstrainedUser",
        obj(
            "type",
            "object",
            "properties",
            obj("name", obj("type", "string", "maxLength", 10))));
    component(
        em,
        "RealConstrainedFile",
        obj("type", "object", "properties", obj("createdBy", ref("RealConstrainedUser"))));
    component(
        em,
        "RealConstrainedFolder",
        obj("type", "object", "properties", obj("createdBy", ref("RealConstrainedUser"))));
    component(
        em,
        "RealUnionPropertyInAllOf",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "item",
                obj(
                    "allOf",
                    list(
                        obj(
                            "oneOf",
                            list(ref("RealConstrainedFile"), ref("RealConstrainedFolder"))),
                        obj("description", "The item that was recently accessed."))))));
    // An inline object, and an inline map, array and enum wrapped with a description, inside an
    // allOf (#436, #458).
    component(
        em,
        "RealInlineObjectInAllOf",
        obj("allOf", list(ref("AnchorModel"), inlineObject)));
    component(
        em,
        "RealInlineWrappedProperties",
        obj(
            "allOf",
            list(
                ref("AnchorModel"),
                obj(
                    "type",
                    "object",
                    "properties",
                    obj(
                        "metadata",
                            obj(
                                "allOf",
                                list(
                                    obj(
                                        "type",
                                        "object",
                                        "additionalProperties",
                                        obj("type", "string")),
                                    obj("description", "Item metadata"))),
                        "tags",
                            obj(
                                "allOf",
                                list(
                                    obj("type", "array", "items", obj("type", "string")),
                                    obj("description", "Item tags"))),
                        "details",
                            obj("allOf", list(inlineObject, obj("description", "Item details"))),
                        "state",
                            obj(
                                "allOf",
                                list(
                                    obj("type", "string", "enum", list("on", "off")),
                                    obj("description", "Item state"))))))));
    // An inline array item inside an allOf, as an object and as an allOf of objects (#460).
    component(
        em,
        "RealInlineArrayItemInAllOf",
        obj(
            "allOf",
            list(
                obj("type", "object", "properties", obj("pageSize", obj("type", "integer"))),
                obj(
                    "type",
                    "object",
                    "properties",
                    obj(
                        "registrants",
                            obj(
                                "type",
                                "array",
                                "items",
                                obj(
                                    "allOf",
                                    list(
                                        obj(
                                            "type",
                                            "object",
                                            "properties",
                                            obj("id", obj("type", "string"))),
                                        obj(
                                            "type",
                                            "object",
                                            "properties",
                                            obj("email", obj("type", "string")))))),
                        "entries",
                            obj("type", "array", "items", inlineObject))))));
    component(
        em, "RealArrayInAllOf", obj("allOf", list(obj("type", "array", "items", inlineObject))));
    // A discriminator on a child of a union (#429), with and without a mapping, and the child of an
    // inherited discriminator enum (#431).
    component(
        em,
        "RealRestriction",
        obj(
            "type",
            "object",
            "required",
            list("type"),
            "properties",
            obj(
                "type",
                obj("type", "string", "enum", list("daily_restriction", "weekly_restriction"))),
            "discriminator",
            obj("propertyName", "type")));
    component(
        em,
        "RealWeeklyRestriction",
        obj(
            "allOf",
            list(
                ref("RealRestriction"),
                obj(
                    "type",
                    "object",
                    "properties",
                    obj("startDayOfWeek", obj("type", "integer"))))));
    component(
        em,
        "RealAbstractAction",
        obj(
            "type",
            "object",
            "properties",
            obj("actionType", obj("type", "string", "enum", list("script", "process_automation")))));
    component(
        em,
        "RealScriptAction",
        obj("allOf", list(ref("RealAbstractAction"), obj("type", "object"))));
    component(
        em,
        "RealJobAction",
        obj("allOf", list(ref("RealAbstractAction"), obj("type", "object"))));
    component(
        em,
        "RealAnyAction",
        obj(
            "oneOf",
            list(ref("RealScriptAction"), ref("RealJobAction")),
            "discriminator",
            obj(
                "propertyName",
                "actionType",
                "mapping",
                obj(
                    "script",
                    SCHEMA_REF + "RealScriptAction",
                    "process_automation",
                    SCHEMA_REF + "RealJobAction"))));
    component(
        em,
        "RealDiscriminatedChild",
        obj(
            "oneOf",
            list(ref("AnchorCatA"), ref("AnchorCatB")),
            "discriminator",
            obj("propertyName", "kind")));
    component(
        em,
        "RealUnionOfDiscriminatedChild",
        obj("oneOf", list(ref("RealDiscriminatedChild"), ref("AnchorModel"))));
    // An allOf child that makes an inherited optional property required, with and without a
    // redeclared property (#430).
    component(
        em,
        "RealOptionalBase",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "first",
                obj("type", "integer", "minimum", 1, "maximum", 7),
                "second",
                obj("type", "string"))));
    component(
        em,
        "RealRequiredInChild",
        obj("allOf", list(ref("RealOptionalBase"), obj("required", list("first")))));
    component(
        em,
        "RealRequiredRedeclaredInChild",
        obj(
            "allOf",
            list(
                ref("RealOptionalBase"),
                obj(
                    "type",
                    "object",
                    "required",
                    list("first"),
                    "properties",
                    obj("first", obj("type", "integer"))))));
    // A oneOf member with an empty body: a literal {}, an object that allows nothing (#447), and a
    // discriminator mapping entry that names it (#456).
    component(em, "RealEmptyBody", obj());
    component(em, "RealEmptyObject", obj("type", "object", "additionalProperties", false));
    component(
        em,
        "RealPasskey",
        obj(
            "type",
            "object",
            "required",
            list("publicKey"),
            "properties",
            obj("publicKey", obj("type", "string"))));
    component(
        em, "RealEmptyBodyUnion", obj("oneOf", list(obj(), ref("AnchorModel"))));
    component(
        em,
        "RealEmptyBodyReferencedUnion",
        obj("oneOf", list(ref("RealEmptyBody"), ref("AnchorModel"))));
    component(
        em,
        "RealEmptyObjectUnion",
        obj(
            "oneOf",
            list(ref("RealEmptyObject"), ref("RealPasskey")),
            "discriminator",
            obj("propertyName", "method")));
    component(
        em,
        "RealEmptyObjectMappedUnion",
        obj(
            "oneOf",
            list(ref("RealEmptyObject"), ref("RealPasskey")),
            "discriminator",
            obj(
                "propertyName",
                "method",
                "mapping",
                obj("empty", SCHEMA_REF + "RealEmptyObject", "passkey", SCHEMA_REF + "RealPasskey"))));
    // A discriminator mapping that names a schema outside the union (#499).
    component(
        em,
        "RealMappingOutsideOneOf",
        obj(
            "oneOf",
            list(ref("RealPasskey"), obj("type", "object", "properties", obj("other", obj("type", "string")))),
            "discriminator",
            obj(
                "propertyName",
                "method",
                "mapping",
                obj("passkey", SCHEMA_REF + "RealPasskey", "outside", SCHEMA_REF + "AnchorModel"))));
    // A string with properties, directly and as the type of a property (#439).
    component(
        em,
        "RealStringWithProperties",
        obj(
            "type",
            "string",
            "required",
            list("paypal"),
            "properties",
            obj("paypal", obj("type", "string"))));
    component(
        em,
        "RealStringWithPropertiesHolder",
        obj(
            "type",
            "object",
            "additionalProperties",
            true,
            "required",
            list("credit"),
            "properties",
            obj(
                "credit",
                ref("RealStringWithProperties"),
                "inline",
                obj("type", "string", "properties", obj("unit", obj("type", "string"))))));
    // Enums named with symbols: the values, and an enum on a property named with a leading $ (#435).
    component(
        em,
        "RealSymbolEnum",
        obj("type", "string", "enum", new ArrayList<Object>(SYMBOL_ENUM_VALUES)));
    component(
        em,
        "RealSymbolEnumHolder",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "$template",
                obj("type", "string", "enum", list("securityClassification-6VMVochwUWo")),
                "inline",
                obj("type", "string", "enum", new ArrayList<Object>(SYMBOL_ENUM_VALUES)),
                "referenced",
                ref("RealSymbolEnum"))));
    // An anyOf inside a oneOf.
    component(
        em,
        "RealAnyOfInOneOf",
        obj(
            "oneOf",
            list(
                obj("anyOf", list(ref("AnchorModel"), ref("AnchorModel-2"))),
                obj("type", "string"))));
    // A nullable union inside a map and inside an array.
    Map<String, Object> nullableUnion =
        obj("oneOf", list(ref("AnchorModel"), ref("AnchorModel-2"), obj("type", "null")));
    component(
        em,
        "RealNullableUnionHolder",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "array",
                obj("type", "array", "items", nullableUnion),
                "map",
                obj("type", "object", "additionalProperties", nullableUnion))));
    // A $ref that points inside another component (#428).
    component(
        em,
        "RealRefInsideComponent",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "type",
                obj("$ref", SCHEMA_REF + "RealRestriction/properties/type"),
                "first",
                obj("$ref", SCHEMA_REF + "RealOptionalBase/properties/first"))));
    component(
        em,
        "RealRefInsideAllOf",
        obj(
            "allOf",
            list(
                obj("$ref", SCHEMA_REF + "RealUnionInAllOf/allOf/1"),
                obj("type", "object", "required", list("shared")))));
  }

  /**
   * The JSON Schema 2020-12 and OpenAPI 3.1 spellings that 3.0 has no form for: keywords beside a
   * schema reference (#599), typed and closed unevaluated properties (#592, #600), binary content
   * without a schema or a type (#595), and a schema written as a boolean and an operation without
   * responses (#598).
   */
  private static void jsonSchemaShapes(Emitter em) {
    Map<String, Object> bark = obj("bark", obj("type", "string"));
    component(
        em,
        "JsRefSiblings",
        obj("$ref", SCHEMA_REF + "AnchorModel", "properties", bark, "required", list("bark")));
    component(em, "JsRefEnum", obj("$ref", SCHEMA_REF + "AnchorEnum", "enum", list("alpha")));
    component(
        em,
        "JsUnevaluatedTyped",
        obj(
            "allOf",
            list(ref("AnchorModel")),
            "unevaluatedProperties",
            obj("type", "integer")));
    component(
        em,
        "JsUnevaluatedPatterns",
        obj(
            "type",
            "object",
            "properties",
            obj("label", obj("type", "string")),
            "patternProperties",
            obj("^x-", obj("type", "string")),
            "unevaluatedProperties",
            false));
    em.schemas.put("JsAnything", true);
    component(
        em,
        "JsHolder",
        obj(
            "type",
            "object",
            "properties",
            obj(
                "siblings",
                ref("JsRefSiblings"),
                "inlineSiblings",
                obj("$ref", SCHEMA_REF + "AnchorModel", "properties", bark),
                "narrowed",
                ref("JsRefEnum"),
                "typed",
                ref("JsUnevaluatedTyped"),
                "inlineTyped",
                obj(
                    "$ref",
                    SCHEMA_REF + "AnchorModel",
                    "unevaluatedProperties",
                    obj("type", "integer")),
                "patterns",
                ref("JsUnevaluatedPatterns"),
                "anything",
                ref("JsAnything"))));
    em.paths.put(
        "/json-schema/shapes",
        obj(
            "get",
            obj(
                "operationId",
                "jsShapes",
                "parameters",
                list(obj("name", "anything", "in", "query", "schema", true)),
                "responses",
                obj("200", obj("description", "ok", "content", json(ref("JsHolder"))))),
            "delete",
            obj("operationId", "jsWithoutResponses")));
    em.paths.put(
        "/json-schema/binary",
        obj(
            "post",
            obj(
                "operationId",
                "jsBinary",
                "requestBody",
                obj("required", true, "content", obj("application/octet-stream", obj())),
                "responses",
                obj("200", obj("description", "ok", "content", obj("image/png", obj()))))));
    em.paths.put(
        "/json-schema/parts",
        obj(
            "post",
            obj(
                "operationId",
                "jsParts",
                "requestBody",
                requestBody(
                    "multipart/form-data",
                    obj(
                        "type",
                        "object",
                        "properties",
                        obj(
                            "photo",
                            obj(),
                            "avatar",
                            obj("contentMediaType", "image/png"),
                            "label",
                            obj("type", "string")))),
                "responses",
                ok())));
  }

  /**
   * The 3.2 references and constructs of the fixed block: a path item with a query method and an
   * additional operation that the parser extension moves out of the referenced path item, a
   * parameter and a querystring parameter that components holds, a response summary, and a $ref to
   * the document's own absolute $self URL, and a relative $ref that resolves against $self. The
   * path item also names its server and its security scheme by URI, and answers with a reusable
   * response that has a summary and no description.
   */
  private static void referencedComponents(Emitter em) {
    em.pathItems.put(
        "MatrixPathItems",
        obj(
            "servers", list(obj("url", SERVER + "/items", "name", "items")),
            "get",
                obj(
                    "operationId",
                    "fixedPathItemGet",
                    "security",
                    list(obj("#/components/securitySchemes/matrixLogin", list())),
                    "responses",
                    obj("200", obj("$ref", "#/components/responses/MatrixDone"))),
            "query", obj("operationId", "fixedPathItemQuery", "responses", ok()),
            "additionalOperations",
                obj("REPORT", obj("operationId", "fixedPathItemReport", "responses", ok()))));
    em.parameters.put(
        "MatrixLimit", obj("name", "limit", "in", "query", "schema", obj("type", "integer")));
    em.parameters.put(
        "MatrixQueryString",
        obj(
            "name",
            "filter",
            "in",
            "querystring",
            "content",
            obj("application/x-www-form-urlencoded", obj("schema", obj("type", "string")))));
    em.paths.put("/fixed/path-items", obj("$ref", "#/components/pathItems/MatrixPathItems"));
    em.paths.put(
        "/fixed/parameters",
        obj(
            "get",
            obj(
                "operationId",
                "fixedParameters",
                "parameters",
                list(obj("$ref", "#/components/parameters/MatrixLimit")),
                "responses",
                ok())));
    em.paths.put(
        "/fixed/querystring-components",
        obj(
            "get",
            obj(
                "operationId",
                "fixedQueryStringComponent",
                "parameters",
                list(obj("$ref", "#/components/parameters/MatrixQueryString")),
                "responses",
                ok())));
    em.paths.put(
        "/fixed/self-relative",
        obj(
            "get",
            obj(
                "operationId",
                "fixedSelfRelative",
                "responses",
                obj(
                    "200",
                    obj(
                        "description",
                        "ok",
                        "content",
                        json(obj("$ref", SELF_RELATIVE_REF)))))));
    em.paths.put(
        "/fixed/self-reference",
        obj(
            "get",
            obj(
                "operationId",
                "fixedSelfReference",
                "responses",
                obj(
                    "200",
                    obj(
                        "description",
                        "ok",
                        "content",
                        json(obj("$ref", SELF + "#/components/schemas/AnchorModel")))))));
  }

  /**
   * The stream and union shapes of the 3.2 audit that a 3.1 document has too: a JSON Lines response
   * whose schema is the whole array (#545), an event envelope written with allOf (#547), a
   * discriminator mapping of a bare schema name (#554) and two unions that share a variant (#553).
   */
  private static void streamAndUnionShapes(Emitter em) {
    em.paths.put("/audit/lines", get("auditLines", null, "application/jsonl",
        obj("schema", obj("type", "array", "items", ref("AnchorModel")))));
    em.schemas.put("AuditEvent", obj("type", "object", "properties", obj("data", obj("type", "string"))));
    em.schemas.put("AuditModelEvent", obj("allOf", list(ref("AuditEvent"),
        obj("type", "object", "properties", obj("data", obj("type", "string",
            "contentMediaType", "application/json", "contentSchema", ref("AnchorModel")))))));
    em.paths.put("/audit/events", get("auditEvents", null, "text/event-stream",
        obj("schema", ref("AuditModelEvent"))));
    for (String name : List.of("AuditCat", "AuditDog")) {
      em.schemas.put(name, obj("type", "object", "required", list("kind"),
          "properties", obj("kind", obj("type", "string"), name, obj("type", "string"))));
    }
    em.schemas.put("AuditOther", obj("type", "object", "properties", obj("kind", obj("type", "string"))));
    Map<String, Object> mapping = obj("kitty", "AuditCat", "puppy", "#/components/schemas/AuditDog");
    em.schemas.put("AuditGuest", obj("oneOf", list(ref("AuditCat"), ref("AuditDog")),
        "discriminator", obj("propertyName", "kind", "mapping", mapping)));
    em.schemas.put("AuditPet", obj("oneOf", list(ref("AuditCat"), ref("AuditDog"), ref("AuditOther")),
        "discriminator", obj("propertyName", "kind", "mapping", mapping)));
  }

  /**
   * The constructs of the 3.2 audit: an ordered multipart body as an array and as a tuple (#543,
   * #544), an itemSchema of a vendor JSON Lines type (#546), a
   * querystring parameter behind a media type reference (#548) and with Encoding Objects (#549), a mapping through $self (#551), a
   * defaultMapping on an inline union (#552), a path that references another path (#556), an
   * example beside a parameter's content (#559) and two sequential types in one response (#560).
   */
  private static void constructShapes(Emitter em) {
    em.paths.put("/audit/parts", post("auditParts", "multipart/mixed",
        obj("schema", obj("type", "array", "items", obj("type", "string")),
            "prefixEncoding", list(obj("contentType", "application/x-first")),
            "itemEncoding", obj("contentType", "application/x-rest"))));
    em.paths.put("/audit/tuple", post("auditTuple", "multipart/mixed",
        obj("schema", obj("type", "array", "prefixItems", list(ref("AnchorModel"), obj())),
            "prefixEncoding", list(obj(), obj("contentType", "image/png")))));
    em.paths.put("/audit/vendor-lines", get("auditVendorLines", null, "application/vnd.acme+jsonl",
        obj("itemSchema", ref("AnchorModel"))));
    em.paths.put("/audit/sequence", obj("get", obj("operationId", "auditSequence", "responses",
        obj("200", obj("description", "ok", "content", obj(
            "application/json-seq", obj("itemSchema", ref("AnchorModel")),
            "application/jsonl", obj("itemSchema", ref("AnchorModel"))))))));
    em.paths.put("/audit/form", get("auditForm",
        obj("name", "form", "in", "querystring", "content",
            obj("application/x-www-form-urlencoded", obj("$ref", "#/components/mediaTypes/MatrixForm"))), null, null));
    em.schemas.put("AuditFilter", obj("type", "object", "properties", obj(
        "tags", obj("type", "array", "items", obj("type", "string")),
        "states", obj("type", "array", "items", obj("type", "string")))));
    em.paths.put("/audit/filter", get("auditFilter",
        obj("name", "filter", "in", "querystring", "content",
            obj("application/x-www-form-urlencoded", obj("schema", ref("AuditFilter"),
                "encoding", obj("states", obj("style", "pipeDelimited", "explode", false))))), null, null));
    em.paths.put("/audit/example", get("auditExample",
        obj("name", "at", "in", "query", "content", json(ref("AnchorModel")),
            "examples", obj("north", obj("dataValue", obj("id", "x")))), null, null));
    em.schemas.put("AuditSelfMapped", obj("oneOf", list(ref("AnchorModel"), ref("AuditOther")),
        "discriminator", obj("propertyName", "kind", "mapping",
            obj("anchor", SELF_RELATIVE_REF, "other", "#/components/schemas/AuditOther"))));
    em.schemas.put("AuditHolder", obj("type", "object", "properties", obj("pet",
        obj("oneOf", list(ref("AuditCat"), ref("AuditOther")), "discriminator",
            obj("propertyName", "kind", "mapping", obj("kitty", "AuditCat"), "defaultMapping", "AuditOther")))));
    em.paths.put("/audit/path", obj(
        "get", obj("operationId", "auditPathGet", "responses", ok()),
        "query", obj("operationId", "auditPathQuery", "responses", ok())));
    em.paths.put("/audit/path-again", obj("$ref", "#/paths/~1audit~1path"));
  }

  /** A GET operation with an optional parameter and an optional media type in its response. */
  private static Map<String, Object> get(String id, @Nullable Map<String, Object> parameter,
      @Nullable String mediaType, @Nullable Map<String, Object> media) {
    Map<String, Object> content = new LinkedHashMap<>();
    if (mediaType != null && media != null) {
      content.put(mediaType, media);
    }
    Map<String, Object> operation = obj("operationId", id);
    if (parameter != null) {
      operation.put("parameters", list(parameter));
    }
    operation.put("responses", content.isEmpty() ? ok()
        : obj("200", obj("description", "ok", "content", content)));
    return obj("get", operation);
  }

  /** A POST operation with one required request body. */
  private static Map<String, Object> post(String id, String mediaType, Map<String, Object> media) {
    return obj("post", obj("operationId", id, "requestBody",
        obj("required", true, "content", obj(mediaType, media)), "responses", ok()));
  }

  /** An object variant with a required kind property and its own discriminator. */
  private static Map<String, Object> discriminatedVariant(String kind) {
    return obj(
        "type",
        "object",
        "required",
        list("kind"),
        "properties",
        obj("kind", obj("type", "string", "enum", list(kind))),
        "discriminator",
        obj("propertyName", "kind"));
  }

  /** The media type object of a JSON response. */
  private static Map<String, Object> json(Map<String, Object> schema) {
    return obj("application/json", obj("schema", schema));
  }

  /** Every reserved word of the twelve languages as a property name, spread over objects. */
  private static void reservedWordFields(Emitter em) throws IOException {
    List<String> words = new ArrayList<>(reservedWords());
    int objects = (words.size() + FIELDS_PER_OBJECT - 1) / FIELDS_PER_OBJECT;
    for (int o = 0; o < objects; o++) {
      Map<String, Object> properties = new LinkedHashMap<>();
      int end = Math.min(words.size(), (o + 1) * FIELDS_PER_OBJECT);
      for (int i = o * FIELDS_PER_OBJECT; i < end; i++) {
        properties.put(words.get(i), obj("type", "string"));
      }
      em.schemas.put(
          "ReservedWordFields" + (o + 1),
          obj("type", "object", "description", DOC, "properties", properties));
    }
  }

  /** Places one row in its slot and returns where it landed and the names it carries. */
  private static Placement place(Emitter em, Row row) {
    int r = row.index();
    Map<String, Object> s = featureSchema(row);
    String base = styledName(em, row);
    String opId = operationId(em, row, base);
    String path = ROW_PATH + r;
    return switch (row.slot()) {
      case COMPONENT_ROOT -> {
        String name = unique(em, base, r);
        String root = component(em, name, s);
        yield new Placement(row, root, root, base, name);
      }
      case PROPERTY_REQUIRED, PROPERTY_OPTIONAL, PROPERTY_READ_ONLY, PROPERTY_WRITE_ONLY -> {
        Map<String, Object> holder = obj("type", "object", "properties", obj(base, s));
        if (row.slot() == Slot.PROPERTY_REQUIRED) {
          holder.put("required", list(base));
        }
        String root = component(em, unique(em, "Holder_r" + r, r), holder);
        yield new Placement(row, root, root + pointer("properties", base), base, base);
      }
      case ARRAY_ITEM -> {
        String name = unique(em, base, r);
        String root = component(em, name, obj("type", "array", "items", s));
        yield new Placement(row, root, root + "/items", base, name);
      }
      case NESTED_ARRAY_ITEM -> {
        String name = unique(em, base, r);
        Map<String, Object> inner = obj("type", "array", "items", s);
        String root = component(em, name, obj("type", "array", "items", inner));
        yield new Placement(row, root, root + "/items/items", base, name);
      }
      case MAP_VALUE -> {
        String name = unique(em, base, r);
        String root = component(em, name, obj("type", "object", "additionalProperties", s));
        yield new Placement(row, root, root + "/additionalProperties", base, name);
      }
      case NESTED_MAP_VALUE -> {
        String name = unique(em, base, r);
        Map<String, Object> inner = obj("type", "object", "additionalProperties", s);
        String root = component(em, name, obj("type", "object", "additionalProperties", inner));
        yield new Placement(
            row, root, root + "/additionalProperties/additionalProperties", base, name);
      }
      case ONE_OF_INLINE -> {
        String name = unique(em, base, r);
        String root = component(em, name, obj("oneOf", list(s, ref("AnchorModel"))));
        yield new Placement(row, root, root + "/oneOf/0", base, name);
      }
      case ONE_OF_REFERENCED -> {
        String member = unique(em, base, r);
        String memberPointer = component(em, member, s);
        String root =
            component(
                em,
                unique(em, "Union_r" + r, r),
                obj("oneOf", list(ref(member), ref("AnchorPrimitive"))));
        yield new Placement(row, root, memberPointer, base, member);
      }
      case ANY_OF_INLINE -> {
        String name = unique(em, base, r);
        String root = component(em, name, obj("anyOf", list(s, ref("AnchorModel"))));
        yield new Placement(row, root, root + "/anyOf/0", base, name);
      }
      case ANY_OF_REFERENCED -> {
        String member = unique(em, base, r);
        String memberPointer = component(em, member, s);
        String root =
            component(
                em,
                unique(em, "Union_r" + r, r),
                obj("anyOf", list(ref(member), ref("AnchorPrimitive"))));
        yield new Placement(row, root, memberPointer, base, member);
      }
      case ALL_OF_INLINE -> {
        String name = unique(em, base, r);
        String root = component(em, name, obj("allOf", list(s, ref("AnchorModel"))));
        yield new Placement(row, root, root + "/allOf/0", base, name);
      }
      case ALL_OF_REFERENCED -> {
        String member = unique(em, base, r);
        String memberPointer = component(em, member, s);
        String root = component(em, unique(em, "Union_r" + r, r), obj("allOf", list(ref(member))));
        yield new Placement(row, root, memberPointer, base, member);
      }
      case DISCRIMINATOR_CHILD -> {
        String name = unique(em, base, r);
        String root = component(em, name, obj("allOf", list(ref("AnchorCatA"), s)));
        yield new Placement(row, root, root + "/allOf/1", base, name);
      }
      case QUERY_REQUIRED, QUERY_OPTIONAL -> {
        Map<String, Object> param =
            obj(
                "name",
                base,
                "in",
                "query",
                "required",
                row.slot() == Slot.QUERY_REQUIRED,
                "schema",
                s);
        yield operation(em, row, path, "get", opId, base, list(param), null);
      }
      case PATH_PARAMETER -> {
        String templated = path + "/{" + base + "}";
        Map<String, Object> param = obj("name", base, "in", "path", "required", true, "schema", s);
        yield operation(em, row, templated, "get", opId, base, list(param), null);
      }
      case HEADER_PARAMETER -> {
        Map<String, Object> param = obj("name", base, "in", "header", "schema", s);
        yield operation(em, row, path, "get", opId, base, list(param), null);
      }
      case COOKIE_PARAMETER -> {
        Map<String, Object> param = obj("name", base, "in", "cookie", "schema", s);
        if (em.document32) {
          param.put("style", "cookie");
        }
        yield operation(em, row, path, "get", opId, base, list(param), null);
      }
      case REQUEST_BODY_JSON ->
          operation(em, row, path, "post", opId, base, null, requestBody("application/json", s));
      case REQUEST_BODY_FORM ->
          operation(
              em,
              row,
              path,
              "post",
              opId,
              base,
              null,
              requestBody("application/x-www-form-urlencoded", s));
      case REQUEST_BODY_MULTIPART ->
          operation(em, row, path, "post", opId, base, null, requestBody("multipart/form-data", s));
      case RESPONSE_BODY ->
          operation(
              em,
              row,
              path,
              "get",
              opId,
              base,
              null,
              null,
              obj("200", obj("description", "ok", "content", json(s))));
      case WEBHOOK_PAYLOAD -> {
        Map<String, Object> op =
            obj(
                "operationId",
                opId,
                "summary",
                base,
                "requestBody",
                requestBody("application/json", s),
                "responses",
                ok());
        em.webhooks.put(opId, obj("post", op));
        String root = pointer("webhooks", opId, "post");
        yield new Placement(
            row,
            root,
            pointer(
                "webhooks", opId, "post", "requestBody", "content", "application/json", "schema"),
            base,
            opId);
      }
      case QUERYSTRING_PARAMETER -> {
        Map<String, Object> param =
            obj(
                "name",
                base,
                "in",
                "querystring",
                "content",
                obj("application/x-www-form-urlencoded", obj("schema", s)));
        yield operation(em, row, path, "get", opId, base, list(param), null);
      }
      case STREAMED_ITEM ->
          operation(
              em,
              row,
              path,
              "get",
              opId,
              base,
              null,
              null,
              obj(
                  "200",
                  obj(
                      "description",
                      "ok",
                      "content",
                      obj("text/event-stream", obj("itemSchema", s)))));
      case QUERY_METHOD ->
          operation(em, row, path, "query", opId, base, null, requestBody("application/json", s));
      case ADDITIONAL_OPERATION -> {
        Map<String, Object> op =
            obj(
                "operationId",
                opId,
                "summary",
                base,
                "responses",
                obj("200", obj("description", "ok", "content", json(s))));
        Map<String, Object> item = pathItem(em, path);
        item.put("additionalOperations", obj("REPORT", op));
        yield new Placement(
            row,
            pointer("paths", path, "additionalOperations", "REPORT"),
            pointer(
                "paths",
                path,
                "additionalOperations",
                "REPORT",
                "responses",
                "200",
                "content",
                "application/json",
                "schema"),
            base,
            opId);
      }
      default -> throw new IllegalStateException("no placement for the slot " + row.slot());
    };
  }

  /** The schema of a row's feature with the modifiers applied; a nullable row wraps it in anyOf. */
  private static Map<String, Object> featureSchema(Row row) {
    Map<String, Object> s = row.feature().schema();
    if (row.name() == NameStyle.TITLE_CLASH) {
      s.put("title", TRACING_TITLE);
    }
    if (row.defaulted()) {
      s.put("default", row.feature().defaultValue());
    }
    if (row.deprecated()) {
      s.put("deprecated", true);
    }
    s.put("description", (row.escaped() ? DOC : PLAIN_DOC) + marker(row));
    if (row.slot() == Slot.PROPERTY_READ_ONLY) {
      s.put("readOnly", true);
    }
    if (row.slot() == Slot.PROPERTY_WRITE_ONLY) {
      s.put("writeOnly", true);
    }
    if (row.nullable()) {
      return obj("anyOf", list(s, obj("type", "null")));
    }
    return s;
  }

  /** The base name of a row's artifact for its name style; the artifact name is made unique. */
  private static String styledName(Emitter em, Row row) {
    return styledName(em.reserved, row.name(), row.index());
  }

  /**
   * The base name a style gives to the artifact of row {@code r}. The test calls it with the same
   * arguments to check the name a document carries.
   */
  static String styledName(List<String> reserved, NameStyle style, int r) {
    return switch (style) {
      case PLAIN -> "Item";
      case RESERVED_WORD -> reserved.get(r % reserved.size());
      case BUILT_IN_TYPE -> BUILT_IN_TYPE_NAMES[r % BUILT_IN_TYPE_NAMES.length];
      case SDK_OWN_TYPE -> SDK_OWN_TYPE_NAMES[r % SDK_OWN_TYPE_NAMES.length];
      case CASE_VARIANT -> CASE_VARIANT_NAMES[r % CASE_VARIANT_NAMES.length];
      case INLINE_LIKE -> INLINE_LIKE_NAMES[r % INLINE_LIKE_NAMES.length];
      case HYPHEN_SUFFIX ->
          SDK_OWN_TYPE_NAMES[r % SDK_OWN_TYPE_NAMES.length] + (r % 2 == 0 ? "-2" : "-Input");
      case DOT_SEGMENT -> BUILT_IN_TYPE_NAMES[r % BUILT_IN_TYPE_NAMES.length] + ".Input";
      case DIGIT_LEADING -> "2" + CASE_VARIANT_NAMES[r % CASE_VARIANT_NAMES.length];
      case NUMERIC_SUFFIX -> "Item" + (r % 7 + 2);
      case UNICODE -> "naïve" + (r % 5);
      case LONG_OVER_118 -> "LongSegment".repeat(11);
      case LONG_OVER_140 -> "LongSegment".repeat(14);
      case TITLE_CLASH -> "TracingConfiguration";
      default -> throw new IllegalStateException("no name for the style " + style);
    };
  }

  /**
   * The operationId of a row. A parameter row keeps the row and slot name, and the name reaches its
   * parameter. A body, response, webhook, streamed, query or additional-operation row takes its
   * operationId from the name, made unique, so the name reaches a generated identifier.
   */
  private static String operationId(Emitter em, Row row, String base) {
    return switch (row.slot()) {
      case REQUEST_BODY_JSON,
          REQUEST_BODY_FORM,
          REQUEST_BODY_MULTIPART,
          RESPONSE_BODY,
          WEBHOOK_PAYLOAD,
          STREAMED_ITEM,
          QUERY_METHOD,
          ADDITIONAL_OPERATION ->
          unique(em, base, row.index());
      default -> "row" + row.index() + "_" + row.slot().name();
    };
  }

  /**
   * Adds a component schema and reserves its name, so that no later row takes it, and returns the
   * pointer to it. A row passes a name that {@link #unique} has already made unused.
   */
  private static String component(Emitter em, String name, Object schema) {
    em.used.add(name);
    em.schemas.put(name, schema);
    return pointer("components", "schemas", name);
  }

  /** The name, made unique by the row index when it is taken. */
  private static String unique(Emitter em, String base, int index) {
    String name = base;
    if (!em.used.add(name)) {
      name = base + "_r" + index;
      while (!em.used.add(name)) {
        name = name + "_";
      }
    }
    return name;
  }

  /** A JSON pointer built from segments, each escaped as RFC 6901 requires. */
  static String pointer(String... segments) {
    StringBuilder out = new StringBuilder();
    for (String segment : segments) {
      out.append('/').append(segment.replace("~", "~0").replace("/", "~1"));
    }
    return out.toString();
  }

  /**
   * Writes an operation under a path and method, and returns where its schema lives. The name is
   * the parameter name of a parameter slot, which is the only slot with a parameter list, and the
   * operationId of every other slot.
   */
  private static Placement operation(
      Emitter em,
      Row row,
      String path,
      String method,
      String opId,
      String summary,
      @Nullable List<Object> parameters,
      @Nullable Map<String, Object> requestBody) {
    return operation(em, row, path, method, opId, summary, parameters, requestBody, ok());
  }

  private static Placement operation(
      Emitter em,
      Row row,
      String path,
      String method,
      String opId,
      String summary,
      @Nullable List<Object> parameters,
      @Nullable Map<String, Object> requestBody,
      Map<String, Object> responses) {
    Map<String, Object> op = new LinkedHashMap<>();
    op.put("operationId", opId);
    op.put("summary", summary);
    if (parameters != null) {
      op.put("parameters", parameters);
    }
    if (requestBody != null) {
      op.put("requestBody", requestBody);
    }
    op.put("responses", responses);
    pathItem(em, path).put(method, op);
    String root = pointer("paths", path, method);
    String name = parameters == null ? opId : summary;
    return new Placement(row, root, featurePointer(row, root), summary, name);
  }

  /** The pointer of the feature schema inside an operation, by where the row put it. */
  private static String featurePointer(Row row, String root) {
    return switch (row.slot()) {
      case QUERY_REQUIRED, QUERY_OPTIONAL, PATH_PARAMETER, HEADER_PARAMETER, COOKIE_PARAMETER ->
          root + "/parameters/0/schema";
      case QUERYSTRING_PARAMETER ->
          root + "/parameters/0/content/application~1x-www-form-urlencoded/schema";
      case REQUEST_BODY_JSON, REQUEST_BODY_FORM, REQUEST_BODY_MULTIPART, QUERY_METHOD ->
          root + "/requestBody/content/" + requestMediaType(row.slot()) + "/schema";
      case RESPONSE_BODY -> root + "/responses/200/content/application~1json/schema";
      case STREAMED_ITEM -> root + "/responses/200/content/text~1event-stream/itemSchema";
      default -> root;
    };
  }

  private static String requestMediaType(Slot slot) {
    return switch (slot) {
      case REQUEST_BODY_FORM -> "application~1x-www-form-urlencoded";
      case REQUEST_BODY_MULTIPART -> "multipart~1form-data";
      default -> "application~1json";
    };
  }

  private static Map<String, Object> requestBody(String mediaType, Map<String, Object> schema) {
    return obj("content", obj(mediaType, obj("schema", schema)));
  }

  private static Map<String, Object> ok() {
    return obj("200", obj("description", "ok"));
  }

  private static Map<String, Object> pathItem(Emitter em, String path) {
    return em.paths.computeIfAbsent(path, key -> new LinkedHashMap<>());
  }

  /**
   * The facts a parsed schema carries: its reference names, its keywords that the matrix uses, and
   * the sizes of its combinators, read recursively down to a small depth. The test compares them.
   */
  static Set<String> facts(JsonNode node) {
    Set<String> out = new TreeSet<>();
    collect(node, 4, out);
    return out;
  }

  private static void collect(JsonNode node, int depth, Set<String> out) {
    if (node == null || !node.isObject() || depth < 0) {
      return;
    }
    if (node.has("$ref")) {
      out.add("ref:" + node.get("$ref").asText().replaceFirst(".*/", ""));
    }
    JsonNode type = node.get("type");
    if (type != null && type.isTextual()) {
      out.add("type:" + type.asText());
    } else if (type != null && type.isArray()) {
      for (JsonNode member : type) {
        out.add("type:" + member.asText());
      }
    }
    JsonNode format = node.get("format");
    if (format != null && format.isTextual()) {
      out.add("format:" + format.asText());
    }
    for (String keyword :
        List.of(
            "enum",
            "default",
            "title",
            "description",
            "discriminator",
            "not",
            "uniqueItems",
            "examples",
            "minItems",
            "maxItems",
            "minProperties",
            "maxProperties",
            "exclusiveMinimum",
            "exclusiveMaximum",
            "const",
            "prefixItems",
            "patternProperties",
            "propertyNames",
            "pattern",
            "minLength",
            "maxLength",
            "minimum",
            "maximum",
            "multipleOf")) {
      if (node.has(keyword)) {
        out.add(keyword);
      }
    }
    for (String flag : List.of("deprecated", "readOnly", "writeOnly")) {
      if (node.path(flag).asBoolean(false)) {
        out.add(flag);
      }
    }
    for (String key : List.of("oneOf", "anyOf", "allOf")) {
      JsonNode members = node.get(key);
      if (members != null && members.isArray()) {
        out.add(key + ":" + members.size());
        for (JsonNode member : members) {
          collect(member, depth - 1, out);
        }
      }
    }
    JsonNode items = node.get("items");
    if (items != null && items.isObject()) {
      out.add("array");
      collect(items, depth - 1, out);
    }
    JsonNode extra = node.get("additionalProperties");
    if (extra != null && extra.isObject()) {
      out.add("map");
      collect(extra, depth - 1, out);
    } else if (extra != null && extra.isBoolean()) {
      out.add("additionalProperties:" + extra.asBoolean());
    }
  }

  /** The reserved words of the twelve languages that are plain identifiers, in sorted order. */
  static List<String> reservedIdentifiers() throws IOException {
    List<String> identifiers = new ArrayList<>();
    for (String word : reservedWords()) {
      if (word.matches("[A-Za-z_][A-Za-z0-9_]*")) {
        identifiers.add(word);
      }
    }
    return identifiers;
  }

  /** The reserved words of the twelve languages, sorted and without duplicates. */
  static Set<String> reservedWords() throws IOException {
    TreeSet<String> words = new TreeSet<>();
    for (String file : RESERVED_WORD_FILES) {
      String resource = "/reserved-words/" + file;
      try (InputStream in = ShapeMatrixGenerator.class.getResourceAsStream(resource)) {
        if (in == null) {
          throw new IllegalStateException("missing reserved-word resource " + resource);
        }
        try (BufferedReader reader =
            new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
          String line;
          while ((line = reader.readLine()) != null) {
            String word = line.trim();
            if (!word.isEmpty() && !word.startsWith("#")) {
              words.add(word);
            }
          }
        }
      }
    }
    return words;
  }
}
