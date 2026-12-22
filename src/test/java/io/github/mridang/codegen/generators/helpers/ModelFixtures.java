package io.github.mridang.codegen.generators.helpers;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.ShapeMatrixGenerator;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Equality;
import io.github.mridang.codegen.generators.model.ModelDescriptor.FieldCell;
import io.github.mridang.codegen.generators.model.ModelDescriptor.Hashing;
import io.github.mridang.codegen.generators.model.ModelDescriptor.IfIndirect;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.Presence;
import io.github.mridang.codegen.generators.model.TypeNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import javax.annotation.Nullable;

/**
 * Descriptors and schema builders shared by the model unit tests. A descriptor here is a plain
 * value, like a language's own descriptor; no test uses a mock.
 */
@SuppressWarnings({"rawtypes", "NullAway"})
public final class ModelFixtures {

    private ModelFixtures() {
    }

    /** A Java-like descriptor: value types as boxed classes, sealed unions, no boxing. */
    public static ModelDescriptor java() {
        return javaBuilder().capabilities(Equality.EQUALS_METHOD, Hashing.HASH_METHOD).build();
    }

    /** The Java-like descriptor without any equality or hashing capability. */
    public static ModelDescriptor javaWithoutCapabilities() {
        return javaBuilder().capabilities(Equality.NONE, Hashing.NONE).build();
    }

    /** The Java-like builder, for tests that break one part of a valid descriptor. */
    public static ModelDescriptor.Builder javaBuilder() {
        Set<String> reserved = new HashSet<>(Arrays.asList("class", "int", "default", "new", "record"));
        return ModelDescriptor.builder("java")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.CAMEL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.UPPER_SNAKE_CASE)
                .casing(CasingKind.FILE, NamingConvention.PASCAL_CASE)
                .reserved(reserved)
                .escape(ModelDescriptor.EscapeRule.SUFFIX, "_")
                .digitPrefix("_")
                .scalar(TypeNode.ScalarKind.STRING, "String")
                .scalar(TypeNode.ScalarKind.BOOL, "Boolean")
                .scalar(TypeNode.ScalarKind.INT32, "Integer")
                .scalar(TypeNode.ScalarKind.INT64, "Long")
                .scalar(TypeNode.ScalarKind.FLOAT32, "Float")
                .scalar(TypeNode.ScalarKind.FLOAT64, "Double")
                .scalar(TypeNode.ScalarKind.DECIMAL, "BigDecimal")
                .scalar(TypeNode.ScalarKind.DATE, "LocalDate")
                .scalar(TypeNode.ScalarKind.DATE_TIME, "OffsetDateTime")
                .scalar(TypeNode.ScalarKind.UUID, "UUID")
                .scalar(TypeNode.ScalarKind.URI, "URI")
                .scalar(TypeNode.ScalarKind.BYTES, "byte[]")
                .scalar(TypeNode.ScalarKind.ANY, "Object")
                .scalar(TypeNode.ScalarKind.NULL, "Void")
                .list("List<{0}>")
                .map("Map<String, {0}>")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("@Nullable {0}", "", IfIndirect.SKIP))
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}L")
                .literal(Literal.Kind.FLOAT64, "{0}d")
                .literal(Literal.Kind.DECIMAL, "new BigDecimal(\"{0}\")")
                .layout("src/main/java/models", "{Name}.java")
                .importFor("List", "java.util.List")
                .importFor("Map", "java.util.Map")
                .importFor("LocalDate", "java.time.LocalDate")
                .importFor("OffsetDateTime", "java.time.OffsetDateTime")
                .importFor("BigDecimal", "java.math.BigDecimal")
                .importFor("UUID", "java.util.UUID")
                .importFor("URI", "java.net.URI")
                .shadowedBuiltin("Object", "java.lang.Object")
                .forms(ModelDescriptor.ObjectForm.CLASS, ModelDescriptor.EnumForm.NATIVE_ENUM,
                        ModelDescriptor.UnionForm.SEALED_INTERFACE);
    }

    /**
     * A Go-like descriptor: recursive edges are boxed with a pointer, and a list or map is nilable
     * without one, so an optional list is a slice and an optional recursive object is a pointer.
     */
    public static ModelDescriptor go() {
        return goBuilder().forms(ModelDescriptor.ObjectForm.STRUCT, ModelDescriptor.EnumForm.CLASS_CONSTANTS,
                ModelDescriptor.UnionForm.UNION_TYPE).build();
    }

    /** The Go-like builder, for tests that break one part of a valid descriptor. */
    public static ModelDescriptor.Builder goBuilder() {
        return ModelDescriptor.builder("go")
                .casing(CasingKind.TYPE, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FIELD, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.ENUM_MEMBER, NamingConvention.PASCAL_CASE)
                .casing(CasingKind.FILE, NamingConvention.SNAKE_CASE)
                .reserved(new HashSet<>(Arrays.asList("func", "type", "range")))
                .escape(ModelDescriptor.EscapeRule.SUFFIX, "_")
                .digitPrefix("N")
                .scalar(TypeNode.ScalarKind.STRING, "string")
                .scalar(TypeNode.ScalarKind.BOOL, "bool")
                .scalar(TypeNode.ScalarKind.INT32, "int32")
                .scalar(TypeNode.ScalarKind.INT64, "int64")
                .scalar(TypeNode.ScalarKind.FLOAT32, "float32")
                .scalar(TypeNode.ScalarKind.FLOAT64, "float64")
                .scalar(TypeNode.ScalarKind.DECIMAL, "string")
                .scalar(TypeNode.ScalarKind.DATE, "time.Time")
                .scalar(TypeNode.ScalarKind.DATE_TIME, "time.Time")
                .scalar(TypeNode.ScalarKind.UUID, "string")
                .scalar(TypeNode.ScalarKind.URI, "string")
                .scalar(TypeNode.ScalarKind.BYTES, "[]byte")
                .scalar(TypeNode.ScalarKind.ANY, "any")
                .scalar(TypeNode.ScalarKind.NULL, "any")
                .list("[]{0}")
                .map("map[string]{0}")
                .boxing(Boxing.INDIRECTION, "*{0}")
                .fieldCell(Presence.REQUIRED, new FieldCell("{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.REQUIRED_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .fieldCell(Presence.OPTIONAL_NULLABLE, new FieldCell("*{0}", "", IfIndirect.SKIP))
                .ifNilableContainer(Presence.REQUIRED, "{0}")
                .ifNilableContainer(Presence.REQUIRED_NULLABLE, "{0}")
                .ifNilableContainer(Presence.OPTIONAL, "{0}")
                .ifNilableContainer(Presence.OPTIONAL_NULLABLE, "{0}")
                .literal(Literal.Kind.STRING, "\"{0}\"")
                .literal(Literal.Kind.BOOL, "{0}")
                .literal(Literal.Kind.INT32, "{0}")
                .literal(Literal.Kind.INT64, "{0}")
                .literal(Literal.Kind.FLOAT64, "{0}")
                .literal(Literal.Kind.DECIMAL, "\"{0}\"")
                .layout("models", "{Name}.go")
                .importFor("time", "time")
                .capabilities(Equality.DERIVE, Hashing.NONE);
    }

    /** A string schema with no format. */
    public static Schema<?> plainString() {
        Schema<Object> s = new Schema<>();
        s.setType("string");
        return s;
    }

    /** A string schema with a format. */
    public static Schema<?> string(String format) {
        Schema<Object> s = new Schema<>();
        s.setType("string");
        s.setFormat(format);
        return s;
    }

    /** A schema of a primitive type with an optional format. */
    public static Schema<?> primitive(String type, String format) {
        Schema<Object> s = new Schema<>();
        s.setType(type);
        s.setFormat(format);
        return s;
    }

    /** A reference to a component. */
    public static Schema<?> ref(String component) {
        Schema<Object> s = new Schema<>();
        s.set$ref("#/components/schemas/" + component);
        return s;
    }

    /** An object with the given properties, in the given order, and the required names. */
    public static Schema<?> object(Map<String, Schema<?>> properties, String... required) {
        Schema<Object> s = new Schema<>();
        s.setType("object");
        Map<String, Schema> props = new LinkedHashMap<>();
        for (Map.Entry<String, Schema<?>> e : properties.entrySet()) {
            props.put(e.getKey(), e.getValue());
        }
        s.setProperties(props);
        s.setRequired(Arrays.asList(required));
        return s;
    }

    /** A string enum with the given values. */
    public static Schema<?> enumOf(String... values) {
        Schema<Object> s = new Schema<>();
        s.setType("string");
        s.setEnum(Arrays.<Object>asList((Object[]) values));
        return s;
    }

    /** A oneOf of the given members, with an optional discriminator property. */
    public static Schema<?> oneOf(String discriminator, Schema<?>... members) {
        Schema<Object> s = new Schema<>();
        List<Schema> alts = new java.util.ArrayList<>();
        Collections.addAll(alts, members);
        s.setOneOf(alts);
        if (discriminator != null) {
            s.setDiscriminator(new Discriminator().propertyName(discriminator));
        }
        return s;
    }

    /** An allOf of the given members. */
    public static Schema<?> allOf(Schema<?>... members) {
        Schema<Object> s = new Schema<>();
        List<Schema> all = new java.util.ArrayList<>();
        Collections.addAll(all, members);
        s.setAllOf(all);
        return s;
    }

    /** An array of the given items. */
    public static Schema<?> array(Schema<?> items) {
        Schema<Object> s = new Schema<>();
        s.setType("array");
        s.setItems(items);
        return s;
    }

    /** A free-form map whose values have the given schema. */
    public static Schema<?> map(Schema<?> values) {
        Schema<Object> s = new Schema<>();
        s.setType("object");
        s.setAdditionalProperties(values);
        return s;
    }

    /** Returns the schema with a default value set. */
    @SuppressWarnings("unchecked")
    public static Schema<?> withDefault(Schema<?> s, Object value) {
        ((Schema<Object>) s).setDefault(value);
        return s;
    }

    /** Returns a schema that is nullable. */
    public static Schema<?> nullable(Schema<?> s) {
        s.setNullable(true);
        return s;
    }

    /** Returns the presence of a field from its schema and its required list, for assertions. */
    public static Presence presence(boolean required, boolean nullable) {
        return Presence.of(required, nullable);
    }

    /**
     * The components of the shape matrix, more than two thousand schemas with inheritance, unions, nested enums,
     * recursion and defaults: enough models for several units of every stage that runs on the pool.
     *
     * @param dir a scratch directory the document is written to
     * @return the components by name
     * @throws IOException when the document cannot be written
     */
    public static Map<String, Schema<?>> matrixComponents(Path dir) throws IOException {
        final Path spec = dir.resolve("matrix.json");
        ShapeMatrixGenerator.main(new String[] {"3.1", spec.toString()});
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        new OpenAPIV3Parser().read(spec.toString()).getComponents().getSchemas().forEach(components::put);
        return components;
    }

    /**
     * Every field of a decided value and of the values it holds, as text, so that two results can be compared
     * whole and not by the few facts a test thinks of. A set is written in the order of its texts.
     *
     * @param value the value
     * @return its text
     */
    public static String describe(@Nullable Object value) {
        final StringBuilder out = new StringBuilder();
        describe(value, out, new IdentityHashMap<>());
        return out.toString();
    }

    private static void describe(@Nullable Object value, StringBuilder out, IdentityHashMap<Object, Integer> open) {
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean
                || value instanceof Enum) {
            out.append(value);
        } else if (open.containsKey(value)) {
            out.append("^").append(value.getClass().getSimpleName());
        } else {
            open.put(value, 1);
            if (value instanceof Map) {
                ((Map<?, ?>) value).forEach((key, held) -> {
                    out.append(key).append("=");
                    describe(held, out, open);
                    out.append(";");
                });
            } else if (value instanceof Set) {
                final List<String> texts = new ArrayList<>();
                for (final Object held : (Set<?>) value) {
                    final StringBuilder text = new StringBuilder();
                    describe(held, text, open);
                    texts.add(text.toString());
                }
                Collections.sort(texts);
                out.append(texts);
            } else if (value instanceof Iterable) {
                for (final Object held : (Iterable<?>) value) {
                    describe(held, out, open);
                    out.append(",");
                }
            } else if (value.getClass().getName().startsWith("io.github.mridang") && !value.getClass().isSynthetic()) {
                describeFields(value, out, open);
            } else {
                out.append(value.getClass().isSynthetic() ? "function" : value.toString());
            }
            open.remove(value);
        }
    }

    private static void describeFields(Object value, StringBuilder out, IdentityHashMap<Object, Integer> open) {
        out.append(value.getClass().getSimpleName()).append("{");
        for (Class<?> type = value.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (final java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    out.append(field.getName()).append(":");
                    describe(field.get(value), out, open);
                    out.append(" ");
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        out.append("}");
    }
}
