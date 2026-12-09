package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UppercaseNames;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.HashSet;
import java.util.Set;

/**
 * How Go models look, as data for the shared model generator. It holds no code path: every value
 * is a string, an enum constant, a number, a boolean or a collection of those.
 *
 * <p>The names part (casing, reserved words, the escape, the type-name reserved words and the
 * numeric enum member form) is what the Go generator reads today. The type, cell, literal and
 * layout parts are declared for the later migration steps and are not read by the Go generator yet
 * (see the Go {@code AGENTS.md}, section "Shared model generator").
 */
public final class GoModelDescriptor {

    /**
     * The Go keywords and predeclared identifiers. Go is case-sensitive, but the shared check of a
     * name against this list ignores case, so it also guards an exported spelling such as
     * {@code String} or {@code Type}.
     */
    static final Set<String> RESERVED = AbstractBetterCodegen.loadReservedWords("/reserved-words/go.txt");

    /**
     * The words a model name may not take. The predeclared {@code error} is left out: the exported
     * {@code Error} type does not shadow it, so a schema named {@code Error} keeps its name.
     */
    static final Set<String> RESERVED_TYPE_NAMES = typeNames();

    /** The Go descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private GoModelDescriptor() {
    }

    private static Set<String> typeNames() {
        final Set<String> words = new HashSet<>(RESERVED);
        words.remove("error");
        return words;
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("go")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                // Exported struct fields and enum constants are PascalCase.
                .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                .reserved(RESERVED)
                .reservedFor(CasingKind.TYPE, RESERVED_TYPE_NAMES)
                .escape(EscapeRule.PREFIX, "_")
                // Upper-case abbreviations such as HTTP, URL and ID are kept as written.
                .uppercaseNames(UppercaseNames.PRESERVE)
                // An integer enum member is PascalCase like every other member (F308).
                .casesNumericMembers(true)
                .digitPrefix("N")
                .scalar(ScalarKind.STRING, "string")
                .scalar(ScalarKind.BOOL, "bool")
                .scalar(ScalarKind.INT32, "int32")
                .scalar(ScalarKind.INT64, "int64")
                .scalar(ScalarKind.FLOAT32, "float32")
                .scalar(ScalarKind.FLOAT64, "float64")
                // A number with no format is a float64; a decimal is exact only when the schema says so.
                .scalar(ScalarKind.NUMBER, "float64")
                .scalar(ScalarKind.IPV4, "netip.Addr")
                .scalar(ScalarKind.IPV6, "netip.Addr")
                .scalar(ScalarKind.DECIMAL, "decimal.Decimal")
                .scalar(ScalarKind.DATE, "civil.Date")
                .scalar(ScalarKind.DATE_TIME, "DateTime")
                .scalar(ScalarKind.UUID, "uuid.UUID")
                .scalar(ScalarKind.URI, "string")
                // A time of day is a string: the standard library has no civil-time type, and the
                // generated iso8601.go ships FormatTimeOfDay and ParseTimeOfDay (4.8).
                .scalar(ScalarKind.TIME, "string")
                // encoding/json writes a time.Duration as nanoseconds, so the models rewrite it to
                // and from the protobuf-JSON string through the generated protoduration package (D145).
                .scalar(ScalarKind.DURATION, "time.Duration")
                // An uploaded body is a reader; a format: byte or binary field is a byte slice.
                .scalar(ScalarKind.BINARY, "io.Reader")
                .scalar(ScalarKind.BYTES, "[]byte")
                .scalar(ScalarKind.ANY, "any")
                .scalar(ScalarKind.NULL, "any")
                // A free-form object is the empty interface, not a map: a field of it holds any JSON value.
                .freeFormObject("any")
                .extraType("binary", "[]byte")
                .extraType("array", "[]")
                .extraType("List", "[]")
                .extraType("map", "map")
                .primitiveKeywords(Set.of("byte", "error"))
                .declaresTypes(false, "{0}")
                // A scalar enum default is the typed constant: the enum's type name then the member.
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}{1}")
                .inlineEnumsNamedByOwner(true)
                .inlineEnumDefaults(true)
                // The legacy type builder's templates, the map key type, the value type of a map that
                // declares none, and the enum raw types and numeric types the enum literals read.
                .generatorContainers("[]%2$s", "map[%2$s]%3$s", "string", "any")
                .numericTypes(Set.of("int32", "int64", "float32", "float64"))
                // An integer enum is an int64 as an unformatted integer is (D113): the schema format is not kept.
                .enumRawType(Literal.Kind.INT32, "int64")
                .list("[]{0}")
                .set("Set[{0}]")
                .inlineEnumTypeSuffix("Enum")
                .map("map[string]{0}")
                .boxing(Boxing.INDIRECTION, "*{0}")
                // A union keeps its variant in an interface value, which ends a recursive type.
                .indirectUnions(true)
                .authoritativeFields(true)
                .flatComposition(true)
                // A struct field of the name of one of its methods is a compile error, so it takes the next number.
                .taken(CasingKind.FIELD, Set.of("String", "MarshalJSON", "UnmarshalJSON", "GetAdditionalProperties",
                        "WithAdditionalProperties"))
                .parentForm(ModelDescriptor.ParentForm.UNION)
                // A byte order mark in a string literal is a compile error in Go, so it is written escaped.
                .stringEscape(ModelDescriptor.StringEscape.CONTROL_AND_INVISIBLE_CHARACTERS)
                // A variant that is not a model is named after its Go type: String, UUID, PetSlice, Int32Map.
                .variantNamesFromTypes(true)
                .variantContainerSuffixes("Slice", "Map")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                // The marker is the json tag option that omits an unset field.
                .fieldCell(Presence.OPTIONAL, new FieldCell("*{0}", ",omitempty", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("*{0}", ",omitempty", IfIndirect.SKIP))
                // An optional slice or map is a pointer like any optional field, so an absent key and an empty
                // container stay distinct (the cells above apply to a container too).
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "decimal.RequireFromString(\"{0}\")")
                .layout("pkg/models", "{Name}.go")
                .importFor("decimal", "github.com/shopspring/decimal")
                .importFor("civil", "cloud.google.com/go/civil")
                .importFor("uuid", "github.com/google/uuid")
                .capabilities(Equality.NONE, Hashing.NONE)
                .forms(ObjectForm.STRUCT, EnumForm.CLASS_CONSTANTS, UnionForm.ENUM_WITH_PAYLOAD)
                .build();
    }
}
