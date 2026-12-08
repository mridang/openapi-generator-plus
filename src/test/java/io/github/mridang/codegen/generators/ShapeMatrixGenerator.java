package io.github.mridang.codegen.generators;

import io.swagger.v3.core.util.Json;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Writes the shape-matrix OpenAPI 3.0 document that etc/benchmarks/run.sh matrix generates from.
 *
 * <p>One document combines every container shape (an array or a map, nested to depth three, in
 * every combination) with every leaf shape; every reserved word of the twelve languages as a
 * property name; the built-in, SDK-own, case-variant and inline-generated-looking names as schema
 * names; enum values that differ only by case, contain spaces, start with a digit, hold symbols or
 * are empty; and doc text that carries the characters which break comments and strings. Run once:
 * {@code ShapeMatrixGenerator <output-file>}.
 */
public final class ShapeMatrixGenerator {

  /** Doc text with the characters that break comments, strings and templates in some language. */
  static final String DOC =
      "Doc with `backticks`, \"quotes\", a */ closer, back\\slash, $dollar, #{interp}, @at, "
          + "<b>tag</b>, unicode é 漢字 🙂";

  private static final List<Object> ENUM_VALUES =
      Arrays.asList(
          "Open",
          "open",
          "OPEN",
          "has space",
          "1leading",
          "sym!@#",
          "",
          "a-b",
          "$dollar",
          "unicode-é");

  /** Container paths: A is an array, M is a map; the first letter is the outermost container. */
  private static final String[] PATHS = {
    "A", "M", "AA", "AM", "MA", "MM", "AAA", "AAM", "AMA", "AMM", "MAA", "MAM", "MMA", "MMM"
  };

  private static final String[] RESERVED_WORD_FILES = {
    "csharp-ca1716.txt", "csharp.txt", "dart.txt", "elixir.txt", "go.txt", "java.txt",
    "kotlin.txt", "node.txt", "php.txt", "python.txt", "ruby.txt", "rust.txt", "swift.txt"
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
    "InlineObject", "inline_object", "InlineResponse200", "inline_response_200", "RequestBody",
    "request_body", "ListStringsResponse", "list_strings_response"
  };

  private static final String[] CASE_FIELD_NAMES = {
    "name", "Name", "NAME", "nAmE", "_name", "name_", "__proto__", "constructor", "prototype",
    "then", "toJSON", "1st", "a-b"
  };

  private static final int FIELDS_PER_OBJECT = 100;

  private ShapeMatrixGenerator() {}

  public static void main(String[] args) throws IOException {
    if (args.length != 1) {
      System.err.println("usage: ShapeMatrixGenerator <output-file>");
      System.exit(2);
    }
    Path out = Path.of(args[0]).toAbsolutePath();
    Path parent = out.getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Json.mapper().writerWithDefaultPrettyPrinter().writeValue(out.toFile(), document());
  }

  /** The whole document: paths, then components. */
  static Map<String, Object> document() throws IOException {
    Map<String, Object> schemas = new LinkedHashMap<>();
    Map<String, Object> leaves = leaves(schemas);
    shapes(schemas, leaves);
    shapeIndex(schemas, leaves);
    reservedWordFields(schemas, leaves);
    nameComponents(schemas, BUILT_IN_TYPE_NAMES);
    nameComponents(schemas, SDK_OWN_TYPE_NAMES);
    nameComponents(schemas, CASE_VARIANT_NAMES);
    nameComponents(schemas, INLINE_LIKE_NAMES);
    Map<String, Object> caseFields = new LinkedHashMap<>();
    for (String field : CASE_FIELD_NAMES) {
      caseFields.put(field, leaves.get("string"));
    }
    schemas.put("CaseFields", obj("type", "object", "description", DOC, "properties", caseFields));

    Map<String, Object> doc = new LinkedHashMap<>();
    doc.put("openapi", "3.0.3");
    doc.put("info", obj("title", "Shape Matrix API", "version", "1.0.0", "description", DOC));
    doc.put("servers", list(obj("url", "https://matrix.example.com")));
    doc.put("paths", paths(leaves));
    doc.put("components", obj("schemas", schemas));
    return doc;
  }

  /** The leaf shapes: scalars, formats, enums, references, combinators, objects and nullables. */
  private static Map<String, Object> leaves(Map<String, Object> schemas) {
    schemas.put("MatrixEnum", obj("type", "string", "description", DOC, "enum", ENUM_VALUES));
    schemas.put(
        "MatrixModel",
        obj(
            "type",
            "object",
            "description",
            DOC,
            "properties",
            obj(
                "id", obj("type", "string"),
                "count", obj("type", "integer", "format", "int64"),
                "when", obj("type", "string", "format", "date-time"),
                "flags", obj("type", "array", "items", obj("type", "boolean")))));
    schemas.put(
        "MatrixOther",
        obj("type", "object", "properties", obj("kind", obj("type", "string"))));
    schemas.put(
        "MatrixOneOf",
        obj("description", DOC, "oneOf", list(ref("MatrixModel"), ref("MatrixOther"))));
    schemas.put(
        "MatrixAnyOf",
        obj(
            "description",
            DOC,
            "anyOf",
            list(ref("MatrixModel"), obj("type", "object", "additionalProperties", true))));
    schemas.put("DeprecatedThing", obj("type", "string", "deprecated", true, "description", DOC));

    Map<String, Object> leaves = new LinkedHashMap<>();
    leaves.put("string", obj("type", "string", "description", DOC));
    leaves.put("integer", obj("type", "integer", "format", "int64"));
    leaves.put("int32", obj("type", "integer", "format", "int32"));
    leaves.put("number", obj("type", "number", "format", "double"));
    leaves.put("boolean", obj("type", "boolean"));
    leaves.put("dateTime", obj("type", "string", "format", "date-time"));
    leaves.put("date", obj("type", "string", "format", "date"));
    leaves.put("binary", obj("type", "string", "format", "binary"));
    leaves.put("byte", obj("type", "string", "format", "byte"));
    leaves.put("inlineEnum", obj("type", "string", "enum", ENUM_VALUES));
    leaves.put("enumRef", ref("MatrixEnum"));
    leaves.put("modelRef", ref("MatrixModel"));
    leaves.put("oneOf", ref("MatrixOneOf"));
    leaves.put("anyOfFree", ref("MatrixAnyOf"));
    leaves.put("freeObject", obj("type", "object", "additionalProperties", true));
    leaves.put("emptyObject", obj("type", "object"));
    leaves.put("nullString", obj("type", "string", "nullable", true));
    leaves.put("nullInteger", obj("type", "integer", "nullable", true));
    leaves.put("nullInlineEnum", obj("type", "string", "enum", ENUM_VALUES, "nullable", true));
    leaves.put("nullModelRef", obj("allOf", list(ref("MatrixModel")), "nullable", true));
    leaves.put(
        "nullFreeObject",
        obj("type", "object", "additionalProperties", true, "nullable", true));
    return leaves;
  }

  /** Every leaf wrapped in every container path: 14 component schemas per leaf. */
  private static void shapes(Map<String, Object> schemas, Map<String, Object> leaves) {
    for (Map.Entry<String, Object> leaf : leaves.entrySet()) {
      for (String path : PATHS) {
        Object schema = leaf.getValue();
        for (int i = path.length() - 1; i >= 0; i--) {
          schema =
              path.charAt(i) == 'A'
                  ? obj("type", "array", "items", schema)
                  : obj("type", "object", "additionalProperties", schema);
        }
        schemas.put(shapeName(leaf.getKey(), path), schema);
      }
    }
  }

  /** One object whose properties reach every shape, so every container is generated. */
  private static void shapeIndex(Map<String, Object> schemas, Map<String, Object> leaves) {
    Map<String, Object> properties = new LinkedHashMap<>();
    for (String key : leaves.keySet()) {
      for (String path : PATHS) {
        properties.put(shapeName(key, path), ref(shapeName(key, path)));
      }
    }
    schemas.put(
        "ShapeIndex", obj("type", "object", "description", DOC, "properties", properties));
  }

  /** Every reserved word of the twelve languages as a property name, spread over objects. */
  private static void reservedWordFields(Map<String, Object> schemas, Map<String, Object> leaves)
      throws IOException {
    List<String> words = new ArrayList<>(reservedWords());
    List<Object> leafList = new ArrayList<>(leaves.values());
    int objects = (words.size() + FIELDS_PER_OBJECT - 1) / FIELDS_PER_OBJECT;
    for (int o = 0; o < objects; o++) {
      Map<String, Object> properties = new LinkedHashMap<>();
      int end = Math.min(words.size(), (o + 1) * FIELDS_PER_OBJECT);
      for (int i = o * FIELDS_PER_OBJECT; i < end; i++) {
        properties.put(words.get(i), leafList.get(i % leafList.size()));
      }
      schemas.put(
          "ReservedWordFields" + (o + 1),
          obj("type", "object", "description", DOC, "properties", properties));
    }
  }

  /** A component for each name, with one string property. */
  private static void nameComponents(Map<String, Object> schemas, String[] names) {
    for (String name : names) {
      schemas.put(
          name,
          obj(
              "type",
              "object",
              "description",
              DOC,
              "properties",
              obj("value", obj("type", "string"))));
    }
  }

  /** One operation per leaf group, with every parameter kind in the same leaf shape. */
  private static Map<String, Object> paths(Map<String, Object> leaves) {
    Map<String, Object> paths = new LinkedHashMap<>();
    paths.put(
        "/shapes/index",
        obj(
            "get",
            obj(
                "operationId",
                "getShapeIndex",
                "description",
                DOC,
                "tags",
                list("shapes"),
                "responses",
                response(ref("ShapeIndex")))));
    for (Map.Entry<String, Object> leaf : leaves.entrySet()) {
      String key = leaf.getKey();
      Object schema = leaf.getValue();
      List<Object> params =
          list(
              obj("name", "id", "in", "path", "required", true, "description", DOC,
                  "schema", schema),
              obj("name", "required_q", "in", "query", "required", true, "schema", schema),
              obj("name", "optional_q", "in", "query", "required", false, "schema", schema),
              obj("name", "legacy_q", "in", "query", "required", false, "deprecated", true,
                  "schema", ref("DeprecatedThing")),
              obj("name", "deprecated_leaf", "in", "query", "required", false, "deprecated",
                  true, "schema", schema),
              obj("name", "X-Required", "in", "header", "required", true, "schema", schema),
              obj("name", "X-Optional", "in", "header", "required", false, "schema", schema));
      paths.put(
          "/leaves/" + key + "/{id}",
          obj(
              "get",
              obj(
                  "operationId",
                  "get" + capitalise(key) + "Leaf",
                  "description",
                  DOC,
                  "tags",
                  list("leaves"),
                  "parameters",
                  params,
                  "responses",
                  response(ref(shapeName(key, "AM"))))));
    }
    return paths;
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

  private static Map<String, Object> response(Object schema) {
    return obj(
        "200",
        obj(
            "description",
            "ok",
            "content",
            obj("application/json", obj("schema", schema))));
  }

  private static String shapeName(String leafKey, String path) {
    return "Shape" + capitalise(leafKey) + "_" + path;
  }

  private static String capitalise(String word) {
    return Character.toUpperCase(word.charAt(0)) + word.substring(1);
  }

  private static Map<String, Object> ref(String component) {
    return obj("$ref", "#/components/schemas/" + component);
  }

  private static List<Object> list(Object... items) {
    return new ArrayList<>(Arrays.asList(items));
  }

  /** An ordered map from alternating keys and values. */
  private static Map<String, Object> obj(Object... keysAndValues) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i < keysAndValues.length; i += 2) {
      map.put((String) keysAndValues[i], keysAndValues[i + 1]);
    }
    return map;
  }
}
