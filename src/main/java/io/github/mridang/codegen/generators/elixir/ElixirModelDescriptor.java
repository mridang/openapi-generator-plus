package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumMemberSpelling;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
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
                // A module is PascalCase, and a struct field, an enum atom and a file are snake_case.
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/elixir.txt"))
                .escape(EscapeRule.PREFIX, "_")
                .digitPrefix("_")
                // An enum module defines all_values/0, so no member atom may take that name.
                .reservedEnumMembers(Set.of("all_values", "ALL_VALUES"))
                // An enum member is an atom, written in lower case.
                .enumMemberSpelling(EnumMemberSpelling.LOWER_CASE)
                .scalar(ScalarKind.STRING, "String.t()")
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
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0} | nil", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0} | nil", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0} | nil", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT32, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "Decimal.new(\"{0}\")")
                .layout("lib/{package}/models", "{Name}.ex")
                .capabilities(Equality.NONE, Hashing.NONE)
                .forms(ObjectForm.STRUCT, EnumForm.CLASS_CONSTANTS, UnionForm.TAGGED_DISPATCH)
                .build();
    }
}
