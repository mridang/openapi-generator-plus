package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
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
import java.util.Collections;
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

    /** Whether a field of the model is an inline enum, which the model's file declares with its own String and codec. */
    private static boolean declaresInlineEnum(
            final DecidedModel model, final DecidedModel.Field field,
            final java.util.Map<io.github.mridang.codegen.generators.model.ModelId, DecidedModel> all) {
        String location = field.wireName();
        for (int depth = 0; depth < 8; depth++) {
            final DecidedModel candidate = all.get(io.github.mridang.codegen.generators.model.ModelId.inline(model.id(), location));
            if (candidate != null && candidate.enumeration()) {
                return true;
            }
            location = location + "Item";
        }
        return false;
    }

    /**
     * What the model template writes by the kind and the fields of a model, which no printed type names: the
     * JSON codec and error packages, the tuple type, and the helpers of a duration or a decimal.
     */
    static java.util.List<String> fixedUses(
            final DecidedModel model, final java.util.Map<io.github.mridang.codegen.generators.model.ModelId, DecidedModel> all) {
        final java.util.List<String> uses = new java.util.ArrayList<>();
        if (model.positional()) {
            if (model.genericArity() != null) {
                uses.add("tuple.Tuple");
            } else {
                uses.add("json.Unmarshal fmt.Errorf");
            }
            return uses;
        }
        if (model.enumeration() || !model.nestedEnums().isEmpty()
                || model.fields().stream().anyMatch(f -> declaresInlineEnum(model, f, all))) {
            uses.add("json.Unmarshal");
        }
        final boolean refuses = model.closed()
                || (model.openProperties() && model.typedAdditionalProperties() && !model.additionalNullable())
                || model.fields().stream().anyMatch(f -> f.required() && (!f.nullable() || f.defaultText() == null));
        if (!model.object() || model.discriminatedBase() || refuses || !model.nestedEnums().isEmpty()
                || model.fields().stream().anyMatch(f -> declaresInlineEnum(model, f, all))) {
            uses.add("fmt.Errorf");
        }
        if (model.object() && !model.discriminatedBase()) {
            if (model.hasDurations()) {
                uses.add("protoduration.EncodeFields");
            }
            if (model.hasDecimals()) {
                uses.add("exactdecimal.EncodeFields");
            }
            if (model.additionalShape() != null && model.additionalShape().leaf().duration()) {
                uses.add("protoduration.EncodeJSON");
            }
            // A default is written as the Go expression of its value (time.Date(...), decimal.RequireFromString(...)).
            model.fields().forEach(f -> {
                if (f.defaultText() != null) {
                    uses.add(f.defaultText());
                }
            });
        }
        return uses;
    }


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

    /**
     * The methods a generated model declares on its struct. A property with one of these names would
     * be a field and a method of the same name, which Go refuses (a model's {@code String} method
     * clashes with a property {@code String}), so such a field takes the suffix described at {@link #FIELD_RESERVED}.
     */
    static final Set<String> MODEL_METHODS = Set.of(
            "String", "Equal", "MarshalJSON", "UnmarshalJSON", "GetAdditionalProperties",
            "WithAdditionalProperties", "ActualInstance", "MatchedInstances");

    /**
     * The words a struct field may not take: the Go keywords and predeclared identifiers, and the
     * model methods above. A field keeps its PascalCase name and takes a trailing underscore, which
     * stays exported, so callers still read and write it.
     */
    static final Set<String> FIELD_RESERVED = union(RESERVED, MODEL_METHODS);

    /** The Go descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private GoModelDescriptor() {
    }

    private static Set<String> union(Set<String> first, Set<String> second) {
        final Set<String> words = new HashSet<>(first);
        words.addAll(second);
        return Collections.unmodifiableSet(words);
    }

    private static Set<String> typeNames() {
        final Set<String> words = new HashSet<>(RESERVED);
        words.remove("error");
        return Collections.unmodifiableSet(words);
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("go")
                .keepsVariableNames()
                .operationCasing(NamingConvention.PASCAL_CASE)
                .parameterCasing(NamingConvention.CAMEL_CASE)
                .operationPrefix("call_")
                .injectedArguments("Param", "a", "ctx", "options", "server", "callOptions", "path",
                        "queryParams", "headerParams", "formBody", "requestBody", "response", "data",
                        "dataPtr", "result", "err", "auth", "cookieParts", "settings", "opts", "fmt",
                        "strings", "io", "context", "uuid", "declaredConsumes", "requestContentTypeValue")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                // Exported struct fields and enum constants are PascalCase.
                .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                /*
                 * The go tool leaves a file out of the build when its name ends in _test, a GOOS or
                 * a GOARCH (go/build goodOSArchFile, internal/syslist), so such a file takes a
                 * trailing underscore.
                 */
                .reservedFileSuffixes("_", "test",
                        "aix", "android", "darwin", "dragonfly", "freebsd", "hurd", "illumos", "ios",
                        "js", "linux", "nacl", "netbsd", "openbsd", "plan9", "solaris", "wasip1",
                        "windows", "zos",
                        "386", "amd64", "amd64p32", "arm", "armbe", "arm64", "arm64be", "loong64",
                        "mips", "mipsle", "mips64", "mips64le", "mips64p32", "mips64p32le",
                        "ppc", "ppc64", "ppc64le", "riscv", "riscv64", "s390", "s390x",
                        "sparc", "sparc64", "wasm", "wasm32")
                // A file the generator writes into the models package itself.
                .reservedFileNames("_", "json_marshal")
                .reserved(RESERVED)
                .reservedFor(CasingKind.TYPE, RESERVED_TYPE_NAMES)
                .reservedFor(CasingKind.FIELD, FIELD_RESERVED, ModelDescriptor.EscapeRule.SUFFIX, "_")
                .escape(EscapeRule.PREFIX, "_")
                .enumMembersShareTypeScope()
                // Upper-case abbreviations such as HTTP, URL and ID are kept as written.
                .uppercaseNames(UppercaseNames.PRESERVE)
                // An integer enum member is PascalCase like every other member (F308).
                .casesNumericMembers(true)
                .digitPrefix("N")
                .scalar(ScalarKind.STRING, "string")
                .scalar(ScalarKind.PASSWORD, "secret." + SensitiveValues.TYPE_NAME)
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
                // A stream or file object is no value a JSON payload can carry, so it takes no default.
                .defaultlessKinds(ScalarKind.BINARY)
                .defaultForm(DefaultForm.UUID, "uuid.MustParse(\"{0}\")")
                .defaultForm(DefaultForm.DURATION, "time.Duration({4})")
                .defaultForm(DefaultForm.BYTES, "[]byte{{1}}")
                .defaultForm(DefaultForm.IPV4, "netip.MustParseAddr(\"{0}\")")
                .defaultForm(DefaultForm.IPV6, "netip.MustParseAddr(\"{0}\")")
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}{1}")
                .enumDefaultIsMember(true)
                // A default written next to a $ref to a string enum is that enum's constant.
                .refSiblingEnumDefaultIsMember(true)
                // A date is built field by field, which one literal pattern cannot spell: the code generator
                // spells it, in the forms below.
                .defaultForm(DefaultForm.DATE, "civil.Date{Year: {1}, Month: {2}, Day: {3}}")
                .defaultForm(DefaultForm.DATE_TIME,
                        "DateTime(time.Date({2}, {3}, {4}, {5}, {6}, {7}, {8}, time.UTC))")
                .defaultForm(DefaultForm.DATE_TIME_OFFSET,
                        "DateTime(time.Date({2}, {3}, {4}, {5}, {6}, {7}, {8}, time.FixedZone(\"\", {9})))")
                .defaultForm(DefaultForm.LIST, "[]{1}{{0}}")
                .defaultForm(DefaultForm.SET, "[]{1}{{0}}")
                .defaultForm(DefaultForm.MAP, "map[string]{1}{{0}}")
                .defaultForm(DefaultForm.MAP_ENTRY, "{0}: {1}")
                .defaultForm(DefaultForm.MODEL, "New{0}({1})")
                .defaultForm(DefaultForm.MODEL_ZERO, "{0}{}")
                .defaultForm(DefaultForm.MODEL_CHAINED_FIELD, ".With{0}({1})")
                .defaultForm(DefaultForm.UNION, "New{0}From{4}({1})")
                // A discriminated allOf base is the union of its subtypes: structs cannot be subclassed.
                .parentForm(ModelDescriptor.ParentForm.UNION)
                .discriminator(true, true)
                .redactsSecrets(true)
                .genericTuples(2, 8)
                // A union variant is named for its type: String, Int64, ByteSlice, Int32Map, UUID.
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "", true)
                .variantContainerSuffixes("Slice", "Map")
                .variantContainersSuffixed()
                .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.BOOL, ScalarKind.INT32, ScalarKind.INT64,
                        ScalarKind.FLOAT32, ScalarKind.FLOAT64))
                .inlineEnumsNamedByOwner(true)
                // The legacy type builder's templates, the map key type, the value type of a map that
                // declares none, and the enum raw types and numeric types the enum literals read.
                .generatorContainers("[]%2$s", "map[%2$s]%3$s", "string", "any")
                .numericTypes(Set.of("int32", "int64", "float32", "float64"))
                .enumRawType(Literal.Kind.INT32, "int")
                .list("[]{0}")
                .set("Set[{0}]")
                .typesInlineEnumArrays(true)
                .inlineEnumTypeSuffix("Enum")
                .map("map[string]{0}")
                .boxing(Boxing.INDIRECTION, "*{0}")
                // A union holds its value in an interface, which is an indirection already.
                .unionsBreakRecursion()
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                // An optional nullable field with a default holds unset, null and a value apart (D289). Its zero
                // value is unset, so a struct literal takes the default, and the value is held by pointer so a
                // recursive model stays finite.
                .defaultedFieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("Nullable[{0}]", "", IfIndirect.SKIP))
                // An optional nullable property of a PATCH body is the same type, and unset leaves its key out (D460).
                .threeStateFieldCell(new FieldCell("Nullable[{0}]", "", IfIndirect.SKIP), "{0}.Ptr()")
                // An optional slice or map is a pointer like any optional field, so an absent key and an empty
                // container stay distinct (the cells above apply to a container too).
                .literal(Literal.Kind.STRING, "\"{0}\"")
                // A Go string literal holds no raw newline or control character, and a byte order mark
                // inside a source file is a compile error.
                .stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS)
                .controlCharacterForm("\\x%02X")
                .stringReplacement("\uFEFF", "\\ufeff")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "decimal.RequireFromString(\"{0}\")")
                .importLine("\"{0}\"")
                .builtinTypes(java.util.List.of("string", "bool", "int", "int32", "int64", "float32", "float64", "byte", "any", "map", "DateTime", "Set", "Nullable"))
                .layout("pkg/models", "{Name}.go")
                .apiLayout("pkg")
                .importFor("decimal", "github.com/shopspring/decimal")
                .importFor("time", "time")
                .importFor("io", "io")
                .importFor("netip", "net/netip")
                .importFor("json", "encoding/json")
                .importFor("fmt", "fmt")
                .importFor("exactdecimal", "{base}/pkg/internal/exactdecimal")
                .importFor("protoduration", "{base}/pkg/internal/protoduration")
                .importFor("tuple", "{base}/pkg/tuple")
                .importFor("secret", "{base}/pkg/secret")
                .importFor("civil", "cloud.google.com/go/civil")
                .importFor("uuid", "github.com/google/uuid")
                .capabilities(Equality.NONE, Hashing.NONE)
                .forms(ObjectForm.STRUCT, EnumForm.CLASS_CONSTANTS, UnionForm.ENUM_WITH_PAYLOAD)
                .build();
    }
}
