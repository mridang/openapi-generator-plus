package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.AllCapsRule;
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
            "TimeInterval");

    /** The Swift primitives and Foundation value types a type mapping can name. */
    private static final Set<String> PRIMITIVES = Set.of(
            "String", "Bool", "Int", "Int32", "Int64", "Float", "Double", "Data", "Date",
            "DateComponents", "Duration", "TimeInterval", "UUID", "Void", "Any", "AnyObject");

    /** The Swift descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private SwiftModelDescriptor() {
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("swift")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/swift.txt"))
                .escape(EscapeRule.PREFIX, "_")
                // The lowercased reserved list holds the metatype member Type as type, yet a
                // property named type is legal Swift.
                .unescapedWord(CasingKind.FIELD, "type")
                // An integer-enum member is lowerCamel like every other identifier: number1,
                // numberMinus1 (F308).
                .numericEnumMembers(AllCapsRule.LOWERCASE_FIRST)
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
                // A reference to the type inside its own body resolves to a property of the same
                // name (issue #308), so such a property takes the Value suffix.
                .fieldMayShareTypeName(false)
                .digitPrefix("n")
                .primitives(PRIMITIVES)
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.BOOL, "Bool")
                .scalar(ScalarKind.INT32, "Int")
                .scalar(ScalarKind.INT64, "Int64")
                .scalar(ScalarKind.FLOAT32, "Float")
                .scalar(ScalarKind.FLOAT64, "Double")
                .scalar(ScalarKind.DECIMAL, "ExactDecimal")
                .scalar(ScalarKind.DATE, "DateComponents")
                .scalar(ScalarKind.DATE_TIME, "Date")
                .scalar(ScalarKind.UUID, "UUID")
                .scalar(ScalarKind.URI, "String")
                .scalar(ScalarKind.BYTES, "Data")
                .scalar(ScalarKind.ANY, "AnyCodable")
                .scalar(ScalarKind.NULL, "AnyCodable")
                // A number written as a decimal is the exact ExactDecimal, like the string form.
                .formatScalar("number", "decimal", ScalarKind.DECIMAL)
                // An integer enum is Int whatever its width, and Swift has no Bool raw type, so a
                // boolean enum carries its values through a generated rawValue instead.
                .enumRawText(ScalarKind.INT64, "Int")
                .enumRawText(ScalarKind.BOOL, "")
                // A uniqueItems field is a Set; a parameter keeps the array.
                .uniqueItemsField("Set<{0}>")
                .list("[{0}]")
                .map("[String: {0}]")
                .extraType("number", "Double")
                .extraType("short", "Int")
                .extraType("time", "DateComponents")
                .extraType("duration", "Duration")
                .extraType("array", "Array")
                .extraType("List", "Array")
                .extraType("set", "Set")
                .extraType("map", "Dictionary")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0}?", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                // Defaults are Swift literals; Swift has no decimal literal of a bare number, so a
                // decimal element default is not written (D225).
                .literalDefaults(true)
                .defaultPattern(DefaultForm.NULL, "nil")
                .defaultPattern(DefaultForm.ENUM_MEMBER, "{type}.{member}")
                .defaultPattern(DefaultForm.ENUM_RAW_VALUE, "{type}(rawValue: {0})")
                // A date is the year, month and day, and a date-time the instant in seconds since
                // the Unix epoch, as the SDK decodes them.
                .defaultPattern(DefaultForm.DATE, "DateComponents(year: {year}, month: {month}, day: {day})")
                .defaultPattern(DefaultForm.DATE_TIME, "Date(timeIntervalSince1970: {epochSeconds})")
                .defaultPattern(DefaultForm.ARRAY, "[{0}]")
                .defaultPattern(DefaultForm.MAP, "[{0}]")
                .defaultPattern(DefaultForm.MAP_ENTRY, "{key}: {0}")
                .defaultPattern(DefaultForm.EMPTY_MAP, "[:]")
                // A model is built with its memberwise initializer, which takes the required
                // properties first and then the optional ones, each in declaration order.
                .defaultPattern(DefaultForm.MODEL, "{type}({0})")
                .defaultPattern(DefaultForm.MODEL_ARGUMENT, "{name}: {0}")
                .requiredArgumentsFirst(true)
                // A union is built from its variants as values of Any, so each is typed first.
                .defaultPattern(DefaultForm.UNION_VARIANT, "{type}.from{branch}({0})")
                .unionDefaultBranches(Set.of("String", "Int64", "Double", "Bool"))
                // An inline enum element of a container default is the case of the enum its model
                // declares; a number or integer enum field takes its raw value, a boolean one its
                // case; each child of a discriminated parent defaults its discriminator.
                .inlineEnumsInModel(true)
                .rawEnumDefaults(true)
                .defaultRules(true, true, false)
                .layout("Sources/{package}/Models", "{Name}.swift")
                // A struct is a value type, so a recursive stored property is held @Indirect
                // (Indirect.swift); a union holds its variants by value, so a cycle through one is
                // boxed too. An array or dictionary of the type is already heap-indirected.
                .boxing(ModelDescriptor.Boxing.INDIRECTION, "Indirect<{0}>")
                .boxesUnionVariants(true)
                // A struct cannot be subclassed, so a discriminated allOf base is the union of its
                // mapped subtypes and decodes to the one its discriminator names (S4, #104).
                .parentAsUnion(true)
                // A container variant is named for its kind: [Data] is DataList (#299, F878).
                .variantContainerSuffixes("List", "Map")
                .capabilities(Equality.DERIVE, Hashing.DERIVE)
                .forms(ModelDescriptor.ObjectForm.STRUCT, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.ENUM_WITH_PAYLOAD)
                .build();
    }
}
