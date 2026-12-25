package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumMemberSpelling;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldOrder;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.Set;

/**
 * How Elixir models look, as data for the shared model generator. It holds no code path: every
 * value is a string, an enum constant, a number, a boolean or a collection of those.
 */
public final class ElixirModelDescriptor {

    /** The Elixir descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private ElixirModelDescriptor() {
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("elixir")
                .docComment("  ", io.github.mridang.codegen.generators.model.DocText.Escape.HEREDOC)
                .operationCasing(NamingConvention.SNAKE_CASE)
                .injectedArguments("_param", "api", "opts", "options", "auth", "path", "query_params",
                        "header_params", "request_body", "cookie_parts", "declared_content_types", "server",
                        "server_module", "server_url", "call", "timeout", "headers", "max_retries",
                        "should_retry")
                // A module is PascalCase, and a struct field, an enum atom and a file are snake_case.
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                // The file of the Models namespace module.
                .reservedFileNames("_", "models_module")
                .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/elixir.txt"))
                .escape(EscapeRule.PREFIX, "_")
                // A used variable may not start with an underscore (--warnings-as-errors), so a path
                // or body argument takes the escape as a suffix; fields and option keys keep it.
                .argumentSuffix("_")
                // A digit-leading field takes the letter n, as every language does (digitLeadingFallback).
                .digitPrefix("n")
                // An enum module defines all_values/0, so no member atom may take that name.
                // A member is a zero-argument function of its module, so a member named like a Kernel function of
                // no arguments conflicts with the import where all_values() calls it.
                .reservedEnumMembers(Set.of("all_values", "ALL_VALUES", "binding", "node", "self", "make_ref"))
                // An enum member is an atom, written in lower case.
                .enumMemberSpelling(EnumMemberSpelling.LOWER_CASE)
                // A module name starts with a letter, so __refvalue names its enum Refvalue, not __refvalueEnum.
                .letterTypeNames(true)
                // An inline enum is a module nested in its owner, named after the field.
                .inlineEnumName("{0}Enum")
                // A type annotation names a struct by its full module, a nested enum by its own type and a
                // list of an inline enum by the union of its atoms.
                .annotations("{module}.Models.{0}.t()", "{0}.t()", ":\"{0}\"", " | ")
                // The object serializer tells these from a plain string or number by name.
                .runtimeScalar(ScalarKind.BYTES, "ByteArray")
                .runtimeScalar(ScalarKind.UUID, "UUID")
                .runtimeScalar(ScalarKind.URI, "URI")
                .runtimeScalar(ScalarKind.DECIMAL, "DecimalString")
                .runtimeScalar(ScalarKind.PASSWORD, io.github.mridang.codegen.generators.SensitiveValues.TYPE_NAME)
                // A password field is held back from inspect/1.
                .redactsSecrets(true)
                // A union variant is named from its type, so a renamed class keeps its own accessors.
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "Of", false)
                // A property is deprecated by its own schema or the one it refers to.
                .deprecatedByReference(true)
                // A date-time default is the sigil or struct the generator spells; a Decimal is built from its exact
                // text and never from a float.
                // A field's default is the decided one, and an enum default is the member's quoted atom.
                .decidedDefaults(true)
                .enumDefaultIsMember(true)
                .refSiblingEnumDefaultIsMember(true)
                .scalar(ScalarKind.STRING, "String.t()")
                .scalar(ScalarKind.PASSWORD, io.github.mridang.codegen.generators.SensitiveValues.TYPE_NAME + ".t()")
                .scalar(ScalarKind.BOOL, "boolean()")
                .scalar(ScalarKind.INT16, "integer()")
                .scalar(ScalarKind.INT32, "integer()")
                .scalar(ScalarKind.INT64, "integer()")
                .scalar(ScalarKind.FLOAT32, "float()")
                .scalar(ScalarKind.FLOAT64, "float()")
                .scalar(ScalarKind.NUMBER, "float()")
                // format: decimal is the exact Decimal.t() of the hex decimal package (#157, D135).
                .scalar(ScalarKind.DECIMAL, "Decimal.t()")
                .scalar(ScalarKind.DATE, "Date.t()")
                .scalar(ScalarKind.DATE_TIME, "DateTime.t()")
                .scalar(ScalarKind.TIME, "Time.t()")
                // google.protobuf.Duration text on the wire; Duration needs Elixir 1.17, the floor is 1.18.
                .scalar(ScalarKind.DURATION, "Duration.t()")
                // The Erlang :inet tuples, read strictly and written as RFC 5952 text.
                .scalar(ScalarKind.IPV4, ":inet.ip4_address()")
                .scalar(ScalarKind.IPV6, ":inet.ip6_address()")
                .scalar(ScalarKind.UUID, "String.t()")
                .scalar(ScalarKind.URI, "String.t()")
                .scalar(ScalarKind.BYTES, "binary()")
                .scalar(ScalarKind.BINARY, "binary()")
                .scalar(ScalarKind.ANY, "any()")
                .scalar(ScalarKind.OBJECT, "map()")
                .scalar(ScalarKind.NULL, "nil")
                .container(Container.LIST, "list")
                .container(Container.SET, "MapSet.t()")
                .container(Container.MAP, "map()")
                .primitives(Set.of(
                        "String.t()", "boolean()", "integer()", "float()", "binary()", "map()",
                        "any()", "atom()", "list", "nil", "Time.t()", "Duration.t()", "Decimal.t()",
                        ":inet.ip4_address()", ":inet.ip6_address()"))
                .list("[{0}]")
                .map("%{String.t() => {0}}")
                // An object with no declared properties is the bare map type, as before.
                .freeFormObject("map()")
                // A hash-brace inside a double-quoted string would interpolate, so it is written escaped.
                .stringEscape(ModelDescriptor.StringEscape.NEWLINES_AND_TABS)
                .stringReplacement("#{", "\\#{")
                // The legacy type builder spells a list [x] and a map %{String.t() => x}; a map has string keys.
                .generatorContainers("[%2$s]", "%%{%2$s => %3$s}", "String.t()", "any()")
                // A uniqueItems array is a MapSet; its order is unspecified (S6).
                .set("MapSet.t({0})")
                // The typespec of the wire value that an enum module's value/1 returns.
                .enumRawType(Literal.Kind.STRING, "String.t()")
                .enumRawType(Literal.Kind.INT32, "integer()")
                .enumRawType(Literal.Kind.INT64, "integer()")
                .enumRawType(Literal.Kind.FLOAT64, "float()")
                .enumRawType(Literal.Kind.BOOL, "boolean()")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0} | nil", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0} | nil", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0} | nil", "", IfIndirect.SKIP))
                .threeStateFieldCell(new FieldCell("{0} | nil | {moduleName}." + ModelDescriptor.THREE_STATE_TYPE
                        + ".absent()", "", IfIndirect.SKIP), "{0}")
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT32, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "Decimal.new(\"{0}\")")
                .defaultForm(DefaultForm.TIME, "~T[{0}]")
                // Inside a container or union default a date-time is a sigil, or the struct when it has an offset.
                .defaultForm(DefaultForm.ELEMENT_DATE_TIME, "~U[{0} {1}Z]")
                .defaultForm(DefaultForm.ELEMENT_DATE_TIME_OFFSET, "%DateTime{year: {0}, month: {1}, day: {2},"
                    + " hour: {3}, minute: {4}, second: {5}, microsecond: {{6}, 3}, time_zone: \"Etc/UTC\","
                    + " zone_abbr: \"UTC\", utc_offset: {7}, std_offset: 0}")
                // {2} is the configured root module.
                .defaultForm(DefaultForm.MODEL, "%{2}.Models.{0}{{1}}")
                .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
                .modelFieldSeparator(", ")
                // The serializer writes milliseconds, so the decoder reads every date-time at that precision.
                .defaultForm(DefaultForm.DATE_TIME, "DateTime.from_iso8601(\"{0}\") |> elem(1)"
                    + " |> Map.put(:microsecond, {div({8}, 1_000_000) * 1000, 3})")
                // The struct the deserializer builds, so a default equals the same value read from the wire.
                .defaultForm(DefaultForm.DURATION,
                    "%Duration{second: div({3}, 1_000_000), microsecond: {rem({3}, 1_000_000), 6}}")
                .defaultForm(DefaultForm.BYTES, "<<{1}>>")
                .defaultForm(DefaultForm.BINARY, "<<{1}>>")
                .defaultForm(DefaultForm.IPV4, "{{1}}")
                .defaultForm(DefaultForm.IPV6, "{{1}}")
                .defaultForm(DefaultForm.NULL, "nil")
                // An enum default is the member's atom, as the decoder builds it.
                .defaultForm(DefaultForm.ENUM_MEMBER, ":{1}")
                .defaultForm(DefaultForm.DATE, "~D[{0}]")
                .defaultForm(DefaultForm.LIST, "[{0}]")
                .defaultForm(DefaultForm.SET, "MapSet.new([{0}])")
                // A map default has string keys, as a decoded map has (D225).
                .defaultForm(DefaultForm.MAP, "%{{0}}")
                .defaultForm(DefaultForm.MAP_ENTRY, "{0} => {1}")
                // A union value is the bare value of its matched branch, with no wrapper.
                .defaultForm(DefaultForm.UNION, "{1}")
                .defaultSeparator(", ")
                // OTP 27 matches the pattern 0.0 against +0.0 only and warns, which fails
                // --warnings-as-errors, so a zero float member is written +0.0.
                .zeroFloat("+0.0")
                // defstruct takes its plain atoms first and its key: default pairs last.
                .fieldOrder(FieldOrder.STRUCT_DEFAULT_LAST)
                // A variant struct carries its own discriminator value, so encoding writes it (Gap K).
                .discriminatorOnVariant(true)
                .builtinTypes(java.util.List.of("String", "Decimal", "Date", "DateTime", "Time", "Duration", "MapSet", "SecretString", "integer", "float", "boolean", "binary", "any", "map", "nil"))
                .layout("lib/{packageName}/models", "{Name}.ex")
                .apiLayout("lib/{packageName}/api")
                .capabilities(Equality.NONE, Hashing.NONE)
                .forms(ObjectForm.STRUCT, EnumForm.CLASS_CONSTANTS, UnionForm.TAGGED_DISPATCH)
                .build();
    }
}
