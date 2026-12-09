package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.model.ModelDescriptor.CodecRole;
import io.github.mridang.codegen.generators.model.ModelDescriptor.ScalarCodec;
import java.util.function.Function;
import javax.annotation.Nullable;

/**
 * Decides how a model field is read from and written to its JSON value, from the descriptor's codec
 * patterns. The decision is one walk over the field's type node: a scalar takes the codec of its key,
 * a reference takes the pattern of the kind of model it names, and a list or map takes the pattern
 * of its container around the codec of its element. A template prints the result and decides nothing.
 */
final class ModelCodec {

    private static final String ELEMENT_VARIABLE = "e";
    private static final String VALUE_VARIABLE = "v";

    private final ModelGraph graph;
    private final ModelDecisions decisions;
    private final ModelDescriptor descriptor;
    private final Function<TypeNode, String> typeText;
    private final Function<Literal.Kind, String> rawTypeText;

    ModelCodec(ModelGraph graph, ModelDecisions decisions, ModelDescriptor descriptor,
            Function<TypeNode, String> typeText, Function<Literal.Kind, String> rawTypeText) {
        this.graph = graph;
        this.decisions = decisions;
        this.descriptor = descriptor;
        this.typeText = typeText;
        this.rawTypeText = rawTypeText;
    }

    /** The key of the codec of a scalar: its format when the language has a codec for it, else its kind. */
    String scalarKey(TypeNode.Scalar s) {
        if (s.format() != null && descriptor.scalarCodec(s.format()) != null) {
            return s.format();
        }
        if (s.kind() == TypeNode.ScalarKind.DECIMAL) {
            if (s.origin() == TypeNode.Origin.UNFORMATTED_NUMBER && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)) {
                return TypeNode.ScalarKind.NUMBER.name();
            }
            return s.wire() == TypeNode.Wire.JSON_STRING ? "DECIMAL_STRING" : "DECIMAL_NUMBER";
        }
        return s.kind().name();
    }

    @Nullable
    private ScalarCodec codecOf(TypeNode.Scalar s) {
        return descriptor.scalarCodec(scalarKey(s));
    }

    /** The JSON value of a field, read with the wire name's literal {@code wireKey}. */
    String valueOf(String wireKey) {
        return "json[" + wireKey + "]";
    }

    private static String fill(String pattern, String... parts) {
        return ModelDescriptor.fill(pattern, parts);
    }

    private String role(CodecRole role) {
        String pattern = descriptor.codec(role);
        if (pattern == null) {
            throw new IllegalStateException(descriptor.language() + " has no codec pattern for " + role);
        }
        return pattern;
    }

    private Model target(TypeNode.Ref ref) {
        Model m = graph.models().get(ref.target());
        if (m == null) {
            throw new IllegalStateException("reference to " + ref.target() + ", which is no model");
        }
        return m;
    }

    /** The name of the functions that read and write a tuple: the type name with a lower-case first letter. */
    String tupleCodecName(ModelId id) {
        String name = decisions.typeName(id);
        return name.isEmpty() ? name : Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }

    /**
     * The expression that reads a field's value out of {@code value}. A required field is read as the
     * type it has; any other field accepts an absent or null value.
     */
    String decodeField(String wireKey, String value, TypeNode type, boolean required) {
        if (required) {
            return decode(type, value, wireKey, true, false, false);
        }
        if (type instanceof TypeNode.Scalar || isFreeForm(type)) {
            TypeNode.Scalar s = scalarOf(type);
            ScalarCodec codec = s == null ? null : codecOf(s);
            if (codec != null) {
                String own = codec.fieldDecodeNullable() != null ? codec.fieldDecodeNullable() : codec.decodeNullable();
                if (own != null) {
                    return fill(own, value, wireKey, typeText.apply(type));
                }
            }
            if (codec == null || codec.decode() == null) {
                return fill(role(CodecRole.OPTIONAL_CAST), value, wireKey, typeText.apply(type));
            }
        }
        return fill(role(CodecRole.NULLABLE_GUARD), value, decode(type, value, wireKey, true, false, false));
    }

    /** The expression that reads a non-null JSON value held in {@code value} as {@code type}. */
    String decodeValue(TypeNode type, String value) {
        return decode(type, value, "", false, true, true);
    }

    private boolean isFreeForm(TypeNode t) {
        return t instanceof TypeNode.MapOf && ((TypeNode.MapOf) t).freeForm()
                && descriptor.declaredFreeFormObject() != null;
    }

    @Nullable
    private TypeNode.Scalar scalarOf(TypeNode t) {
        return t instanceof TypeNode.Scalar ? (TypeNode.Scalar) t : null;
    }

    private String decode(TypeNode t, String value, String wireKey, boolean field, boolean nested, boolean known) {
        if (t instanceof TypeNode.Scalar) {
            TypeNode.Scalar s = (TypeNode.Scalar) t;
            ScalarCodec codec = codecOf(s);
            String pattern = codec == null ? null
                    : field && codec.fieldDecode() != null ? codec.fieldDecode() : codec.decode();
            return fill(pattern == null ? role(CodecRole.CAST) : pattern, value, wireKey, typeText.apply(t));
        }
        if (isFreeForm(t)) {
            return fill(role(CodecRole.CAST), value, wireKey, typeText.apply(t));
        }
        if (t instanceof TypeNode.Ref) {
            TypeNode.Ref ref = (TypeNode.Ref) t;
            Model m = target(ref);
            String name = decisions.typeName(ref.target());
            if (m instanceof EnumModel) {
                return fill(role(CodecRole.ENUM_DECODE), name, value, rawTypeText.apply(((EnumModel) m).rawKind()));
            }
            if (m instanceof UnionModel) {
                return fill(role(CodecRole.UNION_DECODE), name, value);
            }
            if (m instanceof ObjectModel && ((ObjectModel) m).tuple()) {
                return fill(role(CodecRole.TUPLE_DECODE), tupleCodecName(ref.target()), value);
            }
            return fill(known ? role(CodecRole.UNION_DECODE) : role(CodecRole.OBJECT_DECODE), name, value);
        }
        if (t instanceof TypeNode.ListOf) {
            TypeNode.ListOf list = (TypeNode.ListOf) t;
            String decoded = fill(role(nested && !field ? CodecRole.NESTED_LIST_DECODE : CodecRole.LIST_DECODE),
                    value, element(list.item(), wireKey));
            return list.unique() ? fill(role(CodecRole.SET_CONVERT), decoded) : decoded;
        }
        TypeNode.MapOf map = (TypeNode.MapOf) t;
        if (!nested && field && plainValue(map.value())) {
            return fill(role(CodecRole.CAST_MAP_DECODE), value, typeText.apply(map.value()));
        }
        return fill(role(nested && !field ? CodecRole.NESTED_MAP_DECODE : CodecRole.MAP_DECODE),
                value, element(map.value(), wireKey));
    }

    /** A value that is read with a plain cast and so needs no per-value decoder. */
    private boolean plainValue(TypeNode t) {
        if (!(t instanceof TypeNode.Scalar)) {
            return false;
        }
        ScalarCodec codec = codecOf((TypeNode.Scalar) t);
        return codec == null || codec.decode() == null;
    }

    private String element(TypeNode item, String wireKey) {
        String body;
        if (item instanceof TypeNode.ListOf || (item instanceof TypeNode.MapOf && !isFreeForm(item))) {
            body = decode(item, ELEMENT_VARIABLE, wireKey, false, true, false);
        } else {
            body = decode(item, ELEMENT_VARIABLE, wireKey, false, false, false);
        }
        return fill(role(CodecRole.ELEMENT), ELEMENT_VARIABLE, body);
    }

    /**
     * The expression that writes a field as its JSON value. {@code held} is the expression of the
     * value that is known to be set; a value that is written as it is stays {@code plain}.
     */
    String encodeField(String plain, String held, TypeNode type) {
        String encoded = encode(type, held);
        return encoded == null ? plain : encoded;
    }

    /** The expression that writes {@code held} as JSON, or null when it is written as it is. */
    @Nullable
    private String encode(TypeNode t, String held) {
        if (t instanceof TypeNode.Scalar) {
            ScalarCodec codec = codecOf((TypeNode.Scalar) t);
            return codec == null || codec.encode() == null ? null : fill(codec.encode(), held);
        }
        if (isFreeForm(t)) {
            return null;
        }
        if (t instanceof TypeNode.Ref) {
            TypeNode.Ref ref = (TypeNode.Ref) t;
            Model m = target(ref);
            if (m instanceof ObjectModel && ((ObjectModel) m).tuple()) {
                return fill(role(CodecRole.TUPLE_ENCODE), tupleCodecName(ref.target()), held);
            }
            return fill(role(CodecRole.REF_ENCODE), held);
        }
        if (t instanceof TypeNode.ListOf) {
            TypeNode item = ((TypeNode.ListOf) t).item();
            if (item instanceof TypeNode.ListOf || (item instanceof TypeNode.MapOf && !isFreeForm(item))) {
                return fill(role(CodecRole.WIRE_JSON), held);
            }
            String element = encode(item, ELEMENT_VARIABLE);
            return element == null ? fill(role(CodecRole.PLAIN_LIST_ENCODE), held)
                    : fill(role(CodecRole.LIST_ENCODE), held, element, ELEMENT_VARIABLE);
        }
        TypeNode value = ((TypeNode.MapOf) t).value();
        if (value instanceof TypeNode.ListOf || (value instanceof TypeNode.MapOf && !isFreeForm(value))) {
            return fill(role(CodecRole.WIRE_JSON), held);
        }
        if (value instanceof TypeNode.Ref) {
            return null;
        }
        String element = encode(value, VALUE_VARIABLE);
        return element == null ? null : fill(role(CodecRole.MAP_ENCODE), held, element, VALUE_VARIABLE);
    }
}
