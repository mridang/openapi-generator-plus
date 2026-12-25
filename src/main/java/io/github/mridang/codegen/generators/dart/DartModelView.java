package io.github.mridang.codegen.generators.dart;

import io.github.mridang.codegen.generators.model.ModelProse;
import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelSentence;
import io.github.mridang.codegen.generators.model.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * What the Dart model templates print for one model. The templates are logicless: every choice is made
 * here, as a value or as a list of no items or one item that the template loops over. Exactly one of the
 * declaration lists ({@link #tuples()}, {@link #enumerations()}, {@link #objects()}, the four unions) has
 * an item for a model that declares a type.
 */
@edu.umd.cs.findbugs.annotations.SuppressFBWarnings(value = "EI_EXPOSE_REP2", justification = "a template view, read when the template asks")
public final class DartModelView {

    /** The line break and indentation that join the terms of the equality operator. */
    private static final String EQUALITY_JOIN = " &&";
    private static final String EQUALITY_END = ";";

    private static final String EXTRA_INITIALIZER = " : _additionalProperties = additionalProperties";
    private static final String EXTRA_DUMP_SCOPE = " and the additionalProperties map";
    private static final String EXTRA_EQUALITY =
            "const DeepCollectionEquality().equals(additionalProperties, other.additionalProperties)";
    private static final String EXTRA_HASH = "const DeepCollectionEquality().hash(additionalProperties)";
    private static final String EXTRA_DUMP = "additionalProperties: $additionalProperties";

    private final CodegenModel model;
    private final DocText docs;
    private final UnaryOperator<String> camelCase;
    private final UnaryOperator<String> pascalCase;

    /**
     * Creates the view.
     *
     * @param model the model, with its decided view attached
     * @param docs the doc comment rules of the language
     * @param camelCase how the name of a variant constructor is derived from a type
     * @param pascalCase how the suffix of a variant accessor is derived from a type
     */
    public DartModelView(
            CodegenModel model, DocText docs, UnaryOperator<String> camelCase, UnaryOperator<String> pascalCase) {
        this.model = model;
        this.docs = docs;
        this.camelCase = camelCase;
        this.pascalCase = pascalCase;
    }

    private DecidedModel decided() {
        return (DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"));
    }

    private static boolean has(@Nullable Object value) {
        return OptionalBlock.isSet(value);
    }

    private static String text(@Nullable Object value) {
        return Objects.toString(value, "");
    }

    private String docLine() {
        final DecidedModel view = decided();
        if (!has(model.description)) {
            return ModelSentence.of(view).about(model.classname);
        }
        return docs.comment(text(model.description));
    }

    private void describe(Map<String, Object> out) {
        out.put("descriptions", has(model.description)
                ? List.of(docs.comment(text(model.description))) : List.of());
        out.put("undescribed", OptionalBlock.when(!has(model.description)));
        out.put("docLine", docLine());
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided());
    }

    /**
     * The {@code match} method of a union (D1103), as a list that is empty for a model that has none. A
     * list or bytes variant has no {@code isX}, so a union with one has no such method. A free-form
     * object is held as an {@code Object}, which every value is, so it may only be the last variant: a
     * variant after it would never be called.
     */
    public List<Map<String, Object>> matches() {
        final DecidedModel view = decided();
        if (view.positional() || !(view.exclusiveUnion() || view.inclusiveUnion())) {
            return List.of();
        }
        final List<Map<String, String>> cases = new ArrayList<>();
        for (final DecidedModel.Variant variant : view.variants()) {
            final Shape shape = variant.shape();
            final boolean last = cases.size() == view.variants().size() - 1;
            if (shape == null || !hasAccessors(shape) || (!last && "Object".equals(variant.typeText()))) {
                return List.of();
            }
            cases.add(Map.of(
                    "name", pascalCase.apply(text(variant.distinctTypeText())),
                    "typeText", text(variant.typeText())));
        }
        return List.of(Map.of("matchCases", cases));
    }

    /** Whether a variant of the shape has an {@code isX} and an {@code asX}. */
    private static boolean hasAccessors(Shape shape) {
        return (!shape.list() && !shape.map() && !shape.bytes()) || (shape.map() && shape.freeForm());
    }

    /** The class declaration of the model, as a list of one item for a model that is a class and none for a tuple. */
    public List<Boolean> classBody() {
        return OptionalBlock.when(!decided().positional());
    }

    /** The tuple the model declares. */
    public List<Map<String, Object>> tuples() {
        final DecidedModel view = decided();
        if (!view.positional()) {
            return List.of();
        }
        final Map<String, Object> out = new HashMap<>();
        describe(out);
        out.put("arity", view.arity());
        out.put("functionStem", view.functionStem());
        out.put("singleComma", view.single() ? "," : "");
        final List<Map<String, Object>> fields = new ArrayList<>();
        final List<Map<String, Object>> coded = new ArrayList<>();
        final List<DecidedModel.Field> declared = view.fields();
        for (int i = 0; i < declared.size(); i++) {
            final DecidedModel.Field field = declared.get(i);
            fields.add(Map.of(
                    "typeText", text(field.typeText()),
                    "separator", i == declared.size() - 1 ? "" : ", "));
            final Shape shape = field.shape();
            if (shape != null) {
                final Map<String, Object> row = new HashMap<>();
                row.put("coded", field.coded());
                row.put("shapeCoded", shape.coded());
                row.put("index", field.index());
                row.put("position", field.position());
                coded.add(row);
            }
        }
        out.put("tupleFields", fields);
        out.put("codedFields", coded);
        return List.of(out);
    }

    /** The enum the model declares. */
    public List<Map<String, Object>> enumerations() {
        final DecidedModel view = decided();
        if (view.positional() || !view.enumeration()) {
            return List.of();
        }
        final Map<String, Object> out = enumeration(view);
        describe(out);
        return List.of(out);
    }

    private Map<String, Object> enumeration(DecidedModel view) {
        final Map<String, Object> out = new HashMap<>();
        out.put("typeName", view.typeName());
        out.put("rawType", view.rawType());
        out.put("toStringExpression", view.stringValued() ? "value" : "value.toString()");
        final List<Map<String, Object>> members = new ArrayList<>();
        for (final DecidedModel.Member member : view.members()) {
            final Map<String, Object> row = new HashMap<>();
            final String doc = member.doc();
            row.put("doc", docs.line(has(doc) ? text(doc) : ModelSentence.aboutValue(text(member.literal()))));
            row.put("literal", text(member.literal()));
            row.put("name", text(member.name()));
            members.add(row);
        }
        out.put("members", members);
        return out;
    }

    private String extraType() {
        final DecidedModel view = decided();
        if (!view.typedAdditionalProperties()) {
            return "dynamic";
        }
        final Shape shape = view.additionalShape();
        if (shape == null) {
            return "";
        }
        return shape.nullable() ? shape.typeText() + "?" : shape.typeText();
    }

    private List<Map<String, Object>> variables() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final CodegenProperty property : model.vars) {
            final DecidedModel.Field field = (DecidedModel.Field) property.vendorExtensions.get("decided");
            if (field != null && field.inherited()) {
                continue;
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("descriptions", has(property.description)
                    ? List.of(docs.comment(text(property.description))) : List.of());
            row.put("examples", has(property.example)
                    ? List.of(docs.comment(text(property.example))) : List.of());
            final List<Map<String, String>> plural = new ArrayList<>();
            final Object examples = property.vendorExtensions.get("pluralExamples");
            if (examples instanceof List) {
                for (final Object example : (List<?>) examples) {
                    final Object row2 = Objects.requireNonNull(example);
                    plural.add(Map.of(
                            "summary", DartOperationView.doc(DartOperationView.field(row2, "summary")),
                            "prose", DartOperationView.doc(DartOperationView.field(row2, "description")),
                            "value", BetterDartCodegen.toDartDocLines(DartOperationView.field(row2, "value"))));
                }
            }
            row.put("namedExamples", plural);
            row.put("readOnlyNotes", ModelProse.readOnly(field != null && field.notedReadOnly()));
            row.put("writeOnlyNotes", ModelProse.writeOnly(field != null && field.notedWriteOnly()));
            row.put("deprecations", OptionalBlock.when(field != null && field.deprecated()));
            row.put("declarations", field == null ? List.of() : List.of(Map.of(
                    "typeText", text(field.typeText()), "name", text(field.name()))));
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> fields() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Field field : decided().fields()) {
            out.add(field(field));
        }
        return out;
    }

    /** The default of a three-state parameter: a property the caller does not name is absent (D460). */
    private static final String ABSENT = "const " + ModelDescriptor.THREE_STATE_TYPE + ".absent()";

    /** The comparison of one declared field in the equality operator. */
    static String equalityTerm(DecidedModel.Field field) {
        // The parameter of operator == is named other, so a field of that name is read through this.
        final String name = text(field.name());
        final String receiver = "other".equals(field.name()) ? "this." : "";
        return field.equality().content()
                ? "const DeepCollectionEquality().equals(" + receiver + name + ", other." + name + ")"
                : receiver + name + " == other." + name;
    }

    /** The hash of one declared field in hashCode. */
    static String hashTerm(DecidedModel.Field field) {
        final String name = text(field.name());
        return field.equality().content() ? "const DeepCollectionEquality().hash(" + name + ")" : name;
    }

    /**
     * The text one declared field prints in toString. A redacted field is printed through its secret type,
     * which writes the mask when it is set and null when it is not.
     */
    static String dumpTerm(DecidedModel.Field field) {
        final String name = text(field.name());
        return name + ": $" + name;
    }

    static Map<String, Object> field(DecidedModel.Field field) {
        final Map<String, Object> row = new HashMap<>();
        final boolean required = field.required();
        final boolean nullable = field.nullable();
        final String constant = field.constantDefault();
        final String defaultText = field.defaultText();
        row.put("name", text(field.name()));
        row.put("wireLiteral", text(field.wireLiteral()));
        row.put("coded", field.coded());
        row.put("typeText", text(field.typeText()));
        row.put("bareType", text(field.bareType()));
        row.put("receiver", field.inherited() ? "super" : "this");
        final boolean threeState = field.threeState();
        row.put("constantDefaults", threeState ? List.of(ABSENT) : has(constant) ? List.of(text(constant)) : List.of());
        row.put("requiredParameters", OptionalBlock.when(!has(constant) && required));
        row.put("optionalParameters", OptionalBlock.when(!has(constant) && !required && !threeState));
        final Shape shape = field.shape();
        row.put("fillsDefault", required && has(constant) && shape != null && shape.writtenAsIs()
                ? List.of(text(defaultText)) : List.of());
        row.put("presenceChecks", OptionalBlock.when(required && nullable));
        row.put("valueChecks", OptionalBlock.when(required && !nullable));
        row.put("requiredReads", OptionalBlock.when(required && !nullable));
        row.put("defaultedReads", !required && has(defaultText) ? List.of(text(defaultText)) : List.of());
        row.put("optionalReads", OptionalBlock.when(
                (required && nullable) || (!required && !has(defaultText) && !threeState)));
        row.put("threeStateReads", OptionalBlock.when(threeState));
        row.put("threeStateWrites", OptionalBlock.when(threeState));
        row.put("typedCopies", OptionalBlock.when(field.strict() || threeState));
        row.put("looseCopies", OptionalBlock.when(!field.strict() && !threeState));
        row.put("strictWrites", OptionalBlock.when(field.strict() && !threeState));
        row.put("looseWrites", OptionalBlock.when(!field.strict() && !threeState));
        row.put("nullWrites", OptionalBlock.when(!field.strict() && field.writesNull()));
        return row;
    }

    /** Each term with the separator that follows it: ", " between terms and none after the last. */
    static List<Map<String, Object>> separated(List<String> terms) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < terms.size(); i++) {
            rows.add(Map.of("term", terms.get(i), "separator", i == terms.size() - 1 ? "" : ", "));
        }
        return rows;
    }

    /**
     * One line of the equality operator per declared field and the extra properties. Each line ends with the
     * join that continues the expression, and the last one with the semicolon that ends it.
     */
    private List<Map<String, Object>> equalities(DecidedModel view, boolean extra) {
        final List<String> terms = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            terms.add(equalityTerm(field));
        }
        if (extra) {
            terms.add(EXTRA_EQUALITY);
        }
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < terms.size(); i++) {
            rows.add(Map.of("term", terms.get(i), "terminator", i == terms.size() - 1 ? EQUALITY_END : EQUALITY_JOIN));
        }
        return rows;
    }

    /** The text that ends the line of the type test: the join to the first term, or the semicolon without any. */
    private static String equalityHead(boolean any) {
        return any ? EQUALITY_JOIN : EQUALITY_END;
    }

    private static List<String> hashTerms(DecidedModel view, boolean extra) {
        final List<String> terms = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            terms.add(hashTerm(field));
        }
        if (extra) {
            terms.add(EXTRA_HASH);
        }
        return terms;
    }

    private static List<String> dumpTerms(DecidedModel view, boolean extra) {
        final List<String> terms = new ArrayList<>();
        for (final DecidedModel.Field field : view.fields()) {
            terms.add(dumpTerm(field));
        }
        if (extra) {
            terms.add(EXTRA_DUMP);
        }
        return terms;
    }

    /** The word before the class keyword: abstract when the class is the base of a discriminated allOf. */
    static String abstractPrefix(boolean extended) {
        return extended ? "abstract " : "";
    }

    /** The clause after the class name that names the parent, or nothing when the class has none. */
    static String extendsClause(@Nullable String parent) {
        return has(parent) ? " extends " + parent : "";
    }

    /** The class the model declares, when it is an object. */
    public List<Map<String, Object>> objects() {
        final DecidedModel view = decided();
        if (view.positional() || !view.object()) {
            return List.of();
        }
        final Map<String, Object> out = new HashMap<>();
        describe(out);
        out.put("externalLinks", model.externalDocumentation == null ? List.of() : List.of(Map.of(
                "url", text(model.externalDocumentation.getUrl()),
                "text", DartOperationView.doc(model.externalDocumentation.getDescription()))));
        out.put("deprecations", OptionalBlock.when(view.notedDeprecated()));
        final List<Map<String, Object>> nested = new ArrayList<>();
        for (final DecidedModel declared : view.nestedEnums()) {
            final Map<String, Object> row = enumeration(declared);
            row.put("declaringField", text(declared.declaringField()));
            nested.add(row);
        }
        out.put("nestedEnums", nested);
        final String parent = view.parent();
        out.put("abstractPrefix", abstractPrefix(view.extended()));
        out.put("extendsClause", extendsClause(parent));
        out.put("toJsonOverrides", OptionalBlock.when(has(parent)));
        out.put("variables", variables());
        out.put("modelFields", fields());
        final boolean extra = has(view.additionalPropertiesType());
        final boolean hasFields = view.hasFields();
        out.put("extras", extra ? List.of(Map.of("extraType", extraType())) : List.of());
        out.put("constructorInitializer", extra ? EXTRA_INITIALIZER : "");
        out.put("openKeyScopes", OptionalBlock.when(extra));
        out.put("dumpScope", extra ? EXTRA_DUMP_SCOPE : "");
        final List<Map<String, Object>> equalities = equalities(view, extra);
        out.put("equalityHead", equalityHead(!equalities.isEmpty()));
        out.put("equalities", equalities);
        out.put("hashes", separated(hashTerms(view, extra)));
        out.put("dumps", separated(dumpTerms(view, extra)));
        out.put("fieldConstructors", OptionalBlock.when(hasFields));
        out.put("extraConstructors", OptionalBlock.when(!hasFields && extra));
        out.put("emptyConstructors", OptionalBlock.when(!hasFields && !extra));
        final Shape additional = view.additionalShape();
        out.put("typedExtras", extra && view.typedAdditionalProperties() && additional != null
                ? List.of(Map.of("shapeCoded", additional.coded())) : List.of());
        out.put("untypedExtras", OptionalBlock.when(extra && !view.typedAdditionalProperties()));
        out.put("extraValue", additional == null ? "wireValue(entry.value)" : text(additional.coded().get("entryValue")));
        out.put("closings", OptionalBlock.when(!view.extended() && view.closed()));
        out.put("threeStateModels", OptionalBlock.when(view.hasThreeState()));
        out.put("copies", OptionalBlock.when(!view.extended() && (hasFields || extra)));
        out.put("dispatchers", view.extended() ? List.of(dispatcher()) : List.of());
        out.put("decoders", OptionalBlock.when(!view.extended()));
        return List.of(out);
    }

    private Map<String, Object> dispatcher() {
        final DecidedModel view = decided();
        final Map<String, Object> out = new HashMap<>();
        final String fallback = view.discriminatorDefault();
        out.put("discriminatorLiteral", view.discriminatorLiteral());
        out.put("discriminatorLiteralDouble", view.discriminatorLiteralDouble());
        out.put("requiredDiscriminators", OptionalBlock.when(!has(fallback)));
        out.put("fallbacks", has(fallback) ? List.of(text(fallback)) : List.of());
        out.put("composed", view.composed());
        out.put("mappings", mappings(view));
        return out;
    }

    /** One row per mapped value; a variant that is no model holds the decoded JSON object as it is. */
    private List<Map<String, Object>> mappings(DecidedModel view) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final DecidedModel.Mapping mapping : view.allMapping()) {
            rows.add(Map.of(
                    "valueLiteral", mapping.valueLiteral(),
                    "decoded", mapping.plain() ? "json" : text(mapping.typeName()) + ".fromJson(json)"));
        }
        return rows;
    }

    private Map<String, Object> variant(DecidedModel.Variant variant) {
        final Map<String, Object> row = new HashMap<>();
        final Shape shape = variant.shape();
        row.put("typeText", text(variant.typeText()));
        row.put("accessors", shape != null && hasAccessors(shape)
                ? List.of(Map.of(
                        "constructorName", camelCase.apply(text(variant.distinctTypeText())),
                        "accessorName", pascalCase.apply(text(variant.distinctTypeText()))))
                : List.of());
        final String coded = shape == null ? "" : text(shape.coded().get("variant"));
        final boolean keyed = shape != null && (shape.object() || shape.union() || shape.map());
        final boolean free = variant.freeForm();
        row.put("decoded", shape == null ? List.of() : List.of(coded));
        row.put("unkeyed", shape != null && !keyed ? List.of(coded) : List.of());
        row.put("keyed", keyed ? List.of(coded) : List.of());
        row.put("freeForms", OptionalBlock.when(free));
        row.put("merged", !free && shape != null && !keyed ? List.of(coded) : List.of());
        row.put("guarded", !free && keyed ? List.of(coded) : List.of());
        return row;
    }

    private List<Map<String, Object>> union(boolean matches, boolean value) {
        final DecidedModel view = decided();
        if (view.positional() || !matches || view.valueUnion() != value) {
            return List.of();
        }
        final Map<String, Object> out = new HashMap<>();
        describe(out);
        out.put("deprecations", OptionalBlock.when(view.notedDeprecated()));
        final List<Map<String, Object>> variants = new ArrayList<>();
        view.variants().forEach(v -> variants.add(variant(v)));
        out.put("variants", variants);
        final Map<Object, Map<String, Object>> byType = new LinkedHashMap<>();
        variants.forEach(v -> byType.putIfAbsent(v.get("typeText"), v));
        out.put("typeChecks", view.holdsAnyValue()
                ? List.of()
                : List.of(Map.of("variants", List.copyOf(byType.values()))));
        final boolean mapped = view.mapsDiscriminator();
        out.put("mappedDecoders", mapped ? List.of(dispatcher()) : List.of());
        out.put("triedDecoders", OptionalBlock.when(!mapped));
        return List.of(out);
    }

    /** The oneOf of values the model declares. */
    public List<Map<String, Object>> valueOneOfs() {
        return union(decided().exclusiveUnion(), true);
    }

    /** The oneOf of models the model declares. */
    public List<Map<String, Object>> oneOfs() {
        return union(decided().exclusiveUnion(), false);
    }

    /** The anyOf of values the model declares. */
    public List<Map<String, Object>> valueAnyOfs() {
        return union(decided().inclusiveUnion(), true);
    }

    /** The anyOf of models the model declares. */
    public List<Map<String, Object>> anyOfs() {
        return union(decided().inclusiveUnion(), false);
    }
}
