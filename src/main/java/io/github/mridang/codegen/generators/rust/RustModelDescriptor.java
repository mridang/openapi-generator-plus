package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.StringEscape;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.VariantNaming;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.ShapeCodec;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.Set;

/**
 * How Rust models look, as data for the shared model generator. It holds no code path: every value
 * is a string, an enum constant, a number, a boolean or a collection of those.
 */
public final class RustModelDescriptor {

    /** The strict, reserved and 2024-edition keywords of Rust, and the weak keywords. */
    static final Set<String> RESERVED = AbstractBetterCodegen.loadReservedWords("/reserved-words/rust.txt");

    /** The keywords that cannot be written as raw identifiers. */
    static final Set<String> NOT_RAW = Set.of("crate", "self", "super", "Self");

    /** The Rust descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private RustModelDescriptor() {
    }

    /**
     * The serde attribute that reads and writes a field whose value needs its own module: {@code serde}
     * for a required field, {@code serdeNullable} for a required nullable one, {@code serdeSeeded} for an
     * optional field with a schema default and {@code serdeOptional} for one without, which also has to
     * say that an absent key is allowed.
     */
    static ShapeCodec shapeCodec() {
        final ShapeCodec codec = ShapeCodec.declare();
        attributes(codec, "serde", "", "", "", "::deserialize");
        attributes(codec, "serdeNullable", "", "::option", "_option", "::option");
        attributes(codec, "serdeSeeded", "", "::option", "_option", "::option");
        attributes(codec, "serdeOptional", ", default", "::option", "_option", "::option");
        return codec;
    }

    private static void attributes(
            ShapeCodec codec, String set, String absent, String module, String container, String uri) {
        final String with = absent + ", with = \"";
        final String serializers = "crate::object_serializer::";
        codec.rule(set, "bytes", with + "super::base64_serde" + module + "\"")
                .rule(set, "list", "%{item:" + set + "Bytes}")
                .rule(set, "list,!unique", "%{item:" + set + "Decimal}")
                .rule(set, "map", "%{item:" + set + "Map}")
                .rule(set, "duration", with + "crate::proto_duration" + module + "\"")
                .rule(set, "time", with + serializers + "naive_time" + module + "\"")
                .rule(set, "uri", absent + ", deserialize_with = \"" + serializers + "absolute_uri" + uri + "\"")
                .rule(set, "declaredDecimalNumber", with + serializers + "decimal_number" + module + "\"")
                .rule(set, "decimalString", with + serializers + "decimal_string" + module + "\"");
        // One adapter reads a date in every container, so the attribute is the same at any depth.
        final String dates = absent + ", deserialize_with = \"" + serializers + "naive_date::deserialize\"";
        codec.rule(set, "date", dates);
        codec.rule(set + "Bytes", "date", dates).rule(set + "Map", "date", dates);
        codec.rule(set + "Bytes", "bytes", with + "super::base64_serde::vec" + container + "\"");
        codec.rule(set + "Map", "bytes", with + "super::base64_serde::map" + container + "\"");
        codec.rule(set + "Decimal", "declaredDecimalNumber", with + serializers + "decimal_number::vec" + container + "\"")
                .rule(set + "Decimal", "decimalString", with + serializers + "decimal_string::vec" + container + "\"");
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("rust")
                .shapeCodec(shapeCodec())
                .docComment("/// ", io.github.mridang.codegen.generators.model.DocText.Escape.RUSTDOC)
                .operationCasing(NamingConvention.SNAKE_CASE)
                .injectedArguments("_param", "options", "server", "request_content_type", "timeout",
                        "max_retries", "should_retry", "header", "raw_query", "call_options", "path", "query_params",
                        "header_params", "cookie_parts", "form_pairs", "headers", "auth", "params", "result",
                        "status_code", "raw_body", "server_url", "opts", "items", "multipart",
                        "request_body", "object_pairs", "omit_headers", "request_url")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                // The files the generator writes into src/models itself.
                .reservedFileNames("_", "mod", "base64_serde")
                .reserved(RESERVED)
                // The loader lower-cases the words, and Rust's Self keyword is capitalised, so it is listed here.
                .reserved(Set.of("Self"))
                // A keyword used as a name is a raw identifier; a few keywords cannot be one.
                .escape(EscapeRule.PREFIX, "r#")
                .escapeFallback(NOT_RAW, "_")
                // A model named like a prelude item or a primitive would shadow it in its own module.
                .shadowedBuiltin("Result", "ModelResult")
                .shadowedBuiltin("Option", "ModelOption")
                .shadowedBuiltin("Vec", "ModelVec")
                .shadowedBuiltin("Box", "ModelBox")
                .shadowedBuiltin("Some", "ModelSome")
                .shadowedBuiltin("None", "ModelNone")
                .shadowedBuiltin("Ok", "ModelOk")
                .shadowedBuiltin("Err", "ModelErr")
                .shadowedBuiltin("String", "ModelString")
                // The Default trait is implemented and called by name where models are imported, so a
                // model named Default keeps its name and the trait is qualified (#367).
                .qualifiedBuiltin("Default", "std::default::Default")
                .digitPrefix("_")
                .emptyEnumMember("Empty")
                // An integer member takes the casing of every other variant: Number1, NumberMinus1.
                .casesNumericMembers(true)
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.PASSWORD, "crate::secret_string::" + io.github.mridang.codegen.generators.SensitiveValues.TYPE_NAME)
                .scalar(ScalarKind.BOOL, "bool")
                .scalar(ScalarKind.INT16, "i16")
                .scalar(ScalarKind.INT32, "i32")
                .scalar(ScalarKind.INT64, "i64")
                .scalar(ScalarKind.FLOAT32, "f32")
                .scalar(ScalarKind.FLOAT64, "f64")
                .scalar(ScalarKind.NUMBER, "f64")
                .scalar(ScalarKind.IPV4, "std::net::Ipv4Addr")
                .scalar(ScalarKind.IPV6, "std::net::Ipv6Addr")
                .scalar(ScalarKind.DECIMAL, "rust_decimal::Decimal")
                .scalar(ScalarKind.DATE, "chrono::NaiveDate")
                .scalar(ScalarKind.DATE_TIME, "crate::date_time::DateTime")
                .scalar(ScalarKind.TIME, "chrono::NaiveTime")
                .scalar(ScalarKind.DURATION, "chrono::TimeDelta")
                .scalar(ScalarKind.UUID, "uuid::Uuid")
                .scalar(ScalarKind.URI, "String")
                .scalar(ScalarKind.BINARY, "Vec<u8>")
                .scalar(ScalarKind.BYTES, "Vec<u8>")
                .scalar(ScalarKind.ANY, "crate::json_value::JsonValue")
                .scalar(ScalarKind.NULL, "crate::json_value::JsonValue")
                // The SDK's own wrapper, so no serde_json type reaches a public signature.
                .freeFormObject("crate::json_value::JsonValue")
                .extraType("array", "Vec")
                .extraType("List", "Vec")
                .extraType("set", "std::collections::HashSet")
                .extraType("map", "std::collections::HashMap")
                .primitives(Set.of("String", "bool", "i8", "i16", "i32", "i64", "u8", "u16", "u32", "u64",
                        "f32", "f64", "char", "Vec", "HashMap", "uuid::Uuid", "rust_decimal::Decimal"))
                .generatorContainers("Vec<%2$s>", "std::collections::HashMap<%2$s, %3$s>", "String",
                        "crate::json_value::JsonValue")
                .numericTypes(Set.of("i32", "i64", "f32", "f64"))
                .enumRawType(Literal.Kind.STRING, "String")
                .enumRawType(Literal.Kind.BOOL, "bool")
                .enumRawType(Literal.Kind.INT32, "i64")
                .enumRawType(Literal.Kind.INT64, "i64")
                .enumRawType(Literal.Kind.FLOAT64, "f64")
                .list("Vec<{0}>")
                .set("std::collections::HashSet<{0}>")
                // A uniqueItems parameter is a Vec, only a model field is a set.
                .setsOnlyInModels(true)
                .map("std::collections::HashMap<String, {0}>")
                // A float, a JSON value, a map and a set are not Hash, so a set of one is a Vec.
                .unhashable(Set.of(ScalarKind.FLOAT32, ScalarKind.FLOAT64, ScalarKind.NUMBER, ScalarKind.ANY,
                        ScalarKind.NULL), Set.of(Container.MAP, Container.SET))
                .scalarsWithoutZeroValue(Set.of(ScalarKind.IPV4, ScalarKind.IPV6))
                // A recursive member is boxed, or the type would have no size.
                .boxing(Boxing.INDIRECTION, "Box<{0}>")
                .boxesUnionVariants(true)
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.WRAP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("Option<{0}>", "", IfIndirect.WRAP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("Option<{0}>", "", IfIndirect.WRAP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("Option<{0}>", "", IfIndirect.WRAP))
                .variantNaming(VariantNaming.TYPE_TEXT, "", false)
                .inlineEnumsNamedByOwner(true)
                .inlineEnumTypeSuffix("Enum")
                // The owner's file declares each inline enum, such as PetStatusEnum.
                .declaresInlineEnumsInOwner(true)
                // An enum default is the variant, and a discriminator keeps its wire text.
                // A property is deprecated by its own schema or the one it refers to.
                .deprecatedByReference(true)
                .enumDefaultIsMember(true)
                .refSiblingEnumDefaultIsMember(true)
                .discriminatorDefaultIsLiteral(true)
                // A discriminated allOf base is the union of its subtypes: structs cannot be subclassed.
                .parentForm(ModelDescriptor.ParentForm.UNION)
                .discriminator(true, true)
                .decidedDefaults(true)
                // A property that references a component with a default takes it, such as a Swatch.
                .followsReferencedDefaults(true)
                // A format: password field is masked in Debug (F867).
                .redactsSecrets(true)
                .stringEscape(StringEscape.CONTROL_CHARACTERS)
                .controlCharacterForm("\\u{%04X}")
                // The outer Option is the presence of the key and the inner one is the value or null (D460), as serde
                // users write a field of a merge patch.
                .threeStateFieldCell(new FieldCell("Option<Option<{0}>>", "", IfIndirect.WRAP), "{0}")
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT32, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                // An exact decimal is built from its text, so no digit passes through an f64.
                .literal(Literal.Kind.DECIMAL,
                        "rust_decimal::Decimal::from_str_exact(\"{0}\").expect(\"the default is an exact decimal\")")
                // A floating-point literal needs a decimal point: Some(2) does not coerce to f64.
                .decimalPoint(Literal.Kind.FLOAT32)
                .decimalPoint(Literal.Kind.FLOAT64)
                .defaultForm(DefaultForm.TIME, "chrono::NaiveTime::from_hms_nano_opt({1}, {2}, {3}, {4}).expect(\"the default is a time\")")
                .defaultForm(DefaultForm.DURATION, "chrono::TimeDelta::new({1}, {2}).expect(\"the default is a duration\")")
                .defaultForm(DefaultForm.BYTES, "vec![{1}]")
                .defaultForm(DefaultForm.BINARY, "vec![{1}]")
                .defaultForm(DefaultForm.IPV4, "std::net::Ipv4Addr::new({1})")
                .defaultForm(DefaultForm.IPV6, "std::net::Ipv6Addr::new({1})")
                .defaultForm(DefaultForm.NULL, "None")
                .defaultForm(DefaultForm.STRING, "String::from({0})")
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}::{1}")
                .defaultForm(DefaultForm.DATE,
                        "\"{0}\".parse::<chrono::NaiveDate>().expect(\"the default is a date\")")
                .defaultForm(DefaultForm.DATE_TIME,
                        "\"{0}\".parse::<crate::date_time::DateTime>().expect(\"the default is a date-time\")")
                .defaultForm(DefaultForm.UUID,
                        "uuid::Uuid::parse_str(\"{0}\").expect(\"the default is a uuid\")")
                .defaultForm(DefaultForm.LIST, "vec![{0}]")
                .defaultForm(DefaultForm.SET, "std::collections::HashSet::from([{0}])")
                .defaultForm(DefaultForm.MAP, "std::collections::HashMap::from([{0}])")
                .defaultForm(DefaultForm.MAP_ENTRY, "({0}, {1})")
                // A model takes its required properties in new() and each optional one by its copy method.
                .defaultForm(DefaultForm.MODEL, "{0}::new({1})")
                .defaultForm(DefaultForm.MODEL_FIELD, "{1}")
                .modelFieldSeparator(", ")
                .defaultForm(DefaultForm.MODEL_CHAINED_FIELD, ".with_{0}({1})")
                // A oneOf is an enum, so its default is the variant; an anyOf is a struct of options.
                .defaultForm(DefaultForm.UNION, "{0}::{4}({1})")
                .defaultForm(DefaultForm.INCLUSIVE_UNION, "{0} { {5}: Some({1}), ..Default::default() }")
                .importLine("use {0};")
                .generatedImportLine("use super::{name};")
                .generatedImportsByName()
                .builtinTypes(java.util.List.of("String", "bool", "i16", "i32", "i64", "f32", "f64", "u8", "std", "crate", "chrono", "rust_decimal", "uuid", "Vec", "HashSet", "HashMap", "Option", "Box"))
                .layout("src/models", "{Name}.rs")
                .apiLayout("src/api")
                .capabilities(Equality.DERIVE, Hashing.DERIVE)
                .forms(ObjectForm.STRUCT, EnumForm.CLASS_CONSTANTS, UnionForm.ENUM_WITH_PAYLOAD)
                .build();
    }
}
