package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CodecRole;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ContentEquality;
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
 * How Dart models look, as data for the shared model generator. Nothing here is code: each value
 * is the Dart spelling of one row of the shared descriptor schema. The values are the ones the Dart
 * generator printed before it was migrated, and the snapshot of every benchmark spec proves they
 * give the same bytes.
 */
public final class DartModelDescriptor {

    /**
     * Core types the generated sources use unqualified. A schema named like one would shadow it in
     * every file that imports the models (D45, F173), so its model takes the prefix {@code Model}:
     * {@code Error} becomes {@code ModelError}. {@code Decimal} is the one from
     * {@code package:decimal} that the models use for {@code format: decimal}.
     */
    static final Set<String> CORE_TYPE_CLASHES = Set.of(
            "String", "int", "double", "num", "bool", "List", "Map", "Set", "Object",
            "Null", "Future", "Stream", "Type", "Function", "Duration", "DateTime", "Uri",
            "Error", "Exception", "Iterable", "Decimal");

    /** The descriptor of the Dart generator. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private DartModelDescriptor() {
    }

    private static ModelDescriptor build() {
        final ModelDescriptor.Builder b = ModelDescriptor.builder("dart")
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.CAMEL_CASE)
            .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
            // A leading underscore makes a Dart name library-private, so a reserved word takes a suffix.
            .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/dart.txt"))
            .escape(EscapeRule.SUFFIX, "_")
            // The reserved words are listed in lower case, so hashCode is escaped as hashcode is.
            .reservedFieldsIgnoreCase(true)
            .digitPrefix("n")
            // An inline schema is named after its owner and property: Owner#field is OwnerField.
            .typeNameSanitizer("#", "_")
            // Neither is a reserved word for a variable: type is contextual only after extension, and
            // Function is case-sensitive, so a property named type stays type.
            .unreservedFields(Set.of("type", "function"))
            // Members are camel-cased, so only the lowercase built-in types can collide with one: a
            // member int hides the type in the next int? int; reference. override is the annotation.
            .reservedMembers(Set.of("int", "double", "num", "bool", "dynamic", "override"))
            // The analyzer rejects a member named like its class (MEMBER_WITH_CLASS_NAME, #308).
            .forbidsMemberNamedLikeType()
            // dart:io is imported with the prefix io in every file that uses it (#300), so File is
            // always written io.File, the only spelling a model named File cannot shadow.
            .qualifiedBuiltin("File", "io.File")
            .alwaysQualifyBuiltins(true)
            // The members every Dart enum inherits from Enum and Object; a constant of the same name is a
            // duplicate member (the analyzer rejects index).
            .enumMemberClashes(Set.of("index", "name", "values", "hashCode", "runtimeType", "toString"), "2")
            // The enum template declares a value field.
            .reservedEnumMembers(Set.of("value"))
            // A numeric member is lowerCamelCase like every Dart enum member; NUMBER_1 fails the
            // analyzer's constant_identifier_names.
            .casesNumericMembers(true)
            // format: decimal is the exact Decimal of package:decimal (#157). format: date is a DateTime
            // serialized date-only: Dart has no civil-date type. UUIDs are UuidValue from package:uuid,
            // which validates on construction. Binary is Uint8List, which IS-A List<int>.
            .scalar(ScalarKind.STRING, "String")
            .scalar(ScalarKind.BOOL, "bool")
            .scalar(ScalarKind.INT32, "int")
            .scalar(ScalarKind.INT64, "int")
            .scalar(ScalarKind.FLOAT32, "double")
            .scalar(ScalarKind.FLOAT64, "double")
            .scalar(ScalarKind.DECIMAL, "Decimal")
            // A number with no format is a native double; only format: decimal is exact.
            .scalar(ScalarKind.NUMBER, "double")
            .scalar(ScalarKind.DATE, "DateTime")
            .scalar(ScalarKind.DATE_TIME, "DateTime")
            .scalar(ScalarKind.UUID, "UuidValue")
            .scalar(ScalarKind.URI, "String")
            .scalar(ScalarKind.BYTES, "Uint8List")
            .scalar(ScalarKind.ANY, "Object")
            .scalar(ScalarKind.NULL, "Null")
            // format: time is an RFC 3339 partial-time String: outside Flutter Dart has no civil-time
            // type. format: duration is Duration, bridged to the protobuf-JSON form by the generated
            // iso8601_duration.dart helper.
            .scalar(ScalarKind.TIME, "String")
            .scalar(ScalarKind.DURATION, "Duration")
            .extraType("Decimal", "Decimal")
            .extraType("array", "List")
            .extraType("List", "List")
            .extraType("set", "Set")
            .extraType("map", "Map")
            .primitives(Set.of("String", "bool", "int", "double", "num", "dynamic", "Object", "void", "Null",
                    "DateTime", "Duration", "List<int>", "Uint8List", "UuidValue", "Decimal"))
            .numericTypes(Set.of("int", "double", "num"))
            .list("List<{0}>")
            .set("Set<{0}>")
            // A uniqueItems parameter or response stays a List; only a model property is a Set.
            .setsOnlyInModels(true)
            .map("Map<String, {0}>")
            // An object that declares no property and no value schema is any JSON object, an Object.
            .freeFormObject("Object")
            // An untyped value may be null, so it is written Object?.
            .anyAdmitsNull(true)
            .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
            .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
            // A literal is single-quoted and interpolates: the quote, the dollar sign and the backslash
            // are escaped.
            .stringEscape(ModelDescriptor.StringEscape.INTERPOLATING)
            .literal(Literal.Kind.STRING, "'{0}'")
            .literal(Literal.Kind.BOOL, "{0}")
            .literal(Literal.Kind.INT32, "{0}")
            .literal(Literal.Kind.INT64, "{0}")
            .literal(Literal.Kind.FLOAT64, "{0}")
            .literal(Literal.Kind.DECIMAL, "Decimal.parse('{0}')")
            // A date, date-time or decimal default is parsed from its wire text as the decoder does, so
            // the default equals a decoded value; a container default is a typed literal (D225), and a
            // model in one calls the model's const constructor with the fields it sets.
            .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
            .defaultForm(DefaultForm.DATE, "DateTime.parse('{0}')")
            .defaultForm(DefaultForm.DATE_TIME, "DateTime.parse('{0}')")
            .defaultForm(DefaultForm.DECIMAL, "Decimal.parse('{0}')")
            .defaultForm(DefaultForm.LIST, "<{1}>[{0}]")
            .defaultForm(DefaultForm.SET, "<{1}>{{0}}")
            .defaultForm(DefaultForm.MAP, "<String, {1}>{{0}}")
            .defaultForm(DefaultForm.MAP_ENTRY, "{0}: {1}")
            .defaultForm(DefaultForm.MODEL, "{0}({1})")
            .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
            .modelFieldSeparator(", ")
            // A scalar branch is built with the union's const named constructor: Value.string('x').
            .defaultForm(DefaultForm.UNION, "{0}.{3}({1})")
            .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.INT32, ScalarKind.INT64,
                    ScalarKind.FLOAT32, ScalarKind.FLOAT64, ScalarKind.BOOL))
            .defaultForm(DefaultForm.DISCRIMINATOR, "'{0}'")
            // An inline enum is named after its model as well as its property (#309).
            .inlineEnumsNamedByOwner(true)
            .inlineEnumTypeSuffix("Enum")
            // A subtype class defaults its discriminator: DryFood({this.foodType = 'dry', ...}).
            .defaultRules(true, true, false)
            // A scalar union variant is decoded from its JSON value (#309), so it is no model member.
            .primitiveUnionMembers(false)
            // A variant is named after its type: String, Int, ListUint8List, MapStringInt (#299).
            .variantsNamedByType(true)
            // The wire codec: how a field is read from and written to its JSON value. Every helper is
            // in the generated object_serializer.dart. A value that is a plain cast has no scalar codec.
            .scalarCodec("DATE_TIME", "parseDateTime({0} as String)", "formatDateTimeOffset({0})")
            .scalarCodec("DATE", "DateTime.parse({0} as String)", "{0}.toIso8601String().substring(0, 10)")
            .scalarCodec("UUID", "UuidValue.fromString({0} as String)", "{0}.toString()")
            .scalarCodec("DURATION", "parseProtobufDuration({0} as String)", "formatProtobufDuration({0})")
            .scalarCodec("URI", "parseUri({0} as String)", null)
            .scalarCodec("ipv4", "parseIpv4Address({0} as String)", null)
            .scalarCodec("ipv6", "parseIpv6Address({0} as String)", null)
            .scalarCodec("INT32", "readInt32({0})", "readInt32OrNull({0})", null, null, null)
            .scalarCodec("INT64", "readInt64({0})", "readInt64OrNull({0})", null, null, null)
            .scalarCodec("FLOAT32", "readDouble({0})", "readDoubleOrNull({0})", null, null, null)
            .scalarCodec("FLOAT64", "readDouble({0})", "readDoubleOrNull({0})", null, null, null)
            .scalarCodec("NUMBER", "readDouble({0})", "readDoubleOrNull({0})", null, null, null)
            .scalarCodec("DECIMAL_NUMBER", "readDecimalValue({0})", null, "readDecimal(json, {1})",
                    "readDecimalOrNull(json, {1})", null)
            .scalarCodec("DECIMAL_STRING", "parseDecimalString({0})", "parseDecimalStringOrNull({0})", null, null,
                    "decimalText({0})")
            .scalarCodec("BYTES", "decodeBase64({0} as String)", "base64Encode({0})")
            .scalarCodec("binary", null, null)
            .codec(CodecRole.ENUM_DECODE, "{0}.fromJson({1} as {2})")
            .codec(CodecRole.OBJECT_DECODE, "{0}.fromJson({1} as Map<String, dynamic>)")
            .codec(CodecRole.UNION_DECODE, "{0}.fromJson({1})")
            .codec(CodecRole.TUPLE_DECODE, "{0}FromJson({1})")
            .codec(CodecRole.LIST_DECODE, "deserializeArray({0} as List, {1})")
            .codec(CodecRole.NESTED_LIST_DECODE, "deserializeArray({0}, {1})")
            .codec(CodecRole.SET_CONVERT, "{0}.toSet()")
            .codec(CodecRole.MAP_DECODE, "deserializeMap({0} as Map<String, dynamic>, {1})")
            .codec(CodecRole.NESTED_MAP_DECODE, "deserializeMap({0}, {1})")
            .codec(CodecRole.CAST_MAP_DECODE, "({0} as Map<String, dynamic>).cast<String, {1}>()")
            .codec(CodecRole.ELEMENT, "(Object? {0}) => {1}")
            .codec(CodecRole.NULLABLE_GUARD, "{0} != null ? {1} : null")
            .codec(CodecRole.CAST, "{0} as {2}")
            .codec(CodecRole.OPTIONAL_CAST, "{0} as {2}?")
            .codec(CodecRole.REF_ENCODE, "{0}.toJson()")
            .codec(CodecRole.TUPLE_ENCODE, "{0}ToJson({1})")
            .codec(CodecRole.LIST_ENCODE, "wireList({0}, {0}.map(({2}) => {1}))")
            .codec(CodecRole.PLAIN_LIST_ENCODE, "wireList({0}, {0})")
            .codec(CodecRole.MAP_ENCODE, "{0}.map((k, {2}) => MapEntry(k, {1}))")
            .codec(CodecRole.WIRE_JSON, "wireJson({0})")
            .codec(CodecRole.NON_NULL_SUFFIX, "!")
            .layout("lib/src/models", "{Name}.dart")
            // The api template's imports loop needs the SDK import of Uint8List.
            .importFor("Uint8List", "dart:typed_data")
            .capabilities(Equality.EQUALS_METHOD, Hashing.HASH_METHOD)
            // A list, a map, bytes and an untyped value compare by element through DeepCollectionEquality;
            // Dart's own == on them is identity.
            .containersCompareByContent(true)
            .contentEquality(ScalarKind.BYTES, ContentEquality.COLLECTION)
            .contentEquality(ScalarKind.ANY, ContentEquality.COLLECTION)
            .forms(ModelDescriptor.ObjectForm.CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                    ModelDescriptor.UnionForm.SEALED_INTERFACE);
        for (final String name : CORE_TYPE_CLASHES) {
            b.shadowedBuiltin(name, "Model" + name);
        }
        return b.build();
    }
}
