package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Container;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.EnumForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ObjectForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ParentForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.UnionForm;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.github.mridang.codegen.generators.model.TypeNode.Wire;
import java.util.Set;

/**
 * How C# models look, as data for the shared model generator: the type text of every scalar and
 * openapi-generator type key, the container syntax, the names, the default literals and the
 * capabilities. It holds no code path; {@code BetterCSharpCodegen} hands it to the shared layer.
 */
public final class CSharpModelDescriptor {

    /** The C# keywords; a PascalCase field name is never one, so fields keep their name. */
    private static final String RESERVED_WORDS = "/reserved-words/csharp.txt";

    /** The C# model descriptor. */
    public static final ModelDescriptor DESCRIPTOR = ModelDescriptor.builder("csharp")
            .docComment("/// ", io.github.mridang.codegen.generators.model.DocText.Escape.XML)
            .statusClassName("NotImplemented", "NotImplementedStatusException")
            // IClient declares one property per API group, and CA1716 rejects an interface member named by
            // a Visual Basic keyword (Me, Error, Module): such a group takes the Api suffix of its type.
            .clientPropertySuffixedWords(AbstractBetterCodegen.loadReservedWords("/reserved-words/csharp-ca1716.txt"))
            .operationCasing(NamingConvention.PASCAL_CASE)
            .parameterCasing(NamingConvention.CAMEL_CASE)
            .injectedArguments("Param", "options", "server", "cancellationToken", "requestContentType",
                    "timeout", "headers", "maxRetries", "shouldRetry", "path", "url", "serverUrl", "schemeAuthenticators",
                    "queryParams", "headerParams", "formBody", "effectiveRequestContentType", "deepObj",
                    "cookieName", "cookieValue", "cookieParts", "cookiePairs", "entry", "task", "stream",
                    "streamOptions", "chosenConcrete", "chosenEssence", "chosenSlash", "inDeclaredRange",
                    "config", "info")
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
            .reserved(AbstractBetterCodegen.loadReservedWords(RESERVED_WORDS))
            .escape(ModelDescriptor.EscapeRule.PREFIX, "_")
            .unescaped(CasingKind.FIELD)
            .forbidsMemberNamedLikeType()
            // An inherited property named Object is no clash: the model has no member of that name.
            .composedNamesDoNotClaimFields()
            // System.Object's members, Clone (CS8859 on a record), HashCode (CA1721) and System, which
            // would hide the namespace the generated models name (CS0120).
            .reservedMembers(Set.of("ToString", "Equals", "GetHashCode", "GetType", "MemberwiseClone",
                    "Finalize", "Clone", "HashCode", "System"))
            // A variant derives from its discriminated union and may not hide its Match (CS0108).
            .unionMembers(Set.of("Match"))
            .emptyEnumMember("Empty")
            .casesNumericMembers(true)
            // The built-ins the SDK's templates name that a model of the same name shadows (#300).
            .qualifiedBuiltin("Task", "global::System.Threading.Tasks.Task")
            .qualifiedBuiltin("Stream", "global::System.IO.Stream")
            .qualifiedBuiltin("Uri", "global::System.Uri")
            .qualifiedBuiltin("File", "global::System.IO.File")
            .qualifiedBuiltin("Type", "global::System.Type")
            .qualifiedBuiltin("Thread", "global::System.Threading.Thread")
            .qualifiedBuiltin("Environment", "global::System.Environment")
            // A model named like a built-in is referenced through its namespace (CS0104).
            .qualifiedReference("global::{package}.{modelPackage}.{0}")
            .scalar(ScalarKind.STRING, "string")
            .scalar(ScalarKind.BOOL, "bool")
            .scalar(ScalarKind.INT32, "int")
            .scalar(ScalarKind.INT64, "long")
            .scalar(ScalarKind.FLOAT32, "float")
            .scalar(ScalarKind.FLOAT64, "double")
            .scalar(ScalarKind.DECIMAL, "decimal")
            .scalar(ScalarKind.DATE, "DateOnly")
            .scalar(ScalarKind.DATE_TIME, "DateTimeOffset")
            // A string literal is not a value of these types, so a default of one is left out.
            .scalar(ScalarKind.UUID, "Guid")
            .scalar(ScalarKind.URI, "Uri")
            // A password is held as the SDK's secret type, which prints a placeholder (D288).
            .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
            .scalar(ScalarKind.BYTES, "byte[]")
            .scalar(ScalarKind.ANY, "object")
            .scalar(ScalarKind.NULL, "object")
            .scalar(ScalarKind.TIME, "TimeOnly")
            .scalar(ScalarKind.DURATION, "TimeSpan")
            .scalar(ScalarKind.BINARY, "System.IO.Stream")
            .scalar(ScalarKind.IPV4, "System.Net.IPAddress")
            .scalar(ScalarKind.IPV6, "System.Net.IPAddress")
            // A container, a byte array and the any type are compared with ObjectSerializer.StructuralEquals.
            .containersCompareByContent(true)
            .contentEquality(ScalarKind.BYTES, ModelDescriptor.ContentEquality.COLLECTION)
            .contentEquality(ScalarKind.ANY, ModelDescriptor.ContentEquality.COLLECTION)
            .freeFormObject("object")
            // A variant is matched by its runtime type, so a free-form object variant is the dictionary.
            .freeFormVariantsAreMaps(true)
            // A prefixItems schema is a ValueTuple: (A, B), and ValueTuple<A> for one item, because
            // (A) is not a tuple in C#.
            .tuple("({0})", "ValueTuple<{0}>")
            .tuplesHaveNoModelFile(true)
            .unionOwnsVariants(true)
            // An anyOf is a record that holds its matches, so its variants do not extend it: they would have
            // no base constructor to call (CS1729).
            .inclusiveUnionsStandAlone(true)
            .sampleLiteral(ScalarKind.DECIMAL, "1.5m")
            .sampleLiteral(ScalarKind.FLOAT64, "1.5d")
            .sampleLiteral(ScalarKind.INT32, "7")
            .sampleLiteral(ScalarKind.INT64, "7L")
            .sampleLiteral(ScalarKind.BOOL, "true")
            .sampleLiteral(ScalarKind.STRING, "\"sample\"")
            .sampleDefault("default({0})")
            // A required, non-null reference-typed field is checked for an explicit null at decode
            // (System.Text.Json fills a non-nullable reference with null without complaint).
            // A union variant is named after its printed type: String, Long, ListString.
            .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "", false)
            .fieldNameSanitizer("^[^A-Za-z0-9_]+", "")
            // object? : the any type holds null whether or not the field is required.
            .anyIsNullable(true)
            .guardsRequiredReferences(true)
            // [Obsolete] on a required member is error CS9042, so such a field keeps its deprecation in
            // the doc remark only.
            .obsoleteSkipsRequired(true)
            // ToString prints a format: password field as stars, never its value.
            .redactsSecrets(true)
            .fieldAnnotation(ScalarKind.IPV4, Wire.JSON_STRING, "[JsonConverter(typeof(Ipv4AddressConverter))]")
            .fieldAnnotation(ScalarKind.IPV6, Wire.JSON_STRING, "[JsonConverter(typeof(Ipv6AddressConverter))]")
            .fieldAnnotation(ScalarKind.DECIMAL, Wire.JSON_STRING, "[JsonConverter(typeof(DecimalStringConverter))]")
            // An inline enum is nested in its owner, named after its field.
            .inlineEnumName("{0}Enum")
            .extraType("integer", "int")
            .extraType("long", "long")
            .extraType("float", "float")
            .extraType("double", "double")
            .extraType("number", "decimal")
            .extraType("decimal", "decimal")
            .extraType("boolean", "bool")
            .extraType("string", "string")
            .extraType("byte", "byte[]")
            .extraType("binary", "System.IO.Stream")
            .extraType("ByteArray", "byte[]")
            .extraType("date", "DateOnly")
            .extraType("DateTime", "DateTimeOffset")
            .extraType("date-time", "DateTimeOffset")
            // format: time is TimeOnly; format: duration is TimeSpan, written on the wire in the
            // protobuf Duration form ("3600s") by ProtobufDurationConverter.
            .extraType("time", "TimeOnly")
            .extraType("duration", "TimeSpan")
            .extraType("UUID", "Guid")
            .extraType("URI", "Uri")
            .extraType("ipv4", "System.Net.IPAddress")
            .extraType("ipv6", "System.Net.IPAddress")
            .extraType("object", "object")
            .extraType("AnyType", "object")
            .extraType("File", "System.IO.Stream")
            .extraType("file", "System.IO.Stream")
            .primitives(Set.of("int", "long", "float", "double", "decimal", "bool", "string", "byte[]",
                    "void", "object", "DateOnly", "DateTimeOffset", "Guid", "TimeOnly", "TimeSpan",
                    "BodySource"))
            .container(Container.LIST, "List", "List")
            .container(Container.SET, "HashSet", "HashSet")
            .container(Container.MAP, "Dictionary", "Dictionary")
            .list("List<{0}>")
            .set("HashSet<{0}>")
            .map("Dictionary<string, {0}>")
            .generatorContainers("%1$s<%2$s>", "%1$s<%2$s, %3$s>", "string", "object")
            .numericTypes(Set.of("int", "uint", "long", "ulong", "short", "ushort", "byte", "sbyte",
                    "float", "double", "decimal"))
            .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
            .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL, new FieldCell("{0}?", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("{0}?", "", IfIndirect.SKIP))
            // The type argument is nullable, so the held value reads as null when there is none, and the default of the
            // struct is the absent state (D460).
            .threeStateFieldCell(new FieldCell(ModelDescriptor.THREE_STATE_TYPE + "<{0}?>", "", IfIndirect.SKIP),
                    "{0}.Value")
            .literal(Literal.Kind.STRING, "\"{0}\"")
            .literal(Literal.Kind.BOOL, "{0}")
            .literal(Literal.Kind.INT32, "{0}")
            // A long literal carries its suffix, so a union default boxes it as a long.
            .literal(Literal.Kind.INT64, "{0}L")
            // The literal has the field's exact type: a double does not convert to float (CS0664).
            .literal(Literal.Kind.FLOAT32, "{0}f")
            .literal(Literal.Kind.FLOAT64, "{0}")
            .literal(Literal.Kind.DECIMAL, "{0}m")
            // A stream or file object is no value a JSON payload can carry, so it takes no default.
            .defaultlessKinds(ScalarKind.BINARY)
            .defaultForm(DefaultForm.UUID, "global::System.Guid.Parse(\"{0}\")")
            .defaultForm(DefaultForm.TIME, "global::System.TimeOnly.Parse(\"{0}\", global::System.Globalization.CultureInfo.InvariantCulture)")
            .defaultForm(DefaultForm.DURATION, "global::System.TimeSpan.FromTicks({4}L / 100)")
            .defaultForm(DefaultForm.BYTES, "global::System.Convert.FromBase64String(\"{3}\")")
            .defaultForm(DefaultForm.IPV4, "global::System.Net.IPAddress.Parse(\"{0}\")")
            .defaultForm(DefaultForm.IPV6, "global::System.Net.IPAddress.Parse(\"{0}\")")
            .defaultForm(DefaultForm.NULL, "null")
            .defaultForm(DefaultForm.DATE, "global::System.DateOnly.Parse(\"{0}\","
                    + " global::System.Globalization.CultureInfo.InvariantCulture)")
            .defaultForm(DefaultForm.DATE_TIME, "global::System.DateTimeOffset.Parse(\"{0}\","
                    + " global::System.Globalization.CultureInfo.InvariantCulture)")
            .defaultForm(DefaultForm.ENUM_MEMBER, "global::{package}.Models.{0}.{1}")
            .defaultForm(DefaultForm.MODEL, "new global::{package}.Models.{0} { {1} }")
            .defaultForm(DefaultForm.MODEL_FIELD, "{0} = {1}")
            .defaultForm(DefaultForm.LIST, "[{0}]")
            .defaultForm(DefaultForm.SET, "[{0}]")
            .defaultForm(DefaultForm.MAP, "new() { {0} }")
            .defaultForm(DefaultForm.MAP_ENTRY, "[{0}] = {1}")
            // A uri property is a System.Uri, so its default is one, not a string (CS0029).
            .defaultForm(DefaultForm.URI, "new global::System.Uri(\"{0}\")")
            // An enum-typed discriminator defaults to its member, not the mapping string (CS0029). A
            // referenced enum is named through its namespace (ENUM_MEMBER); an inline one is nested, so bare.
            .defaultForm(DefaultForm.DISCRIMINATOR_MEMBER, "{0}.{1}")
            // A union is built from a branch of a C# keyword type, boxed as object.
            .defaultForm(DefaultForm.UNION, "new {0}((object){1})")
            .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.BOOL, ScalarKind.INT32, ScalarKind.INT64,
                    ScalarKind.FLOAT32, ScalarKind.FLOAT64, ScalarKind.DECIMAL))
            .stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS)
            // The enum templates write the quotes of a wire value; a converter case prints it whole.
            .enumValuesQuotedByTemplate(true)
            .defaultSeparator(", ")
            .modelFieldSeparator(", ")
            .discriminator(true, true)
            .enumDefaultIsMember(true)
            .nestsInlineEnums(true)
            .followsReferencedDefaults(true)
            .parentForm(ParentForm.EXTENDS)
            .packageDefault("OpenApi")
            .builtinTypes(java.util.List.of("string", "bool", "int", "long", "float", "double", "decimal", "object", "byte", "DateOnly", "DateTimeOffset", "Guid", "Uri", "TimeOnly", "TimeSpan", SensitiveValues.TYPE_NAME, "List", "HashSet", "Dictionary", "System"))
            .layout("{sourceFolder}/{packagePath}/{modelPackage}", "{Name}.cs")
            .apiLayout("{sourceFolder}/{packagePath}/{apiPackage}")
            .capabilities(Equality.EQUALS_METHOD, Hashing.HASH_METHOD)
            .forms(ObjectForm.CLASS, EnumForm.NATIVE_ENUM, UnionForm.SEALED_INTERFACE)
            .build();

    private CSharpModelDescriptor() {
    }
}
