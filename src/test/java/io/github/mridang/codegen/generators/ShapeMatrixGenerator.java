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

/**
 * Writes the shape-matrix OpenAPI documents that etc/benchmarks/run.sh matrix and matrix32 generate
 * from. Run once: {@code ShapeMatrixGenerator <3.1|3.2> <output-file>}.
 *
 * <p>The rows come from {@link ShapeMatrixDimensions}, combined by the pairwise builder {@link
 * CoveringArray}, so every required pair of two dimension values appears in one row, and the same
 * build always gives the same document. Each row is one feature in one slot. A 3.1 document
 * carries the rows of the 26 slots that exist in 3.1; a 3.2 document carries the 30 slots, so it
 * also exercises the 3.2 constructs the parser extension supports: {@code $self}, {@code in:
 * querystring}, {@code style: cookie}, {@code itemSchema}, the query method, an additional
 * operation, {@code components.mediaTypes}, {@code components.pathItems}, {@code
 * components.parameters} references, tag kind and parent, server name, and example {@code
 * dataValue} and {@code serializedValue}.
 *
 * <p>Besides the rows, both documents carry anchor components that the features reference, the
 * exact trigger shapes of the benchmark root causes (the fixed block: a union of a free-form
 * reference and an array of it, a binary branch beside a suffixed reference, a title sibling in a
 * union, a single-branch union, a union default, a union titled like its inline branch, a long
 * component name, a dotted key, and a form body with a required and optional fields), every
 * reserved word of the twelve languages as a property name, and the doc text that breaks escaping.
 */
public final class ShapeMatrixGenerator {

  /** The server URL both documents name. */
  static final String SERVER = "https://matrix.example.com";

  /** The document identity of the 3.2 document, read by the parser as {@code $self}. */
  static final String SELF = "https://matrix.example.com/openapi/matrix32.json";

  /** The description of a plain row. */
  static final String PLAIN_DOC = "Plain description.";

  /** The title that a TITLE_CLASH row gives its schema, the same as its inline branch's title. */
  static final String TRACING_TITLE = "Tracing Configuration";

  /** The component name of the long-name fixtures; 154 characters. */
  static final String LONG_NAME = "LongSegment".repeat(14);

  /**
   * The dotted key of the fixed block; it repeats the segment "Shapes" and runs past 113 columns.
   */
  static final String DOTTED_NAME = "Shapes.Shapes." + "LongSegment".repeat(10);

  /** The media type of the 3.2 stream operation, a reference into components.mediaTypes. */
  static final String MEDIA_TYPE_REF = "#/components/mediaTypes/MatrixStream";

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
      return switch (label) {
        case "3.1" -> V31;
        case "3.2" -> V32;
        default -> throw new IllegalArgumentException("the version must be 3.1 or 3.2: " + label);
      };
    }
  }

  /**
   * Where a row landed: JSON pointers into the written document. The root is the component, path
   * item operation or webhook operation the row lives in; the feature is the schema the row's
   * feature occupies (the root itself for a component root).
   */
  record Placement(Row row, String rootPointer, String featurePointer) {}

  /**
   * A built document with its rows, the slots they use, where each row landed and the pair counts
   * of the covering array: the required pairs and the refused ones.
   */
  record Built(
      Map<String, Object> document,
      List<int[]> rows,
      List<Slot> slots,
      List<Placement> placements,
      long requiredPairs,
      long forbiddenPairs) {}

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
    if (document32) {
      referencedComponents(em);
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
      components.put("mediaTypes", obj("MatrixStream", obj("itemSchema", ref("AnchorModel"))));
      components.put("pathItems", em.pathItems);
      components.put("parameters", em.parameters);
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
            obj("kind", obj("type", "string"), "a", obj("type", "string"))));
    component(
        em,
        "AnchorCatB",
        obj(
            "type",
            "object",
            "required",
            list("kind"),
            "properties",
            obj("kind", obj("type", "string"), "b", obj("type", "integer", "format", "int64"))));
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
    component(em, "FixedRc4Single", obj("allOf", list(ref("AnchorDiscriminated"))));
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
                        "groupId", obj("type", "string"))))));
    component(em, LONG_NAME, obj("type", "string"));
    component(
        em,
        "FixedRc6Holder",
        obj("type", "object", "properties", obj("longProperty", ref(LONG_NAME))));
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
                "rc4", ref("FixedRc4Single"),
                "rc5", ref("FixedRc5Holder"),
                "rc6", ref("FixedRc6Holder"),
                "rc9", ref("FixedRc9Alias"),
                "rc10", ref("FixedRc10Default"),
                "rc11", ref("TracingConfiguration"),
                "rc11Loop", ref("AnchorUnionLoopA"),
                "rc18", ref(DOTTED_NAME),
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
   * The 3.2 references: a path item and a parameter that the parser extension reads from
   * components.pathItems and components.parameters, each referenced from a path.
   */
  private static void referencedComponents(Emitter em) {
    em.pathItems.put(
        "MatrixPathItems", obj("get", obj("operationId", "fixedPathItemGet", "responses", ok())));
    em.parameters.put(
        "MatrixLimit", obj("name", "limit", "in", "query", "schema", obj("type", "integer")));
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

  /** Places one row in its slot and returns where it landed. */
  private static Placement place(Emitter em, Row row) {
    int r = row.index();
    Map<String, Object> s = featureSchema(row);
    String base = styledName(em, row);
    String opId = operationId(em, row, base);
    String path = ROW_PATH + r;
    return switch (row.slot()) {
      case COMPONENT_ROOT -> {
        String root = component(em, unique(em, base, r), s);
        yield new Placement(row, root, root);
      }
      case PROPERTY_REQUIRED, PROPERTY_OPTIONAL, PROPERTY_READ_ONLY, PROPERTY_WRITE_ONLY -> {
        Map<String, Object> holder = obj("type", "object", "properties", obj(base, s));
        if (row.slot() == Slot.PROPERTY_REQUIRED) {
          holder.put("required", list(base));
        }
        String root = component(em, unique(em, "Holder_r" + r, r), holder);
        yield new Placement(row, root, root + pointer("properties", base));
      }
      case ARRAY_ITEM -> {
        String root = component(em, unique(em, base, r), obj("type", "array", "items", s));
        yield new Placement(row, root, root + "/items");
      }
      case NESTED_ARRAY_ITEM -> {
        Map<String, Object> inner = obj("type", "array", "items", s);
        String root = component(em, unique(em, base, r), obj("type", "array", "items", inner));
        yield new Placement(row, root, root + "/items/items");
      }
      case MAP_VALUE -> {
        String root =
            component(em, unique(em, base, r), obj("type", "object", "additionalProperties", s));
        yield new Placement(row, root, root + "/additionalProperties");
      }
      case NESTED_MAP_VALUE -> {
        Map<String, Object> inner = obj("type", "object", "additionalProperties", s);
        String root =
            component(
                em, unique(em, base, r), obj("type", "object", "additionalProperties", inner));
        yield new Placement(row, root, root + "/additionalProperties/additionalProperties");
      }
      case ONE_OF_INLINE -> {
        String root =
            component(em, unique(em, base, r), obj("oneOf", list(s, ref("AnchorModel"))));
        yield new Placement(row, root, root + "/oneOf/0");
      }
      case ONE_OF_REFERENCED -> {
        String member = component(em, unique(em, "Member_r" + r, r), s);
        String root =
            component(
                em,
                unique(em, base, r),
                obj("oneOf", list(ref(lastSegment(member)), ref("AnchorPrimitive"))));
        yield new Placement(row, root, member);
      }
      case ANY_OF_INLINE -> {
        String root =
            component(em, unique(em, base, r), obj("anyOf", list(s, ref("AnchorModel"))));
        yield new Placement(row, root, root + "/anyOf/0");
      }
      case ANY_OF_REFERENCED -> {
        String member = component(em, unique(em, "Member_r" + r, r), s);
        String root =
            component(
                em,
                unique(em, base, r),
                obj("anyOf", list(ref(lastSegment(member)), ref("AnchorPrimitive"))));
        yield new Placement(row, root, member);
      }
      case ALL_OF_INLINE -> {
        String root =
            component(em, unique(em, base, r), obj("allOf", list(s, ref("AnchorModel"))));
        yield new Placement(row, root, root + "/allOf/0");
      }
      case ALL_OF_REFERENCED -> {
        String member = component(em, unique(em, "Member_r" + r, r), s);
        String root =
            component(em, unique(em, base, r), obj("allOf", list(ref(lastSegment(member)))));
        yield new Placement(row, root, member);
      }
      case DISCRIMINATOR_CHILD -> {
        String root =
            component(em, unique(em, base, r), obj("allOf", list(ref("AnchorCatA"), s)));
        yield new Placement(row, root, root + "/allOf/1");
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
          operation(
              em, row, path, "post", opId, base, null, requestBody("multipart/form-data", s));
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
        yield new Placement(
            row,
            pointer("webhooks", opId, "post"),
            pointer(
                "webhooks", opId, "post", "requestBody", "content", "application/json", "schema"));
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
          operation(
              em, row, path, "query", opId, base, null, requestBody("application/json", s));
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
                "schema"));
      }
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
    s.put("description", row.escaped() ? DOC : PLAIN_DOC);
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
    int r = row.index();
    return switch (row.name()) {
      case PLAIN -> "Item";
      case RESERVED_WORD -> em.reserved.get(r % em.reserved.size());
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

  /** The last segment of a pointer, which is the component name. */
  private static String lastSegment(String pointer) {
    return pointer.substring(pointer.lastIndexOf('/') + 1).replace("~1", "/").replace("~0", "~");
  }

  /** A JSON pointer built from segments, each escaped as RFC 6901 requires. */
  static String pointer(String... segments) {
    StringBuilder out = new StringBuilder();
    for (String segment : segments) {
      out.append('/').append(segment.replace("~", "~0").replace("/", "~1"));
    }
    return out.toString();
  }

  /** Writes an operation under a path and method, and returns where its schema lives. */
  private static Placement operation(
      Emitter em,
      Row row,
      String path,
      String method,
      String opId,
      String summary,
      List<Object> parameters,
      Map<String, Object> requestBody) {
    return operation(em, row, path, method, opId, summary, parameters, requestBody, ok());
  }

  private static Placement operation(
      Emitter em,
      Row row,
      String path,
      String method,
      String opId,
      String summary,
      List<Object> parameters,
      Map<String, Object> requestBody,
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
    return new Placement(row, root, featurePointer(row, root));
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
            "exclusiveMinimum")) {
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
