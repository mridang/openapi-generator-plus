package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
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
import java.util.List;
import java.util.Set;

/**
 * How Java models look, as data for the shared model generator. It holds no code path: every
 * value is a string, an enum constant, a number, a boolean or a collection of those.
 */
public final class JavaModelDescriptor {

    /**
     * The {@code java.lang} types a model may not be named like: {@code Error} would shadow
     * {@code java.lang.Error} (error-prone JavaLangClash), and {@code String} or {@code Object}
     * would break every model that uses them. Such a model takes the {@code Model} prefix.
     * {@code Result} has no {@code java.lang} counterpart and keeps its own name.
     */
    static final List<String> JAVA_LANG_CLASHES = List.of(
            "Error", "Exception", "Throwable", "String", "Object", "Integer", "Long",
            "Short", "Byte", "Double", "Float", "Boolean", "Character", "Number", "Void",
            "Class", "Enum", "Record", "Override", "Deprecated", "Thread", "System");

    /** The Java descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private JavaModelDescriptor() {
    }

    private static ModelDescriptor build() {
        final ModelDescriptor.Builder b = ModelDescriptor.builder("java")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                .reserved(reservedWords())
                // Checkstyle's ParameterName and MemberName need a leading lower-case letter, so the
                // shared _ prefix is not usable: default becomes defaultValue and TRY becomes TRY_VALUE.
                .escape(EscapeRule.CASED_SUFFIX, "Value")
                // A wire name such as MAX_RETRIES is an intentional constant name and is kept.
                .uppercaseNames(UppercaseNames.PRESERVE)
                .digitPrefix("_")
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.BOOL, "Boolean")
                .scalar(ScalarKind.INT32, "Integer")
                .scalar(ScalarKind.INT64, "Long")
                .scalar(ScalarKind.FLOAT32, "Float")
                .scalar(ScalarKind.FLOAT64, "Double")
                .scalar(ScalarKind.DECIMAL, "BigDecimal")
                .scalar(ScalarKind.DATE, "LocalDate")
                .scalar(ScalarKind.DATE_TIME, "OffsetDateTime")
                .scalar(ScalarKind.UUID, "UUID")
                .scalar(ScalarKind.URI, "URI")
                .scalar(ScalarKind.BYTES, "byte[]")
                .scalar(ScalarKind.ANY, "Object")
                .scalar(ScalarKind.NULL, "Void")
                .list("List<{0}>")
                .map("Map<String, {0}>")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}L")
                .literal(Literal.Kind.FLOAT64, "{0}D")
                .literal(Literal.Kind.DECIMAL, "new java.math.BigDecimal(\"{0}\")")
                .layout("src/main/java/{package}", "{Name}.java")
                .importFor("List", "java.util.List")
                .importFor("Set", "java.util.Set")
                .importFor("Map", "java.util.Map")
                .importFor("LocalDate", "java.time.LocalDate")
                .importFor("OffsetDateTime", "java.time.OffsetDateTime")
                .importFor("BigDecimal", "java.math.BigDecimal")
                .importFor("UUID", "java.util.UUID")
                .importFor("URI", "java.net.URI")
                .capabilities(Equality.EQUALS_METHOD, Hashing.HASH_METHOD)
                .forms(ObjectForm.CLASS, EnumForm.NATIVE_ENUM, UnionForm.SEALED_INTERFACE);
        for (final String clash : JAVA_LANG_CLASHES) {
            b.shadowedBuiltin(clash, "Model" + clash);
        }
        return b.build();
    }

    /**
     * The keywords of {@code javax.lang.model.SourceVersion}, and the literals {@code null},
     * {@code true} and {@code false} and the bare {@code _}, which are not keywords but are just
     * as illegal as an identifier.
     */
    private static Set<String> reservedWords() {
        final Set<String> words = new HashSet<>(AbstractBetterCodegen.loadReservedWords("/reserved-words/java.txt"));
        words.addAll(Set.of("null", "true", "false", "_"));
        return words;
    }
}
