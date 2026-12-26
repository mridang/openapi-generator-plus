package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.openapitools.codegen.CodegenModel;

/**
 * What the logicless model template reads of one model, as {@code vendorExtensions.py}: which file
 * the model is written as, which blocks of it are printed (each a list of no items or one) and the
 * lists with their separators. It reads the decided model when the template asks.
 */
public final class PythonModelView {

    private final CodegenModel model;
    private final UnaryOperator<String> memberDoc;
    private final UnaryOperator<String> singleLine;
    private final String modelPackage;

    PythonModelView(
            CodegenModel model, UnaryOperator<String> memberDoc, UnaryOperator<String> singleLine, String modelPackage) {
        this.model = model;
        this.memberDoc = memberDoc;
        this.singleLine = singleLine;
        this.modelPackage = modelPackage;
    }

    private boolean decided(Predicate<DecidedModel> question) {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel decidedModel && question.test(decidedModel);
    }

    private boolean when(Predicate<DecidedModel> question) {
        return decided(question);
    }

    private boolean asClass(Predicate<DecidedModel> question) {
        return when(d -> !d.enumeration() && !d.positional() && question.test(d));
    }

    /** The model itself, as the context its file is written in. */
    public List<CodegenModel> models() {
        return List.of(model);
    }

    /** The decided model, as the context its file is written in; none when the model was not decided. */
    public List<DecidedModel> decidedModels() {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel decidedModel ? List.of(decidedModel) : List.of();
    }

    public boolean enumFiles() {
        return when(DecidedModel::enumeration);
    }

    public boolean tupleFiles() {
        return when(d -> !d.enumeration() && d.positional());
    }

    public boolean classFiles() {
        return asClass(d -> true);
    }

    public boolean exclusiveUnions() {
        return asClass(DecidedModel::exclusiveUnion);
    }

    public boolean inclusiveUnions() {
        return asClass(DecidedModel::inclusiveUnion);
    }

    public boolean objects() {
        return asClass(DecidedModel::object);
    }

    public boolean deprecations() {
        return when(DecidedModel::notedDeprecated);
    }

    /** The class the model extends, as no item when it extends the SDK's own base. */
    public List<String> parents() {
        final Object view = model.vendorExtensions.get("decided");
        final String parent = view instanceof DecidedModel decidedModel ? decidedModel.parent() : null;
        return OptionalBlock.of(parent == null || parent.isEmpty() ? null : parent);
    }

    public boolean noParent() {
        return parents().isEmpty();
    }

    /** The base class a model without a parent takes, or none. */
    public String noParentText() {
        return noParent() ? "ApiModel" : "";
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The external documentation of the schema, as no item or one. */
    public List<Map<String, String>> seeAlso() {
        if (model.externalDocumentation == null) {
            return List.of();
        }
        final Map<String, String> link = new HashMap<>();
        final String description = model.externalDocumentation.getDescription();
        final String url = model.externalDocumentation.getUrl();
        link.put("description", description == null ? "" : singleLine.apply(description));
        link.put("url", url == null ? "" : url);
        return List.of(link);
    }

    /** The members of an enum, each with its documentation line as no item or one. */
    public List<Map<String, Object>> members() {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel decidedModel ? membersOf(decidedModel, memberDoc) : List.of();
    }

    static List<Map<String, Object>> membersOf(DecidedModel enumeration, UnaryOperator<String> memberDoc) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final DecidedModel.Member member : enumeration.members()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("name", member.name());
            row.put("literal", member.literal());
            final String doc = member.doc();
            row.put("pyDocs", OptionalBlock.of(doc == null || doc.isEmpty() ? null : memberDoc.apply(doc)));
            out.add(row);
        }
        return out;
    }

    /** The slots of a tuple, each with the separator that follows it. */
    public List<Map<String, Object>> tupleSlots() {
        final List<String> types = new ArrayList<>();
        decidedModels().forEach(d -> d.fields().forEach(field -> types.add(field.typeText())));
        return slots(types);
    }

    /** The variants of a union, each with its separator and how a value of it is recognised. */
    public List<Map<String, Object>> variants() {
        final List<String> types = new ArrayList<>();
        final List<Boolean> checkable = new ArrayList<>();
        decidedModels().forEach(d -> d.variants().forEach(variant -> {
            types.add(variant.typeText());
            checkable.add(variant.instanceCheckable());
        }));
        final List<Map<String, Object>> rows = slots(types);
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).put("pyInstanceChecks", OptionalBlock.when(checkable.get(i)));
            rows.get(i).put("pyAdapterChecks", OptionalBlock.when(!checkable.get(i)));
        }
        return rows;
    }

    static List<Map<String, Object>> slots(List<String> types) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < types.size(); i++) {
            final Map<String, Object> row = new HashMap<>();
            row.put("typeText", types.get(i));
            row.put("separator", i == types.size() - 1 ? "" : ", ");
            out.add(row);
        }
        return out;
    }

    /** The values of the discriminator, each with the variant it names. */
    public List<DecidedModel.Mapping> discriminatorMapping() {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel decidedModel ? decidedModel.discriminatorMapping() : List.of();
    }

    /** Every mapped value, including those that select a variant which is no model. */
    public List<DecidedModel.Mapping> discriminatorValues() {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel decidedModel ? decidedModel.allMapping() : List.of();
    }

    public boolean mappedUnions() {
        return when(DecidedModel::discriminatedByMapping);
    }

    /** Whether a union chosen by its discriminator must hold a value; a nullable one may hold null. */
    public boolean setMappedUnions() {
        return when(d -> d.discriminatedByMapping() && !d.nullableUnion());
    }

    public boolean validatedUnions() {
        return when(d -> !d.discriminatedByMapping());
    }

    /** The default variant of the discriminator, as no item or one. */
    public List<String> discriminatorDefaults() {
        final Object view = model.vendorExtensions.get("decided");
        final String value = view instanceof DecidedModel decidedModel ? decidedModel.discriminatorDefault() : null;
        return OptionalBlock.of(value == null || value.isEmpty() ? null : value);
    }

    public boolean nullableUnions() {
        return when(DecidedModel::nullableUnion);
    }

    public boolean composedBases() {
        return when(DecidedModel::composesBase);
    }

    /** The import of the base class of a composed model from the file of that base, as one line or none. */
    public List<String> composedBaseLines() {
        if (!composedBases()) {
            return List.of();
        }
        final Object view = model.vendorExtensions.get("decided");
        final String parentFile =
                view instanceof DecidedModel decidedModel ? java.util.Objects.toString(decidedModel.parentFile(), "") : "";
        return List.of("from " + modelPackage + "." + parentFile + " import " + String.join("", parents())
                + noParentText());
    }

    public boolean discriminatedBases() {
        return when(DecidedModel::discriminatedBase);
    }

    public boolean openProperties() {
        return when(DecidedModel::openProperties);
    }

    public boolean declaredProperties() {
        return when(d -> !d.openProperties());
    }

    /** The declared type of one additional property, as no item when any value is admitted. */
    public List<String> additionalTypes() {
        final Object view = model.vendorExtensions.get("decided");
        return OptionalBlock.of(
                view instanceof DecidedModel decidedModel && decidedModel.typedAdditionalProperties()
                        ? String.valueOf(decidedModel.additionalPropertiesType())
                        : null);
    }

    public boolean untypedAdditional() {
        return additionalTypes().isEmpty();
    }

    /** The type of the additional properties of a model that declares none, or none. */
    public String untypedAdditionalText() {
        return untypedAdditional() ? "Any" : "";
    }

    public boolean nullWriters() {
        return when(DecidedModel::hasWritesNull) || threeStates();
    }

    /** True when a property of the model holds three states (D460). */
    public boolean threeStates() {
        return when(DecidedModel::hasThreeState);
    }

    /** The attribute names of the properties that hold three states, as the literals of a tuple. */
    public String threeStateNames() {
        final StringBuilder names = new StringBuilder("(");
        if (model.vendorExtensions.get("decided") instanceof DecidedModel decided) {
            decided.fields().stream().filter(DecidedModel.Field::threeState)
                    .forEach(field -> names.append('\'').append(field.name()).append("', "));
        }
        return names.append(')').toString();
    }

    /** What the dict form of the model prints (D1125), as no item or one. */
    public List<Object> dicts() {
        final Object dicts = model.vendorExtensions.get("dicts");
        return dicts == null ? List.of() : List.of(dicts);
    }

    /** The name under which the dict form of the model is exported, as no item or one. */
    public List<String> dictNames() {
        return OptionalBlock.of((String) model.vendorExtensions.get("dictName"));
    }

    public boolean closed() {
        return when(DecidedModel::closed);
    }
}
