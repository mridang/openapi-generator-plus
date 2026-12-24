package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.model.ShapeCodec;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.Shape;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EscapeRule;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.StringEscape;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;

/**
 * How Node's (TypeScript) models look: the data the shared model code reads for this language. It
 * holds no logic; every value is a string, a set or an enum constant.
 */
public final class NodeModelDescriptor {

    /**
     * What the model template writes by the shape of each field, which no printed type names: the decorators
     * of class-transformer, the decoders a field needs and the checks of the constructor.
     */
    static java.util.List<String> fixedUses(
            final DecidedModel model,
            final java.util.Map<io.github.mridang.codegen.generators.model.ModelId, DecidedModel> all) {
        final java.util.List<String> uses = new java.util.ArrayList<>();
        if (!model.object() || model.positional()) {
            return uses;
        }
        if (model.typedAdditionalProperties()) {
            uses.add("ObjectSerializer");
        }
        for (final DecidedModel.Field field : model.notedRequired()) {
            if (!field.nullable()) {
                uses.add("missingField");
            }
        }
        for (final DecidedModel.Field field : model.fields()) {
            final Shape s = field.shape();
            if (s == null) {
                continue;
            }
            if (field.redeclared()) {
                uses.add("Expose");
                decorators(s, uses);
            }
            checks(s, uses);
            pathSteps(s, uses);
            if (field.redeclared() && decodesField(s)) {
                uses.add("readField");
            }
            if (field.defaultText() != null) {
                // A default names an enum member or a constant: ToolChoiceOptions.Auto.
                uses.add(field.defaultText());
            }
        }
        return uses;
    }

    /** The helpers that put the path of a value in front of the error of a check (D407). */
    private static void pathSteps(final Shape s, final java.util.List<String> uses) {
        final Shape item = s.item();
        if (s.list() || s.object() || s.enumeration() || checkedScalar(s)) {
            uses.add("invalidField");
        }
        if (s.bytes() || s.time() || s.duration() || s.date() || s.arity() > 0) {
            uses.add("readAt");
        }
        if (item == null) {
            return;
        }
        if (s.list() && (item.bytes() || item.union() || item.date())) {
            uses.add("readAt");
        }
        if (s.map() && (item.bytes() || item.union())) {
            uses.add("readAt");
        }
        if (s.list() && checkedItem(item)) {
            uses.add("checkItems");
        }
        if (s.map() && item.enumeration()) {
            uses.add("checkValues");
        }
    }

    /** Whether the decode check of a model tests the type of the scalar and refuses another one. */
    private static boolean checkedScalar(final Shape s) {
        return s.int32() || s.int64() || s.unformattedInteger() || s.floating() || s.decimal() || s.bool() || s.text()
                || s.bytes() || s.uuid() || s.time() || s.duration() || s.dateTime();
    }

    /** Whether the decode check of a model goes through the elements of a list of this item. */
    private static boolean checkedItem(final Shape item) {
        final Shape inner = item.item();
        return item.ipv4() || item.ipv6() || item.dateTime() || item.arity() > 0 || item.object() || item.plainText()
                || item.enumeration() || (item.list() && inner != null && inner.enumeration());
    }

    /**
     * Whether a field is a container with a map in it that ends in models. class-transformer reads such
     * a map as one model and drops its keys, so the serializer decodes it. A container that allows a null
     * is left out, because the decoder of a container refuses a null.
     */
    static boolean holdsMapOfModels(final Shape shape) {
        boolean map = false;
        for (Shape s = shape; s != null; s = s.item()) {
            if (s != shape && s.nullable()) {
                return false;
            }
            map |= s.map();
        }
        return map && shape.leaf().object();
    }

    /** Whether the decorator of a field decodes it itself, so it reads the field at its place. */
    private static boolean decodesField(final Shape s) {
        if (s.time() || s.duration() || s.bytes() || s.union() || s.object()) {
            return true;
        }
        final Shape item = s.item();
        if (item == null) {
            return false;
        }
        return item.bytes() || (s.list() && (item.union() || s.element().object()));
    }

    private static void decorators(final Shape s, final java.util.List<String> uses) {
        if (s.decimalNumber()) {
            uses.add("Transform decodePlainNumber");
        }
        if (s.list() && s.item() != null && s.item().decimalNumber()) {
            uses.add("Transform decodePlainNumberArray");
        }
        if (s.decimalString()) {
            uses.add("Transform decodeStringDecimal");
        }
        if (s.int64()) {
            uses.add("Transform decodeInt64Field");
        } else if (s.int32() || s.unformattedInteger()) {
            uses.add("Transform decodeIntegerField");
        } else if (s.holdsInteger() || holdsMapOfModels(s)) {
            // The decoder of a container is deserializeArray or deserializeMap, at every depth.
            uses.add("Transform decodeWithSource ObjectSerializer");
        }
        if (s.time()) {
            uses.add("Transform parsePlainTime");
        }
        if (s.duration()) {
            uses.add("Transform durationFromProtoJson durationToProtoJson isTemporalValue");
        }
        if (s.bytes()) {
            uses.add("Transform decodeBase64 encodeBase64");
        }
        if (s.secret()) {
            uses.add("Transform");
        }
        if (s.dateTime()) {
            uses.add("Type Transform isDateTime");
        }
        if (s.union()) {
            uses.add("Transform ObjectSerializer");
        }
        if (s.object()) {
            uses.add("Type Transform reattachAdditionalProperties " + s.refName());
        }
        final Shape item = s.item();
        if (s.list() && item != null) {
            if (item.bytes()) {
                uses.add("Transform decodeBase64 encodeBase64");
            }
            if (item.dateTime()) {
                uses.add("Type Transform isDateTime");
            }
            if (item.union()) {
                uses.add("Transform ObjectSerializer");
            }
            if (s.element() != null && s.element().object()) {
                uses.add("Type Transform reattachAdditionalProperties " + s.element().refName());
            }
        }
        if (s.map() && item != null) {
            if (item.bytes()) {
                uses.add("Transform decodeBase64 encodeBase64");
            }
            if (item.object()) {
                uses.add(holdsMapOfModels(s) ? item.refName() : "Type " + item.refName());
            }
        }
    }

    private static void checks(final Shape s, final java.util.List<String> uses) {
        if (s.arity() > 0 || (s.list() && s.item() != null && s.item().arity() > 0)) {
            uses.add("checkTuple");
        }
        if (s.decimalNumber() || s.decimalString()) {
            uses.add("Decimal");
        }
        if (s.ipv4()) {
            uses.add("isIpv4Address");
        }
        if (s.ipv6()) {
            uses.add("isIpv6Address");
        }
        if (s.bytes()) {
            uses.add("decodeBase64");
        }
        if (s.time()) {
            uses.add("isTemporalValue");
        }
        if (s.duration()) {
            uses.add("durationFromProtoJson isTemporalValue");
        }
        if (s.date()) {
            uses.add("plainDate");
        }
        final Shape item = s.item();
        if (s.list() && item != null) {
            if (item.ipv4()) {
                uses.add("isIpv4Address");
            }
            if (item.ipv6()) {
                uses.add("isIpv6Address");
            }
            if (item.bytes()) {
                uses.add("decodeBase64");
            }
            if (item.date()) {
                uses.add("plainDate");
            }
        }
        if (s.map() && item != null && item.union()) {
            uses.add("ObjectSerializer");
        }
    }


    /** The prefix a type name takes when it would shadow a TypeScript primitive or global (D45). */
    private static final String MODEL_PREFIX = "Model";

    /**
     * The Node model descriptor. The reserved words are the ECMAScript reserved words and
     * strict-mode restricted identifiers (https://tc39.es/ecma262/#sec-keywords-and-reserved-words,
     * https://tc39.es/ecma262/#sec-identifiers-static-semantics-early-errors) plus the TypeScript
     * predefined type names and contextual keywords that cannot name a generated type
     * (https://www.typescriptlang.org/docs/handbook/2/everyday-types.html). The contextual words stay
     * listed because a generated type or module binding with that name fails to compile. A class
     * member may take a reserved word as its name, so a field is never escaped.
     *
     * <p>A schema named like a global the generated code uses inside a model file ({@code Error},
     * which it would shadow in every file that imports it, {@code Result}, {@code Object}, whose model
     * shadowed {@code Object.assign} in the constructor, {@code Date} and {@code Map}) takes the
     * {@code Model} prefix, as a schema named like a TypeScript primitive does (D45, F173).
     */
    public static final ModelDescriptor DESCRIPTOR = ModelDescriptor.builder("node")
            .shapeCodec(shapeCodec())
            .docComment(" * ", io.github.mridang.codegen.generators.model.DocText.Escape.TSDOC)
            .docLineKeepsEdges()
            .operationCasing(NamingConvention.CAMEL_CASE)
            .parameterCasing(NamingConvention.CAMEL_CASE)
            .injectedArguments("Param", "options", "requestOptions", "server", "path", "queryParams", "headerParams",
                    "formBody", "requestBody", "serverUrl", "deepObj", "cookieParts", "declaredContentTypes",
                    "chosen", "chosenConcrete", "resolved", "candidates", "inDeclaredRange", "decode", "lastError")
            // Model properties keep their spec names, but an accessor of the client is a TypeScript
            // camelCase property (PetApi is pet).
            .clientPropertyCasing(NamingConvention.CAMEL_CASE)
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.IDENTITY)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FILE, NamingConvention.KEBAB_CASE)
            // The barrel of src/models.
            .reservedFileNames("_", "index")
            .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/node.txt"))
            // A reserved type name takes the Model prefix; every other reserved name (a parameter, an
            // operation) takes the underscore prefix.
            .escape(EscapeRule.PREFIX, "_")
            .typeEscapePrefix(MODEL_PREFIX)
            .unescaped(CasingKind.FIELD)
            // An enum member is an object key: a reserved word is a valid member name.
            .unescaped(CasingKind.ENUM_MEMBER)
            .digitPrefix(MODEL_PREFIX)
            // A schema key with a leading underscore (_Name) names the type Name.
            .typeNameSanitizer("^_+", "")
            .shadowedBuiltin("Error", MODEL_PREFIX + "Error")
            .shadowedBuiltin("Result", MODEL_PREFIX + "Result")
            .shadowedBuiltin("Object", MODEL_PREFIX + "Object")
            .shadowedBuiltin("Date", MODEL_PREFIX + "Date")
            .shadowedBuiltin("Map", MODEL_PREFIX + "Map")
            // A schema named like one of the SDK's own value types takes the prefix too: it would
            // clash with the brand or runtime type the generated files import.
            .shadowedBuiltin("Email", MODEL_PREFIX + "Email")
            .shadowedBuiltin("UUID", MODEL_PREFIX + "UUID")
            .shadowedBuiltin("URI", MODEL_PREFIX + "URI")
            .shadowedBuiltin("Decimal", MODEL_PREFIX + "Decimal")
            .shadowedBuiltin("Array", MODEL_PREFIX + "Array")
            .shadowedBuiltin("Set", MODEL_PREFIX + "Set")
            .shadowedBuiltin("Uint8Array", MODEL_PREFIX + "Uint8Array")
            .scalar(ScalarKind.STRING, "string")
            .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
            .scalar(ScalarKind.BOOL, "boolean")
            .scalar(ScalarKind.INT32, "number")
            // `format: int64` is a bigint (#270): a JavaScript number cannot hold every int64.
            .scalar(ScalarKind.INT64, "bigint")
            .unformattedInteger("number")
            .scalar(ScalarKind.FLOAT32, "number")
            .scalar(ScalarKind.FLOAT64, "number")
            .scalar(ScalarKind.DECIMAL, "Decimal")
            // A date is a plain YYYY-MM-DD string: JavaScript has no date-only type.
            .scalar(ScalarKind.DATE, "string")
            .scalar(ScalarKind.DATE_TIME, "Date")
            .scalar(ScalarKind.UUID, "UUID")
            .scalar(ScalarKind.URI, "URI")
            .scalar(ScalarKind.BYTES, "Uint8Array")
            .scalar(ScalarKind.ANY, "unknown")
            .scalar(ScalarKind.NULL, "null")
            // A free-form object (no properties, no typed additional properties) is `object`.
            .freeFormObject("object")
            .format("email", "Email")
            // A model field of `format: email` is the branded Email type.
            .modelFormat("email", ModelDescriptor.ModelFormatRule.FORMAT, "string", "Email")
            .scalar(ScalarKind.TIME, "Temporal.PlainTime")
            .scalar(ScalarKind.DURATION, "Temporal.Duration")
            .container(Container.LIST, "Array", null)
            .container(Container.SET, "Set", null)
            // A Decimal is an object compared by identity, so a Set of them cannot dedupe; the field is an array.
            .uniqueDecimalsAreList(true)
            .container(Container.MAP, "{ [key: string]: unknown }", null)
            .list("Array<{0}>")
            .set("Set<{0}>")
            .map("{ [key: string]: {0} }")
            .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
            .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0} | null", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL, new FieldCell("{0}", "?", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0} | null", "?", IfIndirect.SKIP))
            .literal(Literal.Kind.STRING, "'{0}'")
            .literal(Literal.Kind.BOOL, "{0}")
            .literal(Literal.Kind.INT32, "{0}")
            .literal(Literal.Kind.INT64, "{0}n")
            // An unformatted integer is a number (#270), so its default is a number literal.
            .literal(Literal.Kind.UNFORMATTED_INTEGER, "{0}")
            .literal(Literal.Kind.FLOAT32, "{0}")
            .literal(Literal.Kind.FLOAT64, "{0}")
            .literal(Literal.Kind.DECIMAL, "new Decimal('{0}')")
            // A string literal is single-quoted and kept on one line (line terminators escaped).
            .stringEscape(StringEscape.ECMASCRIPT)
            // A string enum's default names its member: a string is not assignable to the enum.
            // A JSON null default is the null literal.
            .defaultForm(DefaultForm.NULL, "null")
            .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
            .defaultForm(DefaultForm.UNION, "new {0}({1})")
            // A discriminator default is the single-quoted wire value; an enum-typed one is turned
            // into the member of its own enum afterwards.
            .discriminatorDefaultIsLiteral(true)
            .defaultForm(DefaultForm.DISCRIMINATOR, "'{0}'")
            // A date is a plain string; a date-time is a Date parsed from RFC 3339 text with
            // milliseconds and a numeric offset.
            .defaultForm(DefaultForm.DATE, "'{0}'")
            // A string of a format the SDK types apart is not assignable from a bare string literal: a
            // branded string takes a cast, the rest are built from their text.
            .defaultForm(DefaultForm.URI, "'{0}' as URI")
            .defaultForm(DefaultForm.UUID, "'{0}' as UUID")
            .stringFormatDefault("email", "'{0}' as Email")
            .defaultForm(DefaultForm.DURATION, "Temporal.Duration.from('{0}')")
            .defaultForm(DefaultForm.TIME, "Temporal.PlainTime.from('{0}')")
            .defaultForm(DefaultForm.BYTES, "decodeBase64('{0}')")
            .defaultForm(DefaultForm.BINARY, "new TextEncoder().encode('{0}')")
            .literal(Literal.Kind.DATE_TIME, "new Date('{0}')")
            // A model default is built through its constructor from the fields it sets.
            .defaultForm(DefaultForm.MODEL, "new {0}({ {1} })")
            .defaultForm(DefaultForm.MODEL_EMPTY, "new {0}()")
            .defaultForm(DefaultForm.MODEL_FIELD, "{0}: {1}")
            .modelFieldSeparator(", ")
            .defaultForm(DefaultForm.LIST, "[{0}]")
            .defaultForm(DefaultForm.SET, "new Set([{0}])")
            .defaultForm(DefaultForm.MAP, "{ {0} }")
            .defaultForm(DefaultForm.MAP_ENTRY, "{0}: {1}")
            // No DECIMAL_ELEMENT: decimal.js has no literal of a bare number, so a decimal element
            // default would not compile (D225).
            // A class cannot declare a member named constructor (a SyntaxError), so such a field
            // takes a suffix. The Object.prototype methods take one too: a legacy property decorator
            // checks its target against Object, and a class with a non-function member named
            // toString or valueOf is not assignable to it, so every decorator on the class fails
            // with TS1240. The methods every model class declares (with, equals, __validate) clash
            // with a field of the same name (TS2300).
            .reservedMembers(new java.util.HashSet<>(java.util.Arrays.asList("constructor", "with", "equals",
                    "__validate", "toString", "toLocaleString", "valueOf", "hasOwnProperty", "isPrototypeOf",
                    "propertyIsEnumerable")))
            // Each subtype initialises the discriminator to its own value (`foodType: string = 'dry'`),
            // so the constructor does not also check it as a required field.
            .discriminator(true, true)
            // An array of an inline enum is typed Array<OwnerEnum>, the enum the model exports.
            .typesInlineEnumArrays(true)
            // An inline enum is named for its owner, its field and the suffix: PetStatusEnum.
            .inlineEnumTypeSuffix("Enum")
            // Words the model-import filter must not treat as model classes. Temporal.* types come
            // from `temporal-polyfill`, not from generated models.
            .primitives(new java.util.HashSet<>(java.util.Arrays.asList("number", "boolean", "string", "object",
                    "any", "unknown", "void", "undefined", "null", "Array", "Set", "Uint8Array", "UUID", "URI",
                    "Email", "Decimal", "bigint", "Temporal.PlainTime", "Temporal.Duration")))
            // A numeric enum member is cased like the others: Number1, NumberMinus2.
            // A oneOf with a variant that is no class (a primitive, an array, an enum) and no
            // discriminator is a type alias: there is nothing to test it for with instanceof.
            .aliasesUnionsOfValues(true)
            // An enum default names its member, also one written beside the $ref to the enum.
            .enumDefaultIsMember(true)
            .decidedDefaults(true)
            .refSiblingEnumDefaultIsMember(true)
            .casesNumericMembers(true)
            .emptyEnumMember("Empty")
            .importLine("{0}")
            // A name is imported as module#name; the model file groups the names of one module in one statement.
            .importFor(SensitiveValues.TYPE_NAME, "../secret-string.js#" + SensitiveValues.TYPE_NAME)
            .importFor("Expose", "class-transformer#Expose")
            .importFor("Type", "class-transformer#Type")
            .importFor("Transform", "class-transformer#Transform")
            .importFor("Temporal", "temporal-polyfill#Temporal")
            .importFor("UUID", "../brand.js#UUID")
            .importFor("URI", "../brand.js#URI")
            .importFor("Email", "../brand.js#Email")
            .importFor("Decimal", "../brand.js#Decimal")
            .importFor("checkItems", "../decode-path.js#checkItems")
            .importFor("checkValues", "../decode-path.js#checkValues")
            .importFor("invalidField", "../decode-path.js#invalidField")
            .importFor("missingField", "../decode-path.js#missingField")
            .importFor("readAt", "../decode-path.js#readAt")
            .importFor("readField", "../decode-path.js#readField")
            .importFor("ObjectSerializer", "../object-serializer.js#ObjectSerializer")
            .importFor("decodeBase64", "../object-serializer.js#decodeBase64")
            .importFor("decodeInt64Field", "../object-serializer.js#decodeInt64Field")
            .importFor("decodeIntegerField", "../object-serializer.js#decodeIntegerField")
            .importFor("decodePlainNumber", "../object-serializer.js#decodePlainNumber")
            .importFor("decodePlainNumberArray", "../object-serializer.js#decodePlainNumberArray")
            .importFor("decodeStringDecimal", "../object-serializer.js#decodeStringDecimal")
            .importFor("decodeWithSource", "../object-serializer.js#decodeWithSource")
            .importFor("isDateTime", "../object-serializer.js#isDateTime")
            .importFor("parsePlainTime", "../object-serializer.js#parsePlainTime")
            .importFor("durationFromProtoJson", "../object-serializer.js#durationFromProtoJson")
            .importFor("durationToProtoJson", "../object-serializer.js#durationToProtoJson")
            .importFor("encodeBase64", "../object-serializer.js#encodeBase64")
            .importFor("isIpv4Address", "../object-serializer.js#isIpv4Address")
            .importFor("isIpv6Address", "../object-serializer.js#isIpv6Address")
            .importFor("isTemporalValue", "../object-serializer.js#isTemporalValue")
            .importFor("checkTuple", "../object-serializer.js#checkTuple")
            .importFor("plainDate", "../object-serializer.js#plainDate")
            .importFor("reattachAdditionalProperties", "../object-serializer.js#reattachAdditionalProperties")
            .generatedImportLine("import { {name} } from './{file}.js';")
            .builtinTypes(java.util.List.of("string", "number", "bigint", "boolean", "Date", "Array", "Set", "unknown", "null", "Uint8Array", "key", "object", "Record", "Map", "ReadonlySet", "ReadonlyArray", "never", "any", "undefined", "Readonly"))
            .layout("src/models", "{Name}.ts")
            .apiLayout("src/api")
            .capabilities(Equality.EQUALS_METHOD, Hashing.NONE)
            .forms(ObjectForm.CLASS, EnumForm.UNION_OF_LITERALS, UnionForm.UNION_TYPE)
            .flattensComposition()
            .build();

    private NodeModelDescriptor() {
    }

    /** How TypeScript decodes one value of each shape. */
    static ShapeCodec shapeCodec() {
        final String leaf = "(x: unknown) => ObjectSerializer.deserializeLeaf<";
        final String orNull = "%{nullable?, true})";
        return ShapeCodec.declare()
                .rule("decode", "secret", "(x: unknown) => ObjectSerializer.deserializeSecret(x%{nullable?, true})")
                .rule("decode", "list", "(x: unknown) => ObjectSerializer.deserializeArray(x, %{item:decode})")
                .rule("decode", "map", "(x: unknown) => ObjectSerializer.deserializeMap(x, %{item:decode})")
                .rule("decode", "decimal", "(x: unknown) => ObjectSerializer.deserializeDecimal(x, %{decimalString?true}%{!decimalString?false}" + orNull)
                .rule("decode", "enumeration", "(x: unknown) => ObjectSerializer.deserializeEnum<%{type}>(x, %{type} as unknown as Record<string, unknown>)")
                .rule("decode", "bytes", leaf + "Uint8Array>(x, 'byte'" + orNull)
                .rule("decode", "dateTime", leaf + "Date | null>(x, 'date')")
                .rule("decode", "date", leaf + "string | null>(x, 'plainDate')")
                .rule("decode", "int32", leaf + "number>(x, 'int32'" + orNull)
                .rule("decode", "int64", leaf + "bigint>(x, 'bigint'" + orNull)
                .rule("decode", "unformattedInteger", leaf + "number>(x, 'int64'" + orNull)
                .rule("decode", "bool", leaf + "boolean>(x, 'boolean'" + orNull)
                .rule("decode", "floating", leaf + "number>(x, 'double'" + orNull)
                .rule("decode", "text", leaf + "string>(x, 'string'" + orNull)
                .rule("decode", "asIs", "(x: unknown) => x as %{type}")
                .rule("decode", "object", "%{ref}")
                .rule("decode", "union", "%{ref}")
                .rule("decode", "", "");
    }
}
