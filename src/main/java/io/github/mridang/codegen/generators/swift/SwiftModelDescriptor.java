package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.model.ShapeCodec;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.Set;

/**
 * How Swift models look, as data only: the shared model generator reads every Swift model
 * decision from here, and {@link BetterSwiftCodegen} declares no model naming or typing of its own.
 */
public final class SwiftModelDescriptor {

    /**
     * The Swift standard library and Foundation type names the generated files use by their bare
     * name. A model of one of these names would shadow the built-in in every file of the module (a
     * model named {@code String} made {@code enum CodingKeys: String} fail to compile), so it takes
     * the model suffix instead. The SDK maps duration and time to Duration and DateComponents, and
     * extends Duration.
     */
    private static final Set<String> SUFFIXED_TYPE_NAMES = Set.of(
            "String", "Int", "Bool", "Double", "Float", "Data", "Date", "URL", "UUID", "Decimal",
            "Array", "Dictionary", "Set", "Optional", "Any", "Void", "Never", "Codable", "Encodable",
            "Decodable", "Hashable", "Equatable", "Sendable", "Duration", "DateComponents",
            "TimeInterval", "Int8", "Int16", "Int32", "Int64", "UInt", "UInt8", "UInt16", "UInt32", "UInt64",
            "Character", "Result", "Error");

    /** The Swift primitives and Foundation value types a type mapping can name. */
    private static final Set<String> PRIMITIVES = Set.of(
            "String", "Bool", "Int", "Int32", "Int64", "Float", "Double", "Data", "Date",
            "DateComponents", "Duration", "TimeInterval", "UUID", "Void", "Any", "AnyObject");

    /** The Swift reserved words. */
    private static final Set<String> RESERVED = AbstractBetterCodegen.loadReservedWords("/reserved-words/swift.txt");

    /**
     * The reserved words of a field: a property named {@code type} is legal Swift. The resource is read
     * in lower case, so the camel-case observer keywords are added as Swift spells them.
     */
    private static final Set<String> FIELD_RESERVED = java.util.stream.Stream
            .concat(RESERVED.stream(), java.util.stream.Stream.of("willSet", "didSet"))
            .filter(word -> !word.equals("type"))
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    /** The Swift descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private SwiftModelDescriptor() {
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("swift")
                .shapeCodec(shapeCodec())
                .docComment("/// ", io.github.mridang.codegen.generators.model.DocText.Escape.NONE)
                .operationCasing(NamingConvention.CAMEL_CASE)
                .injectedArguments("Param", "options", "server", "requestContentType", "timeout", "headers",
                        "maxRetries", "rawQuery", "rawBody", "omitHeaders", "requestUrl", "shouldRetry")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                .reserved(RESERVED)
                // The lowercased reserved list holds the metatype member Type as type, yet a
                // property named type is legal Swift.
                .reservedFor(CasingKind.FIELD, FIELD_RESERVED)
                .escape(EscapeRule.PREFIX, "_")
                // A wire name that starts with a symbol ($parent, @type) is named without it.
                .fieldNameSanitizer("^[^A-Za-z0-9_]+", "")
                // An integer-enum member is lowerCamel like every other identifier: number1,
                // numberMinus1 (F308).
                .casesNumericMembers(true)
                // Every generated enum declares description (CustomStringConvertible).
                .reservedEnumMembers(Set.of("description"))
                // A public Error or Result struct shadows Swift.Error or Swift.Result for the whole
                // module, so every error type stops compiling.
                .shadowedBuiltin("Error", "ModelError")
                .shadowedBuiltin("Result", "ModelResult")
                .suffixedTypeNames(SUFFIXED_TYPE_NAMES)
                // Swift concurrency Task stays reachable through its module when a model is named
                // Task (issue #300).
                .qualifiedBuiltin("Task", "_Concurrency.Task")
                .qualifiedBuiltin("Thread", "Foundation.Thread")
                // The runtime files use the standard library Range, which a model named Range shadows.
                .qualifiedBuiltin("Range", "Swift.Range")
                // A reference to the type inside its own body resolves to a property of the same
                // name (issue #308), so such a property takes the Value suffix.
                .forbidsMemberNamedLikeType()
                .digitPrefix("n")
                .primitives(PRIMITIVES)
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.PASSWORD, io.github.mridang.codegen.generators.SensitiveValues.TYPE_NAME)
                .scalar(ScalarKind.BOOL, "Bool")
                .scalar(ScalarKind.INT32, "Int")
                .scalar(ScalarKind.INT64, "Int64")
                .scalar(ScalarKind.INT16, "Int")
                .scalar(ScalarKind.FLOAT32, "Float")
                .scalar(ScalarKind.FLOAT64, "Double")
                // A bare number is a double; only the decimal format is exact.
                .scalar(ScalarKind.NUMBER, "Double")
                .scalar(ScalarKind.DECIMAL, "ExactDecimal")
                .scalar(ScalarKind.DATE, "DateComponents")
                .scalar(ScalarKind.DATE_TIME, "Date")
                .scalar(ScalarKind.TIME, "DateComponents")
                .scalar(ScalarKind.DURATION, "Duration")
                .scalar(ScalarKind.UUID, "UUID")
                .scalar(ScalarKind.URI, "String")
                .scalar(ScalarKind.BYTES, "Data")
                .scalar(ScalarKind.ANY, "AnyCodable")
                .scalar(ScalarKind.NULL, "AnyCodable")
                // A number written as a decimal is the exact ExactDecimal, like the string form.
                .formatScalar("number", "decimal", ScalarKind.DECIMAL)
                // An integer enum is Int whatever its width, and Swift has no Bool raw type, so a
                // boolean enum carries its values through a generated rawValue instead.
                .enumRawType(Literal.Kind.INT64, "Int")
                .enumRawType(Literal.Kind.BOOL, "")
                // A uniqueItems field is a Set; a parameter keeps the array.
                .uniqueItemsField("Set<{0}>")
                .list("[{0}]")
                .map("[String: {0}]")
                .generatorContainers("[%2$s]", "[%2$s: %3$s]", null, "AnyCodable")
                // An object that declares no properties and no additionalProperties is any JSON.
                .freeFormObject("AnyCodable")
                .extraType("List", "Array")
                .extraType("File", "Data")
                .extraType("array", "Array")
                .extraType("set", "Set")
                .extraType("map", "Dictionary")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.WRAP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0}?", "", IfIndirect.WRAP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0}?", "", IfIndirect.WRAP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0}?", "", IfIndirect.WRAP))
                .threeStateFieldCell(new FieldCell(ModelDescriptor.THREE_STATE_TYPE + "<{0}>", "", IfIndirect.WRAP),
                        "{0}.value")
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT32, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                // Swift has no decimal literal of a bare number, so a decimal element default is
                // not written (D225); a decimal field takes the number as written.
                .literal(Literal.Kind.DECIMAL, "ExactDecimal(string: \"{0}\") ?? 0")
                .decimalElementDefaults(false)
                .stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS)
                .controlCharacterForm("\\u{%04X}")
                .defaultForm(DefaultForm.UUID, "UUID(uuid: ({1}))")
                .defaultForm(DefaultForm.TIME, "DateComponents(hour: {1}, minute: {2}, second: {3})")
                .defaultForm(DefaultForm.DURATION, "Duration(secondsComponent: {1}, attosecondsComponent: {5})")
                .defaultForm(DefaultForm.BYTES, "Data([{1}])")
                .defaultForm(DefaultForm.BINARY, "Data([{1}])")
                .defaultForm(DefaultForm.NULL, "nil")
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
                // A date is the year, month and day, and a date-time the instant in seconds since
                // the Unix epoch, as the SDK decodes them.
                .defaultForm(DefaultForm.DATE, "DateComponents(year: {1}, month: {2}, day: {3})")
                .defaultForm(DefaultForm.DATE_TIME, "Date(timeIntervalSince1970: {1})")
                .defaultForm(DefaultForm.LIST, "[{0}]")
                .defaultForm(DefaultForm.SET, "[{0}]")
                .defaultForm(DefaultForm.MAP, "[{0}]")
                .defaultForm(DefaultForm.MAP_ENTRY, "{0}: {1}")
                .defaultForm(DefaultForm.EMPTY_MAP, "[:]")
                // A model is built with its memberwise initializer, which takes the required
                // properties first and then the optional ones, each in declaration order.
                .defaultForm(DefaultForm.MODEL, "{0}({1})")
                .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
                .modelFieldSeparator(", ")
                .requiredArgumentsFirst(true)
                // A union is built from its variants as values of Any, so each is typed first.
                .defaultForm(DefaultForm.UNION, "{0}.from{2}({1})")
                .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.INT64, ScalarKind.FLOAT64, ScalarKind.BOOL))
                // An inline enum element of a container default is the case of the enum its model
                // declares, as an enum field's default is; each child of a discriminated parent
                // defaults its discriminator.
                .inlineEnumsInModel(true)
                // An enum a model declares inline is declared in the model's own file.
                .declaresInlineEnumsInOwner(true)
                .typesInlineEnumArrays(true)
                .followsReferencedDefaults(true)
                .defaultRules(true, true)
                .builtinTypes(java.util.List.of("String", "Bool", "Int", "Int64", "Float", "Double", "ExactDecimal", "DateComponents", "Date", "Duration", "UUID", "Data", "AnyCodable", io.github.mridang.codegen.generators.SensitiveValues.TYPE_NAME))
                .layout("Sources/{packageName}/Models", "{Name}.swift")
                .apiLayout("Sources/{packageName}/Api")
                // These defaults are not written: their wire text is no value of the Swift type.
                // A struct is a value type, so a recursive stored property is declared @Indirect
                // (Indirect.swift) and keeps its own type; a union holds its variants by value, so
                // a cycle through one is boxed too. An array or dictionary of the type is already
                // heap-indirected.
                .boxing(ModelDescriptor.Boxing.INDIRECTION, "{0}")
                .boxesUnionVariants(true)
                // An inline enum is its owner's name, the field's name and Enum (PetStatusEnum), as
                // the enum a model declares for its own field is named.
                .inlineEnumTypeSuffix("Enum")
                // A struct cannot be subclassed, so a discriminated allOf base is the union of its
                // mapped subtypes and decodes to the one its discriminator names (S4, #104).
                .parentForm(ModelDescriptor.ParentForm.UNION)
                // A container variant is named for its kind: [Data] is DataList (#299, F878).
                .variantContainerSuffixes("List", "Map")
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "", false)
                .variantContainersSuffixed()
                // A format: password property is shown as *** by reflection, print and dump.
                .redactsSecrets(true)
                .capabilities(Equality.DERIVE, Hashing.DERIVE)
                .forms(ModelDescriptor.ObjectForm.STRUCT, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.ENUM_WITH_PAYLOAD)
                .build();
    }

    /** How Swift reads and writes a value whose temporal parts travel as text. */
    static ShapeCodec shapeCodec() {
        final ShapeCodec codec = ShapeCodec.declare()
                .rule("codec", "date", "Date")
                .rule("codec", "time", "Time")
                .rule("codec", "duration", "Duration")
                .rule("mapper", "map", "mapValues")
                .rule("mapper", "!map", "map")
                .rule("textWire", "list", "[%{item:textWire}]")
                .rule("textWire", "map", "[String: %{item:textWire}]")
                .rule("textWire", "!list,!map", "String");
        for (final String direction : new String[] {"Decode", "Encode"}) {
            /* A decode goes through a helper that names the item a failure is in (D452). */
            final boolean decodes = "Decode".equals(direction);
            final String function = decodes ? "decode" : "encode";
            codec.rule("text" + direction, "list", (decodes ? "try ObjectSerializer.each($0) { " : "try $0.map { ")
                            + "%{item:text" + direction + "} }")
                    .rule("text" + direction, "map", (decodes ? "try ObjectSerializer.each($0) { " : "try $0.mapValues { ")
                            + "%{item:text" + direction + "} }")
                    .rule("text" + direction, "!list,!map", "try ObjectSerializer." + function + "%{self:codec}($0)")
                    .rule("item" + direction, "", "%{item:text" + direction + "}");
        }
        return codec;
    }

}
