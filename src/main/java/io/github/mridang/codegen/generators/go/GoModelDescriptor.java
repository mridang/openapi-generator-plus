package io.github.mridang.codegen.generators.go;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.NumericMembers;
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
                .numericMembers(NumericMembers.PASCAL)
                .digitPrefix("N")
                .scalar(ScalarKind.STRING, "string")
                .scalar(ScalarKind.BOOL, "bool")
                .scalar(ScalarKind.INT32, "int32")
                .scalar(ScalarKind.INT64, "int64")
                .scalar(ScalarKind.FLOAT32, "float32")
                .scalar(ScalarKind.FLOAT64, "float64")
                .scalar(ScalarKind.DECIMAL, "decimal.Decimal")
                .scalar(ScalarKind.DATE, "civil.Date")
                .scalar(ScalarKind.DATE_TIME, "DateTime")
                .scalar(ScalarKind.UUID, "uuid.UUID")
                .scalar(ScalarKind.URI, "string")
                .scalar(ScalarKind.BYTES, "[]byte")
                .scalar(ScalarKind.ANY, "any")
                .scalar(ScalarKind.NULL, "any")
                .list("[]{0}")
                .map("map[string]{0}")
                .boxing(Boxing.INDIRECTION, "*{0}")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                // A slice or a map is nil without a pointer.
                .ifNilableContainer(Presence.REQUIRED, "{0}")
                .ifNilableContainer(Presence.REQUIRED_NULLABLE, "{0}")
                .ifNilableContainer(Presence.OPTIONAL, "{0}")
                .ifNilableContainer(Presence.OPTIONAL_NULLABLE, "{0}")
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
