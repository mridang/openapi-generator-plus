package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.Shape;
import io.swagger.v3.core.util.Json;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * The values and lists the logicless template of a model file reads. A model gets them as
 * {@code vendorExtensions.nodeView}, a property under the same name.
 */
final class NodeModelBlocks {

    static final String KEY = "nodeView";

    private final DocText doc;

    /**
     * @param doc the doc comment rules of the language
     */
    NodeModelBlocks(DocText doc) {
        this.doc = doc;
    }

    private static List<Boolean> when(boolean value) {
        return OptionalBlock.when(value);
    }


    private static String text(@Nullable Object value) {
        return NodeTemplateBlocks.string(value);
    }

    /**
     * Puts the lists of one model and of its properties on them.
     *
     * @param model the processed model
     */
    void apply(CodegenModel model) {
        final Map<String, Object> view = new HashMap<>();
        imports(model, view);
        final Object found = model.vendorExtensions.get("decided");
        final DecidedModel decided = found instanceof DecidedModel decidedModel ? decidedModel : null;
        kinds(decided, view);
        for (final CodegenProperty property : model.vars) {
            property(property);
        }
        if (decided != null) {
            view.put("memberRows", members(decided));
            schemaDocs(model, decided, view);
            union(model, decided, view);
            structure(model, decided, view);
        }
        model.vendorExtensions.put(KEY, view);
    }

    private static void kinds(@Nullable DecidedModel decided, Map<String, Object> view) {
        final boolean enumeration = decided != null && decided.enumeration();
        final boolean exclusive = decided != null && !enumeration && decided.exclusiveUnion();
        final boolean alias = exclusive && decided != null && decided.aliasUnion();
        final boolean inclusive = decided != null && !enumeration && !exclusive && decided.inclusiveUnion();
        final boolean other = !enumeration && !exclusive && !inclusive;
        final boolean tuple = other && decided != null && decided.positional();
        view.put("enumerationBlocks", when(enumeration));
        view.put("aliasUnionBlocks", when(alias));
        view.put("wrapperBlocks", when(exclusive && !alias));
        view.put("compositeBlocks", when(inclusive));
        view.put("tupleBlocks", when(tuple));
        view.put("classBlocks", when(other && !tuple));
    }

    private static void imports(CodegenModel model, Map<String, Object> view) {
        final Object libraries = model.vendorExtensions.get("libraryImportLines");
        final Object models = model.vendorExtensions.get("modelImportLines");
        if (!(libraries instanceof List) || !(models instanceof List)) {
            view.put("importBlocks", List.of());
            return;
        }
        final Map<String, String> modelByModule = new TreeMap<>();
        for (final Object line : (List<?>) models) {
            final String statement = line.toString();
            final int from = statement.indexOf("from '");
            modelByModule.put(statement.substring(from + 6, statement.indexOf('\'', from + 6)), statement);
        }
        final Map<String, TreeSet<String>> namesByModule = new TreeMap<>();
        for (final Object line : (List<?>) libraries) {
            final String path = line.toString();
            final int hash = path.indexOf('#');
            namesByModule.computeIfAbsent(path.substring(0, hash), module -> new TreeSet<>())
                    .add(path.substring(hash + 1));
        }
        final List<String> modules = new ArrayList<>(namesByModule.keySet());
        modules.sort(Comparator.comparingInt(NodeModelBlocks::importRank));
        final List<Map<String, Object>> statements = new ArrayList<>();
        for (final String module : modules) {
            statements.add(Map.of("module", module, "names",
                    NodeOperationBlocks.separated(List.copyOf(namesByModule.getOrDefault(module, new TreeSet<>())), ", ")));
        }
        view.put("importBlocks", modelByModule.isEmpty() && statements.isEmpty() ? List.of()
                : List.of(Map.of("modelLines", List.copyOf(modelByModule.values()), "libraries", statements)));
    }

    /** Sort rank of a module: the generated models, then the packages, then the parent directory. */
    static int importRank(final String module) {
        if (module.startsWith("./")) {
            return 0;
        }
        return module.startsWith("../") ? 2 : 1;
    }

    private List<Map<String, Object>> members(DecidedModel decided) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedModel.Member member : decided.members()) {
            rows.add(Map.of("name", text(member.name()), "literal", text(member.literal()),
                    "docLines", NodeTemplateBlocks.text(member.doc(),
                            described -> doc.line(DocText.Unescape.DOUBLE_QUOTED.apply(described)))));
        }
        return rows;
    }

    private void schemaDocs(CodegenModel model, DecidedModel decided, Map<String, Object> view) {
        final boolean deprecated = decided.notedDeprecated();
        view.put("enumDocs", schemaDoc(model.description, null, deprecated));
        view.put("schemaDocs", schemaDoc(model.description, externalDocs(model), deprecated));
        view.put("tupleDocs", schemaDoc(model.description, null, false));
    }

    @Nullable
    private static Map<String, String> externalDocs(CodegenModel model) {
        if (model.externalDocumentation == null) {
            return null;
        }
        final Map<String, String> docs = new HashMap<>();
        docs.put("url", text(model.externalDocumentation.getUrl()));
        docs.put("description", text(model.externalDocumentation.getDescription()));
        return docs;
    }

    /**
     * The documentation comment above a schema's declaration.
     *
     * @param description the schema's description, or null
     * @param docs the url and description of the external documentation, or null
     * @param deprecated whether the schema is deprecated
     * @return no items when there is nothing to say, else the parts of the one comment
     */
    List<Map<String, Object>> schemaDoc(@Nullable String description, @Nullable Map<String, String> docs,
            boolean deprecated) {
        if (description == null && !deprecated && docs == null) {
            return List.of();
        }
        final Map<String, Object> comment = new HashMap<>();
        comment.put("descriptions", description == null ? List.of() : List.of(doc.comment(description)));
        comment.put("gapBlocks", when(description != null && (deprecated || docs != null)));
        comment.put("deprecatedBlocks", when(deprecated));
        comment.put("links", docs == null ? List.of() : List.of(Map.of(
                "url", doc.line(text(docs.get("url"))),
                "descriptionLine", doc.line(text(docs.get("description"))))));
        return List.of(comment);
    }

    /**
     * The condition that is true when the wrapper holds this variant: a model is told by its class,
     * a free-form object by being a plain object (a model instance has another prototype), and a
     * primitive by its type name.
     */
    private static String variantTest(final DecidedModel.Variant variant) {
        final String type = text(variant.typeText());
        if (variant.hasClass()) {
            return "this.actualInstance instanceof " + type;
        }
        if ("object".equals(type)) {
            return "typeof this.actualInstance === 'object' && this.actualInstance !== null"
                    + " && Object.getPrototypeOf(this.actualInstance) === Object.prototype";
        }
        return "typeof this.actualInstance === '" + type + "'";
    }

    private void union(CodegenModel model, DecidedModel decided, Map<String, Object> view) {
        view.put("aliasTypeItems", NodeOperationBlocks.separated(decided.aliasTypes(), " | "));
        view.put("aliasNameItems", NodeOperationBlocks.separated(decided.aliasTypes(), ", "));
        final List<String> types = new ArrayList<>();
        final List<String> schemas = new ArrayList<>();
        final List<Map<String, Object>> variants = new ArrayList<>();
        final List<Map<String, Object>> classVariants = new ArrayList<>();
        for (final DecidedModel.Variant variant : decided.variants()) {
            types.add(variant.typeText());
            schemas.add(variant.schemaText());
            final Map<String, Object> row = Map.of("name", text(variant.name()), "typeText", text(variant.typeText()),
                    "docType", variant.hasClass()
                            ? "{@link " + doc.comment(text(variant.typeText())) + "}"
                            : "`" + doc.comment(text(variant.typeText())) + "`",
                    "test", variantTest(variant));
            variants.add(row);
            if (variant.hasClass()) {
                classVariants.add(row);
            }
        }
        view.put("variantUnionItems", NodeOperationBlocks.separated(types, " | "));
        view.put("variantNameItems", NodeOperationBlocks.separated(types, ", "));
        view.put("variantSchemaItems", NodeOperationBlocks.separated(schemas, ", "));
        view.put("variantRows", variants);
        view.put("classVariantRows", classVariants);
        final Map<String, Object> discriminator = new HashMap<>();
        final Object fallback = model.vendorExtensions.get("discriminatorDefault");
        discriminator.put("defaults", OptionalBlock.isSet(fallback) ? List.of(text(fallback)) : List.of());
        final List<Map<String, Object>> mapping = new ArrayList<>();
        for (final DecidedModel.Mapping entry : decided.allMapping()) {
            mapping.add(Map.of("valueLiteral", entry.valueLiteral(), "typeName", text(entry.typeName()),
                    "separator", entry.last() ? "" : ","));
        }
        discriminator.put("mapping", mapping);
        view.put("wrapperDiscriminators", OptionalBlock.isSet(decided.discriminator()) ? List.of(discriminator) : List.of());
        view.put("baseDiscriminators", decided.discriminatedBase() ? List.of(discriminator) : List.of());
    }

    private static void structure(CodegenModel model, DecidedModel decided, Map<String, Object> view) {
        final List<String> tupleTypes = new ArrayList<>();
        final List<String> wireNames = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        final List<String> decimalNumbers = new ArrayList<>();
        final List<String> decimalStrings = new ArrayList<>();
        final List<String> uuids = new ArrayList<>();
        final List<String> writesNull = new ArrayList<>();
        final List<String> passwords = new ArrayList<>();
        final List<CodegenProperty> renamed = new ArrayList<>();
        for (final CodegenProperty property : model.vars) {
            names.add(property.name);
            wireNames.add(text(property.vendorExtensions.get("wireLiteral")));
            final Object found = property.vendorExtensions.get("decided");
            if (!(found instanceof DecidedModel.Field field)) {
                continue;
            }
            tupleTypes.add(field.typeText());
            // A null of a PATCH body property is one the caller set, and an absent one is undefined (D460).
            if (field.writesNull() || field.threeState()) {
                writesNull.add(property.name);
            }
            if (field.renamed()) {
                renamed.add(property);
            }
            final Shape shape = field.shape();
            if (shape == null) {
                continue;
            }
            if (shape.decimalNumber()) {
                decimalNumbers.add(property.name);
            }
            if (shape.decimalString()) {
                decimalStrings.add(property.name);
            }
            if (shape.uuid()) {
                uuids.add(property.name);
            }
            if (shape.password()) {
                passwords.add(property.name);
            }
        }
        view.put("tupleTypeItems", NodeOperationBlocks.separated(tupleTypes, ", "));
        view.put("wireNameItems", NodeOperationBlocks.separated(wireNames, ", "));
        view.put("nameItems", NodeOperationBlocks.separated(names, ", "));
        view.put("decimalNumberNames", decimalNumbers);
        view.put("decimalStringNames", decimalStrings);
        view.put("uuidNames", uuids);
        view.put("writesNullNames", writesNull);
        view.put("renameTables", decided.renamesAny() ? List.of(Map.of("fieldRows", renamed)) : List.of());
        view.put("parentNames", OptionalBlock.of(OptionalBlock.isSet(decided.parent()) ? decided.parent() : null));
        view.put("extendsClause", extendsClause(decided.parent()));
        view.put("openBlocks", when(decided.openProperties()));
        view.put("openKeyScopes", OptionalBlock.when(decided.openProperties()));
        view.put("closedOverBlocks", when(!decided.openProperties()));
        view.put("closedBlocks", when(decided.closed()));
        final Shape additional = decided.additionalShape();
        view.put("additionalDecoders", additional == null ? List.of() : List.of(text(additional.coded().get("decode"))));
        final List<Map<String, Object>> required = new ArrayList<>();
        if (decided.hasNotedRequired()) {
            for (final DecidedModel.Field field : decided.notedRequired()) {
                required.add(Map.of("name", text(field.name()), "wireLiteral", field.wireLiteral(),
                        "strictBlocks", when(!field.nullable()), "nullableBlocks", when(field.nullable())));
            }
        }
        view.put("requiredChecks", decided.hasNotedRequired() ? List.of(Map.of("fieldRows", required)) : List.of());
        view.put("passwordTables", decided.hasPassword() ? List.of(Map.of("names", passwords)) : List.of());
    }

    /**
     * Puts the lists of one property on it.
     *
     * @param property the processed property
     */
    void property(CodegenProperty property) {
        final Map<String, Object> view = new HashMap<>();
        final Object enumeration = property.vendorExtensions.get("decidedEnum");
        view.put("enumDeclarations", enumeration instanceof DecidedModel decidedModel ? List.of(Map.of(
                "typeName", text(decidedModel.typeName()),
                "memberRows", members(decidedModel))) : List.of());
        final DecidedModel.Field field =
                property.vendorExtensions.get("decided") instanceof DecidedModel.Field found ? found : null;
        final boolean redeclared = field != null && field.redeclared();
        view.put("declarations", redeclared && field != null ? List.of(declaration(property, field)) : List.of());
        view.put("defaults", OptionalBlock.of(field != null && OptionalBlock.isSet(field.defaultText()) ? field.defaultText() : null));
        final Shape shape = field == null ? null : field.shape();
        view.put("listCopyBlocks", when(shape != null && shape.list()));
        view.put("mapCopyBlocks", when(shape != null && shape.map()));
        shapeChecks(shape, view);
        final List<Boolean> decimals = new ArrayList<>();
        if (shape != null && shape.decimal()) {
            decimals.add(true);
        }
        if (shape != null && shape.list() && itemIs(shape, Shape::decimalNumber)) {
            decimals.add(true);
        }
        view.put("decimalEqualityArgument", decimalEqualityArgument(decimals.size()));
        view.put("threeStateBlocks", OptionalBlock.when(property.vendorExtensions.get("decided")
                instanceof DecidedModel.Field decidedField && decidedField.threeState()));
        property.vendorExtensions.put(KEY, view);
    }

    private static boolean itemIs(Shape shape, java.util.function.Predicate<Shape> test) {
        final Shape item = shape.item();
        return item != null && test.test(item);
    }

    private static void shapeChecks(@Nullable Shape shape, Map<String, Object> view) {
        view.put("int32Blocks", when(shape != null && shape.int32()));
        view.put("int64Blocks", when(shape != null && shape.int64()));
        view.put("unformattedIntegerBlocks", when(shape != null && shape.unformattedInteger()));
        view.put("floatingBlocks", when(shape != null && shape.floating()));
        view.put("decimalNumberBlocks", when(shape != null && shape.decimalNumber()));
        view.put("boolBlocks", when(shape != null && shape.bool()));
        view.put("textBlocks", when(shape != null && shape.text() && !shape.secret()));
        view.put("secretBlocks", when(shape != null && shape.secret()));
        view.put("uriBlocks", when(shape != null && shape.text() && shape.uri()));
        view.put("ipv4Blocks", when(shape != null && shape.text() && shape.ipv4()));
        view.put("ipv6Blocks", when(shape != null && shape.text() && shape.ipv6()));
        view.put("decimalStringBlocks", when(shape != null && shape.decimalString()));
        view.put("bytesBlocks", when(shape != null && shape.bytes()));
        view.put("uuidBlocks", when(shape != null && shape.uuid()));
        view.put("timeBlocks", when(shape != null && shape.time()));
        view.put("durationBlocks", when(shape != null && shape.duration()));
        final boolean list = shape != null && shape.list();
        view.put("listBlocks", when(list));
        view.put("ipv4ItemBlocks", when(shape != null && list && itemIs(shape, Shape::ipv4)));
        view.put("ipv6ItemBlocks", when(shape != null && list && itemIs(shape, Shape::ipv6)));
        view.put("bytesItemBlocks", when(shape != null && list && itemIs(shape, Shape::bytes)));
        view.put("uniqueBlocks", when(shape != null && list && shape.unique()));
        view.put("objectBlocks", when(shape != null && shape.object()));
        final Shape item = shape != null ? shape.item() : null;
        final boolean map = shape != null && shape.map();
        final List<Map<String, Object>> mapDecoders = new ArrayList<>();
        if (map && item != null && item.object()) {
            mapDecoders.add(mapDecoder(item));
        }
        if (map && item != null && item.union()) {
            mapDecoders.add(mapDecoder(item));
        }
        view.put("mapDecoders", mapDecoders);
        view.put("dateTimeBlocks", when(shape != null && shape.dateTime()));
        view.put("dateBlocks", when(shape != null && shape.date()));
        view.put("dateTimeItemBlocks", when(shape != null && list && itemIs(shape, Shape::dateTime)));
        view.put("tupleRefs", OptionalBlock.of(shape != null && shape.arity() > 0 ? shape.typeText() : null));
        view.put("tupleItemRefs", OptionalBlock.of(
                list && item != null && item.arity() > 0 ? item.typeText() : null));
        view.put("dateItemBlocks", when(shape != null && list && itemIs(shape, Shape::date)));
        view.put("objectItemBlocks", when(shape != null && list && itemIs(shape, Shape::object)));
        view.put("textItemBlocks", when(shape != null && list && itemIs(shape, Shape::plainText)));
        view.put("enumRefs", OptionalBlock.of(shape != null && shape.enumeration() ? text(shape.refName()) : null));
        view.put("enumItemRefs", OptionalBlock.of(
                list && item != null && item.enumeration() ? text(item.refName()) : null));
        view.put("enumMapRefs", OptionalBlock.of(
                map && item != null && item.enumeration() ? text(item.refName()) : null));
        final Shape row = list && item != null && item.list() ? item.item() : null;
        view.put("enumNestedItemRefs", OptionalBlock.of(
                row != null && row.enumeration() ? text(row.refName()) : null));
    }

    private static Map<String, Object> mapDecoder(Shape item) {
        final Map<String, Object> decoder = new HashMap<>();
        decoder.put("refName", text(item.refName()));
        decoder.put("objectBlocks", when(item.object()));
        decoder.put("aliasDecoders", item.union() && item.unionAlias()
                ? List.of(Map.of("variants", NodeOperationBlocks.separated(item.variantTypes(), ", "))) : List.of());
        decoder.put("classDecoderBlocks", when(item.union() && !item.unionAlias()));
        decoder.put("unionBlocks", when(item.union()));
        return decoder;
    }

    /**
     * The marks after a field's name: {@code ?} when it is optional, {@code !} when it is assigned.
     *
     * @param optional whether the field is optional
     * @param assigned whether the field is required and has no default, so the constructor assigns it
     * @return the marks, empty when there are none
     */
    static String nameMark(boolean optional, boolean assigned) {
        return (optional ? "?" : "") + (assigned ? "!" : "");
    }

    /**
     * The initialiser of a field that has a default, written after its type.
     *
     * @param defaultText the default as written, or null when there is none
     * @return {@code = default}, or empty when the field has no default
     */
    static String initialiserClause(@Nullable String defaultText) {
        return defaultText == null ? "" : " = " + defaultText;
    }

    /**
     * The extra argument that makes a decimal array decoder accept a null element.
     *
     * @param nullable whether the elements may be null
     * @return {@code , true}, or empty when they may not
     */
    static String decimalArguments(boolean nullable) {
        return nullable ? ", true" : "";
    }

    /**
     * The extra argument of a value-equality call that compares decimal values.
     *
     * @param decimals how many decimal values the field holds for the comparison
     * @return one {@code , true} for each of them
     */
    static String decimalEqualityArgument(int decimals) {
        return ", true".repeat(decimals);
    }

    /**
     * The extends clause of a model with a parent, written after the model's name.
     *
     * @param parent the parent model's name, or null when the model has none
     * @return the clause, or empty when the model has no parent
     */
    static String extendsClause(@Nullable Object parent) {
        return OptionalBlock.isSet(parent) ? " extends " + parent : "";
    }

    private Map<String, Object> declaration(CodegenProperty property, DecidedModel.Field field) {
        final Map<String, Object> row = new HashMap<>();
        propertyDoc(property, field.notedDeprecated(), field.notedReadOnly(), field.notedWriteOnly(), row);
        final String defaultText = field.defaultText();
        row.put("name", field.name());
        row.put("type", field.typeText());
        row.put("nameMark", nameMark(!field.required(), field.required() && defaultText == null));
        row.put("initialiserClause", initialiserClause(defaultText));
        final Shape shape = field.shape();
        row.put("decimalNumberBlocks", when(shape != null && shape.decimalNumber()));
        final Shape item = shape != null ? shape.item() : null;
        final boolean list = shape != null && shape.list();
        row.put("decimalItems", list && item != null && item.decimalNumber()
                ? List.of(Map.of("decimalItemArguments", decimalArguments(item.nullable()))) : List.of());
        row.put("decimalStringBlocks", when(shape != null && shape.decimalString()));
        row.put("int64Blocks", when(shape != null && shape.int64()));
        row.put("integerBlocks", when(shape != null && (shape.int32() || shape.unformattedInteger())));
        final boolean mapOfModels = shape != null && NodeModelDescriptor.holdsMapOfModels(shape);
        row.put("containerDecoders", OptionalBlock.of(shape != null
                && (mapOfModels || (shape.holdsInteger() && (shape.list() || shape.map())))
                ? text(shape.coded().get("decode")) : null));
        row.put("timeBlocks", when(shape != null && shape.time()));
        row.put("durationBlocks", when(shape != null && shape.duration()));
        row.put("bytesBlocks", when(shape != null && shape.bytes()));
        row.put("secretBlocks", when(shape != null && shape.secret()));
        row.put("dateTimeBlocks", when(shape != null && shape.dateTime()));
        row.put("unions", shape != null && shape.union() ? List.of(unionField(shape)) : List.of());
        row.put("objectRefs", OptionalBlock.of(shape != null && shape.object() ? text(shape.refName()) : null));
        row.put("bytesItemBlocks", when(list && item != null && item.bytes()));
        row.put("dateTimeItemBlocks", when(list && item != null && item.dateTime()));
        row.put("unionItems", list && item != null && item.union() ? List.of(unionField(item)) : List.of());
        final Shape element = shape != null ? shape.element() : null;
        row.put("objectElementRefs", OptionalBlock.of(
                list && element != null && element.object() ? text(element.refName()) : null));
        final boolean map = shape != null && shape.map();
        row.put("bytesValueBlocks", when(map && item != null && item.bytes()));
        row.put("objectValueRefs", OptionalBlock.of(map && !mapOfModels && item != null && item.object() ? text(item.refName()) : null));
        return row;
    }

    private static Map<String, Object> unionField(Shape shape) {
        final Map<String, Object> field = new HashMap<>();
        field.put("aliasDecoders", shape.unionAlias()
                ? List.of(Map.of("variants", NodeOperationBlocks.separated(shape.variantTypes(), ", "))) : List.of());
        field.put("classRefs", OptionalBlock.of(shape.unionAlias() ? null : text(shape.refName())));
        return field;
    }

    /**
     * Puts the documentation above a property on {@code row}: one comment holding every tag when the
     * property is described, otherwise a one-line comment per tag, or only the deprecation note of a
     * deprecated property.
     */
    void propertyDoc(CodegenProperty property, boolean deprecated, boolean readOnly, boolean writeOnly,
            Map<String, Object> row) {
        final boolean described = property.description != null;
        final List<Map<String, Object>> constraints = new ArrayList<>();
        if (property.pattern != null) {
            constraints.add(tag("pattern", doc.line(property.pattern)));
        }
        addTag(constraints, "minLength", property.getMinLength());
        addTag(constraints, "maxLength", property.getMaxLength());
        addTag(constraints, "minimum", property.getMinimum());
        addTag(constraints, "maximum", property.getMaximum());
        addTag(constraints, "multipleOf", property.getMultipleOf());
        addTag(constraints, "minItems", property.getMinItems());
        addTag(constraints, "maxItems", property.getMaxItems());
        final List<Map<String, Object>> examples = new ArrayList<>();
        if (property.example != null) {
            examples.add(tag("example", doc.comment(property.example)));
        }
        final Object named = property.vendorExtensions.get("pluralExamples");
        for (final Object example : named instanceof List ? (List<?>) named : List.of()) {
            final Map<?, ?> entry = (Map<?, ?>) example;
            examples.add(tag("example", doc.line(entry.get("summary") + " - " + entry.get("value"))));
        }
        final List<Map<String, Object>> tags = new ArrayList<>(described ? examples : constraints);
        tags.addAll(described ? constraints : examples);
        if (readOnly) {
            tags.add(tag("remarks", ModelProse.READ_ONLY));
        }
        if (writeOnly) {
            tags.add(tag("remarks", ModelProse.WRITE_ONLY));
        }
        row.put("bareDeprecatedBlocks", when(!described && deprecated));
        row.put("tagComments", described || deprecated ? List.of() : tags);
        row.put("docComments", described ? List.of(Map.of(
                "descriptionLine", doc.comment(text(property.description)),
                "tags", tags, "deprecatedBlocks", when(deprecated))) : List.of());
    }

    private static Map<String, Object> tag(String name, @Nullable String value) {
        return Map.of("name", name, "values", OptionalBlock.of(value));
    }

    private void addTag(List<Map<String, Object>> tags, String name, @Nullable Object value) {
        if (value != null) {
            tags.add(tag(name, doc.comment(value.toString())));
        }
    }
}
