package io.github.mridang.codegen.generators.rust;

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
import java.util.List;
import java.util.Set;

/**
 * How Rust models look, as data only: the shared model generator reads every Rust model decision
 * it covers from here, and {@link BetterRustCodegen} declares no model naming or type syntax of its
 * own.
 */
public final class RustModelDescriptor {

    /**
     * Prelude types a generated model name must not shadow: every module glob-imports the models,
     * so a model {@code Result} breaks each {@code Result<T, E>} there. Each takes the {@code Model}
     * prefix; the wire name is unchanged. An operation's return type names the renamed model too
     * ({@link BetterRustCodegen#renamePreludeModels}).
     */
    static final List<String> PRELUDE = List.of(
            "Result", "Option", "Vec", "Box", "Some", "None", "Ok", "Err");

    /**
     * Primitives spelled in Pascal case, so a schema can be named like one: a struct {@code String}
     * in {@code models::string} shadowed the std type inside its own module, and its field of type
     * {@code String} recursed into itself. Each takes the {@code Model} prefix, as in Node and Kotlin.
     */
    private static final List<String> PASCAL_PRIMITIVES = List.of("String", "Vec", "HashMap");

    /** The Rust primitives, which a reference that resolves to one keeps. */
    private static final Set<String> PRIMITIVES = Set.of(
            "String", "bool", "i8", "i16", "i32", "i64", "u8", "u16", "u32", "u64", "f32", "f64",
            "char", "Vec", "HashMap", "uuid::Uuid", "rust_decimal::Decimal");

    /**
     * The keywords that cannot be raw identifiers ({@code r#crate} is rejected by the compiler),
     * so they keep the leading-underscore escape.
     */
    private static final Set<String> NON_RAW_KEYWORDS = Set.of("crate", "self", "super", "Self");

    /**
     * The Rust types that derive both {@code Hash} and {@code Eq}. Floats, JSON values, maps and
     * sets are not here, so a model holding one derives neither.
     */
    private static final Set<String> HASHABLE = Set.of(
            "String", "bool", "char",
            "i8", "i16", "i32", "i64", "i128", "isize",
            "u8", "u16", "u32", "u64", "u128", "usize",
            "uuid::Uuid", "rust_decimal::Decimal",
            "chrono::NaiveTime", "chrono::TimeDelta",
            "std::net::Ipv4Addr", "std::net::Ipv6Addr",
            "crate::date_time::DateTime");

    /** The Rust descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private RustModelDescriptor() {
    }

    private static ModelDescriptor build() {
        final ModelDescriptor.Builder b = ModelDescriptor.builder("rust")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                // The Rust strict, reserved and 2024-edition keywords of the language reference, with
                // the weak keywords (macro_rules, union) kept so field names never shadow them.
                .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/rust.txt"))
                // A keyword is a raw identifier (r#type): a leading underscore reads as "unused".
                .escape(EscapeRule.PREFIX, "r#")
                // A raw identifier must start like an identifier, and four keywords cannot be one.
                .escapeFallback("_", NON_RAW_KEYWORDS)
                // An integer member is cased like every other variant: NUMBER_1 is Number1.
                .casesNumericMembers(true)
                .uppercaseNames(ModelDescriptor.UppercaseNames.APPLY_CASING)
                .digitPrefix("_")
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.BOOL, "bool")
                .scalar(ScalarKind.INT32, "i32")
                .scalar(ScalarKind.INT64, "i64")
                .scalar(ScalarKind.FLOAT32, "f32")
                .scalar(ScalarKind.FLOAT64, "f64")
                // format: decimal is exact (D135), read from the JSON text and never through an f64.
                .scalar(ScalarKind.DECIMAL, "rust_decimal::Decimal")
                .scalar(ScalarKind.DATE, "chrono::NaiveDate")
                // The SDK-owned newtype writes the canonical wire form in every position.
                .scalar(ScalarKind.DATE_TIME, "crate::date_time::DateTime")
                .scalar(ScalarKind.UUID, "uuid::Uuid")
                .scalar(ScalarKind.URI, "String")
                .scalar(ScalarKind.BYTES, "Vec<u8>")
                .scalar(ScalarKind.BINARY, "Vec<u8>")
                .scalar(ScalarKind.INT16, "i16")
                // A bare number is a float; only format: decimal is the exact decimal.
                .scalar(ScalarKind.NUMBER, "f64")
                // format: time is written HH:MM:SS[.fff]; format: duration goes through the
                // protobuf-JSON adapter (crate::proto_duration) the template applies.
                .scalar(ScalarKind.TIME, "chrono::NaiveTime")
                .scalar(ScalarKind.DURATION, "chrono::TimeDelta")
                // Free-form JSON is the SDK-owned wrapper, so no serde_json type leaks.
                .scalar(ScalarKind.ANY, "crate::json_value::JsonValue")
                .scalar(ScalarKind.NULL, "()")
                .generatorContainers("Vec<%2$s>", "std::collections::HashMap<%2$s, %3$s>", "String",
                        "crate::json_value::JsonValue")
                .list("Vec<{0}>")
                .map("std::collections::HashMap<String, {0}>")
                // A uniqueItems model field is a set; an operation parameter stays a Vec.
                .uniqueItems("std::collections::HashSet<{0}>")
                .extraType("File", "Vec<u8>")
                .extraType("ipv4", "std::net::Ipv4Addr")
                .extraType("ipv6", "std::net::Ipv6Addr")
                .extraType("array", "Vec")
                .extraType("List", "Vec")
                .extraType("set", "std::collections::HashSet")
                .extraType("map", "std::collections::HashMap")
                // Only an integer enum has a raw type in the code (its serde_repr discriminant).
                .enumRawType(Literal.Kind.INT32, "i64")
                .enumRawType(Literal.Kind.INT64, "i64")
                // A struct holding itself has no size: a recursive field is boxed (Box is
                // transparent to serde). A union holds its variants by value, so a cycle through
                // a union is boxed as well.
                .boxing(ModelDescriptor.Boxing.INDIRECTION, "Box<{0}>")
                .boxesUnionCycles(true)
                // Structs cannot be extended, so a classic allOf base is a union of its subtypes.
                .parentForm(ModelDescriptor.ParentForm.UNION_OF_SUBTYPES)
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.WRAP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("Option<{0}>", "", IfIndirect.WRAP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("Option<{0}>", "", IfIndirect.WRAP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("Option<{0}>", "", IfIndirect.WRAP))
                // The literal of a default, as the constructor and the Default impl write it.
                .literal(Literal.Kind.STRING, "String::from(\"{0}\")")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL,
                        "rust_decimal::Decimal::from_str_exact(\"{0}\").expect(\"the default is an exact decimal\")")
                .decimalPoint(Literal.Kind.FLOAT32)
                .decimalPoint(Literal.Kind.FLOAT64)
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}::{1}")
                .defaultForm(DefaultForm.DATE,
                        "\"{0}\".parse::<chrono::NaiveDate>().expect(\"the default is a date\")")
                .defaultForm(DefaultForm.DATE_TIME,
                        "\"{0}\".parse::<crate::date_time::DateTime>().expect(\"the default is a date-time\")")
                // A model default is built with new(required...) and one with_ call per optional field.
                .defaultForm(DefaultForm.MODEL, "{0}::new({1})")
                .defaultForm(DefaultForm.MODEL_FIELD, "{1}")
                .defaultForm(DefaultForm.MODEL_OPTIONAL_FIELD, ".with_{0}({1})")
                .modelFieldSeparator(", ")
                .defaultForm(DefaultForm.MAP, "std::collections::HashMap::from([{0}])")
                .defaultForm(DefaultForm.MAP_ENTRY, "({0}, {1})")
                .defaultForm(DefaultForm.LIST, "vec![{0}]")
                .defaultForm(DefaultForm.SET, "std::collections::HashSet::from([{0}])")
                // The union holds one Option field per branch, named after the branch's type.
                .defaultForm(DefaultForm.UNION_BRANCH, "{0} { {1}: Some({2}), ..Default::default() }")
                // Inline enum elements and an enum field's default are written as the member.
                .inlineEnumDefaults(true)
                .enumDefaultIsMember(true)
                // Each child of a discriminated parent defaults its discriminator to its mapping
                // value; the struct templates apply defaultValue only to optional fields, so a
                // defaulted discriminator is optional and new() does not take it.
                .discriminator(true, true)
                // An inline enum is named after its model and property (PetStatusEnum).
                .inlineEnumsNamedByOwner(true)
                // The discriminator field is a String, so its default is the wire literal.
                .discriminatorAsWireLiteral(true)
                .layout("src/models", "{Name}.rs")
                .capabilities(Equality.DERIVE, Hashing.DERIVE)
                .hashableTypes(HASHABLE)
                .forms(ModelDescriptor.ObjectForm.STRUCT, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.ENUM_WITH_PAYLOAD);
        b.primitives(PRIMITIVES);
        for (final String name : PRELUDE) {
            b.shadowedBuiltin(name, "Model" + name);
        }
        for (final String name : PASCAL_PRIMITIVES) {
            b.shadowedBuiltin(name, "Model" + name);
        }
        return b.build();
    }
}
