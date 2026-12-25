package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelSentence;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * One Swift model as the logicless model templates print it: which declaration it becomes, its
 * documentation, and its fields, members and variants as rows. Every choice is a list of no items or
 * one.
 */
public final class SwiftModelView {

    private static final List<String> REJECTED_KEY_LINES = List.of(
            "Unknown JSON keys are REJECTED — the schema declares",
            "`unevaluatedProperties: false`, so any property not in `CodingKeys`",
            "fails decoding loudly, matching the other SDKs' strict behavior.");
    private static final List<String> IGNORED_KEY_LINES = List.of(
            "Unknown JSON keys are silently ignored — matching the cross-language",
            "\"discard extras on deserialise\" expectation.");

    private final CodegenModel model;
    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;

    SwiftModelView(CodegenModel model, UnaryOperator<String> comment, UnaryOperator<String> line) {
        this.model = model;
        this.comment = comment;
        this.line = line;
    }

    @Nullable
    private DecidedModel decided() {
        final Object decided = model.vendorExtensions.get("decided");
        return decided instanceof DecidedModel decidedModel ? decidedModel : null;
    }

    private DecidedModel required() {
        return Objects.requireNonNull(decided());
    }

    private static List<Boolean> when(boolean printed) {
        return OptionalBlock.when(printed);
    }

    private List<SwiftModelView> self(boolean printed) {
        return printed ? List.of(this) : List.of();
    }

    /** This model, when it is declared as an enum. */
    public List<SwiftModelView> enumerations() {
        final DecidedModel d = decided();
        return self(d != null && d.enumeration());
    }

    /** This model, when it is declared as a struct or a tuple. */
    public List<SwiftModelView> objects() {
        final DecidedModel d = decided();
        return self(d != null && d.object() && !d.discriminatedBase());
    }

    /** This model, when it is declared as a union of exactly one variant at a time. */
    public List<SwiftModelView> oneOfs() {
        final DecidedModel d = decided();
        return self(d != null && ((d.object() && d.discriminatedBase()) || d.exclusiveUnion()));
    }

    /** This model, when it is declared as a union that keeps every variant that matches. */
    public List<SwiftModelView> anyOfs() {
        final DecidedModel d = decided();
        return self(d != null && d.inclusiveUnion());
    }

    /** The name of the Swift type. */
    public String modelName() {
        return model.classname;
    }

    /** What the comment of the type says: its description, or the sentence of its kind. */
    public String docLine() {
        if (!OptionalBlock.isSet(model.description)) {
            return (oneOfs().isEmpty() ? ModelSentence.of(decided()) : ModelSentence.ONE_OF).about(model.classname);
        }
        final String text = comment.apply(model.description);
        return enumerations().isEmpty() ? model.classname + " " + text : text;
    }

    /** The attribute that marks a deprecated schema, none for any other. */
    public List<String> deprecations() {
        return OptionalBlock.of(required().notedDeprecated()
                ? "@available(*, deprecated, message: \"This schema is deprecated.\")" : null);
    }

    /** The external documentation of the schema, when it has any. */
    public List<Map<String, Object>> externalDocs() {
        if (model.externalDocumentation == null) {
            return List.of();
        }
        return List.of(Map.of(
                "url", Objects.toString(model.externalDocumentation.getUrl(), ""),
                "prose", line.apply(DocText.Unescape.DOUBLE_QUOTED.apply(
                        Objects.toString(model.externalDocumentation.getDescription(), "")))));
    }

    /** The enum the model is declared as. */
    public SwiftEnumView enumBody() {
        return new SwiftEnumView(required(), line);
    }

    /** The enums declared for properties of the model. */
    public List<SwiftEnumView> nestedEnums() {
        final List<SwiftEnumView> enums = new ArrayList<>();
        for (final DecidedModel nested : required().nestedEnums()) {
            enums.add(new SwiftEnumView(nested, line));
        }
        return enums;
    }

    /** This model, when it is a tuple. */
    public List<SwiftModelView> tupleTypes() {
        return self(required().positional());
    }

    /** The number of declared properties, which is the arity of a tuple. */
    public int itemCount() {
        return model.vars.size();
    }

    /** This model, when it is a struct. */
    public List<SwiftModelView> structs() {
        return self(!required().positional());
    }

    /** The declared properties as they are stored, with their documentation. */
    public List<Map<String, Object>> properties() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final CodegenProperty var : model.vars) {
            rows.add(property(var, comment, line));
        }
        return rows;
    }

    /** The keyword and access of a stored property: a boxed one is indirect and settable inside only. */
    static String declaration(boolean boxed) {
        return boxed ? "@Indirect public private(set) var" : "public let";
    }

    static Map<String, Object> property(
            CodegenProperty var, UnaryOperator<String> comment, UnaryOperator<String> line) {
        final DecidedModel.Field field =
                (DecidedModel.Field) Objects.requireNonNull(var.vendorExtensions.get("decided"));
        final List<Map<String, Object>> examples = new ArrayList<>();
        final Object plural = var.vendorExtensions.get("pluralExamples");
        if (plural instanceof List) {
            for (final Object entry : (List<?>) plural) {
                final Map<?, ?> example = (Map<?, ?>) entry;
                examples.add(Map.of(
                        "summary", line.apply(Objects.toString(example.get("summary"), "")),
                        "prose", line.apply(Objects.toString(example.get("description"), "")),
                        "value", Objects.toString(example.get("value"), "")));
            }
        }
        return Map.of(
                "descriptions", OptionalBlock.of(
                        OptionalBlock.isSet(var.description) ? comment.apply(var.description) : null),
                "examples", OptionalBlock.of(
                        OptionalBlock.isSet(var.example) ? comment.apply(var.example) : null),
                "pluralExamples", examples,
                "readOnlyNotes", OptionalBlock.of(field.notedReadOnly()
                        ? "- Note: This property is read-only; it is still sent and received." : null),
                "writeOnlyNotes", OptionalBlock.of(field.notedWriteOnly()
                        ? "- Note: This property is write-only; it is still sent and received." : null),
                "deprecations", OptionalBlock.of(field.deprecated()
                        ? "@available(*, deprecated, message: \"This property is deprecated.\")" : null),
                "declaration", declaration(field.boxed()),
                "name", field.name(),
                "typeText", field.typeText());
    }

    private static List<SwiftFieldView> rows(List<DecidedModel.Field> fields) {
        final List<SwiftFieldView> rows = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            rows.add(new SwiftFieldView(fields.get(i), i, i == fields.size() - 1));
        }
        return rows;
    }

    /** The stored fields, in declaration order. */
    public List<SwiftFieldView> storedFields() {
        return rows(required().fields());
    }

    /** The stored fields, the required ones first. */
    public List<SwiftFieldView> requiredThenOptional() {
        return rows(required().requiredThenOptional());
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(required(), this);
    }

    /** The container that decodes the properties, when the model has properties. */
    public List<String> decodeContainerLines() {
        return required().hasFields()
                ? List.of("let container = try decoder.container(keyedBy: CodingKeys.self)")
                : List.of();
    }

    /** The container that encodes the properties, when the model has properties. */
    public List<String> encodeContainerLines() {
        return required().hasFields()
                ? List.of("var container = encoder.container(keyedBy: CodingKeys.self)")
                : List.of();
    }

    /** One item when a union does not decode by a discriminator mapping. */
    public List<Boolean> unmappedUnionBlocks() {
        return OptionalBlock.when(!required().discriminatedByMapping());
    }

    /** The value a union of one of its variants switches on: the variant, or its encodable form for a tuple. */
    public String oneOfSwitchValue() {
        return hasTupleVariant() ? "Self.encodableValue(_value)" : "_value";
    }

    /** The value an any-of with one value switches on: the variant, or its encodable form for a tuple. */
    public String anyOfSwitchValue() {
        return hasTupleVariant() ? "Self.encodableValue(_values[0])" : "_values[0]";
    }

    /** The map that makes the variants of an any-of encodable, when one of them is a tuple. */
    public String anyOfVariantMap() {
        return hasTupleVariant() ? ".map(Self.encodableValue)" : "";
    }

    private boolean hasTupleVariant() {
        final DecidedModel d = decided();
        return d != null && d.hasTupleVariant();
    }


    /** One item when the model reads and writes itself. */
    public List<Boolean> coded() {
        return when(required().coded());
    }


    private boolean open() {
        return required().openProperties();
    }

    /** One item when the model keeps undeclared keys and refuses none. */
    public boolean openModels() {
        return open();
    }

    /** One item when undeclared keys are refused. */
    public boolean closedModels() {
        return !open() && required().closed();
    }

    /**
     * The comment lines that say what happens to an undeclared key, one line per item, or none when the
     * model keeps them.
     */
    public List<String> unknownKeyLines() {
        if (open()) {
            return List.of();
        }
        return unknownKeyLinesFor(required().closed());
    }

    /** The comment lines for a model that refuses (closed) or ignores its undeclared keys. */
    static List<String> unknownKeyLinesFor(boolean closed) {
        return closed ? REJECTED_KEY_LINES : IGNORED_KEY_LINES;
    }

    /** The additional properties of the model, when it keeps them. */
    public List<Map<String, Object>> additionals() {
        if (!open()) {
            return List.of();
        }
        final DecidedModel d = required();
        final var shape = d.additionalShape();
        final Map<String, Object> additional =
                new java.util.HashMap<>(additional(d.hasFields(), additionalValueType(d)));
        additional.put("decodeCall", additionalDecodeCall(
                shape != null && shape.int32(), d.additionalNullable(), String.valueOf(additional.get("type"))));
        return List.of(additional);
    }

    /**
     * The additional-properties parameter of the initialiser, with the separator that precedes it, or
     * nothing when the model keeps none.
     */
    public String additionalParameter() {
        if (!open()) {
            return "";
        }
        final DecidedModel d = required();
        return additionalInitParameter(d.hasFields(), additionalValueType(d));
    }

    @Nullable
    private static String additionalValueType(DecidedModel d) {
        final var shape = d.additionalShape();
        return shape == null ? null : shape.typeText() + (d.additionalNullable() ? "?" : "");
    }

    static String additionalInitParameter(boolean hasFields, @Nullable String valueType) {
        final Map<String, Object> additional = additional(hasFields, valueType);
        return additional.get("lead") + "additionalProperties: [String: " + additional.get("type") + "] = [:]";
    }

    /**
     * The call that reads one undeclared key. An int32 is an {@code Int} in the API, so it goes through
     * the reader that holds it to 32 bits, like a declared property.
     */
    static String additionalDecodeCall(boolean int32, boolean nullable, String type) {
        if (int32) {
            return nullable ? "decodeInt32Nullable(forKey: key)" : "decodeInt32(forKey: key)";
        }
        return "decode(" + type + ".self, forKey: key)";
    }

    static Map<String, Object> additional(boolean hasFields, @Nullable String valueType) {
        return Map.of(
                "type", valueType == null ? "AnyCodable" : valueType,
                "lead", hasFields ? ", " : "",
                "declaredKeySet", hasFields ? "Set(CodingKeys.allCases.map { $0.rawValue })" : "Set<String>()");
    }

    /** The types a union can be built from without naming the variant, each with its comment text. */
    public List<Map<String, Object>> distinctTypes() {
        final List<Map<String, Object>> types = new ArrayList<>();
        for (final String type : required().distinctVariantTypes()) {
            types.add(Map.of("type", type, "doc", comment.apply(type)));
        }
        return types;
    }

    /** The variants of a union. */
    public List<Map<String, Object>> variants() {
        final List<Map<String, Object>> variants = new ArrayList<>();
        for (final var variant : required().variants()) {
            variants.add(Map.of(
                    "name", variant.name(),
                    "typeText", variant.typeText(),
                    "decodeBinding", decodeBinding(variant.typeText(), variant.tuple())));
        }
        return variants;
    }

    /**
     * The {@code match} method of a union (D1103), as a list that is empty for a model that has none.
     * Every variant has its {@code is} property, a list or a map included, because Swift keeps the
     * element type of a collection at run time. The base of an allOf family is no union.
     */
    public List<Map<String, Object>> matches() {
        if (!required().exclusiveUnion() && !required().inclusiveUnion()) {
            return List.of();
        }
        final var variants = required().variants();
        final List<Map<String, Object>> cases = new ArrayList<>();
        for (final var variant : variants) {
            cases.add(Map.of(
                    "name", variant.name(),
                    "typeText", variant.typeText(),
                    "comma", cases.size() == variants.size() - 1 ? "" : ","));
        }
        return cases.isEmpty() ? List.of() : List.of(Map.of("matchCases", cases));
    }

    /** The binding that holds a variant when the JSON decodes as it; a tuple is decoded through its box. */
    static String decodeBinding(String type, boolean tuple) {
        return "let v = try? ObjectSerializer.decodeFromData(rawData, as: " + type
                + (tuple ? "TupleBox.self).value" : ".self)");
    }

    /** The types of the variants that are tuples, which are encoded through their box. */
    public List<String> tupleVariantTypes() {
        final List<String> types = new ArrayList<>();
        for (final var variant : required().variants()) {
            if (variant.tuple()) {
                types.add(variant.typeText());
            }
        }
        return types;
    }



    /** The discriminator the union is read by, when it declares a mapping. */
    public List<Map<String, Object>> mappings() {
        final DecidedModel d = required();
        if (!d.discriminatedByMapping()) {
            return List.of();
        }
        final String fallback = d.discriminatorDefault();
        final boolean defaulted = OptionalBlock.isSet(fallback);
        final List<Map<String, Object>> cases = new ArrayList<>();
        for (final var mapping : d.allMapping()) {
            cases.add(Map.of("valueLiteral", mapping.valueLiteral(), "typeName", mapping.typeName()));
        }
        return List.of(Map.of(
                "discriminatorLiteral", d.discriminatorLiteral(),
                "discriminatorMapping", cases,
                "defaults", OptionalBlock.of(defaulted ? fallback : null),
                "undefaulted", when(!defaulted)));
    }
}
