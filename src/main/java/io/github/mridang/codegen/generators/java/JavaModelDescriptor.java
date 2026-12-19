package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ShapeCodec;
import io.github.mridang.codegen.generators.model.ModelDescriptor.AnnotationRole;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ContentEquality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EqualityRole;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.StringEscape;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ParentForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UppercaseNames;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.github.mridang.codegen.generators.model.TypeNode.Wire;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * How Java models look, as data for the shared model generator. It holds no code path: every
 * value is a string, an enum constant, a number, a boolean or a collection of those.
 */
public final class JavaModelDescriptor {

    /**
     * The {@code java.lang} types a model may not be named like: Error Prone's JavaLangClash fails the
     * generated build ({@code -Werror}) on a class named like one, and {@code String} or {@code Object}
     * would break every model that uses them. Such a model takes the {@code Model} prefix. The list is
     * every public top-level type of {@code java.lang} at {@code --release 21}, the release the
     * generated pom compiles for, except {@code Module}, which JavaLangClash does not report; the test
     * {@code everyJavaLangTypeThatClashesIsShadowed} keeps it so.
     */
    static final List<String> JAVA_LANG_CLASHES = List.of(
            "AbstractMethodError", "Appendable", "ArithmeticException", "ArrayIndexOutOfBoundsException",
            "ArrayStoreException", "AssertionError", "AutoCloseable", "Boolean", "BootstrapMethodError",
            "Byte", "CharSequence", "Character", "Class", "ClassCastException", "ClassCircularityError",
            "ClassFormatError", "ClassLoader", "ClassNotFoundException", "ClassValue",
            "CloneNotSupportedException", "Cloneable", "Comparable", "Deprecated", "Double", "Enum",
            "EnumConstantNotPresentException", "Error", "Exception", "ExceptionInInitializerError", "Float",
            "FunctionalInterface", "IllegalAccessError", "IllegalAccessException", "IllegalArgumentException",
            "IllegalCallerException", "IllegalMonitorStateException", "IllegalStateException",
            "IllegalThreadStateException", "IncompatibleClassChangeError", "IndexOutOfBoundsException",
            "InheritableThreadLocal", "InstantiationError", "InstantiationException", "Integer",
            "InternalError", "InterruptedException", "Iterable", "LayerInstantiationException",
            "LinkageError", "Long", "MatchException", "Math", "ModuleLayer", "NegativeArraySizeException",
            "NoClassDefFoundError", "NoSuchFieldError", "NoSuchFieldException", "NoSuchMethodError",
            "NoSuchMethodException", "NullPointerException", "Number", "NumberFormatException", "Object",
            "OutOfMemoryError", "Override", "Package", "Process", "ProcessBuilder", "ProcessHandle",
            "Readable", "Record", "ReflectiveOperationException", "Runnable", "Runtime", "RuntimeException",
            "RuntimePermission", "SafeVarargs", "ScopedValue", "SecurityException", "SecurityManager",
            "Short", "StackOverflowError", "StackTraceElement", "StackWalker", "StrictMath", "String",
            "StringBuffer", "StringBuilder", "StringIndexOutOfBoundsException", "StringTemplate",
            "SuppressWarnings", "System", "Thread", "ThreadDeath", "ThreadGroup", "ThreadLocal", "Throwable",
            "TypeNotPresentException", "UnknownError", "UnsatisfiedLinkError", "UnsupportedClassVersionError",
            "UnsupportedOperationException", "VerifyError", "VirtualMachineError", "Void",
            "WrongThreadException");

    /**
     * The simple names of the types a generated file imports ({@code importFor}). The explicit import
     * wins over a model of the same package, so the same rule takes the {@code Model} prefix. The test
     * {@code everyImportedTypeIsShadowed} keeps this list equal to the keys of {@code importFor}.
     */
    static final List<String> IMPORTED_TYPES = List.of(
            "List", "Set", "Map", "ArrayList", "Arrays", "LinkedHashSet", "HashMap", "LocalDate",
            "OffsetDateTime", "LocalTime", "Duration", "BigDecimal", "UUID", "URI", "InputStream",
            "JsonProperty", "JsonValue", "JsonCreator", "JsonInclude", "JsonTypeName", "JsonTypeInfo",
            "JsonSubTypes", "Nullable", "BodySource", "ByteStream", "JsonLinesStream", "Paginator", "SseStream",
            SensitiveValues.TYPE_NAME);

    /** The Java descriptor. */
    public static final ModelDescriptor DESCRIPTOR = build();

    private JavaModelDescriptor() {
    }

    /**
     * The annotations the model template writes by simple name whatever the model's types: an inline enum
     * declares its value and creator methods, a union its value method, a union of subclasses its type
     * information, and the builder of an object marks each field nullable.
     */
    static List<String> fixedUses(
            final DecidedModel model, final java.util.Map<io.github.mridang.codegen.generators.model.ModelId, DecidedModel> all) {
        final List<String> uses = new java.util.ArrayList<>();
        if (!model.nestedEnums().isEmpty() && !(model.exclusiveUnion() && model.variantsExtendIt())) {
            uses.add("@JsonValue @JsonCreator");
        }
        if (model.exclusiveUnion()) {
            uses.add(model.variantsExtendIt() ? "@JsonTypeInfo @JsonSubTypes" : "@JsonValue");
        }
        if (model.inclusiveUnion()) {
            uses.add("@JsonValue @Nullable");
        }
        if (model.object() && !model.positional() && !model.discriminatedBase()
                && (!model.fields().isEmpty() || model.closed())) {
            uses.add("@Nullable");
        }
        for (final DecidedModel.Field field : model.object() ? model.fields() : List.<DecidedModel.Field>of()) {
            uses.addAll(field.annotationLines());
            if (!model.positional()) {
                uses.addAll(field.annotations().values());
            }
            if (field.defaultText() != null) {
                uses.add(field.defaultText());
            }
        }
        return uses;
    }

    private static ModelDescriptor build() {
        final ModelDescriptor.Builder b = ModelDescriptor.builder("java")
                .docComment(" * ", io.github.mridang.codegen.generators.model.DocText.Escape.JAVADOC)
                .operationCasing(NamingConvention.CAMEL_CASE)
                .injectedArguments("Param", "options", "server", "requestContentType", "timeout",
                        "maxRetries", "headers", "path", "queryParams", "headerParams", "callTimeout",
                        "callMaxRetries", "callHeaders", "callRawQuery")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                .reserved(reservedWords())
                // A field or parameter named like the root of a package the generated code writes in full
                // (java.util.Objects, com.fasterxml...) hides that package inside the class, so only
                // names a member can take are escaped; a type, constant or file of that name is fine.
                .reserved(packageRoots())
                .reservedFor(CasingKind.TYPE, reservedWords())
                .reservedFor(CasingKind.ENUM_MEMBER, reservedWords())
                .reservedFor(CasingKind.FILE, reservedWords())
                // goTo is escaped like goto: the escape is by the word, not by its spelling.
                .reservedIgnoresCase(true)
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
                .scalar(ScalarKind.INT16, "Short")
                // A number with no format is exact: BigDecimal, like the decimal format.
                .scalar(ScalarKind.NUMBER, "BigDecimal")
                .scalar(ScalarKind.TIME, "LocalTime")
                .scalar(ScalarKind.DURATION, "Duration")
                .scalar(ScalarKind.BINARY, "InputStream")
                // A password is held as the SDK's secret type, which prints a placeholder (D288).
                .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
                .container(Container.LIST, "List", "ArrayList")
                .container(Container.SET, "Set", "LinkedHashSet")
                .container(Container.MAP, "Map", "HashMap")
                .primitives(Set.of(
                        "int", "long", "float", "double", "boolean", "byte", "short",
                        "char", "Integer", "Long", "Float", "Double", "Boolean", "String",
                        "Object", "byte[]", "void", "BodySource"))
                // An enum's wire value of an integral or boolean type is compared with ==, anything else
                // with equals; a floating point value is never compared with == (SpotBugs FE_FLOATING_POINT_EQUALITY).
                .comparedByIdentity(Set.of("int", "long", "boolean", "short", "byte", "char"))
                // A reference is resolved to its component model before the type mapping (#300): a
                // model named File is referenced as File, not as the InputStream a binary maps to.
                .referencesNameTheModel(true)
                // An allOf child of a discriminated base extends the base class (S4).
                .parentForm(ParentForm.EXTENDS)
                // A variant's discriminator defaults to its own value and is not a builder requirement.
                .discriminator(true, true)
                .list("List<{0}>")
                .set("Set<{0}>")
                .map("Map<String, {0}>")
                .generatorContainers("%1$s<%2$s>", "%1$s<%2$s, %3$s>", null, null)
                // A model copies a map into a LinkedHashMap so the copy keeps the caller's order.
                .copyClass(Container.MAP, "LinkedHashMap")
                .annotation(AnnotationRole.WIRE_NAME, "@JsonProperty(\"{0}\")")
                .annotation(AnnotationRole.NULLABLE, "@Nullable")
                .annotation(AnnotationRole.WRITES_NULL,
                        "@com.fasterxml.jackson.annotation.JsonInclude("
                                + "com.fasterxml.jackson.annotation.JsonInclude.Include.ALWAYS)")
                // A decimal sent as a JSON string is written and read through the SDK's string codec.
                .fieldAnnotation(ScalarKind.DECIMAL, Wire.JSON_STRING,
                        "@com.fasterxml.jackson.databind.annotation.JsonSerialize("
                                + "using = {invokerPackage}.ObjectSerializer.StringDecimalSerializer.class)")
                .builderAnnotation(ScalarKind.DECIMAL, Wire.JSON_STRING,
                        "@com.fasterxml.jackson.databind.annotation.JsonDeserialize("
                                + "using = {invokerPackage}.ObjectSerializer.StringDecimalDeserializer.class)")
                // An address stays a String but decodes strictly.
                .builderAnnotation(ScalarKind.IPV4, Wire.JSON_STRING,
                        "@com.fasterxml.jackson.databind.annotation.JsonDeserialize("
                                + "using = {invokerPackage}.ObjectSerializer.Ipv4StringDeserializer.class)")
                .builderAnnotation(ScalarKind.IPV6, Wire.JSON_STRING,
                        "@com.fasterxml.jackson.databind.annotation.JsonDeserialize("
                                + "using = {invokerPackage}.ObjectSerializer.Ipv6StringDeserializer.class)")
                .itemAnnotation(ScalarKind.IPV4, Wire.JSON_STRING,
                        "@com.fasterxml.jackson.databind.annotation.JsonDeserialize("
                                + "contentUsing = {invokerPackage}.ObjectSerializer.Ipv4StringDeserializer.class)")
                .itemAnnotation(ScalarKind.IPV6, Wire.JSON_STRING,
                        "@com.fasterxml.jackson.databind.annotation.JsonDeserialize("
                                + "contentUsing = {invokerPackage}.ObjectSerializer.Ipv6StringDeserializer.class)")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}L")
                // A 64-bit enum member is written as a long literal, like any other long.
                .typedEnumLiterals(true)
                .literal(Literal.Kind.FLOAT32, "{0}F")
                // The D suffix makes an integral default such as 2 a double literal (a bare int does
                // not box to Double).
                .literal(Literal.Kind.FLOAT64, "{0}D")
                // BigDecimal has no numeric literal; the string constructor keeps the exact value.
                .literal(Literal.Kind.DECIMAL, "new java.math.BigDecimal(\"{0}\")")
                .stringEscape(StringEscape.CONTROL_CHARACTERS)
                // A JSON null default is kept: Jackson overwrites the initializer only when the key
                // is present, so an explicit null and an absent key stay apart.
                .defaultForm(DefaultForm.NULL, "null")
                .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
                .defaultForm(DefaultForm.DATE, "java.time.LocalDate.parse(\"{0}\")")
                .defaultForm(DefaultForm.DATE_TIME, "java.time.OffsetDateTime.parse(\"{0}\")")
                .defaultForm(DefaultForm.URI, "java.net.URI.create(\"{0}\")")
                .defaultForm(DefaultForm.UUID, "java.util.UUID.fromString(\"{0}\")")
                .defaultForm(DefaultForm.TIME, "java.time.LocalTime.parse(\"{0}\")")
                .defaultForm(DefaultForm.DURATION, "java.time.Duration.parse(\"{0}\")")
                .defaultForm(DefaultForm.BYTES, "java.util.Base64.getDecoder().decode(\"{0}\")")
                .defaultForm(DefaultForm.BINARY,
                        "new java.io.ByteArrayInputStream(\"{0}\".getBytes(java.nio.charset.StandardCharsets.UTF_8))")
                .defaultForm(DefaultForm.EMPTY_CONTAINER, "new {0}<>()")
                .defaultForm(DefaultForm.LIST, "new java.util.ArrayList<>(java.util.List.of({0}))")
                .defaultForm(DefaultForm.SET, "new java.util.LinkedHashSet<>(java.util.List.of({0}))")
                .defaultForm(DefaultForm.MAP, "new java.util.HashMap<>(java.util.Map.ofEntries({0}))")
                .defaultForm(DefaultForm.MAP_ENTRY, "java.util.Map.entry({0}, {1})")
                // A model default is built with its builder, one setter per property the default sets.
                .defaultForm(DefaultForm.MODEL, "{0}.builder(){1}.build()")
                .defaultForm(DefaultForm.MODEL_FIELD, ".{0}({1})")
                .defaultSeparator(", ")
                // A union is built through its of<Variant> factory, for a branch named by one bare word.
                .defaultForm(DefaultForm.UNION, "{0}.of{2}({1})")
                .unionDefaultBareNames(true)
                .enumRawType(Literal.Kind.STRING, "String")
                .enumRawType(Literal.Kind.INT32, "int")
                .enumRawType(Literal.Kind.INT64, "long")
                .enumRawType(Literal.Kind.FLOAT64, "double")
                .enumRawType(Literal.Kind.BOOL, "boolean")
                // An inline enum is declared inside its model and named by its field: Pet.StatusEnum.
                .nestsInlineEnums(true)
                .nestedEnumsBareInOwner(true)
                .inlineEnumName("{0}Enum")
                // A discriminated union is the base class of the variants it claims, as Jackson subtypes need.
                .unionOwnsVariants(true)
                // An anyOf is a class that holds its matches, so its variants do not extend it.
                .inclusiveUnionsStandAlone(true)
                // StatusEnum.PLACED is the Java form of an enum default.
                .enumDefaultIsMember(true)
                // A default written beside a $ref to an enum is that enum's member.
                .refSiblingEnumDefaultIsMember(true)
                // An optional container with no declared default is null, so an absent key stays apart from an empty list.
                .skipsImplicitContainerDefaults(true)
                // A password is kept out of the string form.
                .redactsSecrets(true)
                .importLine("import {0};")
                .builtinTypes(java.util.List.of("String", "Boolean", "Integer", "Long", "Float", "Double", "Object", "Void", "Short", "byte",
                        "int", "long", "float", "double", "boolean", "short", "char"))
                .layout("src/main/java/{package}", "{Name}.java")
                // The runtime types of the SDK that an operation signature prints.
                .importFor("BodySource", "{base}.BodySource")
                .importFor("ByteStream", "{base}.ByteStream")
                .importFor(SensitiveValues.TYPE_NAME, "{base}." + SensitiveValues.TYPE_NAME)
                .importFor("JsonLinesStream", "{base}.JsonLinesStream")
                .importFor("Paginator", "{base}.Paginator")
                .importFor("SseStream", "{base}.SseStream")
                .importFor("List", "java.util.List")
                .importFor("Set", "java.util.Set")
                .importFor("Map", "java.util.Map")
                .importFor("ArrayList", "java.util.ArrayList")
                .importFor("Arrays", "java.util.Arrays")
                .importFor("LinkedHashSet", "java.util.LinkedHashSet")
                .importFor("HashMap", "java.util.HashMap")
                .importFor("LocalDate", "java.time.LocalDate")
                .importFor("OffsetDateTime", "java.time.OffsetDateTime")
                .importFor("LocalTime", "java.time.LocalTime")
                .importFor("Duration", "java.time.Duration")
                .importFor("BigDecimal", "java.math.BigDecimal")
                .importFor("UUID", "java.util.UUID")
                .importFor("URI", "java.net.URI")
                .importFor("InputStream", "java.io.InputStream")
                .importFor("JsonProperty", "com.fasterxml.jackson.annotation.JsonProperty")
                .importFor("JsonValue", "com.fasterxml.jackson.annotation.JsonValue")
                .importFor("JsonCreator", "com.fasterxml.jackson.annotation.JsonCreator")
                .importFor("JsonInclude", "com.fasterxml.jackson.annotation.JsonInclude")
                .importFor("JsonTypeName", "com.fasterxml.jackson.annotation.JsonTypeName")
                .importFor("JsonTypeInfo", "com.fasterxml.jackson.annotation.JsonTypeInfo")
                .importFor("JsonSubTypes", "com.fasterxml.jackson.annotation.JsonSubTypes")
                .importFor("Nullable", "javax.annotation.Nullable")
                // An array is compared by content and a decimal by value, so a model's equals cannot
                // use Objects.equals for them; a stream is compared as the object it is.
                .shapeCodec(shapeCodec())
                .contentEquality(ScalarKind.BYTES, ContentEquality.IDENTITY)
                .contentEquality(ScalarKind.BINARY, ContentEquality.NONE)
                .contentEquality(ScalarKind.DECIMAL, ContentEquality.NUMERIC)
                .contentEquality(ScalarKind.NUMBER, ContentEquality.NUMERIC)
                .equalityPattern(EqualityRole.FIELD_EQUALS, "java.util.Objects.equals(this.{a}, {b})")
                .equalityPattern(EqualityRole.FIELD_HASH, "{a}")
                .equalityPattern(EqualityRole.STRUCTURAL_EQUALS,
                        "{invokerPackage}.ObjectSerializer.structuralEquals(this.{a}, {b})")
                .equalityPattern(EqualityRole.STRUCTURAL_HASH,
                        "{invokerPackage}.ObjectSerializer.structuralHashCode({a})")
                .equalityPattern(EqualityRole.CONTENT_EQUALS, "java.util.Arrays.equals(this.{a}, {b})")
                .equalityPattern(EqualityRole.CONTENT_HASH, "java.util.Arrays.hashCode({a})")
                .equalityPattern(EqualityRole.OTHER_FIELD, "other.{a}")
                .capabilities(Equality.EQUALS_METHOD, Hashing.HASH_METHOD)
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "Of", false)
                .variantArrayWord("Array")
                .anyVariantTestable(true)
                // A free-form object keeps whatever JSON it holds, so it is an Object, not a Map.
                .freeFormObjectIsAny(true)
                // A union variant that is an inline enum holds the enum's wire type: String, not a type of its own.
                .inlineEnumVariantsAsScalars(true)
                .forms(ObjectForm.CLASS, EnumForm.NATIVE_ENUM, UnionForm.SEALED_INTERFACE);
        for (final String clash : JAVA_LANG_CLASHES) {
            b.shadowedBuiltin(clash, "Model" + clash);
        }
        // A single-type import wins over a class of the same package, so a schema named like one of
        // these would be read as the library type in every file that imports it.
        for (final String clash : IMPORTED_TYPES) {
            b.shadowedBuiltin(clash, "Model" + clash);
        }
        b.summaryEndsWithPeriod();
        return b.build();
    }

    /**
     * The keywords of {@code javax.lang.model.SourceVersion}, and the literals {@code null},
     * {@code true} and {@code false} and the bare {@code _}, which are not keywords but are just
     * as illegal as an identifier.
     */
    private static Set<String> packageRoots() {
        return Set.of("java", "javax", "com", "org", "io");
    }

    private static Set<String> reservedWords() {
        final Set<String> words = new HashSet<>(AbstractBetterCodegen.loadReservedWords("/reserved-words/java.txt"));
        words.addAll(Set.of("null", "true", "false", "_"));
        return words;
    }

    /**
     * How a property is copied into a model or its builder: an array is cloned, a collection is
     * copied into an unmodifiable one and anything else is taken as it is.
     */
    static ShapeCodec shapeCodec() {
        final ShapeCodec codec = ShapeCodec.declare();
        copies(codec, "copyParameter", "%{name}", "%{name}", "", "            ", "            ");
        copies(codec, "copyNullableParameter", "%{name}", "%{name}",
                "%{name} == null ? null : ", "%{name} == null\n            ? null\n            : ", "                ");
        copies(codec, "copyNullableProperty", "builder.%{name}", "builder.%{name}",
                "builder.%{name} == null ? null : ",
                "builder.%{name} == null\n            ? null\n            : ", "                ");
        copies(codec, "copySetterArgument", "%{name}", "%{name}",
                "%{name} == null ? null : ", "%{name} == null\n          ? null\n          : ", "              ");
        final String present = "java.util.Objects.requireNonNull(builder.%{name}, \"%{name} is required\")";
        copies(codec, "copyRequiredProperty", present, "\n                " + present, "", "", "            ");
        return codec;
    }

    private static void copies(ShapeCodec codec, String set, String value, String element, String bytesGuard,
            String collectionGuard, String indent) {
        final String open = collectionGuard.isBlank() ? "java.util.Collections.unmodifiable"
                : collectionGuard + "java.util.Collections.unmodifiable";
        final String close = "(\n" + indent + "new java.util.";
        codec.rule(set, "bytes,!list,!map", bytesGuard + value + ".clone()")
                .rule(set, "list,!unique", open + "List" + close + "ArrayList<>(" + element + "))")
                .rule(set, "list,unique", open + "Set" + close + "LinkedHashSet<>(" + element + "))")
                .rule(set, "map", open + "Map" + close + "LinkedHashMap<>(" + element + "))")
                .rule(set, "!bytes,!list,!map", value);
    }
}
