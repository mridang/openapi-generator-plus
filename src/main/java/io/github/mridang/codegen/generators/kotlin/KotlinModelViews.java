package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * Prepares what the logicless Kotlin model template prints: which kind of declaration a model is, its
 * documentation and the rows of its properties, variants and enum members.
 */
final class KotlinModelViews {

    private final UnaryOperator<String> comment;
    private final UnaryOperator<String> line;

    /**
     * @param comment escapes prose for a doc comment
     * @param line escapes prose for one line of a doc comment
     */
    KotlinModelViews(UnaryOperator<String> comment, UnaryOperator<String> line) {
        this.comment = comment;
        this.line = line;
    }

    /**
     * The view of one model. The list of its kind holds the model itself, so the block of that kind
     * prints with the model as its context.
     *
     * @param model the model
     * @param view the decided view of the model
     * @return the values and lists, by the name the template uses
     */
    Map<String, Object> model(CodegenModel model, DecidedModel view) {
        final Map<String, Object> out = new LinkedHashMap<>();
        final boolean enumeration = view.enumeration();
        final boolean exclusive = !enumeration && view.exclusiveUnion();
        final boolean inclusive = !enumeration && !exclusive && view.inclusiveUnion();
        final boolean base = !enumeration && !exclusive && !inclusive && view.discriminatedBase();
        final boolean mapped = view.discriminatedByMapping();
        out.put("ktEnumModels", only(enumeration, model));
        out.put("ktMappedUnions", only(exclusive && mapped, model));
        out.put("ktTriedUnions", only(exclusive && !mapped, model));
        out.put("ktInclusiveUnions", only(inclusive, model));
        out.put("ktBases", only(base, model));
        out.put("ktDataClasses", only(!enumeration && !exclusive && !inclusive && !base, model));
        documentation(out, model, view.notedDeprecated());
        out.put("ktStringEnums", OptionalBlock.when(enumeration && view.stringValued()));
        out.put("ktRawEnums", OptionalBlock.when(enumeration && !view.stringValued()));
        out.put("ktMembers", enumeration ? members(view) : List.of());
        out.put("ktNestedEnums", nestedEnums(view));
        variants(out, exclusive || inclusive ? view.variants() : List.of());
        out.put("ktMatches", matches(view));
        out.put("ktDiscriminatorDoc", comment.apply(view.discriminator() == null ? "" : view.discriminator()));
        out.put("ktMappings", mapped || base ? mappings(view) : List.of());
        out.put("ktUnionMappings", mapped ? unionMappings(view) : List.of());
        final String fallback = mapped || base ? view.discriminatorDefault() : null;
        out.put("ktDefaultVariants", OptionalBlock.of(fallback));
        out.put("ktNoDefaultVariant", OptionalBlock.when(fallback == null));
        out.put("ktBaseProperties", base ? baseProperties(model) : List.of());
        out.put("ktProperties", properties(model));
        out.put("ktHasThreeStates", OptionalBlock.of(
                view.hasThreeState() ? "@OptIn(ExperimentalSerializationApi::class)" : null));
        out.put("ktClosed", OptionalBlock.of(view.closed() ? "UnevaluatedPropertiesFalse" : null));
        out.put("ktPositional", OptionalBlock.when(view.positional()));
        out.put("ktSerializerArgument",
                view.positional() ? "(with = " + model.classname + ".Serializer::class)" : "");
        out.put("ktWrittenEquality", OptionalBlock.when(view.writtenEquality()));
        out.put("ktMasksSecrets", OptionalBlock.when(masksSecrets(model)));
        out.put("ktAdditionalNullable", OptionalBlock.when(view.additionalNullable()));
        final boolean open = view.openProperties();
        final boolean bytes = view.additionalShape() != null && view.additionalShape().bytes();
        out.put("ktOpenProperties", open ? List.of(additionalValueType(view)) : List.of());
        out.put("ktByteAdditionals", OptionalBlock.when(open && bytes));
        out.put("ktPlainAdditionals", OptionalBlock.when(open && !bytes));
        out.put("ktAdditionalHashTerms", OptionalBlock.of(open ? additionalHashTerm(bytes) : null));
        final String parent = view.parent();
        out.put("ktParents", OptionalBlock.of(OptionalBlock.isSet(parent) ? parent : null));
        return out;
    }

    /**
     * The {@code match} function of a union (D1103), as a list that is empty for a model that has none:
     * every variant needs its {@code is} test, which an erased generic type does not have.
     */
    static List<Map<String, Object>> matches(DecidedModel view) {
        final boolean matched = view.matchable() && view.variants().stream().allMatch(DecidedModel.Variant::testable);
        return matched ? List.of(Map.of("matchCases", view.variants())) : List.of();
    }

    /** What the additional properties add to the hash: a map of byte arrays is hashed by content. */
    static String additionalHashTerm(boolean bytes) {
        return bytes ? "additionalProperties.entries.sumOf { (k, v) -> k.hashCode() xor v.contentHashCode() }"
                : "additionalProperties.hashCode()";
    }

    static String additionalValueType(DecidedModel view) {
        return view.typedAdditionalProperties() ? String.valueOf(view.additionalPropertiesType()) : "@Contextual Any?";
    }

    private static List<CodegenModel> only(boolean chosen, CodegenModel model) {
        return chosen ? List.of(model) : List.of();
    }

    void documentation(Map<String, Object> out, CodegenModel model, boolean deprecated) {
        final String description = model.description;
        final boolean described = OptionalBlock.isSet(description);
        final String text = described ? comment.apply(String.valueOf(description)) : null;
        final List<Map<String, Object>> links = links(model);
        final boolean linked = !links.isEmpty();
        out.put("ktDescriptions", OptionalBlock.of(text));
        out.put("ktLinks", links);
        out.put("ktDeprecatedDocs", OptionalBlock.of(deprecated ? "@Deprecated(\"This schema is deprecated.\")" : null));
        out.put("ktDescribedDeprecatedDocs", OptionalBlock.of(deprecated ? text : null));
        out.put("ktBareDeprecatedDocs", OptionalBlock.when(deprecated && !described));
        out.put("ktLinkedDocs", OptionalBlock.of(!deprecated && linked ? text : null));
        out.put("ktPlainDocs", OptionalBlock.of(!deprecated && !linked ? text : null));
        out.put("ktNamedLinkDocs", OptionalBlock.when(!deprecated && !described && linked));
    }

    private List<Map<String, Object>> links(CodegenModel model) {
        if (model.getExternalDocumentation() == null) {
            return List.of();
        }
        final String description = model.getExternalDocumentation().getDescription();
        final Map<String, Object> link = new LinkedHashMap<>();
        link.put("url", model.getExternalDocumentation().getUrl());
        link.put("text", line.apply(description == null ? "" : description));
        return List.of(link);
    }

    private static List<Map<String, Object>> members(DecidedModel view) {
        final List<DecidedModel.Member> members = view.members();
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("member", members.get(i));
            row.put("terminator", i == members.size() - 1 ? ";" : ",");
            row.put("ktMemberDocs", OptionalBlock.of(
                    OptionalBlock.isSet(members.get(i).doc()) ? members.get(i).docLine() : null));
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> nestedEnums(DecidedModel view) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel nested : view.nestedEnums()) {
            final boolean int32 = nested.int32Valued();
            final boolean int64 = nested.int64Valued();
            final boolean string = nested.stringValued();
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("ktInt32Enums", int32 ? List.of(nested) : List.of());
            row.put("ktInt64Enums", int64 ? List.of(nested) : List.of());
            row.put("ktRawNestedEnums", !int32 && !int64 && !string ? List.of(nested) : List.of());
            row.put("ktStringNestedEnums", !int32 && !int64 && string ? List.of(nested) : List.of());
            row.put("ktMembers", members(nested));
            out.add(row);
        }
        return out;
    }

    private static void variants(Map<String, Object> out, List<DecidedModel.Variant> variants) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Map<String, Object>> factories = new ArrayList<>();
        for (final DecidedModel.Variant variant : variants) {
            final boolean untyped = variant.untyped();
            final boolean raw = variant.rawBytes();
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("ktTestable", variant.testable() ? List.of(variant) : List.of());
            row.put("ktUntyped", untyped ? List.of(variant) : List.of());
            row.put("ktTyped", !untyped ? List.of(variant) : List.of());
            row.put("ktReadUntyped", !raw && untyped ? List.of(variant) : List.of());
            row.put("ktReadTyped", !raw && !untyped ? List.of(variant) : List.of());
            rows.add(row);
            final Map<String, Object> factory = new LinkedHashMap<>();
            factory.put("variant", variant);
            factory.put("ktFollowing", OptionalBlock.when(!factories.isEmpty()));
            factories.add(factory);
        }
        out.put("ktVariants", rows);
        out.put("ktByteBlocks", OptionalBlock.when(variants.stream().anyMatch(DecidedModel.Variant::rawBytes)));
        out.put("ktCompanions", OptionalBlock.of(factories.isEmpty() ? null : Map.of("ktFactories", factories)));
    }

    /**
     * One row per mapped value of a union wrapper. A variant that is no model is a free-form object,
     * read and written through the contextual serializer of {@code Any} the SDK registers.
     */
    private static List<Map<String, Object>> unionMappings(DecidedModel view) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Mapping mapping : view.allMapping()) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("valueLiteral", mapping.valueLiteral());
            row.put("mapping", mapping);
            row.put("ktModelMappings", mapping.plain() ? List.of() : List.of(mapping));
            row.put("ktPlainMappings", mapping.plain() ? List.of(mapping) : List.of());
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> mappings(DecidedModel view) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Mapping mapping : view.discriminatorMapping()) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("mapping", mapping);
            row.put("separator", mapping.last() ? "" : ", ");
            out.add(row);
        }
        return out;
    }

    private static List<DecidedModel.Field> baseProperties(CodegenModel model) {
        final List<DecidedModel.Field> out = new ArrayList<>();
        for (final CodegenProperty property : model.vars) {
            final DecidedModel.Field field = field(property);
            if (field != null && !field.declaresEnum()) {
                out.add(field);
            }
        }
        return out;
    }

    @Nullable
    private static DecidedModel.Field field(CodegenProperty property) {
        final Object decided = property.vendorExtensions.get("decided");
        return decided instanceof DecidedModel.Field field ? field : null;
    }

    private static boolean masksSecrets(CodegenModel model) {
        for (final CodegenProperty property : model.allVars) {
            final DecidedModel.Field field = field(property);
            if (field != null && field.redacted() && !field.threeState()) {
                return true;
            }
        }
        return false;
    }

    private List<Map<String, Object>> properties(CodegenModel model) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final CodegenProperty property : model.allVars) {
            final DecidedModel.Field field = field(property);
            if (field != null) {
                out.add(property(property, field));
            }
        }
        return out;
    }

    Map<String, Object> property(CodegenProperty property, DecidedModel.Field field) {
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("property", property);
        row.put("decided", field);
        final boolean described = OptionalBlock.isSet(property.description);
        row.put("ktPropertyDoc", described ? comment.apply(String.valueOf(property.description))
                : "The `" + property.name + "` property.");
        row.put("ktPropertyExamples", OptionalBlock.of(
                OptionalBlock.isSet(property.example) ? comment.apply(String.valueOf(property.example)) : null));
        row.put("ktReadOnly", ModelProse.readOnly(field.notedReadOnly()));
        row.put("ktWriteOnly", ModelProse.writeOnly(field.notedWriteOnly()));
        row.put("ktDeprecatedProperty", OptionalBlock.when(field.notedDeprecated()));
        row.put("ktPropertyDeprecations", OptionalBlock.of(
                field.notedDeprecated() ? "@Deprecated(\"This property is deprecated.\")" : null));
        row.put("ktPluralExamples", pluralExamples(property.vendorExtensions.get("pluralExamples")));
        final Object deserializer = field.annotations().get("itemDeserializer");
        final boolean threeState = field.threeState();
        // An annotation of the property does not reach the value a PatchValue holds, so a three-state property
        // carries the codec of its value on the type argument (D460).
        row.put("ktAnnotationLines", threeState ? List.of() : field.annotationLines());
        row.put("ktItemDeserializers",
                OptionalBlock.of(!threeState && OptionalBlock.isSet(deserializer) ? deserializer : null));
        row.put("ktThreeStates", OptionalBlock.when(threeState));
        row.put("ktType", threeState ? threeStateType(field) : field.typeText());
        row.put("ktWritesNulls", OptionalBlock.of(writesNull(field)));
        row.put("ktOverride", overrideKeyword(field.inherited()));
        row.put("ktInitializer", threeState
                ? " = " + ModelDescriptor.THREE_STATE_TYPE + ".absent()"
                : initializer(field.defaultText(), field.required()));
        row.put("ktValue", valueText(field.redacted() && !threeState, field.name()));
        final DecidedModel.Equality.Mode mode = field.equality().mode();
        final boolean present = (field.required() && !field.nullable()) || threeState;
        row.put("ktEquality", Map.of(equalityKey(mode, present), List.of(true)));
        row.put("ktEqualityLines", OptionalBlock.of(
                equalityLine(equalityKey(mode, present), receiver(field.name()), field.name(), field.equality().deepEquals())));
        row.put("ktHashTerm", hashTerm(
                hashKey(mode, present), field.name(), field.equality().deepHash(), field.equality().deepHashIt()));
        row.put("receiver", receiver(field.name()));
        return row;
    }

    /** The type of a three-state property, with the annotations of its value before the type of the value. */
    private static String threeStateType(DecidedModel.Field field) {
        final List<String> codecs = new ArrayList<>(field.annotationLines());
        final Object items = field.annotations().get("itemDeserializer");
        if (OptionalBlock.isSet(items)) {
            codecs.add(String.valueOf(items));
        }
        codecs.add(field.valueTypeText());
        return ModelDescriptor.THREE_STATE_TYPE + "<" + String.join(" ", codecs) + ">";
    }

    /**
     * The keyword that starts the declaration of a property in the data class.
     *
     * @param inherited whether the property is inherited from a parent model
     * @return {@code "override "} for an inherited property, otherwise the empty string
     */
    static String overrideKeyword(boolean inherited) {
        return inherited ? "override " : "";
    }

    /**
     * The initializer of a property in the data class, printed after its type.
     *
     * @param defaultText the default value as Kotlin text, or null when there is none
     * @param required whether the property is required
     * @return {@code " = "} and the default, {@code " = null"} for an optional property with no default, or
     *     the empty string for a required property with no default
     */
    static String initializer(@Nullable String defaultText, boolean required) {
        if (defaultText != null) {
            return " = " + defaultText;
        }
        return required ? "" : " = null";
    }

    /**
     * The value a toString line prints for a property: the mask for a redacted one that is set and null for
     * one that is not, the rendered value otherwise.
     *
     * @param redacted whether the property is redacted from the string form
     * @param name the name of the property
     * @return the Kotlin expression of the value
     */
    static String valueText(boolean redacted, String name) {
        return (redacted ? "maskForToString(" : "renderForToString(") + name + ")";
    }

    /**
     * The text that reads a property in the equals method. The parameter of equals is named other, so a
     * property of that name is read through this.
     *
     * @param name the name of the property
     * @return "this." for a property named other, otherwise the empty string
     */
    static String receiver(@Nullable String name) {
        return "other".equals(name) ? "this." : "";
    }

    /**
     * The block of the equals partial that compares a property.
     *
     * @param mode how the type of the property is compared
     * @param present whether the property is required and cannot be null
     * @return the name of the block
     */
    static String equalityKey(DecidedModel.Equality.Mode mode, boolean present) {
        return switch (mode) {
            case DEFAULT -> "standard";
            case VALUE_BASED -> "valueBased";
            default -> stem(mode) + (present ? "Present" : "Nullable");
        };
    }

    /**
     * The block of the hash partial that folds a property in.
     *
     * @param mode how the type of the property is compared
     * @param present whether the property is required and cannot be null
     * @return the name of the block
     */
    static String hashKey(DecidedModel.Equality.Mode mode, boolean present) {
        return stem(mode) + (present ? "Present" : "Nullable");
    }

    /**
     * The statement of the equality partial that compares a property in one line.
     *
     * @param key the block of the partial, as {@link #equalityKey} names it
     * @param receiver what the property of this instance is read through
     * @param name the name of the property
     * @param deepEquals the comparison of a nested container
     * @return the statement, or null for a comparison the partial lays out itself
     */
    @Nullable
    static String equalityLine(String key, String receiver, String name, @Nullable String deepEquals) {
        final String own = receiver + name;
        final String other = "other." + name;
        final String differs = switch (key) {
            case "standard" -> own + " != " + other;
            case "contentPresent" -> "!" + own + ".contentEquals(" + other + ")";
            case "numericPresent" -> own + ".compareTo(" + other + ") != 0";
            case "deepPresent" -> "!(" + deepEquals + ")";
            default -> null;
        };
        return differs == null ? null : "if (" + differs + ") return false";
    }

    /**
     * What a property adds to the hash of its model, 0 for a null.
     *
     * @param key how the property is hashed, as {@link #hashKey} names it
     * @param name the name of the property
     * @param deepHash the hash of a nested container
     * @param deepHashIt the same, read through {@code it}
     * @return the expression
     */
    static String hashTerm(String key, String name, @Nullable String deepHash, @Nullable String deepHashIt) {
        final String list = "fold(0) { acc, e -> 31 * acc + e.contentHashCode() }";
        final String map = "fold(0) { acc, e -> acc xor (e.key.hashCode() * 31 + e.value.contentHashCode()) }";
        return switch (key) {
            case "plainPresent" -> name + ".hashCode()";
            case "contentPresent" -> name + ".contentHashCode()";
            case "contentNullable" -> orZero(name + "?.contentHashCode()");
            case "listContentPresent" -> name + "." + list;
            case "listContentNullable" -> orZero(name + "?." + list);
            case "mapContentPresent" -> name + ".entries." + map;
            case "mapContentNullable" -> orZero(name + "?.entries?." + map);
            case "numericPresent" -> name + ".stripTrailingZeros().hashCode()";
            case "numericNullable" -> orZero(name + "?.stripTrailingZeros()?.hashCode()");
            case "deepPresent" -> "(" + deepHash + ")";
            case "deepNullable" -> orZero(name + "?.let { " + deepHashIt + " }");
            default -> orZero(name + "?.hashCode()");
        };
    }

    private static String orZero(String expression) {
        return "(" + expression + " ?: 0)";
    }

    private static String stem(DecidedModel.Equality.Mode mode) {
        return switch (mode) {
            case CONTENT -> "content";
            case LIST_CONTENT -> "listContent";
            case MAP_CONTENT -> "mapContent";
            case NUMERIC -> "numeric";
            case DEEP -> "deep";
            default -> "plain";
        };
    }

    /**
     * The annotation that makes a null of the property written. A required property needs it only when
     * it has a default, which makes it optional to the serializer.
     *
     * @param field the decided property
     * @return the annotation, or null when the property takes none
     */
    @Nullable
    static Object writesNull(DecidedModel.Field field) {
        final boolean omissible = !field.required() || field.defaultText() != null;
        return field.writesNull() && omissible ? field.annotations().get("writesNull") : null;
    }

    /**
     * The named examples of a property, each as one KDoc line: the summary, the description when the document has
     * one, and the value.
     */
    List<String> pluralExamples(@Nullable Object examples) {
        final List<String> out = new ArrayList<>();
        if (examples instanceof List) {
            for (final Object entry : (List<?>) examples) {
                final Map<?, ?> example = (Map<?, ?>) entry;
                final Object description = example.get("description");
                final String text = line.apply(description == null ? "" : description.toString());
                out.add("Example \"" + KotlinApiViews.kdoc(example.get("summary")) + "\""
                        + (text.isEmpty() ? "" : " — " + text)
                        + "; value: " + KotlinApiViews.kdoc(example.get("value")));
            }
        }
        return out;
    }
}
