package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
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
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
            .reserved(AbstractBetterCodegen.loadReservedWords(RESERVED_WORDS))
            .escape(ModelDescriptor.EscapeRule.PREFIX, "_")
            .keepsReservedFieldNames()
            .forbidsMemberNamedLikeType()
            // System.Object's members (CS0108), Clone (CS8859 on a record) and HashCode (CA1721).
            .reservedMembers(Set.of("ToString", "Equals", "GetHashCode", "GetType", "MemberwiseClone",
                    "Finalize", "Clone", "HashCode"))
            .emptyEnumMember("Empty")
            .casesNumericMembers()
            // The built-ins the SDK's templates name that a model of the same name shadows (#300).
            .shadowedBuiltin("Task", "global::System.Threading.Tasks.Task")
            .shadowedBuiltin("Stream", "global::System.IO.Stream")
            .shadowedBuiltin("Uri", "global::System.Uri")
            .shadowedBuiltin("File", "global::System.IO.File")
            .shadowedBuiltin("Type", "global::System.Type")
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
            .scalar(ScalarKind.UUID, "Guid")
            .scalar(ScalarKind.URI, "Uri")
            .scalar(ScalarKind.BYTES, "byte[]")
            .scalar(ScalarKind.ANY, "object")
            .scalar(ScalarKind.NULL, "object")
            .generatorType("integer", "int")
            .generatorType("long", "long")
            .generatorType("float", "float")
            .generatorType("double", "double")
            .generatorType("number", "decimal")
            .generatorType("decimal", "decimal")
            .generatorType("boolean", "bool")
            .generatorType("string", "string")
            .generatorType("byte", "byte[]")
            .generatorType("binary", "System.IO.Stream")
            .generatorType("ByteArray", "byte[]")
            .generatorType("date", "DateOnly")
            .generatorType("DateTime", "DateTimeOffset")
            .generatorType("date-time", "DateTimeOffset")
            // format: time is TimeOnly; format: duration is TimeSpan, written on the wire in the
            // protobuf Duration form ("3600s") by ProtobufDurationConverter.
            .generatorType("time", "TimeOnly")
            .generatorType("duration", "TimeSpan")
            .generatorType("UUID", "Guid")
            .generatorType("URI", "Uri")
            .generatorType("ipv4", "System.Net.IPAddress")
            .generatorType("ipv6", "System.Net.IPAddress")
            .generatorType("object", "object")
            .generatorType("AnyType", "object")
            .generatorType("array", "List")
            .generatorType("set", "HashSet")
            .generatorType("map", "Dictionary")
            .generatorType("File", "System.IO.Stream")
            .generatorType("file", "System.IO.Stream")
            .primitives(Set.of("int", "long", "float", "double", "decimal", "bool", "string", "byte[]",
                    "void", "object", "DateOnly", "DateTimeOffset", "Guid", "TimeOnly", "TimeSpan",
                    "BodySource"))
            .instantiation("array", "List")
            .instantiation("set", "HashSet")
            .instantiation("map", "Dictionary")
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
            .literal(Literal.Kind.STRING, "\"{0}\"")
            .literal(Literal.Kind.BOOL, "{0}")
            .literal(Literal.Kind.INT32, "{0}")
            .literal(Literal.Kind.INT64, "{0}")
            .literal(Literal.Kind.FLOAT64, "{0}")
            .literal(Literal.Kind.DECIMAL, "{0}m")
            .defaultPattern(DefaultForm.DATE, "global::System.DateOnly.Parse(\"{0}\","
                    + " global::System.Globalization.CultureInfo.InvariantCulture)")
            .defaultPattern(DefaultForm.DATE_TIME, "global::System.DateTimeOffset.Parse(\"{0}\","
                    + " global::System.Globalization.CultureInfo.InvariantCulture)")
            .defaultPattern(DefaultForm.ENUM_MEMBER, "global::{package}.Models.{0}.{1}")
            .defaultPattern(DefaultForm.MODEL, "new global::{package}.Models.{0} { {1} }")
            .defaultPattern(DefaultForm.MODEL_FIELD, "{0} = {1}")
            .defaultPattern(DefaultForm.ARRAY, "[{0}]")
            .defaultPattern(DefaultForm.MAP, "new() { {0} }")
            .defaultPattern(DefaultForm.MAP_ENTRY, "[{0}] = {1}")
            // A uri property is a System.Uri, so its default is one, not a string (CS0029).
            .defaultPattern(DefaultForm.URI, "new global::System.Uri(\"{0}\")")
            // The literal has the field's exact type: a double does not convert to float (CS0664).
            .defaultPattern(DefaultForm.FLOAT32, "{0}f")
            // An enum-typed discriminator defaults to its member, not the mapping string (CS0029).
            .defaultPattern(DefaultForm.DISCRIMINATOR_MEMBER, "{0}.{1}")
            .defaultSeparator(", ")
            .inlineEnumDefaults()
            .discriminatorDefaults(true)
            .keepsEnumMemberDefaults()
            .nestsInlineEnums()
            .parent(ParentForm.EXTENDS)
            .packageDefault("OpenApi")
            .layout("{sourceFolder}/{packagePath}/{modelPackage}", "{Name}.cs")
            .capabilities(Equality.EQUALS_METHOD, Hashing.HASH_METHOD)
            .forms(ObjectForm.CLASS, EnumForm.NATIVE_ENUM, UnionForm.SEALED_INTERFACE)
            .build();

    private CSharpModelDescriptor() {
    }
}
