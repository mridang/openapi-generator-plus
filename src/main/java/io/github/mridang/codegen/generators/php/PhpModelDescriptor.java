package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.SensitiveValues;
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

    private static Set<String> upperCased(Set<String> words) {
        Set<String> out = new java.util.HashSet<>();
        for (String word : words) {
            out.add(word.toUpperCase(java.util.Locale.ROOT));
        }
        /* The member of an empty wire value is EMPTY, a name the language allows. */
        out.remove("EMPTY");
        return out;
    }

    private static ModelDescriptor build() {
        return ModelDescriptor.builder("php")
                .docComment(" * ", io.github.mridang.codegen.generators.model.DocText.Escape.PHPDOC)
                .docTagValueSpelling(io.github.mridang.codegen.generators.model.DocText.TagValue.PHPDOC)
                .operationCasing(NamingConvention.CAMEL_CASE)
                .operationPrefix("call_")
                .injectedArguments("Param", "options", "server", "requestContentType", "auth", "timeout",
                        "headers", "maxRetries", "cancellationToken")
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
                /* A case is a class constant, which cannot be a keyword in any letter case (TRUE,
                 * CLASS); an enum case is spelled in capitals, so the keywords are capitalised. */
                .reservedFor(CasingKind.ENUM_MEMBER, upperCased(AbstractBetterCodegen.loadReservedWords("/reserved-words/php.txt")))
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
                .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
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
                .scalar(ScalarKind.TIME, "\\DateTimeImmutable")
                .scalar(ScalarKind.DURATION, "\\DateInterval")
                .scalar(ScalarKind.NUMBER, "float")
                .scalar(ScalarKind.BINARY, "\\SplFileObject")
                .scalar(ScalarKind.NULL, "null")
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
                .numericTypes(Set.of("int", "float"))
                .freeFormObject("object")
                .freeFormObjectInContainers(true)
                /* A parameter default must be a constant, and these values are classes. */
                .decimalElementDefaults(false)
                .wordedInlineEnumLocations(true)
                .deprecatedByReference(true)
                .anyIsNullable(true)
                .followsReferencedDefaults(true)
                .decidedDefaults(true)
                .enumDefaultIsMember(true)
                .generatorContainers("\\Ds\\Vector<%2$s>", "\\Ds\\Map<string, %3$s>", null, null)
                .modelFieldSeparator(", ")
                /* Defaults that are not a plain literal (D225, D235): PHP allows new in a parameter
                 * default since 8.1, so a date, a collection and a model are new expressions; a date
                 * is midnight UTC, the value the decoder reads a full-date as. A union default wraps a
                 * string or int variant. An inline enum's element default is a member of the enum. */
                .bodyAssignsRuntimeDefaults(true)
                .constantDefaults("", Set.of("::fromString(", "::of("))
                // A stream or file object is no value a JSON payload can carry, so it takes no default.
                .defaultlessKinds(ScalarKind.BINARY)
                .defaultForm(DefaultForm.UUID, "\\Symfony\\Component\\Uid\\Uuid::fromString('{0}')")
                .defaultForm(DefaultForm.TIME, "new \\DateTimeImmutable('{0}')")
                .defaultForm(DefaultForm.DURATION, "new \\DateInterval('{0}')")
                // A byte property holds the decoded bytes, written as escapes because they stay a constant.
                .defaultForm(DefaultForm.BYTES, "\"{2}\"")
                .defaultForm(DefaultForm.DECIMAL, "\\Brick\\Math\\BigDecimal::of('{0}')")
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
                /* A discriminator default is a single-quoted string. */
                .defaultForm(DefaultForm.DISCRIMINATOR, "'{0}'")
                /* PHP forbids a parameter without a default after one with a default (deprecated in
                 * 8.0), so fields with a default come last; each subtype carries its mapping value as
                 * the discriminator default, which is then an optional parameter. */
                .fieldOrder(ModelDescriptor.FieldOrder.DECLARED)
                .discriminator(true, true)
                /* An inline enum is its own class file, named after its owning model
                 * (OrderStatusEnum), so its default and its discriminator default name it so. */
                .inlineEnumsNamedByOwner(true)
                .inlineEnumTypeSuffix("Enum")
                .list("\\Ds\\Vector<{0}>")
                .map("\\Ds\\Map<string, {0}>")
                .set("\\Ds\\Set<{0}>")
                .defaultedTakeRequiredCell(true)
                .docNullSuffix("|null")
                .copyArgumentForms("{0}: $this->{0}", "{0}: ${0}")
                /* An enum is backed by a string or an int; a number or boolean enum is a pure enum with
                 * a value() method (PHP backs no other type). */
                .backedEnumTypes(Set.of("string", "int"))
                .variantModelTest("$value instanceof {0}")
                .variantTest(ScalarKind.STRING, "String", "is_string($value)")
                .variantTest(ScalarKind.BYTES, "String", "is_string($value)")
                .variantTest(ScalarKind.URI, "String", "is_string($value)")
                .variantTest(ScalarKind.PASSWORD, "String", "is_string($value)")
                .variantTest(ScalarKind.IPV4, "String", "is_string($value)")
                .variantTest(ScalarKind.IPV6, "String", "is_string($value)")
                .variantTest(ScalarKind.INT32, "Int", "is_int($value)")
                .variantTest(ScalarKind.INT16, "Int", "is_int($value)")
                .variantTest(ScalarKind.INT64, "Int", "is_int($value)")
                .variantTest(ScalarKind.FLOAT32, "Float", "is_float($value)")
                .variantTest(ScalarKind.FLOAT64, "Float", "is_float($value)")
                .variantTest(ScalarKind.NUMBER, "Float", "is_float($value)")
                .variantTest(ScalarKind.BOOL, "Bool", "is_bool($value)")
                .variantTest(ScalarKind.DATE, "DateTime", "$value instanceof \\DateTime")
                .variantTest(ScalarKind.DATE_TIME, "DateTime", "$value instanceof \\DateTime")
                .variantTest(ScalarKind.TIME, "DateTimeImmutable", "$value instanceof \\DateTimeImmutable")
                .variantTest(ScalarKind.DURATION, "DateInterval", "$value instanceof \\DateInterval")
                .variantTest(ScalarKind.DECIMAL, "BigDecimal", "$value instanceof \\Brick\\Math\\BigDecimal")
                .variantTest(ScalarKind.UUID, "Uuid", "$value instanceof \\Symfony\\Component\\Uid\\Uuid")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("?{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("?{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("?{0}", "", IfIndirect.SKIP))
                /* A string with a control character is a double-quoted literal, the only form PHP can
                 * spell a newline or a control code in; its dollar sign is escaped. */
                .controlStringPattern("\"{0}\"")
                .controlCharacterForm("\\x%02X")
                .controlEscapesDollar(true)
                .literal(Literal.Kind.STRING, "'{0}'")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "{0}")
                .builtinTypes(java.util.List.of("string", "bool", "int", "float", "mixed", "null", SensitiveValues.TYPE_NAME))
                .layout("lib/Models", "{Name}.php")
                .folderLayout("lib/{modelSubPath}")
                .apiLayout("lib/{apiSubPath}")
                .forms(ModelDescriptor.ObjectForm.CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.TAGGED_DISPATCH)
                .build();
    }
}
