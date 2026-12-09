package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.github.mridang.codegen.generators.model.TypeNode.Wire;
import java.util.Set;

/**
 * How PHP models look, as data. The shared generator reads every model decision it has taken over
 * for PHP from this descriptor; {@code BetterPHPCodegen} declares no rule of its own for them.
 *
 * <p>Wired today (the shared code reads it on every generation): the casing of each identifier
 * kind, the reserved words and their trailing-underscore escape, the one name a field cannot take
 * ({@code $this}), the type names PHP refuses as a class name in any letter case and the prefix that
 * frees them, the clean-up rules of a type name, the scalar, extra and collection type texts the
 * openapi-generator type registrations are derived from ({@code DescriptorTypes}), the type
 * declarations (bare collections, fully qualified model references), the enum raw types, the
 * default forms, the field order, the discriminator on a variant and the naming of inline enums.
 * The container patterns, field cells, literals and layout are declared for the
 * shared pipeline ({@code SharedModelGenerator}), which the PHP model templates do not read yet.
 */
public final class PhpModelDescriptor {

    /** The descriptor of the PHP models. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private PhpModelDescriptor() {
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("php")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                /* The PHP reserved keywords as token_get_all() returns them
                 * (https://www.php.net/manual/en/reserved.keywords.php). */
                .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/php.txt"))
                /* A trailing underscore: a leading one on a public property trips phpcs's
                 * Squiz.NamingConventions.ValidVariableName sniff, which reads it as a visibility
                 * marker. The wire name is kept by the #[SerializedName] attribute. */
                .escape(ModelDescriptor.EscapeRule.SUFFIX, "_")
                /* Every keyword is a legal $-sigiled variable, property and (since PHP 8) named
                 * argument; the one name a variable cannot take is $this. */
                .reservedFor(CasingKind.FIELD, Set.of("this"))
                /* Type names PHP forbids as a class name, in any letter case; Error and Result are
                 * legal in the models namespace and keep their name. */
                .forbiddenTypeNames(Set.of("int", "float", "bool", "string", "true", "false", "null", "void",
                        "iterable", "object", "mixed", "never", "self", "parent"), "Model")
                /* A ] and a $ are dropped and any other run of characters that is neither a word
                 * character nor a namespace separator becomes an underscore. */
                .typeNameSanitizer("\\]", "")
                .typeNameSanitizer("[^\\w\\\\]+", "_")
                .typeNameSanitizer("\\$", "")
                .scalar(ScalarKind.STRING, "string")
                .scalar(ScalarKind.BOOL, "bool")
                .scalar(ScalarKind.INT32, "int")
                .scalar(ScalarKind.INT64, "int")
                .scalar(ScalarKind.FLOAT32, "float")
                .scalar(ScalarKind.FLOAT64, "float")
                .scalar(ScalarKind.DECIMAL, "\\Brick\\Math\\BigDecimal")
                .scalar(ScalarKind.DATE, "\\DateTime")
                .scalar(ScalarKind.DATE_TIME, "\\DateTime")
                .scalar(ScalarKind.UUID, "\\Symfony\\Component\\Uid\\Uuid")
                .scalar(ScalarKind.URI, "string")
                .scalar(ScalarKind.BYTES, "string")
                .scalar(ScalarKind.ANY, "mixed")
                .scalar(ScalarKind.NULL, "null")
                .scalar(ScalarKind.NUMBER, "float")
                .scalar(ScalarKind.BINARY, "\\SplFileObject")
                .scalar(ScalarKind.TIME, "\\DateTimeImmutable")
                .scalar(ScalarKind.DURATION, "\\DateInterval")
                /* OAS string formats with no scalar kind: a time of day (RFC 3339 partial-time) is a
                 * \\DateTimeImmutable, PHP having no time-of-day type, and an ISO-8601 duration is a
                 * \\DateInterval, which parses it natively. */
                .extraType("time", "\\DateTimeImmutable")
                .extraType("duration", "\\DateInterval")
                .extraType("object", "object")
                .extraType("file", "\\SplFileObject")
                .extraType("File", "\\SplFileObject")
                .collections("\\Ds\\Vector", "\\Ds\\Set", "\\Ds\\Map")
                .primitiveKeywords(Set.of("integer", "boolean", "number", "byte", "array", "void"))
                /* A PHP property type has no generics: a list, set or map is declared as its bare
                 * \\Ds collection and its items are written in the docblock. A model is referenced
                 * by its fully qualified name, which needs no use statement. */
                .declaresTypes(true, "\\{package}\\{0}")
                .qualifiedFieldTypes(true)
                .numericTypes(Set.of("int", "float"))
                .generatorContainers("\\Ds\\Vector<%2$s>", "\\Ds\\Map<string, %3$s>", null, null)
                .modelFieldSeparator(", ")
                /* Defaults that are not a plain literal (D225, D235): PHP allows new in a parameter
                 * default since 8.1, so a date, a collection and a model are new expressions; a date
                 * is midnight UTC, the value the decoder reads a full-date as. A union default wraps a
                 * string or int variant. An inline enum's element default is a member of the enum. */
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}::{1}")
                .defaultForm(DefaultForm.DATE, "new \\DateTime('{0}T00:00:00+00:00')")
                .defaultForm(DefaultForm.DATE_TIME, "new \\DateTime('{0}')")
                .defaultForm(DefaultForm.LIST, "new \\Ds\\Vector([{0}])")
                .defaultForm(DefaultForm.SET, "new \\Ds\\Set([{0}])")
                .defaultForm(DefaultForm.MAP, "new \\Ds\\Map([{0}])")
                .defaultForm(DefaultForm.MAP_ENTRY, "{0} => {1}")
                .defaultForm(DefaultForm.MODEL, "new {0}({1})")
                .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
                .defaultForm(DefaultForm.UNION, "new {0}([{1}])")
                .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.INT64))
                .inlineEnumDefaults(true)
                /* A discriminator default is a single-quoted string. */
                .defaultForm(DefaultForm.DISCRIMINATOR, "'{0}'")
                /* A JSON null default is the null constant. */
                .defaultForm(DefaultForm.NULL, "null")
                /* PHP forbids a parameter without a default after one with a default (deprecated in
                 * 8.0), so fields with a default come last; each subtype carries its mapping value as
                 * the discriminator default, which is then an optional parameter. */
                .fieldOrder(ModelDescriptor.FieldOrder.DEFAULT_VALUE_LAST)
                .discriminator(true, true)
                /* An inline enum is its own class file, named after its owning model
                 * (OrderStatusEnum), so its default and its discriminator default name it so. */
                .inlineEnumsNamedByOwner(true)
                .list("\\Ds\\Vector<{0}>")
                .set("\\Ds\\Set<{0}>")
                .freeFormObject("object")
                .map("\\Ds\\Map<string, {0}>")
                .inlineEnumTypeSuffix("Enum")
                /* A format the decoder reads from a string and the declared type does not say: the
                 * attribute names it for the serializer. */
                .fieldAnnotation(ScalarKind.IPV4, Wire.JSON_STRING, "#[\\{invokerPackage}\\WireFormat('ipv4')]")
                .fieldAnnotation(ScalarKind.IPV6, Wire.JSON_STRING, "#[\\{invokerPackage}\\WireFormat('ipv6')]")
                .fieldAnnotation(ScalarKind.URI, Wire.JSON_STRING, "#[\\{invokerPackage}\\WireFormat('uri')]")
                .fieldAnnotation(ScalarKind.DECIMAL, Wire.JSON_STRING, "#[\\{invokerPackage}\\WireFormat('decimal')]")
                /* mixed already admits null, so no question mark is written before it, and an optional
                 * field with a default is not nullable: its default stands in for the missing value. */
                .selfNullable(Set.of(ScalarKind.ANY))
                .defaultedCell(Presence.OPTIONAL, new FieldCell("{0}", "", IfIndirect.SKIP))
                .docNullable("{0}|null")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("?{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("?{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("?{0}", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "'{0}'")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT32, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "{0}")
                /* A string that holds a control character is double-quoted, which alone can spell it
                 * as an escape (\xNN), and a dollar sign is escaped there. A decimal is a BigDecimal
                 * object, and PHP allows no static call in a parameter default. */
                .controlStringPattern("\"{0}\"")
                .controlEscapes("\\x%02X", "$", false)
                .decimalDefaults(false)
                .composedNameClashes(false)
                .hookDefaults(true)
                /* A union holds one value and tells its variants apart with these tests. A variant
                 * that is a collection, a file, mixed or an object has none, and so no accessor. */
                .variantCheck(ScalarKind.STRING, "is_string($value)")
                .variantCheck(ScalarKind.URI, "is_string($value)")
                .variantCheck(ScalarKind.BYTES, "is_string($value)")
                .variantCheck(ScalarKind.INT32, "is_int($value)")
                .variantCheck(ScalarKind.INT64, "is_int($value)")
                .variantCheck(ScalarKind.FLOAT32, "is_float($value)")
                .variantCheck(ScalarKind.FLOAT64, "is_float($value)")
                .variantCheck(ScalarKind.NUMBER, "is_float($value)")
                .variantCheck(ScalarKind.BOOL, "is_bool($value)")
                .variantCheck(ScalarKind.DATE, "$value instanceof {0}")
                .variantCheck(ScalarKind.DATE_TIME, "$value instanceof {0}")
                .variantCheck(ScalarKind.TIME, "$value instanceof {0}")
                .variantCheck(ScalarKind.DURATION, "$value instanceof {0}")
                .variantCheck(ScalarKind.UUID, "$value instanceof {0}")
                .variantCheck(ScalarKind.DECIMAL, "$value instanceof {0}")
                .refVariantCheck("$value instanceof {0}")
                /* The copy of an immutable model names its constructor arguments. */
                /* A parameter default must be a constant, so a list or map default is built in the
                 * constructor body and the parameter takes null. */
                .absentDefault("null")
                .bodyContainerDefaults(true)
                .variantContainerSuffixes("List", "Map")
                .copyMethods("with", "{0}: $this->{0}", "{0}: ${0}",
                        "additionalProperties: $this->additionalProperties")
                .layout("lib/Models", "{Name}.php")
                .forms(ModelDescriptor.ObjectForm.CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.TAGGED_DISPATCH)
                .build();
    }
}
