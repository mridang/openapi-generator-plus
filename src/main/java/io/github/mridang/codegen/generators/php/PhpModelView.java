package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelSentence;
import io.github.mridang.codegen.generators.model.Shape;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the model templates of PHP print, as values and lists: every choice between two forms of a class,
 * a property or a doc comment is taken here, and a list that may be empty stands for each optional block.
 */
final class PhpModelView {

    private final DecidedModel view;
    private final DocText text;
    private final String invokerPackage;

    private PhpModelView(final DecidedModel view, final DocText text, final String invokerPackage) {
        this.view = view;
        this.text = text;
        this.invokerPackage = invokerPackage;
    }

    /**
     * Puts the view of a model at {@code vendorExtensions.phpModel}.
     *
     * @param model the model, with its decided view attached; one without a view gets nothing
     * @param text the doc comment text rules of the language
     * @param invokerPackage the namespace of the client's own classes
     */
    static void attach(final CodegenModel model, final DocText text, final String invokerPackage) {
        final Object decided = model.vendorExtensions.get("decided");
        if (decided instanceof DecidedModel decidedModel) {
            model.vendorExtensions.put("phpModel", new PhpModelView(decidedModel, text, invokerPackage).of(model));
        }
    }

    private Map<String, Object> of(final CodegenModel model) {
        final Map<String, Object> out = new HashMap<>();
        final boolean enumeration = view.enumeration();
        final boolean positional = !enumeration && view.positional();
        final boolean classLike = !enumeration && !positional;
        final boolean exclusive = classLike && view.exclusiveUnion();
        final boolean inclusive = classLike && view.inclusiveUnion();
        out.put("enumerations", enumeration
                ? List.of(enumeration(view, text, description(model,
                        ModelSentence.ENUMERATION.about(model.classname))))
                : List.of());
        out.put("tuples", positional ? List.of(tuple(model)) : List.of());
        final Map<String, Object> form = new HashMap<>();
        if (classLike) {
            form.put("exclusiveUnions", exclusive ? List.of(exclusiveUnion(model)) : List.of());
            form.put("inclusiveUnions", inclusive ? List.of(inclusiveUnion(model)) : List.of());
            form.put("objects", !exclusive && !inclusive ? List.of(object(model)) : List.of());
        }
        out.put("classes", OptionalBlock.of(classLike ? form : null));
        return out;
    }

    private String description(final CodegenModel model, final String otherwise) {
        return model.description == null || model.description.isEmpty() ? otherwise : text.comment(model.description);
    }

    /**
     * What an enum declares, for a model that is one and for the enum of an inline property.
     *
     * @param view the decided enum
     * @param text the doc comment text rules of the language
     * @param doc the summary line of the enum's doc comment
     * @return the values of the enum partials
     */
    static Map<String, Object> enumeration(final DecidedModel view, final DocText text, final String doc) {
        final boolean backed = view.backedEnum();
        final String rawType = Objects.toString(view.rawType(), "");
        final List<Map<String, Object>> members = new ArrayList<>();
        final List<Map<String, Object>> matches = new ArrayList<>();
        for (final DecidedModel.Member member : view.members()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("name", member.name());
            row.put("docs", OptionalBlock.of(member.doc() == null
                    ? null
                    : text.comment(text.singleLine(DocText.Unescape.DOUBLE_QUOTED.apply(member.doc())))));
            row.put("values", OptionalBlock.of(backed ? member.literal() : null));
            members.add(row);
            matches.add(Map.of("name", member.name(), "literal", Objects.toString(member.literal(), "")));
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("enumDoc", doc);
        out.put("enumName", view.typeName());
        out.put("backings", OptionalBlock.of(backed ? rawType : null));
        out.put("members", members);
        out.put("unbacked", OptionalBlock.of(backed ? null : Map.of("rawType", rawType, "matches", matches)));
        return out;
    }

    private Map<String, Object> tuple(final CodegenModel model) {
        final List<Map<String, Object>> elements = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            elements.add(Map.of(
                    "nullMark", field.nullable() ? "?" : "",
                    "valueTypeText", Objects.toString(field.valueTypeText(), ""),
                    "parameterType", Objects.toString(field.parameterType(), ""),
                    "argName", Objects.toString(field.argName(), "")));
        }
        return Map.of(
                "tupleDoc", description(model, model.classname
                        + " is a fixed-length tuple, written as a JSON array of its elements in order."),
                "elements", elements,
                "arity", view.arity());
    }

    /**
     * The doc comment of a class: its description, its deprecation and its external documentation,
     * whichever it has; empty when it has none of them.
     */
    private List<Map<String, Object>> classDocs(final CodegenModel model) {
        final String description =
                model.description == null || model.description.isEmpty() ? null : text.comment(model.description);
        final ExternalDocumentation external = model.externalDocumentation;
        final boolean deprecated = view.notedDeprecated();
        if (description == null && external == null && !deprecated) {
            return List.of();
        }
        final Map<String, Object> doc = new HashMap<>();
        String paragraph = null;
        String summary = null;
        if (description != null) {
            if (deprecated || external != null) {
                paragraph = description;
            } else {
                summary = description;
            }
        }
        doc.put("paragraphs", OptionalBlock.of(paragraph));
        doc.put("summaries", OptionalBlock.of(summary));
        doc.put("deprecations", OptionalBlock.when(deprecated));
        doc.put("sees", OptionalBlock.of(external == null
                ? null
                : Map.of("url", text.comment(Objects.toString(external.getUrl(), "")),
                        "about", text.comment(external.getDescription() != null
                                ? external.getDescription()
                                : Objects.toString(model.description, "")))));
        return List.of(doc);
    }

    /**
     * The typed factory, test and reader of each variant. The shared layer leaves the second of two
     * variants with one PHP type without a test; it is numbered from 2 here, as in every SDK.
     */
    private List<Map<String, Object>> accessors() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Map<String, DecidedModel.Variant> firstOfType = new HashMap<>();
        final Map<String, Integer> repeats = new HashMap<>();
        for (final DecidedModel.Variant variant : view.variants()) {
            final String type = Objects.toString(variant.typeText(), "");
            if (variant.test() != null) {
                firstOfType.putIfAbsent(type, variant);
            }
            final DecidedModel.Variant tested = firstOfType.get(type);
            if (tested != null) {
                final int position = repeats.merge(type, 1, Integer::sum);
                final String kind = Objects.toString(tested.label(), "");
                out.add(Map.of(
                        "kind", kind,
                        "label", kind + (position == 1 ? "" : position),
                        "nativeType", Objects.toString(tested.nativeType(), ""),
                        "test", Objects.toString(tested.test(), "")));
            }
        }
        return out;
    }

    /**
     * The PHP types the variants of a union decode to, as an array literal the serializer compares the
     * held value with, or {@code null} when a variant has a type that no such name tells apart.
     */
    private String variantTypes() {
        final Set<String> literals = new LinkedHashSet<>();
        final Set<String> tested = new HashSet<>();
        for (final DecidedModel.Variant variant : view.variants()) {
            final String type = Objects.toString(variant.typeText(), "");
            final Shape shape = variant.shape();
            if (variant.test() != null) {
                tested.add(type);
                final String nativeType = Objects.toString(variant.nativeType(), "");
                literals.add(nativeType.startsWith("\\") ? nativeType + "::class" : "'" + nativeType + "'");
            } else if (shape != null && shape.list()) {
                literals.add("\\Ds\\Vector::class");
                literals.add("\\Ds\\Set::class");
            } else if (!tested.contains(type)) {
                return "null";
            }
        }
        return "[" + String.join(", ", literals) + "]";
    }

    /** The argument that has a union with a password variant show the string it holds as the placeholder. */
    private String secretArgument() {
        final boolean secret = view.variants().stream()
                .map(DecidedModel.Variant::shape)
                .anyMatch(shape -> shape != null && shape.password());
        return secret ? ", true" : "";
    }

    private List<Map<String, Object>> mappings() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Mapping mapping : view.allMapping()) {
            /* A variant that is no model is decoded by the serializer as a plain object. */
            final String reference = mapping.plain()
                    ? "'object'"
                    : Objects.toString(mapping.typeName(), "") + "::class";
            out.add(Map.of(
                    "valueLiteral", mapping.valueLiteral(),
                    "reference", reference,
                    "separator", mapping.last() ? "" : ","));
        }
        return out;
    }

    private Map<String, Object> exclusiveUnion(final CodegenModel model) {
        final boolean byMapping = view.discriminatedByMapping();
        final Map<String, Object> out = new HashMap<>();
        out.put("classDocs", classDocs(model));
        out.put("accessors", accessors());
        out.put("variantTypes", variantTypes());
        out.put("secretArgument", secretArgument());
        out.put("mappingTables", OptionalBlock.of(byMapping
                ? Map.of("propertyLiteral", view.discriminatorLiteral(), "mappings", mappings())
                : null));
        out.put("candidateSets", OptionalBlock.of(byMapping ? null : candidates()));
        final String fallback = view.discriminatorDefault();
        out.put("defaultBuilds", OptionalBlock.of(byMapping && fallback != null
                ? Map.of("className", fallback,
                        "mappedDefaults", OptionalBlock.when(view.mapped()),
                        "unmappedDefaults", OptionalBlock.when(!view.mapped()))
                : null));
        out.put("strictBuilds", OptionalBlock.when(byMapping && fallback == null));
        out.put("resolvedBuilds", OptionalBlock.when(!byMapping));
        return out;
    }

    private Map<String, Object> candidates() {
        final List<String> kinds = new ArrayList<>();
        final List<Map<String, Object>> candidates = new ArrayList<>();
        for (final DecidedModel.Variant variant : view.variants()) {
            if (variant.bytesKind() != null) {
                kinds.add(variant.bytesKind());
            }
            final Shape shape = variant.shape();
            final boolean bytes = shape != null && shape.bytes();
            final boolean list = shape != null && !bytes && shape.list();
            final Shape item = list ? Objects.requireNonNull(shape).item() : null;
            final boolean byteList = item != null && item.bytes();
            final String declared = Objects.toString(variant.declaredText(), "");
            candidates.add(Map.of(
                    "byteScalars", OptionalBlock.when(bytes),
                    "byteLists", OptionalBlock.when(byteList),
                    "lists", OptionalBlock.of(list && !byteList ? declared : null),
                    "plains", OptionalBlock.of(!bytes && !list ? declared : null)));
        }
        return Map.of(
                "byteVariants", OptionalBlock.of(kinds.isEmpty() ? null : Map.of("kinds", kinds)),
                "candidates", candidates);
    }

    private Map<String, Object> inclusiveUnion(final CodegenModel model) {
        final List<Map<String, Object>> candidates = new ArrayList<>();
        for (final DecidedModel.Variant variant : view.variants()) {
            final Shape shape = variant.shape();
            final boolean list = shape != null && shape.list();
            final String declared = Objects.toString(variant.declaredText(), "");
            candidates.add(Map.of(
                    "lists", OptionalBlock.of(list ? declared : null),
                    "plains", OptionalBlock.of(list ? null : declared)));
        }
        return Map.of(
                "classDocs", classDocs(model),
                "candidates", candidates,
                "variantTypes", variantTypes(),
                "secretArgument", secretArgument(),
                "accessors", accessors());
    }

    private Map<String, Object> object(final CodegenModel model) {
        final Map<String, Object> out = new HashMap<>();
        out.put("classDocs", classDocs(model));
        out.put("parents", OptionalBlock.of(view.parent()));
        out.put("discriminations", OptionalBlock.of(
                view.discriminatedBase() && view.discriminator() != null ? discrimination() : null));
        final List<Map<String, Object>> byteFields = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            final String kind = field.bytesKind();
            if (kind != null) {
                byteFields.add(Map.of("name", field.name(), "kind", kind));
            }
        }
        out.put("byteTables", OptionalBlock.of(view.hasBytes() ? Map.of("byteFields", byteFields) : null));
        out.put("int32Tables", table(view.hasInt32(), DecidedModel.Field::int32Scalar));
        out.put("dateTables", table(view.hasDates(), DecidedModel.Field::dateOrDates));
        out.put("dateTimeItemTables", table(view.hasDateTimeItems(), DecidedModel.Field::dateTimeItems));
        out.put("writtenNullTables", table(view.hasWritesNull(), DecidedModel.Field::writesNullTyped));
        out.put("threeStateTables", table(view.hasThreeState(), DecidedModel.Field::threeState));
        out.put("threeStateFields", view.fields().stream().filter(DecidedModel.Field::threeState).toList());
        out.put("additionalTypes", OptionalBlock.of(view.typedAdditionalProperties() ? additionalType() : null));
        out.put("properties", properties(model.vars));
        out.put("closures", OptionalBlock.of(view.closed()
                ? Map.of("declared", separated(view.fields()))
                : null));
        out.put("mapTypes", OptionalBlock.of(view.openProperties() ? view.additionalPropertiesMapType() : null));
        out.put("open", OptionalBlock.when(view.openProperties()));
        final List<Map<String, Object>> parameterDocs = new ArrayList<>();
        final List<Map<String, Object>> parameters = new ArrayList<>();
        addParameters(view.requiredFields(), false, parameterDocs, parameters);
        addParameters(view.optionalFields(), true, parameterDocs, parameters);
        out.put("parameterDocs", parameterDocs);
        out.put("parameters", parameters);
        out.put("assignments", assignments());
        out.put("copies", copies());
        out.put("values", values());
        out.put("valuesBlock", OptionalBlock.when(!view.fields().isEmpty() || view.openProperties()));
        out.put("valuesShape", valuesShape());
        out.put("storedFields", view.fields());
        final List<String> secrets = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            if (field.shape() != null && Objects.requireNonNull(field.shape()).password()) {
                secrets.add(field.name());
            }
        }
        out.put("maskings", OptionalBlock.of(view.hasPassword() ? Map.of("secrets", secrets) : null));
        out.put("unmasked", OptionalBlock.when(!view.hasPassword()));
        return out;
    }

    private Map<String, Object> discrimination() {
        final String fallback = view.discriminatorDefault();
        final boolean mapped = view.mapped();
        final Map<String, Object> out = new HashMap<>();
        out.put("propertyLiteral", view.discriminatorLiteral());
        out.put("mappings", mappings());
        out.put("mappedLookups", OptionalBlock.of(mapped
                ? Map.of("defaults", OptionalBlock.of(fallback))
                : null));
        out.put("fixedLookups", OptionalBlock.of(mapped ? null : fallback));
        out.put("refusals", OptionalBlock.when(!mapped && fallback == null));
        return out;
    }

    private List<Map<String, Object>> table(final boolean present, final Predicate<DecidedModel.Field> member) {
        if (!present) {
            return List.of();
        }
        final List<String> wires = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            if (member.test(field)) {
                wires.add(Objects.toString(field.wireLiteral(), ""));
            }
        }
        return List.of(Map.of("wires", wires));
    }

    private Map<String, Object> additionalType() {
        final Shape shape = view.additionalShape();
        final String type = shape == null ? "" : shape.bytes() ? "byte" : Objects.toString(shape.typeText(), "");
        return Map.of(
                "type", type,
                "int32s", OptionalBlock.when(shape != null && shape.int32()),
                "nullables", OptionalBlock.when(shape != null && shape.nullable()));
    }

    private static List<Map<String, Object>> separated(final List<DecidedModel.Field> fields) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            out.add(Map.of(
                    "literal", Objects.toString(fields.get(i).wireLiteral(), ""),
                    "separator", i + 1 < fields.size() ? ", " : ""));
        }
        return out;
    }

    private List<Map<String, Object>> properties(final List<CodegenProperty> vars) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < vars.size(); i++) {
            final CodegenProperty property = vars.get(i);
            final Object decided = property.vendorExtensions.get("decided");
            out.add(Map.of(
                    "declarations", OptionalBlock.of(decided instanceof DecidedModel.Field field
                            ? declaration(property, field)
                            : null),
                    "gaps", OptionalBlock.when(i + 1 < vars.size())));
        }
        return out;
    }

    private Map<String, Object> declaration(final CodegenProperty property, final DecidedModel.Field field) {
        final Map<String, Object> out = new HashMap<>();
        out.put("docs", OptionalBlock.of(propertyDoc(property, field)));
        out.put("shortDocs", shortDocs(property, field));
        final List<String> formats = new ArrayList<>();
        final Shape shape = field.shape();
        if (shape != null) {
            addIf(formats, shape.ipv4(), "ipv4");
            addIf(formats, shape.ipv6(), "ipv6");
            addIf(formats, shape.uri(), "uri");
            addIf(formats, shape.decimalString(), "decimal");
        }
        out.put("formats", formats);
        out.put("wireLiteral", field.wireLiteral());
        out.put("propertyType", field.propertyType());
        out.put("name", field.name());
        return out;
    }

    private static void addIf(final List<String> to, final boolean condition, final String value) {
        if (condition) {
            to.add(value);
        }
    }

    /** The doc comment of a property that has a description or holds bytes; null for the others. */
    @Nullable
    private Map<String, Object> propertyDoc(final CodegenProperty property, final DecidedModel.Field field) {
        final boolean bytes = field.bytesKind() != null;
        final String description = property.description;
        if (description == null && !bytes) {
            return null;
        }
        final Map<String, Object> out = new HashMap<>();
        out.put("rawBytes", OptionalBlock.when(bytes));
        out.put("descriptions", OptionalBlock.of(bytes || description == null ? null : text.comment(description)));
        out.put("varDocs", OptionalBlock.of(field.collection() ? field.varDoc() : null));
        out.put("examples", OptionalBlock.of(bytes ? null : example(property)));
        out.put("namedExamples", description == null ? List.of() : namedExamples(property));
        out.put("readOnlys", ModelProse.readOnly(field.notedReadOnly()));
        out.put("writeOnlys", ModelProse.writeOnly(field.notedWriteOnly()));
        out.put("deprecations", OptionalBlock.when(field.deprecated()));
        return out;
    }

    /** The one-tag doc comments of a property with no description and no bytes. */
    private Map<String, Object> shortDocs(final CodegenProperty property, final DecidedModel.Field field) {
        final boolean applies = field.bytesKind() == null && property.description == null;
        final boolean collection = applies && field.collection();
        final boolean deprecated = applies && field.deprecated();
        final boolean tags = applies && !field.collection() && !field.deprecated();
        final Map<String, Object> out = new HashMap<>();
        out.put("deprecatedCollections", OptionalBlock.of(collection && deprecated ? field.varDoc() : null));
        out.put("collections", OptionalBlock.of(collection && !deprecated ? field.varDoc() : null));
        out.put("deprecatedValues", OptionalBlock.when(deprecated && !collection));
        out.put("examples", OptionalBlock.of(tags ? example(property) : null));
        out.put("namedExamples", tags ? namedExamples(property) : List.of());
        out.put("readOnlys", ModelProse.readOnly(tags && field.notedReadOnly()));
        out.put("writeOnlys", ModelProse.writeOnly(tags && field.notedWriteOnly()));
        return out;
    }

    @Nullable
    private String example(final CodegenProperty property) {
        return property.example == null ? null : text.tagValue(property.example);
    }

    private List<String> namedExamples(final CodegenProperty property) {
        final Object examples = property.vendorExtensions.get("pluralExamples");
        final List<String> out = new ArrayList<>();
        if (examples instanceof List) {
            for (final Object example : (List<?>) examples) {
                final Map<?, ?> named = (Map<?, ?>) example;
                out.add(text.comment(value(named, "value") + " " + value(named, "summary")));
            }
        }
        return out;
    }

    private static String value(final Map<?, ?> named, final String key) {
        final Object value = named.get(key);
        return value == null ? "" : value.toString();
    }

    /** The case that stands for a property left out of a PATCH body, with the class it belongs to (D460). */
    private String absent() {
        return "\\" + invokerPackage + "\\" + ModelDescriptor.THREE_STATE_TYPE + "::Absent";
    }

    /** The declared type of a constructor parameter: a three-state one takes the absent case too (D460). */
    private String parameterType(final DecidedModel.Field field) {
        final String declared = Objects.toString(field.parameterType(), "");
        final String bare = declared.startsWith("?") ? declared.substring(1) : declared;
        // Every object is an "object" and anything is "mixed", so PHP refuses a class name beside either.
        if (!field.threeState() || "mixed".equals(bare) || "object".equals(bare)) {
            return declared;
        }
        return bare + "|\\" + invokerPackage + "\\" + ModelDescriptor.THREE_STATE_TYPE + "|null";
    }

    /** The documented type of a constructor parameter that holds a collection. */
    private String paramDoc(final DecidedModel.Field field) {
        final String declared = Objects.toString(field.paramDoc(), "");
        return field.threeState()
                ? declared + "|\\" + invokerPackage + "\\" + ModelDescriptor.THREE_STATE_TYPE : declared;
    }

    private void addParameters(final List<DecidedModel.Field> fields, final boolean optional,
            final List<Map<String, Object>> docs, final List<Map<String, Object>> parameters) {
        for (final DecidedModel.Field field : fields) {
            if (field.collection()) {
                docs.add(Map.of("paramDoc", paramDoc(field), "argName", field.argName()));
            }
            final String declared = field.defaultText();
            final String value;
            if (field.threeState()) {
                value = absent();
            } else if (field.assignedInBody()) {
                value = optional || declared != null ? "null" : null;
            } else {
                value = declared == null && optional ? "null" : declared;
            }
            parameters.add(Map.of(
                    "parameterType", parameterType(field),
                    "argName", field.argName(),
                    "defaults", OptionalBlock.of(value)));
        }
    }

    private List<Map<String, Object>> assignments() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            final boolean deferred = field.assignedInBody() && field.defaultText() != null;
            out.add(Map.of(
                    "threeStates", OptionalBlock.of(field.threeState()
                            ? Map.of("argName", field.argName(), "name", field.name()) : null),
                    "deferred", OptionalBlock.of(deferred
                            ? Map.of("valueTypeText", Objects.toString(field.valueTypeText(), ""),
                                    "argName", field.argName(),
                                    "name", field.name(),
                                    "defaultText", Objects.toString(field.defaultText(), ""))
                            : null),
                    "direct", OptionalBlock.of(deferred || field.threeState()
                            ? null
                            : Map.of("argName", field.argName(), "name", field.name()))));
        }
        return out;
    }

    private List<Map<String, Object>> copies() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            out.add(Map.of(
                    "name", field.name(),
                    "pascalName", Objects.toString(field.pascalName(), ""),
                    "propertyType", field.threeState()
                            ? parameterType(field) : Objects.toString(field.propertyType(), ""),
                    "argName", field.argName(),
                    "varDocs", OptionalBlock.of(!field.collection() ? null
                            : field.threeState() ? paramDoc(field) : field.varDoc())));
        }
        return out;
    }

    /**
     * The constructor arguments of a model by name, which the copies of it share: a copy names the one
     * argument it replaces and spreads the rest from here, so the size of the copies grows with the
     * number of properties and not with their square.
     */
    private List<Map<String, Object>> values() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            out.add(Map.of(
                    "name", field.name(),
                    "argName", field.argName(),
                    "absents", OptionalBlock.when(field.threeState()),
                    "presents", OptionalBlock.when(!field.threeState())));
        }
        return out;
    }

    /**
     * The shape of {@link #values()} on one line: a tag that spans lines is cut by the formatter where it
     * inserts the line-length marker, and the cut tag no longer parses.
     */
    private String valuesShape() {
        final List<String> entries = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            entries.add(field.argName() + ": "
                    + (field.collection() ? paramDoc(field) : parameterType(field)));
        }
        if (view.openProperties()) {
            entries.add("additionalProperties: " + Objects.toString(view.additionalPropertiesMapType(), ""));
        }
        return "array{" + String.join(", ", entries) + "}";
    }
}
