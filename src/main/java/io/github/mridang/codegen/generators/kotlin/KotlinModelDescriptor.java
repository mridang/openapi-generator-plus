package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ContentEquality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EqualityRole;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.InlineEnumType;
import io.github.mridang.codegen.generators.model.ModelDescriptor.TypeAnnotationPlace;
import io.github.mridang.codegen.generators.model.ModelDescriptor.VariantNaming;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UppercaseNames;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.github.mridang.codegen.generators.model.TypeNode.Wire;
import java.util.List;
import java.util.Set;

/**
 * How Kotlin models look, as data only: the shared model generator reads every Kotlin model
 * decision from here, and {@link BetterKotlinCodegen} declares no model naming of its own.
 */
public final class KotlinModelDescriptor {

    /**
     * Kotlin standard-library types a schema name must not shadow in the models package, where
     * fields use them unqualified (a model named {@code List} would turn every {@code List<T>}
     * field into the model). Each takes the {@code Model} prefix, and so does a reference to it;
     * the wire name is unchanged (F173).
     */
    private static final List<String> STANDARD_LIBRARY = List.of(
            "Error", "Exception", "Throwable", "Result", "Nothing", "Number", "Array", "List", "Map",
            "Set", "Pair", "Triple", "Comparable");

    /**
     * The Kotlin primitives. A schema named after one takes the {@code Model} prefix, but a
     * reference that resolves to a primitive keeps it.
     */
    private static final Set<String> PRIMITIVES = Set.of(
            "Int", "Long", "Float", "Double", "Boolean", "String", "Any", "ByteArray", "Short",
            "Byte", "Char", "Unit", "BodySource");

    /** The Kotlin descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private KotlinModelDescriptor() {
    }

    private static ModelDescriptor build() {
        final ModelDescriptor.Builder b = ModelDescriptor.builder("kotlin")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/kotlin.txt"))
                .escape(EscapeRule.PREFIX, "_")
                // An enum entry named after a keyword (TRY) is a legal Kotlin identifier, and ktlint
                // rejects the leading underscore of the escape.
                .unescaped(CasingKind.ENUM_MEMBER)
                .uppercaseNames(UppercaseNames.PRESERVE)
                .digitPrefix("_")
                .scalar(ScalarKind.STRING, "String")
                .scalar(ScalarKind.BOOL, "Boolean")
                .scalar(ScalarKind.INT32, "Int")
                .scalar(ScalarKind.INT64, "Long")
                .scalar(ScalarKind.FLOAT32, "Float")
                .scalar(ScalarKind.FLOAT64, "Double")
                .scalar(ScalarKind.DECIMAL, "BigDecimal")
                .scalar(ScalarKind.DATE, "LocalDate")
                .scalar(ScalarKind.DATE_TIME, "OffsetDateTime")
                .scalar(ScalarKind.TIME, "LocalTime")
                .scalar(ScalarKind.DURATION, "Duration")
                .scalar(ScalarKind.UUID, "Uuid")
                .scalar(ScalarKind.URI, "URI")
                .scalar(ScalarKind.BYTES, "ByteArray")
                .scalar(ScalarKind.ANY, "Any")
                .scalar(ScalarKind.NULL, "Nothing?")
                .scalar(ScalarKind.INT16, "Short")
                // A number with no format is exact, like the decimal format.
                .scalar(ScalarKind.NUMBER, "BigDecimal")
                .list("List<{0}>")
                .map("Map<String, {0}>")
                .set("Set<{0}>")
                .container(Container.LIST, "List", "ArrayList")
                .container(Container.SET, "Set", "LinkedHashSet")
                .container(Container.MAP, "Map", "HashMap")
                .extraType("File", "ByteArray")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0}?", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}L")
                .literal(Literal.Kind.FLOAT32, "{0}f")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .decimalPoint(Literal.Kind.FLOAT32)
                .decimalPoint(Literal.Kind.FLOAT64)
                .literal(Literal.Kind.DECIMAL, "java.math.BigDecimal(\"{0}\")")
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
                .defaultForm(DefaultForm.DATE, "java.time.LocalDate.parse(\"{0}\")")
                .defaultForm(DefaultForm.DATE_TIME, "java.time.OffsetDateTime.parse(\"{0}\")")
                .defaultForm(DefaultForm.MODEL, "{0}({1})")
                .defaultForm(DefaultForm.MODEL_FIELD, "{0} = {1}")
                .modelFieldSeparator(", ")
                .defaultForm(DefaultForm.MAP, "mapOf({0})")
                .defaultForm(DefaultForm.MAP_ENTRY, "{0} to {1}")
                // A property whose default is JSON null keeps null; an array or map without a default
                // starts empty, so an absent key decodes to an empty container.
                .defaultForm(DefaultForm.NULL, "null")
                .defaultForm(DefaultForm.EMPTY_LIST, "mutableListOf()")
                .defaultForm(DefaultForm.EMPTY_SET, "mutableSetOf()")
                .defaultForm(DefaultForm.EMPTY_MAP, "mutableMapOf()")
                // A string literal escapes the backslash, the quote, the template sigil and the
                // newline, carriage return and tab.
                .stringEscape('\\', "\\\\")
                .stringEscape('"', "\\\"")
                .stringEscape('$', "\\$")
                .stringEscape('\n', "\\n")
                .stringEscape('\r', "\\r")
                .stringEscape('\t', "\\t")
                // Only a string and a long branch has a typed factory; {2} is the branch's type.
                .defaultForm(DefaultForm.UNION, "{0}.from{2}({1})")
                .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.INT64))
                .unionDefaultNamedTypes(true)
                // Inline enum elements and an enum field's default are written as the entry
                // (StatusEnum.PLACED); each child of a discriminated parent defaults its discriminator.
                .defaultRules(true, true, true)
                .layout("src/main/kotlin/{package}", "{Name}.kt")
                .importFor("List", "kotlin.collections.List")
                .importFor("Set", "kotlin.collections.Set")
                .importFor("Map", "kotlin.collections.Map")
                .importFor("HashMap", "kotlin.collections.HashMap")
                .importFor("ArrayList", "kotlin.collections.ArrayList")
                .importFor("LinkedHashSet", "kotlin.collections.LinkedHashSet")
                .importFor("LocalDate", "java.time.LocalDate")
                .importFor("OffsetDateTime", "java.time.OffsetDateTime")
                .importFor("LocalTime", "java.time.LocalTime")
                .importFor("Duration", "java.time.Duration")
                .importFor("BigDecimal", "java.math.BigDecimal")
                .importFor("Uuid", "kotlin.uuid.Uuid")
                .importFor("URI", "java.net.URI")
                .capabilities(Equality.DERIVE, Hashing.DERIVE)
                // kotlinx.serialization has no built-in serializer for these, so a field of one goes
                // through the contextual serializer ObjectSerializer registers. A decimal written as a
                // JSON string has its own serializer and no contextual mark.
                .fieldAnnotation(ScalarKind.DATE, Wire.JSON_STRING, "@Contextual")
                .fieldAnnotation(ScalarKind.DATE_TIME, Wire.JSON_STRING, "@Contextual")
                .fieldAnnotation(ScalarKind.UUID, Wire.JSON_STRING, "@Contextual")
                .fieldAnnotation(ScalarKind.URI, Wire.JSON_STRING, "@Contextual")
                .fieldAnnotation(ScalarKind.TIME, Wire.JSON_STRING, "@Contextual")
                .fieldAnnotation(ScalarKind.DURATION, Wire.JSON_STRING, "@Contextual")
                .fieldAnnotation(ScalarKind.DECIMAL, Wire.JSON_NUMBER, "@Contextual")
                // A number, a boolean and an address are read strictly: a string where a number is
                // expected is refused rather than coerced. A decimal on a JSON string has its own serializer.
                .fieldAnnotation(ScalarKind.INT64, Wire.JSON_NUMBER,
                        "@Serializable(with = {invokerPackage}.StrictLongSerializer::class)")
                .fieldAnnotation(ScalarKind.INT32, Wire.JSON_NUMBER,
                        "@Serializable(with = {invokerPackage}.StrictIntSerializer::class)")
                .fieldAnnotation(ScalarKind.INT16, Wire.JSON_NUMBER,
                        "@Serializable(with = {invokerPackage}.StrictShortSerializer::class)")
                .fieldAnnotation(ScalarKind.FLOAT32, Wire.JSON_NUMBER,
                        "@Serializable(with = {invokerPackage}.StrictFloatSerializer::class)")
                .fieldAnnotation(ScalarKind.FLOAT64, Wire.JSON_NUMBER,
                        "@Serializable(with = {invokerPackage}.StrictDoubleSerializer::class)")
                .fieldAnnotation(ScalarKind.BOOL, Wire.JSON_NUMBER,
                        "@Serializable(with = {invokerPackage}.StrictBooleanSerializer::class)")
                .fieldAnnotation(ScalarKind.DECIMAL, Wire.JSON_STRING,
                        "@Serializable(with = {invokerPackage}.StringDecimalSerializer::class)")
                .fieldAnnotation(ScalarKind.IPV4, Wire.JSON_STRING,
                        "@Serializable(with = {invokerPackage}.Ipv4StringSerializer::class)")
                .fieldAnnotation(ScalarKind.IPV6, Wire.JSON_STRING,
                        "@Serializable(with = {invokerPackage}.Ipv6StringSerializer::class)")
                .listAnnotation(ScalarKind.IPV4,
                        "@Serializable(with = {invokerPackage}.Ipv4StringListSerializer::class)")
                .listAnnotation(ScalarKind.IPV6,
                        "@Serializable(with = {invokerPackage}.Ipv6StringListSerializer::class)")
                // A nullable optional property with a default writes its null, not an absent key (D222).
                .nullWriteAnnotation("@{invokerPackage}.WritesNull")
                // A field type past this length goes on its own line, and a variant accessor past the
                // formatter's line limit has its return type on its own line (ktlint cannot wrap a signature).
                .typeWrapLength(100)
                // A subtype is a data class that implements the base interface and declares its fields.
                .flattensInheritance(true)
                .accessorLine("    fun as{0}(): {1}? =", 140)
                .inlineEnumType(InlineEnumType.RAW)
                .redactsSecrets(true)
                .variantNaming(VariantNaming.TYPE_TEXT, "Of", true)
                .typeAnnotation("BigDecimal", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("OffsetDateTime", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("LocalDate", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("LocalTime", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("Duration", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("Uuid", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("URI", TypeAnnotationPlace.ELEMENT, "@Contextual {0}")
                .typeAnnotation("Any", TypeAnnotationPlace.EVERYWHERE, "@Contextual {0}")
                // A data class compares a ByteArray by identity and a BigDecimal by scale, and Kotlin 2.2
                // flags == on a nullable java.time value, so those fields get a written equals and hashCode.
                .contentEquality(ScalarKind.BYTES, ContentEquality.IDENTITY)
                .contentEquality(ScalarKind.DECIMAL, ContentEquality.NUMERIC)
                .contentEquality(ScalarKind.DATE, ContentEquality.VALUE_BASED)
                .contentEquality(ScalarKind.DATE_TIME, ContentEquality.VALUE_BASED)
                .contentEquality(ScalarKind.TIME, ContentEquality.VALUE_BASED)
                .contentEquality(ScalarKind.DURATION, ContentEquality.VALUE_BASED)
                .equalityPattern(EqualityRole.CONTENT_EQUALS, "{a}.contentEquals({b})")
                .equalityPattern(EqualityRole.LIST_EQUALS,
                        "{a}.size == {b}.size && {a}.zip({b}).all { (x{d}, y{d}) -> {0} }")
                .equalityPattern(EqualityRole.LIST_LEFT, "x{d}")
                .equalityPattern(EqualityRole.LIST_RIGHT, "y{d}")
                .equalityPattern(EqualityRole.MAP_EQUALS, "{a}.keys == {b}.keys && {a}.all { (k{d}, v{d}) -> {0} }")
                .equalityPattern(EqualityRole.MAP_LEFT, "v{d}")
                .equalityPattern(EqualityRole.MAP_RIGHT, "{b}[k{d}]!!")
                .equalityPattern(EqualityRole.PLAIN_EQUALS, "{a} == {b}")
                .equalityPattern(EqualityRole.CONTENT_HASH, "{a}.contentHashCode()")
                .equalityPattern(EqualityRole.LIST_HASH, "{a}.fold(0) { acc{d}, e{d} -> 31 * acc{d} + {0} }")
                .equalityPattern(EqualityRole.LIST_HASH_ITEM, "e{d}")
                .equalityPattern(EqualityRole.MAP_HASH,
                        "{a}.entries.fold(0) { acc{d}, (k{d}, v{d}) -> acc{d} + (31 * k{d}.hashCode() + {0}) }")
                .equalityPattern(EqualityRole.MAP_HASH_ITEM, "v{d}")
                .equalityPattern(EqualityRole.PLAIN_HASH, "{a}.hashCode()")
                .equalityPattern(EqualityRole.OTHER_FIELD, "other.{a}")
                .equalityPattern(EqualityRole.IMPLICIT_VALUE, "it")
                .forms(ModelDescriptor.ObjectForm.DATA_CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.SEALED_INTERFACE);
        b.primitives(PRIMITIVES);
        for (final String name : STANDARD_LIBRARY) {
            b.shadowedBuiltin(name, "Model" + name);
        }
        for (final String name : PRIMITIVES) {
            b.shadowedBuiltin(name, "Model" + name);
        }
        return b.build();
    }
}
