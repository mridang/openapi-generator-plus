package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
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
import io.github.mridang.codegen.generators.model.Shape;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;

/**
 * How Node's (TypeScript) models look: the data the shared model code reads for this language. It
 * holds no logic; every value is a string, a set or an enum constant.
 */
public final class NodeModelDescriptor {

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
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.IDENTITY)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FILE, NamingConvention.KEBAB_CASE)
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
            .stringFormatDefault("uuid", "'{0}' as UUID")
            .stringFormatDefault("email", "'{0}' as Email")
            .stringFormatDefault("decimal", "new Decimal('{0}')")
            .stringFormatDefault("duration", "Temporal.Duration.from('{0}')")
            .stringFormatDefault("time", "Temporal.PlainTime.from('{0}')")
            .stringFormatDefault("byte", "decodeBase64('{0}')")
            .stringFormatDefault("binary", "new TextEncoder().encode('{0}')")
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
            .inlineEnumDefaults(true)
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
            // The brand types of the SDK are declared once in brand.ts and imported by each model that prints one.
            // The planner groups the names of one module into one import line, read from each library line.
            .importGroupLine("import { {names} } from \"{module}\";")
            .importGroupPattern("^import \\{ (?<name>\\w+) \\} from \"(?<module>[^\"]+)\";$")
            .generatedImportLine("import { {name} } from \"./{file}.js\";")
            .importFor("Decimal", "import { Decimal } from \"../brand.js\";")
            .importFor("Email", "import { Email } from \"../brand.js\";")
            .importFor("UUID", "import { UUID } from \"../brand.js\";")
            .importFor("URI", "import { URI } from \"../brand.js\";")
            .importFor("Expose", "import { Expose } from \"class-transformer\";")
            .importFor("Transform", "import { Transform } from \"class-transformer\";")
            .importFor("Type", "import { Type } from \"class-transformer\";")
            .importFor("Temporal", "import { Temporal } from \"temporal-polyfill\";")
            .importFor("ObjectSerializer", "import { ObjectSerializer } from \"../object-serializer.js\";")
            .importFor("decodeBase64", "import { decodeBase64 } from \"../object-serializer.js\";")
            .importFor("encodeBase64", "import { encodeBase64 } from \"../object-serializer.js\";")
            .importFor("decodeInt64Field", "import { decodeInt64Field } from \"../object-serializer.js\";")
            .importFor("decodePlainNumber", "import { decodePlainNumber } from \"../object-serializer.js\";")
            .importFor("decodePlainNumberArray", "import { decodePlainNumberArray } from \"../object-serializer.js\";")
            .importFor("decodeStringDecimal", "import { decodeStringDecimal } from \"../object-serializer.js\";")
            .importFor("decodeWithSource", "import { decodeWithSource } from \"../object-serializer.js\";")
            .importFor("durationFromProtoJson", "import { durationFromProtoJson } from \"../object-serializer.js\";")
            .importFor("durationToProtoJson", "import { durationToProtoJson } from \"../object-serializer.js\";")
            .importFor("isTemporalValue", "import { isTemporalValue } from \"../object-serializer.js\";")
            .importFor("isIpv4Address", "import { isIpv4Address } from \"../object-serializer.js\";")
            .importFor("isIpv6Address", "import { isIpv6Address } from \"../object-serializer.js\";")
            .importFor("plainDate", "import { plainDate } from \"../object-serializer.js\";")
            .importFor("reattachAdditionalProperties", "import { reattachAdditionalProperties } from \"../object-serializer.js\";")
            .fieldIdentifiers(NodeModelDescriptor::fieldIdentifiers)
            .modelIdentifiers(NodeModelDescriptor::modelIdentifiers)
            // A discriminated parent names its variants by string (the mapping), so it does not import them: a variant
            // imports its parent, and the two would import each other.
            .variantsImported(false)
            .builtinTypes(java.util.List.of("string", "number", "bigint", "boolean", "Date", "Array", "Set", "unknown", "null", "Uint8Array", "key", "object"))
            .layout("src/models", "{Name}.ts")
            .capabilities(Equality.EQUALS_METHOD, Hashing.NONE)
            .forms(ObjectForm.CLASS, EnumForm.UNION_OF_LITERALS, UnionForm.UNION_TYPE)
            .flattensComposition()
            .build();

    /**
     * The library identifiers one field's decorators and helpers name. The model template prints a decorator per
     * shape flag, so the flags are read here in the same order and the imports follow them.
     */
    static java.util.List<String> fieldIdentifiers(Shape shape) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        out.add("Expose");
        topLevel(shape, out);
        if (shape.list() || shape.map()) {
            Shape item = shape.list() ? shape.item() : shape.element();
            if (item == null) {
                return new java.util.ArrayList<>(out);
            }
            if (shape.list() && item.decimalNumber()) {
                out.add("decodePlainNumberArray");
                out.add("Transform");
            }
            itemLevel(item, out);
        }
        return new java.util.ArrayList<>(out);
    }

    /**
     * The library identifiers a model's own code names beyond its fields: a map of its extra values is decoded by
     * {@code ObjectSerializer}.
     */
    static java.util.List<String> modelIdentifiers(DecidedModel model) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (model.additionalShape() != null) {
            out.add("ObjectSerializer");
        }
        return out;
    }

    private static void topLevel(Shape s, java.util.Set<String> out) {
        if (s.decimalNumber()) {
            add(out, "decodePlainNumber");
        }
        if (s.decimalString()) {
            add(out, "decodeStringDecimal");
        }
        if (s.int64()) {
            add(out, "decodeInt64Field");
        } else if (s.holdsInt64()) {
            add(out, "decodeWithSource", "ObjectSerializer");
        }
        if (s.time()) {
            add(out, "Temporal");
        }
        if (s.duration()) {
            add(out, "durationFromProtoJson", "durationToProtoJson", "isTemporalValue", "Temporal");
        }
        if (s.bytes()) {
            add(out, "decodeBase64", "encodeBase64");
        }
        if (s.dateTime()) {
            add(out, "Type");
        }
        if (s.object()) {
            // A nested model that declares additionalProperties keeps its free-form wire keys through reattach.
            add(out, "Type", "reattachAdditionalProperties");
        }
        if (s.union()) {
            add(out, "ObjectSerializer");
        }
        if (s.ipv4()) {
            out.add("isIpv4Address");
        }
        if (s.ipv6()) {
            out.add("isIpv6Address");
        }
        if (s.date()) {
            out.add("plainDate");
        }
    }

    private static void itemLevel(Shape item, java.util.Set<String> out) {
        if (item.bytes()) {
            add(out, "decodeBase64", "encodeBase64");
        }
        if (item.dateTime()) {
            add(out, "Type");
        }
        if (item.object()) {
            add(out, "Type", "reattachAdditionalProperties");
        }
        if (item.union()) {
            add(out, "ObjectSerializer");
        }
    }

    /** Adds the identifiers of a decorator, which the template prints with a transform beside it. */
    private static void add(java.util.Set<String> out, String... identifiers) {
        java.util.Collections.addAll(out, identifiers);
        out.add("Transform");
    }

    private NodeModelDescriptor() {
    }
}
