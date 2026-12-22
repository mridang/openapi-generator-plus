package io.github.mridang.codegen.generators;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;

/**
 * The catalogues the shape matrix is derived from, held as data, with the one rule that makes a
 * combination invalid.
 *
 * <p>A matrix row is one schema feature placed in one slot of the OpenAPI grammar, with one name
 * style for the artifact that holds it and four modifiers that are each on or off. The seven
 * parameters, in covering-array order, are:
 *
 * <ol>
 *   <li>{@link Feature}: 72 schema features, every type and format the generator maps (see
 *       docs/types.md), enums of strings, integers, booleans (one value and two) and numbers,
 *       constants, unions with and without a discriminator, references (including references to
 *       suffixed component keys, to boolean enums and to named scalar aliases of string, integer
 *       and formatted string), recursion (self, through a union variant and between two objects),
 *       containers with bounds, maps with additionalProperties true, free-form objects,
 *       schema-level examples, exclusive bounds in both directions, nullable type arrays and allOf
 *       over one reference to a union of each kind;
 *   <li>{@link Slot}: 26 places in a 3.1 document (30 in a 3.2 document): component root, object
 *       property (required, optional, read-only, write-only), array item, nested array item, map
 *       value, nested map value, oneOf, anyOf and allOf members (inline and referenced),
 *       discriminator child, query (required and optional), path, header and cookie parameters,
 *       request body (json, form, multipart), response body, webhook payload; the 3.2 slots add
 *       querystring, streamed item (itemSchema), the query method and an additional operation;
 *   <li>{@link NameStyle}: 14 name styles: plain, reserved words, built-in type names, SDK-own
 *       type names, case variants, inline-looking names, hyphen suffixes, dotted segments,
 *       digit-leading names, numeric suffixes, unicode, names over 118 and over 140 characters,
 *       and a title that clashes with the name. At an operation or webhook slot the name is also
 *       the operationId or the webhook key, so it reaches a generated identifier; at a parameter
 *       slot it is the parameter name; at a property slot it is the property key; at a union
 *       member slot it is the member's component key, so a renamed variant reaches the union;
 *   <li>the modifiers {@code nullable} (anyOf with null), {@code defaulted} (a default value on the
 *       feature), {@code deprecated} and {@code escaped} (doc text full of escape-breaking
 *       characters instead of plain text). Each is 0 or 1.
 * </ol>
 *
 * <p>The only rule is {@link #allowed}: a unicode name cannot be a component key, a path template
 * segment, a header or a cookie name, so it is refused at those slots. Those {@value
 * #REJECTED_SLOTS_3_1} pairs of unicode with a rejecting slot are excluded from the required pairs
 * and counted by the test, never dropped silently. Every other pair is required. With that count,
 * a 3.1 document has 4149 required pairs and a 3.2 document 4525. These totals come from the sizes
 * of the catalogues: the sum over every two parameters of the product of their domains, less the
 * refused pairs. Each feature value adds 48 pairs to a 3.1 document and 52 to a 3.2 document, the
 * sizes of the other parameters.
 *
 * <p>A covering array guarantees that each required pair appears in some row. It does not
 * guarantee three-way shapes, so the exact trigger shapes of the benchmark root causes and the
 * multi-feature shapes of the gap list are written out once in {@code ShapeMatrixGenerator}, in a
 * fixed block both documents carry ("fixed block" below names the component).
 *
 * <p>Coverage of the benchmark root causes (RC-1 to RC-15 of the analysis in the benchmark
 * scratchpad). Each entry names the dimensions that cover it, then the fixed-block component that
 * writes the exact shape. An entry the grammar matrix does not produce is marked "not covered".
 *
 * <ul>
 *   <li>RC-1 array items and $ref free-form maps lose the map type: {@code
 *       ARRAY_OF_FREE_OBJECT_REF}, {@code REF_FREE_OBJECT} and {@code FREE_FORM_OBJECT} at {@code
 *       ARRAY_ITEM}, {@code ONE_OF_INLINE} and {@code ONE_OF_REFERENCED}; fixed block {@code
 *       FixedRc1Union}.
 *   <li>RC-2 union member names come from the untyped list: {@code ANY_OF_REF_PAIR}, {@code
 *       ONE_OF_PRIMITIVES} and {@code ARRAY_OF_UNION} at {@code ONE_OF_REFERENCED} and {@code
 *       ANY_OF_REFERENCED} with {@code HYPHEN_SUFFIX}, {@code DOT_SEGMENT}, {@code DIGIT_LEADING}
 *       and {@code NUMERIC_SUFFIX}, so the variant itself carries the styled name; fixed blocks
 *       {@code FixedRc2Binary} and {@code FixedRc2Array}.
 *   <li>RC-3 null schema name from a $ref with sibling title: {@code REF_WITH_SIBLINGS} at {@code
 *       ONE_OF_INLINE} and {@code ANY_OF_INLINE}; fixed blocks {@code FixedRc3Sibling} (no
 *       discriminator) and {@code FixedRc3Discriminated} (with one).
 *   <li>RC-4 allOf with one $ref to a union: {@code ALL_OF_SINGLE_REF_UNION} at {@code
 *       COMPONENT_ROOT} and {@code ALL_OF_REFERENCED}; fixed block {@code FixedRc4Single}.
 *   <li>RC-5 empty enumRawType for a nullable anyOf enum $ref: {@code ANY_OF_ENUM_REF_NULL} and
 *       {@code ENUM_REF_SUFFIXED} with {@code nullable}; fixed block {@code FixedRc5Holder}.
 *   <li>RC-6 formatter before the line-length guard: {@code LONG_OVER_118} and {@code
 *       LONG_OVER_140} at every slot; fixed blocks {@code FixedRc6Holder} and {@code
 *       FixedShapes.rc18}.
 *   <li>RC-6b Kotlin template gaps: a template defect, not a grammar shape; not covered.
 *   <li>RC-6c property wrap uses the type length: fixed block {@code FixedRc6Holder} (a property
 *       whose type name is 154 characters).
 *   <li>RC-7a nullable map with extra keywords: {@code NULLABLE_OBJECT_MAP} (with propertyNames,
 *       minProperties and maxProperties) at {@code PROPERTY_OPTIONAL}.
 *   <li>RC-7b discriminator required under an allOf parent: {@code ONE_OF_DISCRIMINATOR_NO_MAPPING}
 *       at {@code DISCRIMINATOR_CHILD}.
 *   <li>RC-8 zstd in the PHP analysis image: an environment defect, not a grammar shape; not
 *       covered.
 *   <li>RC-9 single-branch oneOf alias: fixed block {@code FixedRc9Alias}, and {@code
 *       ONE_OF_DISCRIMINATED_REF} at {@code COMPONENT_ROOT}.
 *   <li>RC-10 union default written as a literal: {@code ONE_OF_PRIMITIVES}, {@code
 *       ANY_OF_REF_PAIR} and {@code ONE_OF_DISCRIMINATED_REF} with {@code defaulted}; fixed block
 *       {@code FixedRc10Default}.
 *   <li>RC-11 union variant titled like its union, and a cycle through a variant: {@code
 *       ONE_OF_INLINE_OBJECT_TITLED} with {@code TITLE_CLASH}, {@code UNION_VARIANT_RECURSION} and
 *       {@code SELF_RECURSIVE_REF}; fixed blocks {@code TracingConfiguration} and {@code
 *       AnchorUnionLoopA}.
 *   <li>RC-12 form bodies with required and optional fields: {@code REQUEST_BODY_FORM} and {@code
 *       REQUEST_BODY_MULTIPART}; fixed block {@code FixedForm} at {@code /forms/mixed}.
 *   <li>RC-13 unnamed inline enum array items: {@code ENUM_STRING} at {@code ARRAY_ITEM}.
 *   <li>RC-14 named scalar alias used in a container gets no class: {@code REF_SCALAR_ALIAS} at
 *       {@code ARRAY_ITEM}, {@code NESTED_ARRAY_ITEM}, {@code MAP_VALUE} and {@code
 *       NESTED_MAP_VALUE}; fixed block {@code FixedRc14Alias}, which holds the direct property,
 *       the array items, the uniqueItems set, the map value, the array of maps, the map of arrays
 *       and the integer and formatted aliases of one model.
 *   <li>RC-15 single-valued inline boolean enum in a struct that derives Eq and Hash: {@code
 *       ENUM_BOOLEAN_SINGLE} (enum [true]) at {@code PROPERTY_REQUIRED}; the struct in a Set is
 *       written only in the fixed blocks {@code FixedRc15Enum} and {@code FixedRc15Set}.
 * </ul>
 *
 * <p>The gap list of the benchmark analysis (its section "Gaps in the shape matrix", 24 numbered
 * gaps; its header says sixteen, which the list does not match). Gap 12 is a gate that no matrix
 * dimension can express, so it has no row. Each other gap maps to its dimensions and its fixed
 * block.
 *
 * <ul>
 *   <li>Gap 1 (union member kinds: arrays of primitives, objects, free-form objects and inline
 *       discriminated oneOf, and primitives mixed with a $ref): {@code ONE_OF_PRIMITIVES}, {@code
 *       ARRAY_OF_UNION} and {@code ARRAY_OF_FREE_OBJECT_REF} at the union slots; fixed blocks
 *       {@code FixedRc1Union} and {@code FixedRc2Array}.
 *   <li>Gap 2 (free-form object by $ref against inline, as items and as a oneOf branch): {@code
 *       REF_FREE_OBJECT} and {@code FREE_FORM_OBJECT} at {@code ARRAY_ITEM} and {@code
 *       ONE_OF_INLINE}; fixed block {@code FixedRc1Union}.
 *   <li>Gap 3 (suffixed, hyphenated or dotted component key, with and without a base twin): {@code
 *       REF_MODEL_SUFFIXED} (twin of {@code AnchorModel}), {@code ENUM_REF_SUFFIXED} (twin of
 *       {@code AnchorEnum}) and the {@code HYPHEN_SUFFIX} and {@code DOT_SEGMENT} names.
 *   <li>Gap 4 (names over about 118 and 140 columns, for models and union accessors): {@code
 *       LONG_OVER_118} and {@code LONG_OVER_140} at every slot.
 *   <li>Gap 5 ($ref with sibling keywords inside oneOf and anyOf, with and without a
 *       discriminator): {@code REF_WITH_SIBLINGS} at {@code ONE_OF_INLINE} and {@code
 *       ANY_OF_INLINE}; fixed blocks {@code FixedRc3Sibling} and {@code FixedRc3Discriminated}.
 *   <li>Gap 6 (allOf of one $ref to a oneOf or anyOf, with and without a discriminator, and a chain
 *       two levels deep): {@code ALL_OF_SINGLE_REF_UNION} (discriminated oneOf), {@code
 *       ALL_OF_SINGLE_REF_ONE_OF} and {@code ALL_OF_SINGLE_REF_ANY_OF} at {@code
 *       ALL_OF_REFERENCED} and {@code COMPONENT_ROOT}; fixed blocks {@code FixedRc4Single} and
 *       {@code FixedRc4Chain} (an allOf of an allOf).
 *   <li>Gap 7 (discriminator in each oneOf variant, required, under an allOf parent): {@code
 *       ONE_OF_DISCRIMINATOR_NO_MAPPING} at {@code DISCRIMINATOR_CHILD}; fixed block {@code
 *       FixedRc7Union}, a union whose variants each carry their own discriminator.
 *   <li>Gap 8 (typed nullable map as an optional inline property, with propertyNames and min or
 *       max properties): {@code NULLABLE_OBJECT_MAP} at {@code PROPERTY_OPTIONAL}.
 *   <li>Gap 9 (anyOf of an enum $ref and null): {@code ANY_OF_ENUM_REF_NULL}.
 *   <li>Gap 10 (two oneOf variants with the same property and different enum values): the
 *       anchors {@code AnchorCatA} (kind is "a") and {@code AnchorCatB} (kind is "b"), reached by
 *       {@code ONE_OF_DISCRIMINATED_REF}, {@code ONE_OF_DISCRIMINATOR_NO_MAPPING} and {@code
 *       ALL_OF_SINGLE_REF_UNION}; fixed blocks {@code FixedRc2Array} and {@code FixedRc4Single}.
 *   <li>Gap 11 (model-level required lists): {@code PROPERTY_REQUIRED} (the holder's required
 *       list); fixed block {@code FixedForm}.
 *   <li>Gap 12 (every leaf through a formatter and a parser): every row is emitted in both
 *       documents; the benchmark run is the gate, so there is no dimension for it.
 *   <li>Gap 13 (default on leaves, including a oneOf with scalar branches): {@code defaulted} with
 *       every feature; fixed block {@code FixedRc10Default}.
 *   <li>Gap 14 (a renamed union member, by hyphen, dot, dedup suffix or reserved word, mixed with a
 *       clean name): the name styles at {@code ONE_OF_REFERENCED} and {@code ANY_OF_REFERENCED},
 *       where the member keeps the styled name beside the clean {@code AnchorPrimitive}; fixed
 *       block {@code FixedRc2Binary}.
 *   <li>Gap 15 (inline object variant titled like its union): {@code ONE_OF_INLINE_OBJECT_TITLED}
 *       with {@code TITLE_CLASH}; fixed block {@code TracingConfiguration}.
 *   <li>Gap 16 (union cycle through a variant with no property between): {@code
 *       UNION_VARIANT_RECURSION}; fixed block {@code AnchorUnionLoopA}.
 *   <li>Gap 17 (form body with a required scalar and optional fields, a POST with query and form
 *       fields together): {@code REQUEST_BODY_FORM} and {@code QUERY_OPTIONAL}; fixed block {@code
 *       FixedForm} at {@code /forms/mixed}.
 *   <li>Gap 18 (dotted key that repeats a segment, over 113 columns): fixed block {@code
 *       FixedShapes.rc18}.
 *   <li>Gap 19 (property type over 100 characters, declaration over 140 columns): fixed block
 *       {@code FixedRc6Holder}, which holds the long property beside a short one.
 *   <li>Gap 20 (array of an inline enum with no component name): {@code ENUM_STRING} at {@code
 *       ARRAY_ITEM}.
 *   <li>Gap 21 (named scalar alias with a $ref in every container path, and as a map value): {@code
 *       REF_SCALAR_ALIAS}, {@code REF_INTEGER_ALIAS} (no enum) and {@code REF_FORMATTED_ALIAS} (a
 *       format and a pattern) at {@code ARRAY_ITEM}, {@code NESTED_ARRAY_ITEM}, {@code MAP_VALUE}
 *       and {@code NESTED_MAP_VALUE}; fixed block {@code FixedRc14Alias}, which also holds an
 *       array of maps (AM) and a map of arrays (MA) of the string alias.
 *   <li>Gap 22 (a uniqueItems set): {@code ARRAY_UNIQUE_ITEMS} at every slot, and the set of a
 *       named alias in {@code FixedRc14Alias}.
 *   <li>Gap 23 (a $ref to a named scalar alias as a direct property and as container items in the
 *       same model): fixed block {@code FixedRc14Alias}.
 *   <li>Gap 24 (boolean enums, including the single value enum [true], and number enums, inline and
 *       behind a $ref, inside an object in a Set): {@code ENUM_BOOLEAN_SINGLE}, {@code
 *       ENUM_BOOLEAN}, {@code ENUM_NUMBER} and {@code ENUM_REF_BOOLEAN} (the component {@code
 *       AnchorBoolean}); fixed blocks {@code FixedRc15Enum} and {@code FixedRc15Set}.
 * </ul>
 *
 * <p>Design-list keywords with no gap number: {@code SCHEMA_EXAMPLES}, {@code ARRAY_BOUNDS}
 * (minItems and maxItems), {@code OBJECT_BOUNDS} (minProperties and maxProperties), {@code
 * NUMBER_EXCLUSIVE} (exclusiveMinimum), {@code NUMBER_EXCLUSIVE_MAXIMUM} (exclusiveMaximum), {@code
 * MAP_EMPTY_SCHEMA} (additionalProperties {}), {@code MUTUAL_RECURSION_REF} (two objects that name
 * each other), the formats {@code STRING_BYTE}, {@code STRING_TIME}, {@code STRING_EMAIL}, {@code
 * STRING_HOSTNAME}, {@code STRING_IPV6}, {@code NUMBER_PLAIN} and {@code NUMBER_DECIMAL}, and the
 * 3.2 references in the fixed block of {@code referencedComponents}: a $ref to
 * components.pathItems, a $ref to components.parameters, a querystring parameter in components, a
 * $ref to the document's own absolute $self URL, and a relative $ref that resolves against $self
 * to the same document.
 *
 * <p>Each feature carries a fact list. A fact such as {@code format:date} must be in the parsed
 * feature, and a fact that starts with {@code !} names a key the parsed feature must not carry,
 * such as {@code !format}. Negative facts are what stop one feature standing in for another whose
 * facts it happens to contain.
 */
final class ShapeMatrixDimensions {

  /** The number of slots a unicode name is refused at, in a 3.1 document. */
  static final int REJECTED_SLOTS_3_1 = 15;

  /** Parameter index of the feature. */
  static final int FEATURE = 0;

  /** Parameter index of the slot. */
  static final int SLOT = 1;

  /** Parameter index of the name style. */
  static final int NAME = 2;

  /** Parameter index of the nullable modifier. */
  static final int NULLABLE = 3;

  /** Parameter index of the default modifier. */
  static final int DEFAULTED = 4;

  /** Parameter index of the deprecated modifier. */
  static final int DEPRECATED = 5;

  /** Parameter index of the escaped-description modifier. */
  static final int ESCAPED = 6;

  /** Doc text with the characters that break comments, strings and templates in some language. */
  static final String DOC =
      "Doc with `backticks`, \"quotes\", a */ closer, back\\slash, $dollar, #{interp}, @at, "
          + "<b>tag</b>, unicode é 漢字 🙂";

  /** The enum members: mixed case, case-only clashes, spaces, digits, symbols and empty. */
  static final List<Object> ENUM_VALUES =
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
          "unicode-é",
          "class",
          "null");

  /** The prefix of a reference into this document's schemas. */
  static final String SCHEMA_REF = "#/components/schemas/";

  private ShapeMatrixDimensions() {}

  /** Builds an ordered object from alternating keys and values. */
  static Map<String, Object> obj(Object... keysAndValues) {
    Map<String, Object> map = new LinkedHashMap<>();
    for (int i = 0; i < keysAndValues.length; i += 2) {
      map.put((String) keysAndValues[i], keysAndValues[i + 1]);
    }
    return map;
  }

  /** A mutable list of the given items; an item may be null, as the enum that holds null needs. */
  static List<Object> list(@Nullable Object... items) {
    return new ArrayList<>(Arrays.asList(items));
  }

  /** A reference to a component schema of this document. */
  static Map<String, Object> ref(String component) {
    return obj("$ref", SCHEMA_REF + component);
  }

  /**
   * The schema features: 72 values. Each one builds a fresh schema, carries a default value of its
   * own type, and lists the facts the parsed model must still carry (see {@link Row}). A fact that
   * starts with {@code !} is a key the parsed model must not carry.
   */
  @SuppressWarnings("ImmutableEnumChecker") // holds a supplier of fresh schemas, read only
  enum Feature {
    STRING(
        () -> obj("type", "string"),
        "text",
        "type:string",
        "!format",
        "!pattern",
        "!minLength",
        "!maxLength",
        "!enum",
        "!const"),
    STRING_DATE(() -> obj("type", "string", "format", "date"), "2026-01-02", "format:date"),
    STRING_DATE_TIME(
        () -> obj("type", "string", "format", "date-time"),
        "2026-01-02T03:04:05Z",
        "format:date-time"),
    STRING_DURATION(() -> obj("type", "string", "format", "duration"), "P1D", "format:duration"),
    STRING_UUID(
        () -> obj("type", "string", "format", "uuid"),
        "00000000-0000-0000-0000-000000000000",
        "format:uuid"),
    STRING_BINARY(() -> obj("type", "string", "format", "binary"), "x", "format:binary"),
    STRING_URI(() -> obj("type", "string", "format", "uri"), "https://example.com/a", "format:uri"),
    STRING_IPV4(() -> obj("type", "string", "format", "ipv4"), "127.0.0.1", "format:ipv4"),
    STRING_CUSTOM_FORMAT(
        () -> obj("type", "string", "format", "x-custom-id"), "abc", "format:x-custom-id"),
    STRING_DECIMAL(() -> obj("type", "string", "format", "decimal"), "1.50", "format:decimal"),
    STRING_BYTE(() -> obj("type", "string", "format", "byte"), "eA==", "format:byte"),
    STRING_TIME(() -> obj("type", "string", "format", "time"), "03:04:05", "format:time"),
    STRING_EMAIL(
        () -> obj("type", "string", "format", "email"), "a@example.com", "format:email"),
    STRING_HOSTNAME(
        () -> obj("type", "string", "format", "hostname"), "example.com", "format:hostname"),
    STRING_IPV6(() -> obj("type", "string", "format", "ipv6"), "::1", "format:ipv6"),
    STRING_CONSTRAINED(
        () -> obj("type", "string", "minLength", 2, "maxLength", 9, "pattern", "^[a-z]+$"),
        "abc",
        "type:string",
        "pattern",
        "minLength",
        "maxLength"),
    INTEGER_INT32(
        () -> obj("type", "integer", "format", "int32", "minimum", 1, "maximum", 99),
        3,
        "type:integer",
        "format:int32",
        "minimum",
        "maximum"),
    INTEGER_INT64(
        () -> obj("type", "integer", "format", "int64"), 3, "type:integer", "format:int64"),
    INTEGER_PLAIN(() -> obj("type", "integer"), 0, "type:integer", "!format", "!enum"),
    NUMBER_FLOAT(() -> obj("type", "number", "format", "float"), 1.5, "format:float"),
    NUMBER_DOUBLE(
        () -> obj("type", "number", "format", "double", "multipleOf", 0.5),
        2.5,
        "format:double",
        "multipleOf"),
    NUMBER_PLAIN(() -> obj("type", "number"), 1.25, "type:number", "!format", "!enum"),
    NUMBER_DECIMAL(() -> obj("type", "number", "format", "decimal"), 1.5, "format:decimal"),
    NUMBER_EXCLUSIVE(
        () -> obj("type", "number", "exclusiveMinimum", 0), 1.5, "type:number", "exclusiveMinimum"),
    NUMBER_EXCLUSIVE_MAXIMUM(
        () -> obj("type", "number", "exclusiveMaximum", 9),
        1.5,
        "type:number",
        "exclusiveMaximum"),
    BOOLEAN(() -> obj("type", "boolean"), true, "type:boolean", "!enum"),
    ENUM_STRING(() -> obj("type", "string", "enum", ENUM_VALUES), "Open", "enum", "type:string"),
    ENUM_INTEGER(() -> obj("type", "integer", "enum", list(1, 2, 3)), 1, "enum", "type:integer"),
    ENUM_BOOLEAN_SINGLE(
        () -> obj("type", "boolean", "enum", list(true)), true, "enum", "type:boolean"),
    ENUM_BOOLEAN(
        () -> obj("type", "boolean", "enum", list(true, false)), true, "enum", "type:boolean"),
    ENUM_NUMBER(() -> obj("type", "number", "enum", list(1.5, 2.5)), 1.5, "enum", "type:number"),
    CONST(() -> obj("type", "string", "const", "fixed"), "fixed", "type:string", "const"),
    ENUM_REF(() -> ref("AnchorEnum"), "alpha", "ref:AnchorEnum"),
    ENUM_REF_SUFFIXED(() -> ref("AnchorEnum-2"), "Open", "ref:AnchorEnum-2"),
    ENUM_REF_BOOLEAN(() -> ref("AnchorBoolean"), true, "ref:AnchorBoolean"),
    REF_MODEL(() -> ref("AnchorModel"), obj("id", "x"), "ref:AnchorModel"),
    REF_MODEL_SUFFIXED(() -> ref("AnchorModel-2"), obj("label", "x"), "ref:AnchorModel-2"),
    REF_SCALAR_ALIAS(() -> ref("AnchorPrimitive"), "text", "ref:AnchorPrimitive"),
    REF_INTEGER_ALIAS(() -> ref("AnchorInteger"), 3, "ref:AnchorInteger"),
    REF_FORMATTED_ALIAS(
        () -> ref("AnchorFormatted"),
        "3f2504e0-4f89-11d3-9a0c-0305e82c3301",
        "ref:AnchorFormatted"),
    REF_FREE_OBJECT(() -> ref("AnchorFreeObject"), obj("k", "v"), "ref:AnchorFreeObject"),
    REF_WITH_SIBLINGS(
        () -> obj("$ref", SCHEMA_REF + "AnchorModel", "title", "Titled"),
        obj("id", "x"),
        "ref:AnchorModel",
        "title"),
    ONE_OF_PRIMITIVES(
        () -> obj("oneOf", list(obj("type", "string"), obj("type", "integer"))),
        "auto",
        "oneOf:2"),
    ANY_OF_REF_PAIR(
        () -> obj("anyOf", list(ref("AnchorModel"), ref("AnchorPrimitive"))),
        "abc",
        "anyOf:2",
        "ref:AnchorModel",
        "ref:AnchorPrimitive"),
    ONE_OF_DISCRIMINATED_REF(
        () -> ref("AnchorDiscriminated"),
        obj("kind", "a", "a", "x"),
        "ref:AnchorDiscriminated"),
    ONE_OF_DISCRIMINATOR_NO_MAPPING(
        () ->
            obj(
                "oneOf",
                list(ref("AnchorCatA"), ref("AnchorCatB")),
                "discriminator",
                obj("propertyName", "kind")),
        obj("kind", "a"),
        "oneOf:2",
        "discriminator"),
    ALL_OF_SINGLE_REF_UNION(
        () -> obj("allOf", list(ref("AnchorDiscriminated"))), obj("kind", "b"), "allOf:1"),
    ALL_OF_SINGLE_REF_ONE_OF(
        () -> obj("allOf", list(ref("AnchorPlainOneOf"))),
        obj("id", "x"),
        "allOf:1",
        "ref:AnchorPlainOneOf"),
    ALL_OF_SINGLE_REF_ANY_OF(
        () -> obj("allOf", list(ref("AnchorAnyOf"))),
        obj("id", "x"),
        "allOf:1",
        "ref:AnchorAnyOf"),
    ALL_OF_MERGE_INLINE(
        () ->
            obj(
                "allOf",
                list(
                    ref("AnchorModel"),
                    obj(
                        "type",
                        "object",
                        "properties",
                        obj("extra", obj("type", "string"))))),
        obj("id", "x"),
        "allOf:2"),
    SELF_RECURSIVE_REF(() -> ref("AnchorRecursive"), obj("value", "x"), "ref:AnchorRecursive"),
    UNION_VARIANT_RECURSION(() -> ref("AnchorUnionLoopA"), "abc", "ref:AnchorUnionLoopA"),
    MUTUAL_RECURSION_REF(() -> ref("AnchorMutualA"), obj(), "ref:AnchorMutualA"),
    ONE_OF_INLINE_OBJECT_TITLED(
        () ->
            obj(
                "oneOf",
                list(
                    obj("type", "string"),
                    obj(
                        "type",
                        "object",
                        "title",
                        "Tracing Configuration",
                        "properties",
                        obj("name", obj("type", "string"))))),
        "auto",
        "oneOf:2"),
    ARRAY_OF_FREE_OBJECT_REF(
        () -> obj("type", "array", "items", ref("AnchorFreeObject")),
        list(),
        "type:array",
        "array",
        "ref:AnchorFreeObject"),
    ARRAY_OF_UNION(
        () -> obj("type", "array", "items", ref("AnchorDiscriminated")),
        list(),
        "array",
        "ref:AnchorDiscriminated"),
    ARRAY_UNIQUE_ITEMS(
        () -> obj("type", "array", "uniqueItems", true, "items", obj("type", "integer")),
        list(1),
        "array",
        "uniqueItems"),
    ARRAY_BOUNDS(
        () ->
            obj(
                "type",
                "array",
                "items",
                obj("type", "integer"),
                "minItems",
                1,
                "maxItems",
                4),
        list(1),
        "type:array",
        "array",
        "minItems",
        "maxItems"),
    TUPLE_PREFIX_ITEMS(
        () ->
            obj(
                "type",
                "array",
                "prefixItems",
                list(obj("type", "string"), obj("type", "integer"))),
        list("a", 1),
        "type:array",
        "prefixItems"),
    MAP_STRING(
        () -> obj("type", "object", "additionalProperties", obj("type", "string")),
        obj(),
        "map",
        "type:string"),
    MAP_EMPTY_SCHEMA(
        () -> obj("type", "object", "additionalProperties", obj()), obj(), "map", "type:object"),
    MAP_TRUE(
        () -> obj("type", "object", "additionalProperties", true),
        obj(),
        "type:object",
        "additionalProperties:true"),
    OBJECT_BOUNDS(
        () ->
            obj(
                "type",
                "object",
                "additionalProperties",
                obj("type", "string"),
                "minProperties",
                1,
                "maxProperties",
                5),
        obj("k", "v"),
        "map",
        "minProperties",
        "maxProperties"),
    CLOSED_OBJECT(
        () ->
            obj(
                "type",
                "object",
                "properties",
                obj("id", obj("type", "string")),
                "additionalProperties",
                false),
        obj("id", "x"),
        "type:object",
        "additionalProperties:false"),
    PATTERN_PROPERTIES(
        () -> obj("type", "object", "patternProperties", obj("^x-", obj("type", "string"))),
        obj(),
        "type:object",
        "patternProperties"),
    FREE_FORM_OBJECT(
        () -> obj("type", "object"), obj(), "type:object", "!map", "!additionalProperties"),
    EMPTY_SCHEMA(
        () -> obj(),
        "any",
        "!type",
        "!ref",
        "!format",
        "!enum",
        "!const",
        "!oneOf",
        "!anyOf",
        "!allOf",
        "!not",
        "!array",
        "!map",
        "!additionalProperties",
        "!pattern"),
    NULLABLE_OBJECT_MAP(
        () ->
            obj(
                "type",
                list("object", "null"),
                "additionalProperties",
                obj("type", "string"),
                "propertyNames",
                obj("pattern", "^[a-z]+$"),
                "minProperties",
                1,
                "maxProperties",
                5),
        obj("k", "v"),
        "type:object",
        "type:null",
        "map",
        "type:string",
        "propertyNames",
        "minProperties",
        "maxProperties"),
    TYPE_ARRAY_NULL(() -> obj("type", list("string", "null")), "x", "type:string", "type:null"),
    ANY_OF_ENUM_REF_NULL(
        () -> obj("anyOf", list(ref("AnchorEnum"), obj("type", "null"))),
        "alpha",
        "anyOf:2",
        "ref:AnchorEnum"),
    NOT_STRING(() -> obj("not", obj("type", "integer")), "x", "not"),
    SCHEMA_EXAMPLES(
        () -> obj("type", "string", "examples", list("a", "b")), "a", "type:string", "examples");

    private final Supplier<Map<String, Object>> schema;
    private final Object defaultValue;
    private final List<String> facts;

    Feature(Supplier<Map<String, Object>> schema, Object defaultValue, String... facts) {
      this.schema = schema;
      this.defaultValue = defaultValue;
      this.facts = List.of(facts);
    }

    /** A fresh schema for this feature, with no modifiers applied. */
    Map<String, Object> schema() {
      return schema.get();
    }

    /** The default value written when the defaulted modifier is on. */
    Object defaultValue() {
      return defaultValue;
    }

    /**
     * The facts the parsed feature schema must carry, besides the modifiers, in a document of the
     * given version. The 3.2 parser extension rewrites every prefixItems tuple into an object, so a
     * tuple in a 3.2 document is expected as an object; a 3.1 document keeps the array.
     */
    List<String> facts(boolean document32) {
      if (document32 && this == TUPLE_PREFIX_ITEMS) {
        return List.of("type:object");
      }
      return facts;
    }
  }

  /**
   * The slots: the places a feature can sit in the grammar. The first flag says the slot exists
   * only in a 3.2 document; the second whether a unicode name is refused there; the rest are facts
   * the root of the slot must carry in the parsed model.
   */
  @SuppressWarnings("ImmutableEnumChecker") // holds the root facts as a list read only
  enum Slot {
    COMPONENT_ROOT(false, true),
    PROPERTY_REQUIRED(false, false, "type:object"),
    PROPERTY_OPTIONAL(false, false, "type:object"),
    PROPERTY_READ_ONLY(false, false, "type:object"),
    PROPERTY_WRITE_ONLY(false, false, "type:object"),
    ARRAY_ITEM(false, true, "type:array"),
    NESTED_ARRAY_ITEM(false, true, "type:array"),
    MAP_VALUE(false, true, "type:object", "map"),
    NESTED_MAP_VALUE(false, true, "type:object", "map"),
    ONE_OF_INLINE(false, true, "oneOf:2"),
    ONE_OF_REFERENCED(false, true, "oneOf:2"),
    ANY_OF_INLINE(false, true, "anyOf:2"),
    ANY_OF_REFERENCED(false, true, "anyOf:2"),
    ALL_OF_INLINE(false, true, "allOf:2"),
    ALL_OF_REFERENCED(false, true, "allOf:1"),
    DISCRIMINATOR_CHILD(false, true, "allOf:2"),
    QUERY_REQUIRED(false, false),
    QUERY_OPTIONAL(false, false),
    PATH_PARAMETER(false, true),
    HEADER_PARAMETER(false, true),
    COOKIE_PARAMETER(false, true),
    REQUEST_BODY_JSON(false, false),
    REQUEST_BODY_FORM(false, false),
    REQUEST_BODY_MULTIPART(false, false),
    RESPONSE_BODY(false, false),
    WEBHOOK_PAYLOAD(false, false),
    QUERYSTRING_PARAMETER(true, false),
    STREAMED_ITEM(true, false),
    QUERY_METHOD(true, false),
    ADDITIONAL_OPERATION(true, false);

    private final boolean since32;
    private final boolean rejectsUnicodeNames;
    private final List<String> rootFacts;

    Slot(boolean since32, boolean rejectsUnicodeNames, String... rootFacts) {
      this.since32 = since32;
      this.rejectsUnicodeNames = rejectsUnicodeNames;
      this.rootFacts = List.of(rootFacts);
    }

    /** True when only a 3.2 document has this slot. */
    boolean since32() {
      return since32;
    }

    /** True when a unicode name cannot be used at this slot: a component key, template or token. */
    boolean rejectsUnicodeNames() {
      return rejectsUnicodeNames;
    }

    /** The facts the parsed root of the slot must carry. */
    List<String> rootFacts() {
      return rootFacts;
    }
  }

  /**
   * The name styles of the artifact that holds a row. At an operation slot the name is the summary
   * and the operationId; at a webhook slot it is the webhook key.
   */
  enum NameStyle {
    PLAIN,
    RESERVED_WORD,
    BUILT_IN_TYPE,
    SDK_OWN_TYPE,
    CASE_VARIANT,
    INLINE_LIKE,
    HYPHEN_SUFFIX,
    DOT_SEGMENT,
    DIGIT_LEADING,
    NUMERIC_SUFFIX,
    UNICODE,
    LONG_OVER_118,
    LONG_OVER_140,
    TITLE_CLASH
  }

  /** The slots of a document: the 3.2 slots are added only to a 3.2 document. */
  static List<Slot> slots(boolean document32) {
    List<Slot> slots = new ArrayList<>();
    for (Slot slot : Slot.values()) {
      if (document32 || !slot.since32()) {
        slots.add(slot);
      }
    }
    return slots;
  }

  /** The number of values of each parameter, in covering-array order. */
  static int[] domains(List<Slot> slots) {
    return new int[] {
      Feature.values().length, slots.size(), NameStyle.values().length, 2, 2, 2, 2
    };
  }

  /**
   * The one rule: a unicode name is refused at a slot whose name is a component key, a path
   * template segment, a header or a cookie name. Parameters are passed in index order or in any
   * order; the rule is symmetric. Every other pair is allowed.
   */
  static boolean allowed(List<Slot> slots, int paramA, int valueA, int paramB, int valueB) {
    int nameValue = -1;
    int slotValue = -1;
    for (int[] pair : new int[][] {{paramA, valueA}, {paramB, valueB}}) {
      if (pair[0] == NAME) {
        nameValue = pair[1];
      } else if (pair[0] == SLOT) {
        slotValue = pair[1];
      }
    }
    if (nameValue < 0 || slotValue < 0) {
      return true;
    }
    return NameStyle.values()[nameValue] != NameStyle.UNICODE
        || !slots.get(slotValue).rejectsUnicodeNames();
  }

  /** The row at {@code index} of a covering array, as its catalogue values. */
  static Row rowOf(int index, int[] values, List<Slot> slots) {
    return new Row(
        index,
        Feature.values()[values[FEATURE]],
        slots.get(values[SLOT]),
        NameStyle.values()[values[NAME]],
        values[NULLABLE] == 1,
        values[DEFAULTED] == 1,
        values[DEPRECATED] == 1,
        values[ESCAPED] == 1);
  }

  /** One row of the matrix: the feature, its slot, its name style and the modifiers. */
  static final class Row {

    private final int index;
    private final Feature feature;
    private final Slot slot;
    private final NameStyle name;
    private final boolean nullable;
    private final boolean defaulted;
    private final boolean deprecated;
    private final boolean escaped;

    Row(
        int index,
        Feature feature,
        Slot slot,
        NameStyle name,
        boolean nullable,
        boolean defaulted,
        boolean deprecated,
        boolean escaped) {
      this.index = index;
      this.feature = feature;
      this.slot = slot;
      this.name = name;
      this.nullable = nullable;
      this.defaulted = defaulted;
      this.deprecated = deprecated;
      this.escaped = escaped;
    }

    /** The row's position in the covering array. */
    int index() {
      return index;
    }

    /** The schema feature the row places. */
    Feature feature() {
      return feature;
    }

    /** The slot the row places its feature in. */
    Slot slot() {
      return slot;
    }

    /** The name style of the artifact that holds the row. */
    NameStyle name() {
      return name;
    }

    /** True when the feature is wrapped in anyOf with null. */
    boolean nullable() {
      return nullable;
    }

    /** True when the feature carries a default value. */
    boolean defaulted() {
      return defaulted;
    }

    /** True when the feature is marked deprecated. */
    boolean deprecated() {
      return deprecated;
    }

    /** True when the description is the escape-breaking doc text. */
    boolean escaped() {
      return escaped;
    }

    /**
     * The row's values in covering-array order, the inverse of {@link #rowOf}. A row whose values
     * are read back from a placement counts as covered only when the document shows it.
     */
    int[] values(List<Slot> slots) {
      return new int[] {
        Arrays.asList(Feature.values()).indexOf(feature),
        slots.indexOf(slot),
        Arrays.asList(NameStyle.values()).indexOf(name),
        nullable ? 1 : 0,
        defaulted ? 1 : 0,
        deprecated ? 1 : 0,
        escaped ? 1 : 0
      };
    }

    /**
     * The facts the parsed feature schema must carry in a document of the given version: the
     * feature's own, its modifiers and the description. The description text itself is compared by
     * the test, which knows whether the row is escaped.
     */
    List<String> expectedFacts(boolean document32) {
      // The parts of a multipart body have a position and no name, so a tuple stays a list there (#544).
      boolean parts =
          document32
              && feature == Feature.TUPLE_PREFIX_ITEMS
              && slot == Slot.REQUEST_BODY_MULTIPART
              && !nullable;
      List<String> facts =
          new ArrayList<>(parts ? List.of("type:array") : feature.facts(document32));
      facts.add("description");
      if (nullable) {
        facts.add("anyOf:2");
        facts.add("type:null");
      }
      if (defaulted) {
        facts.add("default");
      }
      if (deprecated) {
        facts.add("deprecated");
      }
      if (slot == Slot.PROPERTY_READ_ONLY) {
        facts.add("readOnly");
      }
      if (slot == Slot.PROPERTY_WRITE_ONLY) {
        facts.add("writeOnly");
      }
      if (name == NameStyle.TITLE_CLASH) {
        facts.add("title");
      }
      return facts;
    }

    @Override
    public String toString() {
      return "Row[index="
          + index
          + ", feature="
          + feature
          + ", slot="
          + slot
          + ", name="
          + name
          + ", nullable="
          + nullable
          + ", defaulted="
          + defaulted
          + ", deprecated="
          + deprecated
          + ", escaped="
          + escaped
          + "]";
    }
  }
}
