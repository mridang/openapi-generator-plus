package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.model.ShapeCodec;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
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
     * What the model template writes by the shape of the model: the support library in every file, the
     * element-wise equality of a model that compares a collection, and the base64 of a byte value.
     */
    static java.util.List<String> fixedUses(
            final DecidedModel model, final java.util.Map<io.github.mridang.codegen.generators.model.ModelId, DecidedModel> all) {
        final java.util.List<String> uses = new java.util.ArrayList<>();
        uses.add("ObjectSerializer");
        if (model.enumeration()) {
            return uses;
        }
        if (model.object()) {
            final boolean compares = model.additionalPropertiesType() != null
                    || model.fields().stream().anyMatch(f -> f.equality().content());
            if (compares) {
                uses.add("DeepCollectionEquality");
            }
            if (model.hasBytes() || (model.additionalShape() != null && model.additionalShape().leaf().bytes())) {
                uses.add("base64Encode");
            }
            if (model.discriminatedBase()) {
                // The base decodes its wire value into the subtype the discriminator names.
                model.variants().forEach(v -> uses.add(v.typeText()));
            }
        } else {
            for (final DecidedModel.Variant v : model.variants()) {
                final io.github.mridang.codegen.generators.model.Shape shape = v.shape();
                // An exclusive union tests the value against each variant; an inclusive one wraps a scalar or a
                // free-form map, and decodes a list, a map of values or bytes without naming their type.
                if (model.exclusiveUnion() || (shape != null && !shape.list() && !shape.bytes()
                        && (!shape.map() || shape.freeForm()))) {
                    uses.add(v.typeText());
                }
            }
            uses.add("DeepCollectionEquality");
            if (model.valueUnion()) {
                // A union of plain values re-encodes the value it holds, bytes as base64.
                uses.add("base64Encode");
                uses.add("Uint8List");
            }
        }
        return uses;
    }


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
            .shapeCodec(shapeCodec())
            .docComment("/// ", io.github.mridang.codegen.generators.model.DocText.Escape.DARTDOC)
            .operationCasing(NamingConvention.CAMEL_CASE)
            .injectedArguments("Param", "options", "server", "requestContentType", "path", "auth",
                    "serverUrl", "timeout", "headers", "maxRetries", "rawQuery", "rawBody", "queryParams",
                    "headerParams", "cookieParts", "operationCookieValueRe", "formBody", "requestBody",
                    "declaredConsumes")
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.CAMEL_CASE)
            .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
            // A leading underscore makes a Dart name library-private, so a reserved word takes a suffix.
            .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/dart.txt"))
            // The list is lower case and a word is reserved whatever its case (toString, hashCode).
            .reservedIgnoresCase(true)
            .escape(EscapeRule.SUFFIX, "_")
            .digitPrefix("n")
            // Neither is a reserved word for a variable: type is contextual only after extension, and
            // Function is case-sensitive, so a property named type stays type.
            .unreservedFields(Set.of("type", "function"))
            // Members are camel-cased, so only the lowercase built-in types can collide with one: a
            // member int hides the type in the next int? int; reference. override is the annotation.
            .reservedMembers(Set.of("int", "double", "num", "bool", "dynamic", "override", "json"))
            // The analyzer rejects a member named like its class (MEMBER_WITH_CLASS_NAME, #308).
            .forbidsMemberNamedLikeType()
            // dart:io is imported with the prefix io in every file that uses it (#300), so File is
            // always written io.File, the only spelling a model named File cannot shadow.
            .qualifiedBuiltin("File", "io.File")
            // The quickstart and the tests read the environment from dart:io's Platform beside the
            // barrel that exports the models, so a model named Platform would shadow it too (#415).
            .qualifiedBuiltin("Platform", "io.Platform")
            .alwaysQualifyBuiltins(true)
            // The members every Dart enum inherits from Enum and Object; a constant of the same name is a
            // duplicate member (the analyzer rejects index).
            // A constant named override hides the @override annotation inside the enum body, so every
            // toString the enum declares is reported as not annotated (annotate_overrides).
            .enumMemberClashes(Set.of("index", "name", "values", "hashCode", "runtimeType", "toString", "override"), "2")
            // The names the enum declaration itself holds: the inherited members above and the value
            // field the enum template declares. The model naming pass reads them, so a constant named
            // index becomes index2 there too, not only through toEnumVarName.
            .taken(CasingKind.ENUM_MEMBER, Set.of("index", "name", "values", "hashCode", "runtimeType", "toString", "override", "value"))
            // The enum template declares a value field.
            .reservedEnumMembers(Set.of("value"))
            // A numeric member is lowerCamelCase like every Dart enum member; NUMBER_1 fails the
            // analyzer's constant_identifier_names.
            .numericMemberPrefix("number")
            // format: decimal is the exact Decimal of package:decimal (#157). format: date is a DateTime
            // serialized date-only: Dart has no civil-date type. UUIDs are UuidValue from package:uuid,
            // which validates on construction. Binary is Uint8List, which IS-A List<int>.
            .scalar(ScalarKind.STRING, "String")
            .scalar(ScalarKind.BOOL, "bool")
            .scalar(ScalarKind.INT32, "int")
            .scalar(ScalarKind.INT64, "int")
            .scalar(ScalarKind.FLOAT32, "double")
            .scalar(ScalarKind.FLOAT64, "double")
            // A number with no format is a double, never an exact Decimal.
            .scalar(ScalarKind.NUMBER, "double")
            .scalar(ScalarKind.DECIMAL, "Decimal")
            .scalar(ScalarKind.DATE, "DateTime")
            .scalar(ScalarKind.DATE_TIME, "DateTime")
            // A string literal is not a value of these types, so a default of one is left out.
            .scalar(ScalarKind.UUID, "UuidValue")
            .scalar(ScalarKind.URI, "String")
            // A password is held as the SDK's secret type, which prints a placeholder (D288).
            .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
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
            // A list item or map value that may be null is nullable in Dart, as a field of that type is.
            .nullableItem("{0}?")
            .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
            .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .threeStateFieldCell(new FieldCell(ModelDescriptor.THREE_STATE_TYPE + "<{0}>", "", IfIndirect.SKIP),
                    "{0}.value")
            .literal(Literal.Kind.STRING, "'{0}'")
            // A Dart string interpolates $ and a single-quoted one cannot hold a raw line break.
            .stringEscape(ModelDescriptor.StringEscape.ECMASCRIPT)
            .stringEscapesDollar(true)
            .literal(Literal.Kind.BOOL, "{0}")
            .literal(Literal.Kind.INT32, "{0}")
            .literal(Literal.Kind.INT64, "{0}")
            .literal(Literal.Kind.FLOAT64, "{0}")
            .literal(Literal.Kind.DECIMAL, "Decimal.parse('{0}')")
            // A date, date-time or decimal default is parsed from its wire text as the decoder does, so
            // the default equals a decoded value; a container default is a typed literal (D225), and a
            // model in one calls the model's const constructor with the fields it sets.
            .defaultForm(DefaultForm.UUID, "UuidValue.fromString('{0}')")
            .defaultForm(DefaultForm.DURATION, "const Duration(microseconds: {3})")
            .defaultForm(DefaultForm.BYTES, "Uint8List.fromList([{1}])")
            .defaultForm(DefaultForm.BINARY, "Uint8List.fromList([{1}])")
            .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
            .defaultForm(DefaultForm.DATE, "DateTime.parse('{0}')")
            .defaultForm(DefaultForm.DATE_TIME, "DateTime.parse('{0}')")
            .inclusiveUnionDefaultNeedsModelVariant(true)
            .defaultForm(DefaultForm.DECIMAL, "Decimal.parse('{0}')")
            .defaultForm(DefaultForm.LIST, "<{1}>[{0}]")
            .defaultForm(DefaultForm.SET, "<{1}>{{0}}")
            .defaultForm(DefaultForm.MAP, "<String, {1}>{{0}}")
            .defaultForm(DefaultForm.MAP_ENTRY, "{0}: {1}")
            .defaultForm(DefaultForm.MODEL, "{0}({1})")
            .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
            .modelFieldSeparator(", ")
            // The model constructor is const: a container, model or union default is written const, and
            // a parsed date or decimal is left to the decoder, which may call a function.
            .constantDefaults("const ", Set.of("DateTime.parse(", "Decimal.parse(", "UuidValue.fromString(", "Uint8List.fromList("))
            // A format: password property prints as stars.
            .redactsSecrets(true)
            // A scalar branch is built with the union's const named constructor: Value.string('x').
            .defaultForm(DefaultForm.UNION, "{0}.{3}({1})")
            // An anyOf holds a list, so only its redirecting factory can be const.
            .defaultForm(DefaultForm.INCLUSIVE_UNION, "{0}.ofValues(<Object?>[{1}])")
            .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.INT32, ScalarKind.INT64,
                    ScalarKind.FLOAT32, ScalarKind.FLOAT64, ScalarKind.BOOL))
            .defaultForm(DefaultForm.DISCRIMINATOR, "'{0}'")
            // An inline enum is named after its model as well as its property (#309).
            .inlineEnumsNamedByOwner(true)
            .typesInlineEnumArrays(true)
            // The decided name of an inline enum: its model, its property and Enum (AdoptionStatusEnum).
            .inlineEnumTypeSuffix("Enum")
            // The enum is declared in the file of the model that owns it, before its class.
            .declaresInlineEnumsInOwner(true)
            // A free-form property stays Object; inside a list or map it is a Map<String, Object>.
            .freeFormObject("Object")
            // A subtype class defaults its discriminator: DryFood({this.foodType = 'dry', ...}).
            .defaultRules(true, true)
            .followsReferencedDefaults(true)
            // A scalar union variant is decoded from its JSON value (#309), so it is no model member.
            .primitiveUnionMembers(false)
            .importLine("import '{0}';")
            .generatedImportLine("import '{file}.dart';")
            .builtinTypes(java.util.List.of("String", "int", "double", "bool", "Object", "Null", "List", "Map", "Set", "DateTime", "Duration", "UuidValue", "Decimal", SensitiveValues.TYPE_NAME))
            .layout("lib/src/models", "{Name}.dart")
            .apiLayout("lib/src/api")
            // The api template's imports loop needs the SDK import of Uint8List.
            .importFor(SensitiveValues.TYPE_NAME, "../secret_string.dart")
            .importFor(ModelDescriptor.THREE_STATE_TYPE, "../patch_value.dart")
            .importFor("Uint8List", "dart:typed_data")
            .importFor("base64Encode", "dart:convert")
            .importFor("DeepCollectionEquality", "package:collection/collection.dart")
            // The support library holds the serializer helpers every model file calls.
            .importFor("ObjectSerializer", "../object_serializer.dart")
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

    /** How Dart reads and writes a value of each shape. */
    static ShapeCodec shapeCodec() {
        final ShapeCodec codec = ShapeCodec.declare();
        final String fn = "(Object? e) => ";
        codec.rule("decode", "list", fn + "deserializeArray(e, %{item:decode})%{unique?.toSet()}")
                .rule("decode", "map", fn + "deserializeMap(e, %{item:decode})")
                .rule("decode", "bytes", fn + "decodeBase64(e as String)")
                .rule("decode", "enumeration,!rawDouble", fn + "%{type}.fromJson(e as %{raw})")
                .rule("decode", "enumeration,rawDouble", fn + "%{type}.fromJson((e as num).toDouble())")
                .rule("decode", "dateTime", fn + "parseDateTime(e as String)")
                .rule("decode", "date", fn + "parseDate(e as String)")
                .rule("decode", "uuid", fn + "UuidValue.fromString(e as String)")
                .rule("decode", "duration", fn + "parseProtobufDuration(e as String)")
                .rule("decode", "declaredDecimalNumber", fn + "readDecimalValue(e)")
                .rule("decode", "decimalString", fn + "parseDecimalString(e)")
                .rule("decode", "floatLike", fn + "readDouble(e)")
                .rule("decode", "int32", fn + "readInt32(e)")
                .rule("decode", "int64", fn + "readInt64(e)")
                .rule("decode", "unformattedInteger", fn + "readInt64(e)")
                .rule("decode", "ipv4", fn + "parseIpv4Address(e as String)")
                .rule("decode", "ipv6", fn + "parseIpv6Address(e as String)")
                .rule("decode", "secret", fn + "SecretString(e as String)")
                .rule("decode", "castable", fn + "e as %{type}")
                .rule("decode", "tuple", fn + "%{fn}FromJson(e)")
                .rule("decode", "object", fn + "%{type}.fromJson(e as Map<String, dynamic>)")
                .rule("decode", "union", fn + "%{type}.fromJson(e)");
        codec.rule("entryDecoder", "nullable", fn + "deserializeNullable(e, %{self:decode})")
                .rule("entryDecoder", "!nullable", "%{self:decode}");
        final String value = "json['%{wire}']";
        codec.rule("read", "list", "deserializeArray(" + value + " as List, %{item:decode})%{unique?.toSet()}")
                .rule("read", "map", "%{item:readMapOf}")
                .rule("read", "bytes", "decodeBase64(" + value + " as String)")
                .rule("read", "enumeration,!rawDouble", "%{type}.fromJson(" + value + " as %{raw})")
                .rule("read", "enumeration,rawDouble", "%{type}.fromJson((" + value + " as num).toDouble())")
                .rule("read", "dateTime", "parseDateTime(" + value + " as String)")
                .rule("read", "date", "parseDate(" + value + " as String)")
                .rule("read", "uuid", "UuidValue.fromString(" + value + " as String)")
                .rule("read", "duration", "parseProtobufDuration(" + value + " as String)")
                .rule("read", "declaredDecimalNumber", "readDecimal(json, '%{wire}')")
                .rule("read", "decimalString", "parseDecimalString(" + value + ")")
                .rule("read", "floatLike", "readDouble(" + value + ")")
                .rule("read", "int32", "readInt32(" + value + ")")
                .rule("read", "int64", "readInt64(" + value + ")")
                .rule("read", "unformattedInteger", "readInt64(" + value + ")")
                .rule("read", "uri", "parseUri(" + value + " as String)")
                .rule("read", "ipv4", "parseIpv4Address(" + value + " as String)")
                .rule("read", "ipv6", "parseIpv6Address(" + value + " as String)")
                .rule("read", "secret", "SecretString(" + value + " as String)")
                .rule("read", "castable,!uri", value + " as %{type}")
                .rule("read", "tuple", "%{fn}FromJson(" + value + ")")
                .rule("read", "object", "%{type}.fromJson(" + value + " as Map<String, dynamic>)")
                .rule("read", "union", "%{type}.fromJson(" + value + ")");
        codec.rule("readMapOf", "bytes",
                        "(" + value + " as Map<String, dynamic>).map((k, v) => MapEntry(k, decodeBase64(v as String)))")
                .rule("readMapOf", "castable", "(" + value + " as Map<String, dynamic>).cast<String, %{type}%{nullable??}>()")
                .rule("readMapOf", "!bytes,!castable", "deserializeMap(" + value + " as Map<String, dynamic>, %{self:decode})");
        final String present = value + " != null ? %{self:read} : null";
        codec.rule("readOptional", "list", present)
                .rule("readOptional", "map", "%{item:readOptionalMapOf}")
                .rule("readOptional", "declaredDecimalNumber", "readDecimalOrNull(json, '%{wire}')")
                .rule("readOptional", "decimalString", "parseDecimalStringOrNull(" + value + ")")
                .rule("readOptional", "floatLike", "readDoubleOrNull(" + value + ")")
                .rule("readOptional", "int32", "readInt32OrNull(" + value + ")")
                .rule("readOptional", "int64", "readInt64OrNull(" + value + ")")
                .rule("readOptional", "unformattedInteger", "readInt64OrNull(" + value + ")")
                .rule("readOptional", "castable,!uri", value + " as %{type}?")
                .rule("readOptional", "castable,uri", present);
        for (final String converted : new String[] {"bytes", "enumeration", "dateTime", "date", "uuid", "duration",
            "ipv4", "ipv6", "secret", "tuple", "object", "union"}) {
            codec.rule("readOptional", converted, present);
        }
        codec.rule("readOptionalMapOf", "bytes",
                        "(" + value + " as Map<String, dynamic>?)?.map((k, v) => MapEntry(k, decodeBase64(v as String)))")
                .rule("readOptionalMapOf", "castable",
                        "(" + value + " as Map<String, dynamic>?)?.cast<String, %{type}%{nullable??}>()")
                .rule("readOptionalMapOf", "!bytes,!castable",
                        value + " != null ? deserializeMap(" + value + " as Map<String, dynamic>, %{self:decode}) : null");
        codec.rule("variant", "int32", "readInt32(json)")
                .rule("variant", "int64", "readInt64(json)")
                .rule("variant", "unformattedInteger", "readInt64(json)")
                .rule("variant", "floatLike", "readDouble(json)")
                .rule("variant", "object", "%{type}.fromJson(json)")
                .rule("variant", "union", "%{type}.fromJson(json)")
                .rule("variant", "map", "deserializeMap(json, %{item:decode})")
                .rule("variant", "!int32,!int64,!unformattedInteger,!floatLike,!object,!union,!map", "(%{self:decode})(json)");
        codec.rule("encodeOpen", "bytes", "base64Encode(")
                .rule("encodeOpen", "dateTime", "formatDateTimeOffset(")
                .rule("encodeOpen", "duration", "formatProtobufDuration(")
                .rule("encodeOpen", "decimalString", "decimalText(")
                .rule("encodeOpen", "tuple", "%{fn}ToJson(")
                .rule("encodeOpen", "any", "wireValue(");
        codec.rule("encodeClose", "bytes", ")")
                .rule("encodeClose", "dateTime", ")")
                .rule("encodeClose", "duration", ")")
                .rule("encodeClose", "decimalString", ")")
                .rule("encodeClose", "tuple", ")")
                .rule("encodeClose", "any", ")")
                .rule("encodeClose", "date", ".toIso8601String().substring(0, 10)")
                .rule("encodeClose", "uuid", ".toString()")
                .rule("encodeClose", "secret", ".expose()")
                .rule("encodeClose", "enumeration", ".toJson()")
                .rule("encodeClose", "object", ".toJson()")
                .rule("encodeClose", "union", ".toJson()");
        codec.rule("entryValue", "projected",
                        "%{nullable?entry.value == null ? null : }%{self:encodeOpen}entry.value%{nullable?!}%{self:encodeClose}")
                .rule("entryValue", "!projected,!any,!list,!map", "entry.value")
                .rule("entryValue", "any", "wireValue(entry.value)")
                .rule("entryValue", "list", "wireJson(entry.value)")
                .rule("entryValue", "map", "wireJson(entry.value)");
        codec.rule("write", "list", "%{item:writeListOf}")
                .rule("write", "map", "%{item:writeMapOf}")
                .rule("write", "!list,!map", "%{self:encodeOpen}%{name}%{self:encodeClose}");
        codec.rule("writeListOf", "list", "wireJson(%{name})")
                .rule("writeListOf", "map", "wireJson(%{name})")
                .rule("writeListOf", "projected",
                        "wireList(%{name}, %{name}.map((e) => %{nullable?e == null ? null : }%{self:encodeOpen}e%{self:encodeClose}))")
                .rule("writeListOf", "named", "wireList(%{name}, %{name}.map((e) => e%{nullable??}%{self:encodeClose}))")
                .rule("writeListOf", "any", "wireList(%{name}, %{name}.map(wireValue))")
                .rule("writeListOf", "!projected,!named,!list,!map,!any", "wireList(%{name}, %{name})");
        codec.rule("writeMapOf", "projected",
                        "wireMap(%{name}.map((k, v) => MapEntry(k, %{nullable?v == null ? null : }%{self:encodeOpen}v%{self:encodeClose})))")
                .rule("writeMapOf", "list", "wireJson(%{name})")
                .rule("writeMapOf", "map", "wireJson(%{name})")
                .rule("writeMapOf", "!projected,!list,!map", "wireValue(%{name})");
        codec.rule("writeOptional", "list", "%{item:writeOptionalListOf}")
                .rule("writeOptional", "map", "%{item:writeOptionalMapOf}")
                .rule("writeOptional", "!list,!map",
                        "%{self:encodeOpen}%{name}%{projected?!}%{named?!}%{self:encodeClose}");
        codec.rule("writeOptionalListOf", "list", "wireJson(%{name})")
                .rule("writeOptionalListOf", "map", "wireJson(%{name})")
                .rule("writeOptionalListOf", "projected",
                        "wireListOrNull(%{name}, %{name}?.map((e) => %{nullable?e == null ? null : }%{self:encodeOpen}e%{self:encodeClose}))")
                .rule("writeOptionalListOf", "named",
                        "wireListOrNull(%{name}, %{name}?.map((e) => e%{nullable??}%{self:encodeClose}))")
                .rule("writeOptionalListOf", "any", "wireListOrNull(%{name}, %{name}?.map(wireValue))")
                .rule("writeOptionalListOf", "!projected,!named,!list,!map,!any", "wireListOrNull(%{name}, %{name})");
        codec.rule("writeOptionalMapOf", "projected",
                        "wireMapOrNull(%{name}?.map((k, v) => MapEntry(k, %{nullable?v == null ? null : }%{self:encodeOpen}v%{self:encodeClose})))")
                .rule("writeOptionalMapOf", "list", "wireJson(%{name})")
                .rule("writeOptionalMapOf", "map", "wireJson(%{name})")
                .rule("writeOptionalMapOf", "!projected,!list,!map", "wireValue(%{name})");
        return codec;
    }
}
