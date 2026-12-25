package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ModelFormatRule;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import java.util.List;
import java.util.Set;

/**
 * How Python models look, as data: the shared model generator reads every model decision of the
 * Python generator from {@link #DESCRIPTOR}. Nothing here is code; each value is the text or the
 * name the generated pydantic module prints.
 */
public final class PythonModelDescriptor {

    /** The package-private types module every {@code <pkg>._types} alias is imported from. */
    private static final String TYPES_MODULE = "from {base}._types import ";

    /**
     * The Python descriptor.
     *
     * <p>Names: fields and files are snake_case, enum members UPPER_SNAKE_CASE. A reserved word takes
     * a <em>trailing</em> underscore (PEP 8: {@code class_}); a leading one would make the attribute
     * private to pydantic v2, which refuses to register it. The reserved words are the Python 3
     * keywords ({@code keyword.kwlist}) in {@code reserved-words/python.txt}; they are lowercased, and
     * the lookup lowercases its candidate, so {@code True}, {@code False} and {@code None} are escaped.
     *
     * <p>Types: the pydantic 2 strict primitives, so no lax JSON coercion. An integer is the {@code
     * Int32} or {@code Int64} alias, a strict int bounded to its width. {@code format: float} and
     * {@code double} are {@code LaxFloat}, a StrictFloat that also accepts an integral JSON number. A
     * bare {@code type: number} is {@code JsonNumber}, a Decimal that is written unquoted. {@code
     * format: date-time} is {@code AwareDatetime}, which rejects naive date-times. {@code format:
     * duration} is the {@code ProtobufDuration} alias that writes {@code 3600s}. {@code format: uri}
     * is {@code UrlStr}, a {@code str} checked as an absolute URI and kept verbatim (pydantic's
     * HttpUrl normalises it, so a round trip would not be byte-identical). The address formats are
     * the {@code <pkg>._types} aliases over {@code ipaddress}.
     */
    public static final ModelDescriptor DESCRIPTOR = ModelDescriptor.builder("python")
            .docComment("# ", io.github.mridang.codegen.generators.model.DocText.Escape.DOCSTRING)
            .docSingleLineEscape(io.github.mridang.codegen.generators.model.DocText.Escape.DOCSTRING)
            .operationCasing(NamingConvention.SNAKE_CASE)
            .reservedOperationNames(Set.of("object", "str", "int", "float", "bool", "bytes"))
            .injectedArguments("_param", "self", "options", "server", "request_content_type", "timeout",
                    "headers", "max_retries", "raw_query", "raw_body", "omit_headers", "request_url",
                    "should_retry")
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
            .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
            .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/python.txt"))
            .escape(ModelDescriptor.EscapeRule.SUFFIX, "_")
            .digitPrefix("n")
            // A leading underscore makes a pydantic v2 attribute private, and it refuses to register one:
            // _id is the field id, read from the alias _id.
            .fieldsDropLeadingUnderscore()
            // The pydantic BaseModel members a model inherits (its deprecated v1-style classmethods and
            // methods), plus object, which the class body uses as a type: a field named schema or json
            // shadows the inherited method, and mypy reports an incompatible assignment.
            .inheritedMembers(Set.of(
                    "construct", "copy", "dict", "from_orm", "json", "object", "parse_file", "parse_obj",
                    "parse_raw", "schema", "schema_json", "update_forward_refs", "validate",
                    "model_computed_fields", "model_config", "model_construct", "model_copy", "model_dump",
                    "model_dump_json", "model_extra", "model_fields", "model_fields_set", "model_json_schema",
                    "model_post_init", "model_rebuild", "model_validate", "model_validate_json"))
            // A field named like one of these binds the name in the class scope, so the annotation
            // after it (Optional[int]) fails to type-check; such a field takes a numeric suffix.
            .reservedMembers(Set.of(
                    "int", "float", "str", "bool", "bytes", "list", "dict", "date", "datetime",
                    "Decimal", "UUID", "Any", "Optional", "List", "Dict", "Union", "Set"))
            // The typing names the modules import, and the stdlib Decimal: a model of one of these
            // names would be defined beside that import (set.py: class Set next to from typing import
            // Set), so it takes the Model suffix like the other SDK-owned names.
            .ownTypeNames(Set.of("List", "Dict", "Set", "Optional", "Any", "Union", "Decimal",
                    "Annotated", "Callable", "ClassVar", "Tuple", "BaseModel", "ConfigDict", "Field",
                    "SerializationInfo", "StrictBool", "StrictFloat", "StrictStr", "TypeAdapter", "Int32", "Int64",
                    "CanonicalUuid",
                    "ValidationError", "ValidationInfo"))
            .extraType("integer", "Int32")
            .extraType("long", "Int64")
            .extraType("float", "LaxFloat")
            .extraType("double", "LaxFloat")
            .extraType("number", "JsonNumber")
            .extraType("boolean", "StrictBool")
            .extraType("string", "StrictStr")
            .extraType("byte", "bytes")
            .extraType("binary", "bytes")
            .extraType("ByteArray", "bytes")
            .extraType("date", "date")
            .extraType("DateTime", "AwareDatetime")
            .extraType("time", "datetime.time")
            .extraType("duration", "ProtobufDuration")
            .extraType("UUID", "uuid.UUID")
            .extraType("URI", "UrlStr")
            .extraType("object", "object")
            .extraType("AnyType", "object")
            .extraType("array", "List")
            .extraType("set", "Set")
            .extraType("map", "Dict")
            .extraType("file", "bytes")
            .extraType("File", "bytes")
            .extraType("decimal", "Decimal")
            .extraType("ipv4", "Ipv4Address")
            .extraType("ipv6", "Ipv6Address")
            // The language's own type names, never a generated model, so no model import is written
            // for them. The <pkg>._types and <pkg>._duration aliases are here too; their imports come
            // from importFor.
            .primitives(Set.of(
                    "int", "float", "bool", "str", "bytes", "object",
                    "date", "datetime", "datetime.time", "datetime.timedelta",
                    "ProtobufDuration", "LaxFloat", "UrlStr", "JsonNumber",
                    "Ipv4Address", "Ipv6Address", "DecimalStr", "OffsetDateTime", "CalendarDate", "TimeOfDay",
                    "SecretString", "uuid.UUID", "List", "Dict", "Set", "Tuple", "Optional",
                    "HttpUrl", "SecretStr", "AwareDatetime", "Base64Bytes",
                    "Int32", "Int64", "CanonicalUuid", "StrictStr", "StrictBool", "StrictFloat", "Decimal"))
            .numericTypes(Set.of("int", "float", "Int32", "Int64", "StrictFloat", "LaxFloat", "Decimal", "JsonNumber"))
            .scalar(ScalarKind.STRING, "StrictStr")
            .scalar(ScalarKind.BOOL, "StrictBool")
            // An invented integer format is not bounded like int32: Int32 would reject a valid uint32.
            .inventedIntegerFormatIsInt64(true)
            .scalar(ScalarKind.INT32, "Int32")
            .scalar(ScalarKind.INT64, "Int64")
            .scalar(ScalarKind.NUMBER, "JsonNumber")
            .scalar(ScalarKind.TIME, "TimeOfDay")
            // A string literal is not a value of these types, so a default of one is left out.
            .scalar(ScalarKind.DURATION, "ProtobufDuration")
            .scalar(ScalarKind.FLOAT32, "LaxFloat")
            .scalar(ScalarKind.FLOAT64, "LaxFloat")
            .scalar(ScalarKind.DECIMAL, "DecimalStr")
            .scalar(ScalarKind.DATE, "CalendarDate")
            .scalar(ScalarKind.DATE_TIME, "OffsetDateTime")
            .scalar(ScalarKind.UUID, "CanonicalUuid")
            .scalar(ScalarKind.URI, "UrlStr")
            .scalar(ScalarKind.BYTES, "Base64Bytes")
            .scalar(ScalarKind.BINARY, "bytes")
            .scalar(ScalarKind.IPV4, "Ipv4Address")
            .scalar(ScalarKind.IPV6, "Ipv6Address")
            .scalar(ScalarKind.PASSWORD, SensitiveValues.TYPE_NAME)
            .scalar(ScalarKind.ANY, "object")
            .scalar(ScalarKind.NULL, "None")
            // A model field of these formats is a kind of its own, so its type is the model-only
            // alias; an operation parameter keeps the text of its type key (extraType above).
            .modelFormatScalar("string", "binary", ScalarKind.BINARY)
            .modelFormatScalar("string", "password", ScalarKind.PASSWORD)
            .modelFormatScalar("string", "ipv4", ScalarKind.IPV4)
            .modelFormatScalar("string", "ipv6", ScalarKind.IPV6)
            // A bare number written as an exact decimal is still a JSON number on the wire.
            .formatScalar("number", "decimal", ScalarKind.NUMBER)
            // The runtime resolves a union variant by the name of its type, and knows the operation
            // spelling of a model-only type: a variant is written as an operation parameter is.
            .variantScalar(ScalarKind.BYTES, "bytes")
            .variantScalar(ScalarKind.DATE_TIME, "AwareDatetime")
            .variantScalar(ScalarKind.TIME, "datetime.time")
            .variantScalar(ScalarKind.UUID, "uuid.UUID")
            .variantScalar(ScalarKind.PASSWORD, "StrictStr")
            .variantScalar(ScalarKind.DECIMAL, "Decimal")
            .inlineEnumVariantsAsScalars(true)
            // An object that declares no property and no value type is the bare object type.
            .freeFormObject("object")
            .inlineEnumTypeSuffix("Enum")
            .list("List[{0}]")
            .set("Set[{0}]")
            .map("Dict[str, {0}]")
            .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
            .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("Optional[{0}]", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL, new FieldCell("Optional[{0}]", "", IfIndirect.SKIP))
            .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("Optional[{0}]", "", IfIndirect.SKIP))
            .keywords("None", "True", "False")
            .literal(Literal.Kind.STRING, "'{0}'")
            .stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS)
            .literal(Literal.Kind.BOOL, "{0}")
            .literal(Literal.Kind.INT32, "{0}")
            .literal(Literal.Kind.INT64, "{0}")
            .literal(Literal.Kind.FLOAT32, "{0}")
            .literal(Literal.Kind.FLOAT64, "{0}")
            .literal(Literal.Kind.DECIMAL, "Decimal(\"{0}\")")
            // A date or date-time default is parsed from its text; the module imports datetime for it.
            .literal(Literal.Kind.DATE, "datetime.date.fromisoformat(\"{0}\")")
            .literal(Literal.Kind.DATE_TIME, "datetime.datetime.fromisoformat(\"{0}\")")
            // An enum mixes in its raw type, so its members compare and serialize as that type: int
            // members are written as JSON numbers. A boolean enum has none, since Python cannot
            // subclass bool, so its class is a plain Enum.
            .enumRawType(Literal.Kind.STRING, "str")
            .enumRawType(Literal.Kind.INT32, "int")
            .enumRawType(Literal.Kind.INT64, "int")
            .enumRawType(Literal.Kind.FLOAT64, "float")
            /* A bool cannot be subclassed, so a boolean enum has no raw type. */
            .enumRawType(Literal.Kind.BOOL, "")
            .enumClause("{0}, Enum", "Enum")
            // An inline enum is its own class, <Model><Field>Enum, and an array of it is a list of
            // that class, so an element default names a member of it.
            .inlineEnumsNamedByOwner(true)
            .enumDefaultIsMember(true)
            .decidedDefaults(true)
            .generatorContainers(null, null, null, "object")
            .defaultForm(DefaultForm.BYTES, "b'{2}'")
            .defaultForm(DefaultForm.BINARY, "b'{2}'")
            .defaultForm(DefaultForm.IPV4, "ipaddress.IPv4Address('{0}')")
            .defaultForm(DefaultForm.IPV6, "ipaddress.IPv6Address('{0}')")
            .defaultForm(DefaultForm.TIME, "datetime.time.fromisoformat('{0}')")
            .defaultForm(DefaultForm.DURATION, "datetime.timedelta(microseconds={3})")
            .defaultForm(DefaultForm.LIST, "[{0}]")
            .defaultForm(DefaultForm.SET, "{{0}}")
            .defaultForm(DefaultForm.EMPTY_SET, "set()")
            .defaultForm(DefaultForm.MAP, "{{0}}")
            .defaultForm(DefaultForm.MAP_ENTRY, "{0}: {1}")
            // A model default is built with keyword arguments named after its fields.
            .defaultForm(DefaultForm.MODEL, "{0}({1})")
            .defaultForm(DefaultForm.MODEL_FIELD, "{0}={1}")
            .defaultForm(DefaultForm.ENUM_MEMBER, "{0}.{1}")
            .defaultForm(DefaultForm.UNION, "{0}({1})")
            .defaultForm(DefaultForm.URI, "'{0}'")
            .defaultForm(DefaultForm.UUID, "uuid.UUID('{0}')")
            .defaultSeparator(", ")
            .modelFieldSeparator(", ")
            // A variant of a discriminated union defaults its tag to its own mapping value, so a
            // caller passing only the other fields does not fail on the missing tag.
            .discriminatorOnVariant(true)
            // A $ref to an enum that declares a default starts at that member; an array of an inline
            // enum is a list of the owner's enum class.
            .refSiblingEnumDefaultIsMember(true)
            .inlineEnumArrays(true)
            // A default of a union is wrapped in the union class whichever scalar branch it matches.
            .unionDefaultScalars(Set.of(ScalarKind.STRING, ScalarKind.BOOL, ScalarKind.INT32, ScalarKind.INT64,
                    ScalarKind.FLOAT32, ScalarKind.FLOAT64, ScalarKind.DECIMAL, ScalarKind.NUMBER))
            // Model-only types. A string with format decimal is DecimalStr, which reads only a
            // string and writes plain notation. format: byte (and contentEncoding: base64) carries
            // base64 on the wire: the package's Base64Bytes decodes and encodes it, where plain bytes
            // would keep the base64 text. A date-time field is the OffsetDateTime alias, which pins
            // the .SSS+00:00 wire form the other SDKs write (AwareDatetime writes Z and a variable
            // fraction). A time field is TimeOfDay, an RFC 3339 partial-time. A password is the
            // SecretString, which writes the real value on the wire. Operations
            // keep the type key's text.
            .modelFormat("decimal", ModelFormatRule.WHOLE_TYPE, "Decimal", "DecimalStr")
            .modelFormat("byte", ModelFormatRule.TOKEN, "bytes", "Base64Bytes")
            .modelFormat("date-time", ModelFormatRule.TOKEN, "AwareDatetime", "OffsetDateTime")
            .modelFormat("date", ModelFormatRule.TOKEN, "date", "CalendarDate")
            .modelFormat("time", ModelFormatRule.TOKEN, "datetime.time", "TimeOfDay")
            .modelFormat("password", ModelFormatRule.FORMAT, "StrictStr", SensitiveValues.TYPE_NAME)
            .packageDefault("openapi_client")
            .importLine("{0}")
            .builtinTypes(java.util.List.of("object", "None", "str", "bytes", "int", "float", "bool", "tuple"))
            .generatedImportLine("from {base}.models.{file} import {name}")
            .importFor("List", "from typing import List")
            .importFor("Set", "from typing import Set")
            .importFor("Dict", "from typing import Dict")
            .importFor("Tuple", "from typing import Tuple")
            .importFor("Any", "from typing import Any")
            .importFor("Optional", "from typing import Optional")
            .importFor("Union", "from typing import Union")
            .importFor("Annotated", "from typing import Annotated")

            .layout("{packageName}/models", "{Name}.py")
            .apiLayout("{apiPackagePath}")
            .modelImport("from {package}.{file} import {Name}")
            // A date or date-time default is parsed through the datetime module.
            .imports(ModelDescriptor.ImportRole.DATE_DEFAULT, List.of("import datetime"))
            // The runtime types of the package that an operation signature prints.
            .importFor("BodySource", "from {base}.body_source import BodySource")
            .importFor("ByteStream", "from {base}.byte_stream import ByteStream")
            .importFor("SseStream", "from {base}.sse_stream import SseStream")
            .importFor("JsonLinesStream", "from {base}.json_lines_stream import JsonLinesStream")
            .importFor("date", "from datetime import date")
            // Emitted module-qualified (datetime.time, datetime.timedelta), so the module itself is
            // imported: a from-import would bind the bare name and leave datetime.time unresolved.
            .importFor("datetime.time", "import datetime")
            .importFor("datetime.timedelta", "import datetime")
            .importFor("Decimal", "from decimal import Decimal")
            .importFor("uuid.UUID", "import uuid")
            .importFor("HttpUrl", "from pydantic import HttpUrl")
            .importFor("SecretStr", "from pydantic import SecretStr")
            .importFor("AwareDatetime", "from pydantic import AwareDatetime")
            .importFor("Int32", TYPES_MODULE + "Int32")
            .importFor("Int64", TYPES_MODULE + "Int64")
            .importFor("CanonicalUuid", TYPES_MODULE + "CanonicalUuid")
            .importFor("StrictStr", "from pydantic import StrictStr")
            .importFor("StrictBool", "from pydantic import StrictBool")
            .importFor("StrictFloat", "from pydantic import StrictFloat")
            .importFor("ProtobufDuration", "from {base}._duration import ProtobufDuration")
            .importFor("LaxFloat", TYPES_MODULE + "LaxFloat")
            .importFor("UrlStr", TYPES_MODULE + "UrlStr")
            .importFor("Ipv4Address", TYPES_MODULE + "Ipv4Address")
            .importFor("Ipv6Address", TYPES_MODULE + "Ipv6Address")
            .importFor("DecimalStr", TYPES_MODULE + "DecimalStr")
            .importFor("JsonNumber", TYPES_MODULE + "JsonNumber")
            .importFor("OffsetDateTime", TYPES_MODULE + "OffsetDateTime")
            // The package's Base64Bytes keeps raw bytes in memory and base64 only on the wire;
            // pydantic's own rejects raw bytes on construction.
            .importFor("Base64Bytes", TYPES_MODULE + "Base64Bytes")
            .importFor("CalendarDate", TYPES_MODULE + "CalendarDate")
            .importFor("TimeOfDay", TYPES_MODULE + "TimeOfDay")
            .importFor(SensitiveValues.TYPE_NAME, "from {base}.secret_string import " + SensitiveValues.TYPE_NAME)
            .capabilities(Equality.DERIVE, Hashing.HASH_METHOD)
            .forms(ModelDescriptor.ObjectForm.CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                    ModelDescriptor.UnionForm.UNION_TYPE)
            .build();

    private PythonModelDescriptor() {
    }
}
