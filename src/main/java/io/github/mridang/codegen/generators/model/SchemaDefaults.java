package io.github.mridang.codegen.generators.model;

import io.github.mridang.codegen.generators.DescriptorTypes;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one decision, for all languages, of how the default a schema declares is written: a scalar,
 * an enum member, a date, a container, a model and the matched branch of a union. The spellings
 * come from the {@link ModelDescriptor}; what only the running generator knows (its names, its type
 * texts, the document) comes from the {@link Host}.
 */
public final class SchemaDefaults {

    private static final Logger LOG = LoggerFactory.getLogger(SchemaDefaults.class);

    /** What the defaults read from the generator that writes them. */
    public interface Host {
        ModelDescriptor descriptor();

        @Nullable
        OpenAPI openAPI();

        String toModelName(String name);

        String toVarName(String name);

        String getSchemaType(Schema<?> schema);

        String escapeText(String text);

        String escapeStringDefault(String text);

        String trueLiteral();

        String falseLiteral();

        String expandModelLayout(String pattern);

        /** The type text of an element, a map value or a union branch. */
        String typeText(Schema<?> schema);

        String modelPackage();

        String moduleName();

        /** The member name of a value of a referenced string enum. */
        String enumMemberName(Schema<?> target, String value);

        /** The type naming the inline enum of a property's elements. */
        String inlineEnumType(CodegenProperty items, @Nullable String ownerWire);

        /** The member the shared model declares for a value of the inline enum of a property, or null. */
        @Nullable
        String declaredInlineEnumMember(@Nullable String ownerWire, String wire);

        /** The name an example passes a property of a model by, or null when it cannot be passed. */
        @Nullable
        default String argumentName(String property) {
            return toVarName(property);
        }

        /** Whether a union is an alias of its branches, so that an example passes the branch itself. */
        default boolean isTypeAlias(String unionType) {
            return false;
        }

        /** The type of the enum a property of a model declares inline, as a caller names it, or null. */
        @Nullable
        default String ownedEnumType(String modelType, String property) {
            return null;
        }

        /** The member of the enum a property of a model declares inline, or null. */
        @Nullable
        default String ownedEnumMember(String modelType, String property, String wire) {
            return null;
        }
    }

    private final Host host;
    private final boolean examples;
    private final Map<String, String> shorter;

    /**
     * The wire name of the property whose container default is being written, or null outside one. Each thread
     * writes the default of its own property.
     */
    private final ThreadLocal<String> defaultOwnerWire = new ThreadLocal<>();

    /**
     * Creates the defaults of one generator.
     *
     * @param host the generator's names and document
     */
    public SchemaDefaults(final Host host) {
        this(host, false, Map.of());
    }

    private SchemaDefaults(final Host host, final boolean examples, final Map<String, String> shorter) {
        this.host = host;
        this.shorter = Map.copyOf(shorter);
        this.examples = examples;
    }

    /**
     * Creates the writer of example values (D970). It writes what a default is written as, and also the
     * values a default leaves out: a string of a typed format inside a container or a model, and a model
     * composed with {@code allOf}.
     *
     * @param host the generator's names and document
     * @param shorter the forms of the descriptor an example writes in another way, by their text
     * @return the writer
     */
    public static SchemaDefaults ofExamples(final Host host, final Map<String, String> shorter) {
        return new SchemaDefaults(host, true, shorter);
    }

    /**
     * The literal of an example value.
     *
     * @param schema the schema of the value
     * @param value the value as plain Java values
     * @return the literal, or null when the language writes none
     */
    @Nullable
    public String exampleLiteral(final Schema<?> schema, final Object value) {
        return containerLiteral(schema, value, null);
    }

    /**
     * The default value expression of a schema.
     *
     * @param schema the OpenAPI schema
     * @return the expression, or null when there is no default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public String of(final Schema schema) {
        return descriptorDefault(host.descriptor(), schema);
    }

    /**
     * The default of a union property: the literal of the one branch the value matches.
     *
     * @param union the union schema
     * @param value the declared default
     * @param unionType the language's type name of the union
     * @return the literal, or null when no default is written
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public String unionDefault(final Schema union, final Object value, @Nullable final String unionType) {
        return unionLiteral(union, plainDefault(value), unionType);
    }

    /**
     * Whether a schema is a union with branches.
     *
     * @param schema the schema, or null
     * @return true when it has a non-empty oneOf or anyOf
     */
    @SuppressWarnings("rawtypes")
    public static boolean isUnion(@Nullable final Schema schema) {
        return !unionVariants(schema).isEmpty();
    }

    /**
     * Whether a schema declares the JSON null as its default.
     *
     * @param schema the schema, or null
     * @return true for an explicit null default
     */
    public static boolean hasJsonNullDefault(@Nullable final Schema<?> schema) {
        return schema != null
                && schema.getDefault() instanceof com.fasterxml.jackson.databind.JsonNode
                && ((com.fasterxml.jackson.databind.JsonNode) schema.getDefault()).isNull();
    }

    /**
     * The default of a schema for a language with a model descriptor, written in the descriptor's
     * forms. A JSON null default is the null literal; a date is the date form; an array or map
     * default is the container form, and an array or map with no default is the empty container
     * of its instantiation class; a string enum keeps the raw default, which the enum post-processing
     * turns into its member; any other scalar default is the literal of its kind. Anything else
     * has no default.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String descriptorDefault(final ModelDescriptor descriptor, final Schema schema) {
        // A language that follows references reads the default of the referenced schema (an enum's or
        // a nullable model's own default); the others read only through aliases.
        final Schema unaliased = descriptor.followsReferencedDefaults()
                ? ModelUtils.getReferencedSchema(host.openAPI(), schema)
                : ModelUtils.unaliasSchema(host.openAPI(), schema);
        if (hasJsonNullDefault(unaliased)) {
            return descriptor.defaultForm(ModelDescriptor.DefaultForm.NULL);
        }
        final String dateDefault = toDateDefaultValue(unaliased);
        if (dateDefault != null) {
            return dateDefault;
        }
        if (ModelUtils.isArraySchema(unaliased) || ModelUtils.isMapSchema(unaliased)) {
            final String containerDefault = containerDefault(unaliased);
            if (containerDefault != null) {
                return containerDefault;
            }
            final ModelDescriptor.Container container = !ModelUtils.isArraySchema(unaliased)
                    ? ModelDescriptor.Container.MAP
                    : Boolean.TRUE.equals(unaliased.getUniqueItems())
                            ? ModelDescriptor.Container.SET : ModelDescriptor.Container.LIST;
            final String empty = descriptor.defaultForm(ModelDescriptor.DefaultForm.EMPTY_CONTAINER);
            final String instantiation = descriptor.instantiation(container);
            return empty == null || instantiation == null ? null : empty.replace("{0}", instantiation);
        }
        final Object value = unaliased.getDefault();
        if (value == null) {
            return null;
        }
        if (ModelUtils.isStringSchema(unaliased)) {
            if (unaliased.getEnum() != null && !unaliased.getEnum().isEmpty()) {
                if (!descriptor.rawEnumDefaults()) {
                    return value.toString();
                }
                // A language that builds an enum from its raw value writes the literal, and a
                // referenced enum's default is that literal given to the enum's initialiser.
                final String literal = literalOf(descriptor, Literal.Kind.STRING, host.escapeStringDefault(String.valueOf(value)));
                final String raw = descriptor.defaultForm(ModelDescriptor.DefaultForm.ENUM_RAW_VALUE);
                if (schema.get$ref() != null && raw != null && literal != null) {
                    return ModelDescriptor.fill(raw, host.toModelName(ModelUtils.getSimpleRef(schema.get$ref())), literal);
                }
                return literal;
            }
            final String escaped = host.escapeStringDefault(String.valueOf(value));
            final TypeNode.ScalarKind kind =
                    ScalarDefaults.kindOfStringFormat(unaliased.getFormat());
            final String typed = kind == null ? null
                    : ScalarDefaults.render(descriptor, kind, String.valueOf(unaliased.getDefault()));
            if (typed != null) {
                return host.expandModelLayout(typed);
            }
            final String formatted = descriptor.stringFormatDefault(unaliased.getFormat());
            if (formatted != null) {
                return formatted.replace("{0}", escaped);
            }
            // A format the language types apart from its string (a UUID, a duration, a byte array) cannot
            // hold a string literal, so the default is left out rather than written as code that does not compile.
            final String text = descriptor.scalarText(TypeNode.ScalarKind.STRING);
            if (unaliased.getFormat() != null && (!text.equals(host.getSchemaType(unaliased))
                    || !text.equals(descriptor.scalarText(
                            ModelResolver.stringKind(unaliased.getFormat()))))) {
                return null;
            }
            final String quoted = descriptor.literal(Literal.Kind.STRING);
            // A language with no control pattern escapes the controls through its own string escape.
            final String literal = quoted != null && !descriptor.hasControlStringPattern()
                    ? quoted.replace("{0}", escaped)
                    : descriptor.stringLiteral(String.valueOf(value));
            final String wrapped = defaultForm(ModelDescriptor.DefaultForm.STRING, literal);
            return wrapped != null ? wrapped : literal;
        }
        if (ModelUtils.isLongSchema(unaliased)) {
            // An unformatted integer takes its own literal when the language types it apart (#270).
            final boolean apart = descriptor.unformattedInteger() != null
                    && NormalizeIntegerWidthRule.isUnformattedInteger(unaliased);
            return literalOf(descriptor, apart ? Literal.Kind.UNFORMATTED_INTEGER : Literal.Kind.INT64,
                    descriptor.groupDigits(String.valueOf(value)));
        }
        if (ModelUtils.isFloatSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.FLOAT32, String.valueOf(value));
        }
        if (ModelUtils.isDoubleSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.FLOAT64, String.valueOf(value));
        }
        if (ModelUtils.isNumberSchema(unaliased) || ModelUtils.isDecimalSchema(unaliased)) {
            // A format: decimal value is exact, so it takes the language's decimal form.
            if ("decimal".equals(unaliased.getFormat())) {
                final String decimal = ScalarDefaults.render(descriptor,
                        TypeNode.ScalarKind.DECIMAL, String.valueOf(value));
                if (decimal != null) {
                    return host.expandModelLayout(decimal);
                }
            }
            // A number with no format is declared as the language's number; where that is the double float,
            // its default is a float literal and not the exact decimal it would be parsed as.
            if (unaliased.getFormat() == null && descriptor.declaresScalar(TypeNode.ScalarKind.NUMBER)
                    && descriptor.declaresScalar(TypeNode.ScalarKind.FLOAT64)
                    && descriptor.scalarText(TypeNode.ScalarKind.NUMBER)
                            .equals(descriptor.scalarText(TypeNode.ScalarKind.FLOAT64))) {
                return literalOf(descriptor, Literal.Kind.FLOAT64, host.escapeText(String.valueOf(value)));
            }
            return literalOf(descriptor, Literal.Kind.DECIMAL, host.escapeText(String.valueOf(value)));
        }
        if (ModelUtils.isIntegerSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.INT32, descriptor.groupDigits(value.toString()));
        }
        if (ModelUtils.isBooleanSchema(unaliased)) {
            return literalOf(descriptor, Literal.Kind.BOOL,
                    Boolean.parseBoolean(value.toString()) ? host.trueLiteral() : host.falseLiteral());
        }
        return null;
    }

    /** The literal of a kind in the descriptor's pattern, or null when it declares none. */
    @Nullable
    private static String literalOf(final ModelDescriptor descriptor, final Literal.Kind kind, final String text) {
        final String pattern = descriptor.literal(kind);
        return pattern == null ? null : pattern.replace("{0}", text);
    }

    /**
     * A default form of the descriptor filled with its values in order ({@code {0}}, {@code {1}}),
     * or null for a language without a descriptor or without the form.
     */
    @Nullable
    private String defaultForm(final ModelDescriptor.DefaultForm form, final String... values) {
        final ModelDescriptor descriptor = host.descriptor();
        final String pattern = descriptor.defaultForm(form);
        return pattern == null ? null
                : ModelDescriptor.fill(host.expandModelLayout(shorter.getOrDefault(pattern, pattern)), values);
    }

    /** The separator of the elements of a container default. */
    private String defaultSeparator() {
        final ModelDescriptor descriptor = host.descriptor();
        return descriptor.defaultSeparator();
    }

    /**
     * Renders the schema default of an array or map ({@code type: object} with typed
     * {@code additionalProperties}) property as a literal of the language, so an optional
     * property that is absent from a payload decodes to its default like a scalar one (D225).
     * Each element is rendered by the language's own {@link #of} on the item
     * schema, so a leaf is written exactly as a scalar default of that type is; nested arrays
     * and maps recurse. A member of a referenced string enum, a {@code date} or
     * {@code date-time} and a referenced model render through {@link #formatEnumDefault},
     * {@link #formatDateDefault}, {@link #formatDateTimeDefault} and
     * {@link #formatModelDefault}. Anything else yields {@code null}, and the property keeps no
     * default: a union, and an inline enum the codegen property names no member for.
     *
     * @param schema the property schema
     * @return the literal, or {@code null} when the schema is no container with a default
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    String containerDefault(@Nullable final Schema schema) {
        if (schema == null) {
            return null;
        }
        final Schema resolved = ModelUtils.unaliasSchema(host.openAPI(), schema);
        if (resolved == null || resolved.getDefault() == null) {
            return null;
        }
        return containerLiteral(resolved, plainDefault(resolved.getDefault()), null);
    }

    /**
     * The literal of an array or map default for a property whose codegen property is known,
     * so an element that is an inline string enum can name its generated member (D225).
     *
     * @param property the codegen property the schema produced
     * @return the literal, or {@code null} when the property carries no container default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public String containerDefault(
            @Nullable final Schema schema, @Nullable final CodegenProperty property) {
        if (schema == null || property == null) {
            return null;
        }
        final Schema resolved = ModelUtils.unaliasSchema(host.openAPI(), schema);
        if (resolved == null || resolved.getDefault() == null) {
            return null;
        }
        final String enclosingWire = defaultOwnerWire.get();
        defaultOwnerWire.set(property.baseName);
        try {
            return containerLiteral(resolved, plainDefault(resolved.getDefault()), property);
        } finally {
            defaultOwnerWire.set(enclosingWire);
        }
    }


    /** Converts a parsed JSON default (a Jackson node or plain Java value) to plain Java values. */
    @Nullable
    static Object plainDefault(@Nullable final Object value) {
        if (value instanceof com.fasterxml.jackson.databind.JsonNode jsonNode) {
            return plainJson(jsonNode);
        }
        return value;
    }

    /**
     * Reads a JSON tree as plain values. A floating-point number is read as a
     * {@link java.math.BigDecimal}, so a decimal element keeps the digits the document holds
     * (a double would round them); an integral number is an {@code Integer}, a {@code Long} or
     * a {@code BigInteger}.
     */
    @Nullable
    private static Object plainJson(final com.fasterxml.jackson.databind.JsonNode node) {
        if (node.isObject()) {
            final Map<String, Object> object = new java.util.LinkedHashMap<>();
            node.properties().forEach(e -> object.put(e.getKey(), plainJson(e.getValue())));
            return object;
        }
        if (node.isArray()) {
            final List<Object> array = new ArrayList<>();
            node.forEach(element -> array.add(plainJson(element)));
            return array;
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isFloatingPointNumber()) {
            return node.decimalValue();
        }
        if (node.isIntegralNumber()) {
            return node.bigIntegerValue().bitLength() < 32 ? (Object) node.intValue()
                    : node.bigIntegerValue().bitLength() < 64 ? (Object) node.longValue()
                    : node.bigIntegerValue();
        }
        return null;
    }

    /**
     * The type of a list element as the model declares it: a free-form object nested in a container is a
     * map of the any type, not the type the language declares for a free-form field of its own, as
     * {@code ModelRenderer} prints it. A default typed by the field's own text would not fit the field.
     */
    @SuppressWarnings("rawtypes")
    private String elementTypeText(final Schema items) {
        final String text = host.typeText(items);
        final ModelDescriptor descriptor = host.descriptor();
        if (text.equals(descriptor.declaredFreeFormObject()) && !descriptor.freeFormObjectInContainers()) {
            return descriptor.mapPattern().replace("{0}", descriptor.scalarText(TypeNode.ScalarKind.ANY));
        }
        return text;
    }

    /** Renders {@code value} as a literal of {@code schema}, or {@code null} if unsupported. */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String containerLiteral(
            final Schema schema, @Nullable final Object value, @Nullable final CodegenProperty prop) {
        if (value == null) {
            return null;
        }
        final Schema resolved = ModelUtils.unaliasSchema(host.openAPI(), schema);
        if (ModelUtils.isArraySchema(resolved)) {
            if (!(value instanceof List)) {
                return null;
            }
            final Schema items = ModelUtils.getSchemaItems(resolved);
            final CodegenProperty itemsProp = prop == null ? null : prop.items;
            final List<String> elements = new ArrayList<>();
            for (final Object element : (List<Object>) value) {
                final String literal = containerLiteral(items, element, itemsProp);
                if (literal == null) {
                    return null;
                }
                elements.add(literal);
            }
            final String itemType = itemsProp != null && itemsProp.isEnum
                    && itemsProp.allowableValues != null
                    ? host.inlineEnumType(itemsProp, defaultOwnerWire.get()) : elementTypeText(items);
            return formatArrayDefault(resolved, itemType, elements);
        }
        if (ModelUtils.isMapSchema(resolved)) {
            final Object additional = resolved.getAdditionalProperties();
            if (!(value instanceof Map) || !(additional instanceof Schema<?> values)) {
                return null;
            }
            final List<Map.Entry<String, String>> entries = new ArrayList<>();
            final CodegenProperty valuesProp = prop == null ? null : prop.additionalProperties;
            for (final Map.Entry<Object, Object> entry : ((Map<Object, Object>) value).entrySet()) {
                final String key = of(
                        new io.swagger.v3.oas.models.media.StringSchema()
                                ._default(String.valueOf(entry.getKey())));
                final String literal = containerLiteral(values, entry.getValue(), valuesProp);
                if (key == null || literal == null) {
                    return null;
                }
                entries.add(Map.entry(key, literal));
            }
            return formatMapDefault(resolved, host.typeText(values), entries);
        }
        if (!unionVariants(resolved).isEmpty()) {
            return unionLiteral(resolved, value, prop == null ? null : prop.dataType);
        }
        final String referenced = referencedName(resolved);
        if (referenced != null) {
            return referencedLiteral(referenced, value);
        }
        if (ModelUtils.isDateSchema(resolved) || ModelUtils.isDateTimeSchema(resolved)) {
            return dateDefault(resolved, value);
        }
        if (ModelUtils.isStringSchema(resolved) && resolved.getEnum() != null
                && !resolved.getEnum().isEmpty()) {
            return inlineEnumLiteral(resolved, value, prop);
        }
        if ("decimal".equals(resolved.getFormat()) && value instanceof Number) {
            /* The parser may hand a number over as a double; its text is the spec's digits. */
            return formatDecimalDefault(new java.math.BigDecimal(String.valueOf(value)));
        }
        final boolean plainString = ModelUtils.isStringSchema(resolved)
                && (resolved.getEnum() == null || resolved.getEnum().isEmpty())
                && host.typeText(resolved).equals(
                        host.typeText(new io.swagger.v3.oas.models.media.StringSchema()));
        final boolean scalar = (ModelUtils.isIntegerSchema(resolved)
                        || ModelUtils.isNumberSchema(resolved)
                        || ModelUtils.isBooleanSchema(resolved))
                && (resolved.getEnum() == null || resolved.getEnum().isEmpty());
        if (examples && !plainString && value instanceof String && ModelUtils.isStringSchema(resolved)) {
            final Schema typed = new Schema<>();
            typed.setType("string");
            typed.setFormat(resolved.getFormat());
            typed.setDefault(value);
            return of(typed);
        }
        if (!plainString && !scalar) {
            return null;
        }
        if (plainString != (value instanceof String)) {
            return null;
        }
        final String own = formatScalarDefault(resolved, value);
        if (own != null) {
            return own;
        }
        final Schema leaf = new Schema<>();
        leaf.setType(ModelUtils.getType(resolved));
        final ModelDescriptor leafDescriptor = host.descriptor();
        // The copy is not the schema the integer rule rewrote, so an unformatted integer is told
        // apart again here: it keeps its 32-bit literal in a language that types it apart (#270).
        final boolean unformattedInteger = leafDescriptor.unformattedInteger() != null
                && NormalizeIntegerWidthRule.isUnformattedInteger(resolved);
        leaf.setFormat(unformattedInteger ? null : resolved.getFormat());
        leaf.setDefault(value);
        return of(leaf);
    }

    /**
     * The language's own literal for a scalar default, or null to use the shared literal. A
     * language whose number types cannot hold every value of a format (Node's {@code bigint} for
     * {@code int64}) overrides this; the shared literal is the default for all others.
     *
     * @param resolved the schema the default belongs to
     * @param value the default the spec gives
     * @return the literal, or null for the shared one
     */
    @Nullable
    String formatScalarDefault(final Schema<?> resolved, final Object value) {
        return null;
    }

    /** The member of the enum a property of a model declares inline, or null when it declares none. */
    @Nullable
    private String ownedEnumLiteral(
            final String modelType, final String property, final Schema<?> schema, @Nullable final Object value) {
        if (schema.get$ref() != null || schema.getEnum() == null || !(value instanceof String wire)) {
            return null;
        }
        final String type = host.ownedEnumType(modelType, property);
        final String member = host.ownedEnumMember(modelType, property, wire);
        return type == null || member == null ? null : formatEnumDefault(type, member);
    }

    /** A model named in a default: its reference when the descriptor declares types, else its name. */
    private String defaultTypeReference(final String type) {
        final ModelDescriptor descriptor = host.descriptor();
        return descriptor.declaresTypes()
                ? DescriptorTypes.modelReference(type, descriptor, host.modelPackage()) : type;
    }

    /**
     * The member of an inline string enum that an element default names: the generated enum's
     * type and the member the wire value maps to (D225). Null when the value is not one of the
     * enum's values or the codegen property carries no enum for it.
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String inlineEnumLiteral(
            final Schema resolved, @Nullable final Object value, @Nullable final CodegenProperty prop) {
        if (prop == null || !(value instanceof String wire)
                || !resolved.getEnum().contains(value) || prop.allowableValues == null
                || !(prop.allowableValues.get("enumVars") instanceof List)) {
            return null;
        }
        for (final Object entry : (List<Object>) prop.allowableValues.get("enumVars")) {
            if (entry instanceof Map && wire.equals(((Map<String, Object>) entry).get("wire"))) {
                Object name = host.declaredInlineEnumMember(defaultOwnerWire.get(), wire);
                if (name == null) {
                    name = ((Map<String, Object>) entry).get("name");
                }
                if (name == null || String.valueOf(name).isEmpty()) {
                    /* Dart names its variants in lower case. */
                    name = ((Map<String, Object>) entry).get("nameLowercase");
                }
                if (name == null || String.valueOf(name).isEmpty() || prop.datatypeWithEnum == null) {
                    /* The language names no member for this enum (dart types an array of inline
                     * enum as one enum), so the element has no literal and the default is dropped. */
                    return null;
                }
                return formatEnumDefault(host.inlineEnumType(prop, defaultOwnerWire.get()), String.valueOf(name));
            }
        }
        return null;
    }

    /**
     * The branches of a union: its {@code oneOf}, else its {@code anyOf}. Empty when the schema is
     * no union.
     */
    @SuppressWarnings({"rawtypes", "unchecked"})
    static List<Schema> unionVariants(@Nullable final Schema schema) {
        if (schema == null) {
            return List.of();
        }
        if (schema.getOneOf() != null && !schema.getOneOf().isEmpty()) {
            return schema.getOneOf();
        }
        if (schema.getAnyOf() != null && !schema.getAnyOf().isEmpty()) {
            return schema.getAnyOf();
        }
        return List.of();
    }

    /**
     * Renders a union default (D235). The value must match exactly one branch: a discriminator
     * picks the branch its tag names, otherwise the branch is the only one whose JSON type or enum
     * accepts the value. A value that matches no branch or several is dropped with a warning, as
     * is a branch the value cannot be rendered as. The branch's literal is wrapped by
     * {@link #formatUnionDefault}.
     *
     * @param union     the union schema (oneOf or anyOf)
     * @param value     the default as plain values
     * @param unionType the language's type name of the union
     * @return the literal, or {@code null} when the default is dropped
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    String unionLiteral(
            final Schema union, @Nullable final Object value, @Nullable final String unionType) {
        if (value == null || unionType == null) {
            return null;
        }
        final List<Schema> variants = unionVariants(union);
        final Integer branch = matchedUnionBranch(union, value);
        if (branch == null) {
            LOG.warn("The default {} of union {} matches no single branch, so it is dropped",
                    value, unionType);
            return null;
        }
        final Schema variant = variants.get(branch);
        final String literal = containerLiteral(variant, value, null);
        if (examples && host.isTypeAlias(unionType)) {
            return literal;
        }
        /* A reference to a scalar alias names no model: the branch is the scalar the alias stands for. */
        final Schema aliased = variant.get$ref() == null ? null
                : ModelUtils.getSchema(host.openAPI(), ModelUtils.getSimpleRef(variant.get$ref()));
        final String branchType = variant.get$ref() != null
                && !(aliased != null && isScalarAlias(aliased))
                ? host.toModelName(ModelUtils.getSimpleRef(variant.get$ref()))
                : host.typeText(aliased != null ? aliased : variant);
        final String wrapped = literal == null ? null
                : formatUnionDefault(unionType, branch, branchType, literal,
                        union.getOneOf() == null || union.getOneOf().isEmpty());
        if (wrapped == null) {
            LOG.warn("The default {} of union {} cannot be written as branch {}, so it is dropped",
                    value, unionType, branchType);
        }
        return wrapped;
    }

    /** True when a component is a plain scalar (no enum, no members): a reference to it names no model. */
    @SuppressWarnings("rawtypes")
    private static boolean isScalarAlias(final Schema schema) {
        return schema.getEnum() == null
                && (schema.getProperties() == null || schema.getProperties().isEmpty())
                && !ModelUtils.isComposedSchema(schema)
                && (ModelUtils.isStringSchema(schema) || ModelUtils.isIntegerSchema(schema)
                        || ModelUtils.isNumberSchema(schema) || ModelUtils.isBooleanSchema(schema));
    }

    /**
     * The index of the one branch a union default matches, or {@code null} when none or several
     * do.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private Integer matchedUnionBranch(final Schema union, final Object value) {
        final List<Schema> variants = unionVariants(union);
        final io.swagger.v3.oas.models.media.Discriminator discriminator = union.getDiscriminator();
        if (discriminator != null && discriminator.getPropertyName() != null) {
            if (!(value instanceof Map)) {
                return null;
            }
            final Object tag = ((Map<?, ?>) value).get(discriminator.getPropertyName());
            if (!(tag instanceof String string)) {
                return null;
            }
            final String mapped = discriminator.getMapping() == null
                    ? null : discriminator.getMapping().get(tag);
            final String target = mapped == null
                    ? string : ModelUtils.getSimpleRef(mapped);
            for (int index = 0; index < variants.size(); index++) {
                final Schema variant = variants.get(index);
                if (variant.get$ref() != null
                        && target.equals(ModelUtils.getSimpleRef(variant.get$ref()))) {
                    return index;
                }
            }
            return null;
        }
        Integer found = null;
        for (int index = 0; index < variants.size(); index++) {
            if (acceptsDefault(variants.get(index), value)) {
                if (found != null) {
                    return null;
                }
                found = index;
            }
        }
        return found;
    }

    /** Whether a union branch accepts a default value by its JSON type or its enum. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private boolean acceptsDefault(final Schema variant, final Object value) {
        final Schema resolved = variant.get$ref() == null ? variant
                : ModelUtils.getSchema(host.openAPI(), ModelUtils.getSimpleRef(variant.get$ref()));
        if (resolved == null) {
            return false;
        }
        if (resolved.getEnum() != null && !resolved.getEnum().isEmpty()) {
            return resolved.getEnum().stream().anyMatch(member -> member.equals(value));
        }
        if (ModelUtils.isComposedSchema(resolved)) {
            return false;
        }
        if (ModelUtils.isStringSchema(resolved)) {
            return value instanceof String;
        }
        if (ModelUtils.isIntegerSchema(resolved)) {
            return value instanceof Integer || value instanceof Long
                    || value instanceof java.math.BigInteger;
        }
        if (ModelUtils.isNumberSchema(resolved)) {
            return value instanceof Number;
        }
        if (ModelUtils.isBooleanSchema(resolved)) {
            return value instanceof Boolean;
        }
        if (ModelUtils.isArraySchema(resolved)) {
            return value instanceof List;
        }
        return value instanceof Map && (ModelUtils.isMapSchema(resolved)
                || ModelUtils.isObjectSchema(resolved) || resolved.getProperties() != null);
    }

    /**
     * Wraps the literal of the matched branch as the language's union type (D235). The default
     * writes nothing, so a language opts in by overriding this; a union whose branch cannot be
     * built as a literal of the union stays dropped.
     *
     * @param unionType  the language's type name of the union
     * @param branch     the index of the matched branch in the union's {@code oneOf} or
     *                   {@code anyOf}
     * @param branchType the language's type name of the matched branch
     * @param literal    the branch's default rendered as a literal of its type
     * @param anyOf      true when the union is an {@code anyOf}; a language whose {@code oneOf} and
     *                   {@code anyOf} are different shapes (Rust: an enum and a struct of options)
     *                   overrides this form, and the default delegates to the four-argument hook
     * @return the literal of the union, or {@code null} when the language writes no such default
     */
    @Nullable
    public String formatUnionDefault(
            final String unionType,
            final int branch,
            final String branchType,
            final String literal,
            final boolean anyOf) {
        final ModelDescriptor descriptor = host.descriptor();
        if (anyOf && descriptor.defaultForm(ModelDescriptor.DefaultForm.INCLUSIVE_UNION) != null
                && (!descriptor.inclusiveUnionDefaultNeedsModelVariant() || namesAModelVariant(unionType))) {
            return unionForm(ModelDescriptor.DefaultForm.INCLUSIVE_UNION, unionType, branchType, literal);
        }
        return formatUnionDefault(unionType, branch, branchType, literal);
    }

    @SuppressWarnings("rawtypes")
    private boolean namesAModelVariant(final String unionType) {
        for (final Map.Entry<String, Schema> entry : ModelUtils.getSchemas(host.openAPI()).entrySet()) {
            final List<?> variants = entry.getValue().getAnyOf();
            if (variants == null || !unionType.equals(host.toModelName(entry.getKey()))) {
                continue;
            }
            for (final Object variant : variants) {
                final String ref = ((Schema) variant).get$ref();
                final Schema target = ref == null
                        ? null : ModelUtils.getSchema(host.openAPI(), ModelUtils.getSimpleRef(ref));
                if (target != null && (ModelUtils.isObjectSchema(target)
                        || target.getProperties() != null || ModelUtils.isComposedSchema(target))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * A union default in the descriptor's form: {@code {0}} the union's type, {@code {1}} the branch
     * literal, {@code {2}} the branch's type, {@code {3}} that type with a lower-case first letter,
     * {@code {4}} the name of the branch's variant and {@code {5}} that name in snake case.
     */
    @Nullable
    private String unionForm(final ModelDescriptor.DefaultForm form, final String unionType,
            final String branchType, final String literal) {
        final ModelDescriptor descriptor = host.descriptor();
        final String pattern = defaultForm(form);
        if (pattern == null || !DescriptorTypes.wrapsUnionDefault(descriptor, branchType)) {
            return null;
        }
        /* {2} is the raw type of the branch (Swift's fromString); {3} is the same name in field casing,
         * which Dart's named constructor takes (string, int). */
        final String lowered = branchType.isEmpty()
                ? branchType : Character.toLowerCase(branchType.charAt(0)) + branchType.substring(1);
        final String fieldCased = NamePipeline.escapeReserved(lowered, ModelDescriptor.CasingKind.FIELD, descriptor);
        final String variant = descriptor.variantBaseName(branchType);
        return ModelDescriptor.fill(pattern, unionType, literal, branchType, fieldCased, variant,
                NamingConvention.SNAKE_CASE.apply(variant));
    }

    /** The union default of a language whose {@code oneOf} and {@code anyOf} share one shape. */
    @Nullable
    public String formatUnionDefault(
            final String unionType, final int branch, final String branchType, final String literal) {
        return unionForm(ModelDescriptor.DefaultForm.UNION, unionType, branchType, literal);
    }

    /**
     * The component name a schema references, directly or through a one-element {@code allOf}
     * (the normaliser's spelling of a {@code $ref} with siblings), or {@code null}.
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static String referencedName(final Schema schema) {
        String ref = schema.get$ref();
        if (ref == null && schema.getAllOf() != null && schema.getAllOf().size() == 1
                && schema.getAllOf().getFirst() instanceof Schema) {
            ref = ((Schema) schema.getAllOf().getFirst()).get$ref();
        }
        return ref == null ? null : ModelUtils.getSimpleRef(ref);
    }

    /**
     * Renders an element of a container default that is a referenced component: a member of
     * a string enum through {@link #formatEnumDefault}, or a model built from the JSON object
     * through {@link #formatModelDefault}. A primitive alias renders as its target type.
     */
    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private String referencedLiteral(final String name, final Object value) {
        final Schema declared = host.openAPI() == null ? null : ModelUtils.getSchema(host.openAPI(), name);
        if (declared == null) {
            return null;
        }
        final Schema target = examples ? MergedSchemas.of(host.openAPI(), declared) : declared;
        if (!unionVariants(target).isEmpty()) {
            return unionLiteral(target, value, host.toModelName(name));
        }
        if (target.getEnum() != null && !target.getEnum().isEmpty()) {
            if (!ModelUtils.isStringSchema(target) || !(value instanceof String string)
                    || !target.getEnum().contains(value)) {
                return null;
            }
            return formatEnumDefault(
                    host.toModelName(name), host.enumMemberName(target, string));
        }
        if (ModelUtils.isComposedSchema(target) || ModelUtils.isMapSchema(target)
                || target.getProperties() == null || target.getProperties().isEmpty()) {
            /* A union or a free-form object has no constructor to write; an alias of a
             * primitive or container is written as its target. */
            if (ModelUtils.isComposedSchema(target) || ModelUtils.isObjectSchema(target)
                    || ModelUtils.isMapSchema(target)) {
                return null;
            }
            return containerLiteral(target, value, null);
        }
        if (!(value instanceof Map)) {
            return null;
        }
        final Map<String, Object> object = (Map<String, Object>) value;
        final Map<String, Schema> properties = target.getProperties();
        if (!properties.keySet().containsAll(object.keySet())) {
            return null;
        }
        final List<String> required =
                target.getRequired() == null ? List.of() : target.getRequired();
        final List<ModelDefaultField> fields = new ArrayList<>();
        for (final Map.Entry<String, Schema> property : properties.entrySet()) {
            final String key = property.getKey();
            final boolean isRequired = required.contains(key);
            if (!object.containsKey(key)) {
                if (isRequired) {
                    return null;
                }
                continue;
            }
            final String owned = examples
                    ? ownedEnumLiteral(host.toModelName(name), key, property.getValue(), object.get(key)) : null;
            final String literal = owned != null ? owned : containerLiteral(property.getValue(), object.get(key), null);
            if (literal == null) {
                return null;
            }
            final String argument = examples ? host.argumentName(key) : host.toVarName(key);
            if (argument == null) {
                return null;
            }
            fields.add(new ModelDefaultField(argument, isRequired, literal));
        }
        final ModelDescriptor descriptor = host.descriptor();
        if (!required.isEmpty() && descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_ZERO) != null) {
            /* The constructor takes the required values in the form the field holds, so the default
             * starts from the zero value and sets every field through its setter. */
            final StringBuilder literal = new StringBuilder(defaultForm(
                    ModelDescriptor.DefaultForm.MODEL_ZERO, defaultTypeReference(host.toModelName(name))));
            for (final ModelDefaultField field : fields) {
                literal.append(defaultForm(
                        ModelDescriptor.DefaultForm.MODEL_CHAINED_FIELD, field.varName, field.literal));
            }
            return literal.toString();
        }
        return formatModelDefault(host.toModelName(name), fields);
    }

    /**
     * Renders a {@code decimal} element of a container default as the language's exact decimal
     * value. The default writes the scalar literal of the element, which is the language's
     * {@link #of} of a decimal leaf.
     *
     * @param value the exact value the spec wrote
     * @return the literal, or {@code null} when the language writes no decimal default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public String formatDecimalDefault(final java.math.BigDecimal value) {
        final ModelDescriptor descriptor = host.descriptor();
        if (!descriptor.decimalElementDefaults()) {
            // A language whose decimal takes no element literal writes no decimal element default (D225).
            return null;
        }
        final String decimal = defaultForm(ModelDescriptor.DefaultForm.DECIMAL, value.toPlainString());
        if (decimal != null) {
            return decimal;
        }
        /* A literal that only prints the digits holds a float, not an exact decimal, so only a
         * wrapping literal (Decimal("1.5")) is the element's value. */
        final String declared = descriptorLiteral(Literal.Kind.DECIMAL, value.toPlainString());
        if (declared != null && !declared.equals(value.toPlainString())) {
            return declared;
        }
        final Schema leaf = new Schema<>();
        leaf.setType("number");
        leaf.setFormat("decimal");
        leaf.setDefault(value);
        return of(leaf);
    }

    /** Renders a {@code date} or {@code date-time} default through the language's hook. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String dateDefault(final Schema schema, final Object value) {
        final boolean dateTime = ModelUtils.isDateTimeSchema(schema);
        final String wire;
        if (value instanceof java.util.Date date) {
            final java.time.Instant instant = date.toInstant();
            wire = dateTime
                    ? instant.atOffset(java.time.ZoneOffset.UTC).toString()
                    : instant.atOffset(java.time.ZoneOffset.UTC).toLocalDate().toString();
        } else if (value instanceof java.time.OffsetDateTime) {
            wire = value.toString();
        } else if (value instanceof String string) {
            wire = string;
        } else {
            return null;
        }
        try {
            if (dateTime) {
                return formatDateTimeDefault(java.time.OffsetDateTime.parse(wire));
            }
            return formatDateDefault(java.time.LocalDate.parse(wire));
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /**
     * Renders the default of a {@code date} or {@code date-time} scalar schema as the
     * language's native value (D225), or {@code null} when the schema is neither or has no
     * valid default. Each language's {@code toDefaultValue} calls this first.
     *
     * @param schema the resolved property schema
     * @return the literal, or {@code null}
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    private String toDateDefaultValue(@Nullable final Schema schema) {
        if (schema == null || schema.getDefault() == null
                || !(ModelUtils.isDateSchema(schema) || ModelUtils.isDateTimeSchema(schema))) {
            return null;
        }
        return dateDefault(schema, schema.getDefault());
    }

    /**
     * Renders a member of a referenced string enum inside a container default, written as the
     * language writes the scalar default of a property of that enum type.
     *
     * @param enumType the enum's type name
     * @param member   the generated member name
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    public String formatEnumDefault(final String enumType, final String member) {
        final ModelDescriptor descriptor = host.descriptor();
        final String spelled = descriptor.enumMemberSpelling() == ModelDescriptor.EnumMemberSpelling.LOWER_CASE
                ? member.toLowerCase(Locale.ROOT) : member;
        return defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER, defaultTypeReference(enumType), spelled);
    }

    /**
     * Renders a {@code date} default as the language's native date value.
     *
     * @param date the parsed date
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    public String formatDateDefault(final java.time.LocalDate date) {
        final String literal = descriptorLiteral(Literal.Kind.DATE, date.toString());
        return literal != null ? literal : defaultForm(ModelDescriptor.DefaultForm.DATE, date.toString(),
                Integer.toString(date.getYear()), Integer.toString(date.getMonthValue()),
                Integer.toString(date.getDayOfMonth()));
    }

    /**
     * Renders a {@code date-time} default as the language's native date-time value.
     *
     * @param dateTime the parsed instant with its offset
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    public String formatDateTimeDefault(final java.time.OffsetDateTime dateTime) {
        final String element = elementDateTimeDefault(dateTime);
        if (element != null) {
            return element;
        }
        final String literal = descriptorLiteral(Literal.Kind.DATE_TIME,
                dateTime.format(ModelRenderer.MILLISECONDS));
        if (literal != null) {
            return literal;
        }
        // {1} is the instant as seconds since the Unix epoch, with no trailing zeros.
        final java.math.BigDecimal seconds = java.math.BigDecimal.valueOf(dateTime.toEpochSecond())
                .add(java.math.BigDecimal.valueOf(dateTime.getNano(), 9))
                .stripTrailingZeros();
        final Object[] parts = {dateTime.toString(), seconds.toPlainString(), dateTime.getYear(),
            dateTime.getMonthValue(), dateTime.getDayOfMonth(), dateTime.getHour(), dateTime.getMinute(),
            dateTime.getSecond(), dateTime.getNano(), dateTime.getOffset().getTotalSeconds()};
        final String[] args = Arrays.stream(parts).map(String::valueOf).toArray(String[]::new);
        final String offset = dateTime.getOffset().getTotalSeconds() == 0
                ? null : defaultForm(ModelDescriptor.DefaultForm.DATE_TIME_OFFSET, args);
        return offset != null ? offset : defaultForm(ModelDescriptor.DefaultForm.DATE_TIME, args);
    }

    @Nullable
    private String elementDateTimeDefault(final java.time.OffsetDateTime dateTime) {
        final int offset = dateTime.getOffset().getTotalSeconds();
        if (offset == 0) {
            return defaultForm(ModelDescriptor.DefaultForm.ELEMENT_DATE_TIME, dateTime.toLocalDate().toString(),
                    String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", dateTime.getHour(), dateTime.getMinute(),
                            dateTime.getSecond(), dateTime.getNano() / 1_000_000));
        }
        final int micros = dateTime.getNano() / 1_000_000 * 1000;
        final Object[] parts = {dateTime.getYear(), dateTime.getMonthValue(), dateTime.getDayOfMonth(),
            dateTime.getHour(), dateTime.getMinute(), dateTime.getSecond(), micros, offset};
        return defaultForm(ModelDescriptor.DefaultForm.ELEMENT_DATE_TIME_OFFSET,
                Arrays.stream(parts).map(String::valueOf).toArray(String[]::new));
    }

    /**
     * Renders a model inside a container default from the properties the JSON object sets, in
     * the order the schema declares them; a property the object leaves out keeps the model's
     * own default.
     *
     * @param modelType the model's type name
     * @param fields    each property the object sets, rendered as a literal
     * @return the literal, or {@code null} when the language writes no such default
     */
    @Nullable
    public String formatModelDefault(
            final String modelType, final List<ModelDefaultField> fields) {
        final ModelDescriptor descriptor = host.descriptor();
        if (fields.isEmpty() && descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_EMPTY) != null) {
            return defaultForm(ModelDescriptor.DefaultForm.MODEL_EMPTY, modelType);
        }
        final List<String> setters = new ArrayList<>();
        final StringBuilder chained = new StringBuilder();
        final List<ModelDefaultField> ordered = new ArrayList<>(fields);
        if (descriptor.requiredArgumentsFirst()) {
            // A stable sort: the required fields in declared order, then the optional ones.
            ordered.sort((a, b) -> Boolean.compare(!a.required, !b.required));
        }
        final boolean chains = descriptor.defaultForm(ModelDescriptor.DefaultForm.MODEL_CHAINED_FIELD) != null;
        for (final ModelDefaultField field : ordered) {
            if (chains && !field.required) {
                final String bare = field.varName.startsWith(descriptor.escapeText())
                        ? field.varName.substring(descriptor.escapeText().length()) : field.varName;
                chained.append(defaultForm(ModelDescriptor.DefaultForm.MODEL_CHAINED_FIELD, bare, field.literal));
                continue;
            }
            final String setter = defaultForm(ModelDescriptor.DefaultForm.MODEL_FIELD, field.varName, field.literal);
            if (setter == null) {
                return null;
            }
            setters.add(setter);
        }
        final String model = defaultForm(ModelDescriptor.DefaultForm.MODEL, defaultTypeReference(modelType),
                String.join(descriptor.modelFieldSeparator(), setters),
                host.moduleName());
        return model == null ? null : model + chained;
    }

    /** One property of a model written inside a container default (D225). */
    public static final class ModelDefaultField {
        /** The property's name in the language. */
        public final String varName;
        /** Whether the schema requires the property. */
        public final boolean required;
        /** The property's value rendered as a literal of its type. */
        public final String literal;

        public ModelDefaultField(final String varName, final boolean required, final String literal) {
            this.varName = varName;
            this.required = required;
            this.literal = literal;
        }
    }

    /**
     * Renders an array default from its rendered elements. The default writes nothing, so a
     * language opts in to container defaults (D225) by overriding this and
     * {@link #formatMapDefault}.
     *
     * @param schema   the array schema
     * @param itemType the declared type of an element
     * @param elements each element rendered as a literal
     * @return the literal, or {@code null} when the language writes no container default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public String formatArrayDefault(
            final Schema schema, final String itemType, final List<String> elements) {
        final String joined = String.join(defaultSeparator(), elements);
        if (elements.size() > 1 && elements.stream().anyMatch(each -> each.contains("("))) {
            final String wrapped = defaultForm(Boolean.TRUE.equals(schema.getUniqueItems())
                    ? ModelDescriptor.DefaultForm.SET_OF_CALLS : ModelDescriptor.DefaultForm.LIST_OF_CALLS,
                    String.join(",\n        ", elements), itemType);
            if (wrapped != null) {
                return wrapped;
            }
        }
        if (Boolean.TRUE.equals(schema.getUniqueItems())) {
            final String emptySet = defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET);
            if (elements.isEmpty() && emptySet != null) {
                return emptySet;
            }
            final String set = defaultForm(ModelDescriptor.DefaultForm.SET, joined, itemType);
            if (set != null) {
                return set;
            }
        }
        return defaultForm(ModelDescriptor.DefaultForm.LIST, joined, itemType);
    }

    /**
     * Renders a map default from its rendered entries, keys first, in the order the
     * specification writes them.
     *
     * @param schema    the map schema
     * @param valueType the declared type of a value
     * @param entries   each key and value rendered as literals
     * @return the literal, or {@code null} when the language writes no container default
     */
    @Nullable
    @SuppressWarnings("rawtypes")
    public String formatMapDefault(
            final Schema schema,
            final String valueType,
            final List<Map.Entry<String, String>> entries) {
        final String empty = defaultForm(ModelDescriptor.DefaultForm.EMPTY_MAP);
        if (entries.isEmpty() && empty != null) {
            return empty;
        }
        final List<String> pairs = new ArrayList<>();
        for (final Map.Entry<String, String> entry : entries) {
            final String pair = defaultForm(ModelDescriptor.DefaultForm.MAP_ENTRY, entry.getKey(), entry.getValue());
            if (pair == null) {
                return null;
            }
            pairs.add(pair);
        }
        final String emptyMap = pairs.isEmpty() ? defaultForm(ModelDescriptor.DefaultForm.EMPTY_MAP) : null;
        return emptyMap != null ? emptyMap
                : defaultForm(ModelDescriptor.DefaultForm.MAP, String.join(defaultSeparator(), pairs), valueType);
    }

    /** The literal of a kind in the descriptor's pattern, or null when it declares none. */
    @Nullable
    private String descriptorLiteral(final Literal.Kind kind, final String value) {
        return literalOf(host.descriptor(), kind, value);
    }
}
