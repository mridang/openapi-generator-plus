package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.Shape;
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
import io.github.mridang.codegen.generators.model.TypeNode.Wire;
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
     * <p>Types: the pydantic 2 strict primitives, so no lax JSON coercion. {@code format: float} and
     * {@code double} are {@code LaxFloat}, a StrictFloat that also accepts an integral JSON number. A
     * bare {@code type: number} is {@code JsonNumber}, a Decimal that is written unquoted. {@code
     * format: date-time} is {@code AwareDatetime}, which rejects naive date-times. {@code format:
     * duration} is the {@code ProtobufDuration} alias that writes {@code 3600s}. {@code format: uri}
     * is {@code UrlStr}, a {@code str} checked as an absolute URI and kept verbatim (pydantic's
     * HttpUrl normalises it, so a round trip would not be byte-identical). The address formats are
     * the {@code <pkg>._types} aliases over {@code ipaddress}.
     */
    public static final ModelDescriptor DESCRIPTOR = ModelDescriptor.builder("python")
            .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
            .casing(CasingKind.FIELD, NamingConvention.SNAKE_CASE)
            .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
            .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
            .reserved(AbstractBetterCodegen.loadReservedWords("/reserved-words/python.txt"))
            .escape(ModelDescriptor.EscapeRule.SUFFIX, "_")
            .digitPrefix("n")
            // The pydantic BaseModel members a model inherits (its deprecated v1-style classmethods and
            // methods), plus object, which the class body uses as a type: a field named schema or json
            // shadows the inherited method, and mypy reports an incompatible assignment.
            .inheritedMembers(Set.of(
                    "construct", "copy", "dict", "from_orm", "json", "object", "parse_file", "parse_obj",
                    "parse_raw", "schema", "schema_json", "update_forward_refs", "validate"))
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
                    "SerializationInfo", "StrictBool", "StrictFloat", "StrictInt", "StrictStr", "TypeAdapter",
                    "ValidationError", "ValidationInfo"))
            .extraType("integer", "StrictInt")
            .extraType("long", "StrictInt")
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
                    "Ipv4Address", "Ipv6Address", "DecimalStr", "OffsetDateTime", "TimeOfDay",
                    "PasswordStr", "uuid.UUID", "List", "Dict", "Set", "Tuple", "Optional",
                    "HttpUrl", "SecretStr", "AwareDatetime", "Base64Bytes",
                    "StrictInt", "StrictStr", "StrictBool", "StrictFloat", "Decimal"))
            .numericTypes(Set.of("int", "float", "StrictInt", "StrictFloat", "LaxFloat", "Decimal", "JsonNumber"))
            .scalar(ScalarKind.STRING, "StrictStr")
            .scalar(ScalarKind.BOOL, "StrictBool")
            // An invented integer format is not bounded like int32: pydantic would reject a valid uint32.
            .inventedIntegerFormatIsInt64(true)
            .scalar(ScalarKind.INT32, "StrictInt")
            .scalar(ScalarKind.INT64, "StrictInt")
            .scalar(ScalarKind.NUMBER, "JsonNumber")
            .scalar(ScalarKind.TIME, "TimeOfDay")
            .scalar(ScalarKind.DURATION, "ProtobufDuration")
            .scalar(ScalarKind.FLOAT32, "LaxFloat")
            .scalar(ScalarKind.FLOAT64, "LaxFloat")
            .scalar(ScalarKind.DECIMAL, "DecimalStr")
            .scalar(ScalarKind.DATE, "date")
            .scalar(ScalarKind.DATE_TIME, "OffsetDateTime")
            .scalar(ScalarKind.UUID, "uuid.UUID")
            .scalar(ScalarKind.URI, "UrlStr")
            .scalar(ScalarKind.BYTES, "Base64Bytes")
            .scalar(ScalarKind.BINARY, "bytes")
            .scalar(ScalarKind.IPV4, "Ipv4Address")
            .scalar(ScalarKind.IPV6, "Ipv6Address")
            .scalar(ScalarKind.PASSWORD, "PasswordStr")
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
            .variantScalar(ScalarKind.PASSWORD, "StrictStr")
            .variantScalar(ScalarKind.DECIMAL, "Decimal")
            .inlineEnumVariantsAsScalars(true)
            // An object that declares no property and no value type is the bare object type.
            .freeFormObject("object")
            .inlineEnumTypeSuffix("Enum")
            .list("List[{0}]")
            .set("Set[{0}]")
            .map("Dict[str, {0}]")
            // A 32-bit integer field is bounded by pydantic's Field arguments, since StrictInt alone
            // accepts any Python int.
            .fieldAnnotation(ScalarKind.INT32, Wire.JSON_NUMBER, "ge=-2147483648, le=2147483647")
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
            .inlineEnumDefaults(true)
            .enumDefaultIsMember(true)
            .decidedDefaults(true)
            .generatorContainers(null, null, null, "object")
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
            // PasswordStr alias, a SecretStr that writes the real value on the wire. Operations
            // keep the type key's text.
            .modelFormat("decimal", ModelFormatRule.WHOLE_TYPE, "Decimal", "DecimalStr")
            .modelFormat("byte", ModelFormatRule.TOKEN, "bytes", "Base64Bytes")
            .modelFormat("date-time", ModelFormatRule.TOKEN, "AwareDatetime", "OffsetDateTime")
            .modelFormat("time", ModelFormatRule.TOKEN, "datetime.time", "TimeOfDay")
            .modelFormat("password", ModelFormatRule.FORMAT, "StrictStr", "PasswordStr")
            .packageDefault("openapi_client")
            .importLine("{0}")
            .generatedImportLine("from {base}.models.{file} import {name}")
            // Names of one module share one from-import line; a plain `import x` line stands alone.
            .importGroupLine("from {module} import {names}")
            .importGroupPattern("^from (?<module>\\S+) import (?<name>\\w+)$")
            .builtinTypes(java.util.List.of("object", "None", "str", "bytes", "int", "float", "bool"))
            // The names a model's own code prints (the pydantic base, the validators, typing) are declared here and
            // the planner imports them for each branch of the model template.
            .modelIdentifiers(PythonModelDescriptor::modelIdentifiers)
            .fieldIdentifiers(PythonModelDescriptor::fieldIdentifiers)
            .importFor("BaseModel", "from pydantic import BaseModel")
            .importFor("ConfigDict", "from pydantic import ConfigDict")
            .importFor("Field", "from pydantic import Field")
            .importFor("SerializationInfo", "from pydantic import SerializationInfo")
            .importFor("TypeAdapter", "from pydantic import TypeAdapter")
            .importFor("ValidationError", "from pydantic import ValidationError")
            .importFor("ValidationInfo", "from pydantic import ValidationInfo")
            .importFor("field_validator", "from pydantic import field_validator")
            .importFor("model_serializer", "from pydantic import model_serializer")
            .importFor("model_validator", "from pydantic import model_validator")
            .importFor("ApiModel", TYPES_MODULE + "ApiModel")
            .importFor("hash_model", TYPES_MODULE + "hash_model")
            .importFor("lenient_init", TYPES_MODULE + "lenient_init")
            .importFor("Annotated", "from typing import Annotated")
            .importFor("Any", "from typing import Any")
            .importFor("Callable", "from typing import Callable")
            .importFor("ClassVar", "from typing import ClassVar")
            .importFor("Dict", "from typing import Dict")
            .importFor("List", "from typing import List")
            .importFor("Optional", "from typing import Optional")
            .importFor("Set", "from typing import Set")
            .importFor("Tuple", "from typing import Tuple")
            .importFor("Union", "from typing import Union")
            .importFor("TYPE_CHECKING", "from typing import TYPE_CHECKING")
            .importFor("Enum", "from enum import Enum")
            .importFor("re", "import re")
            .importFor("warnings", "import warnings")
            .layout("{packageName}/models", "{Name}.py")
            .modelImport("from {package}.{file} import {Name}")
            // A date or date-time default is parsed through the datetime module.
            .importFor("date", "from datetime import date")
            .importFor("datetime", "import datetime")
            // Emitted module-qualified (datetime.time, datetime.timedelta), so the module itself is
            // imported: a from-import would bind the bare name and leave datetime.time unresolved.
            .importFor("datetime.time", "import datetime")
            .importFor("datetime.timedelta", "import datetime")
            .importFor("Decimal", "from decimal import Decimal")
            .importFor("uuid.UUID", "import uuid")
            .importFor("HttpUrl", "from pydantic import HttpUrl")
            .importFor("SecretStr", "from pydantic import SecretStr")
            .importFor("AwareDatetime", "from pydantic import AwareDatetime")
            .importFor("StrictInt", "from pydantic import StrictInt")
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
            .importFor("TimeOfDay", TYPES_MODULE + "TimeOfDay")
            .importFor("PasswordStr", TYPES_MODULE + "PasswordStr")
            .capabilities(Equality.DERIVE, Hashing.HASH_METHOD)
            .forms(ModelDescriptor.ObjectForm.CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                    ModelDescriptor.UnionForm.UNION_TYPE)
            .build();

    /**
     * The names a model's own code prints for its branch of the template: an enum its base; a tuple its optional
     * type; a union (exclusive or inclusive) and an object their pydantic base and typing names; an inline enum or a
     * discriminated base the names only those need.
     */
    static java.util.List<String> modelIdentifiers(DecidedModel model) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (model.kind() == DecidedModel.Kind.ENUM) {
            out.add("Enum");
            return out;
        }
        if (model.positional()) {
            out.add("Optional");
            return out;
        }
        if (model.exclusiveUnion() || model.inclusiveUnion()) {
            java.util.Collections.addAll(out, PYDANTIC_UNION);
            java.util.Collections.addAll(out, PYDANTIC_STRICT);
            java.util.Collections.addAll(out, BASE);
            if (model.exclusiveUnion()) {
                out.add("Annotated");
            }
            java.util.Collections.addAll(out, "Any", "ClassVar", "Dict", "List", "Optional", "Set", "Tuple", "Union");
            return out;
        }
        java.util.Collections.addAll(out, "BaseModel", "ConfigDict", "Field", "SerializationInfo", "ValidationInfo",
                "field_validator", "model_serializer", "model_validator");
        java.util.Collections.addAll(out, PYDANTIC_STRICT);
        java.util.Collections.addAll(out, "ApiModel", "hash_model");
        java.util.Collections.addAll(out, "Any", "Callable", "ClassVar", "Dict", "List", "Optional", "Set", "Union");
        java.util.Collections.addAll(out, "re", "warnings");
        if (!model.nestedEnums().isEmpty()) {
            out.add("Enum");
        }
        if (model.discriminatedBase()) {
            out.add("TYPE_CHECKING");
        }
        return out;
    }

    /**
     * The names a field's own declaration prints: an enum the field holds, inline or by reference, is a class of the
     * enum base in the model's file, so the file imports Enum.
     */
    static java.util.List<String> fieldIdentifiers(Shape shape) {
        boolean enumerated = shape.enumeration()
                || (shape.item() != null && shape.item().enumeration())
                || (shape.element() != null && shape.element().enumeration());
        return enumerated ? java.util.List.of("Enum") : java.util.List.of();
    }

    private static final String[] PYDANTIC_UNION = {"BaseModel", "ConfigDict", "Field", "SerializationInfo",
        "TypeAdapter", "ValidationError", "field_validator", "model_serializer", "model_validator"};
    private static final String[] PYDANTIC_STRICT = {"StrictBool", "StrictFloat", "StrictInt", "StrictStr"};
    private static final String[] BASE = {"ApiModel", "hash_model", "lenient_init"};

    private PythonModelDescriptor() {
    }
}
