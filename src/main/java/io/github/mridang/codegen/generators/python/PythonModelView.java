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

    PythonModelView(CodegenModel model, UnaryOperator<String> memberDoc, UnaryOperator<String> singleLine) {
        this.model = model;
        this.memberDoc = memberDoc;
        this.singleLine = singleLine;
    }

    private boolean decided(Predicate<DecidedModel> question) {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel && question.test((DecidedModel) view);
    }

    private List<Boolean> when(Predicate<DecidedModel> question) {
        return OptionalBlock.when(decided(question));
    }

    private List<Boolean> asClass(Predicate<DecidedModel> question) {
        return when(d -> !d.enumeration() && !d.positional() && question.test(d));
    }

    /** The model itself, as the context its file is written in. */
    public List<CodegenModel> models() {
        return List.of(model);
    }

    /** The decided model, as the context its file is written in; none when the model was not decided. */
    public List<DecidedModel> decidedModels() {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel ? List.of((DecidedModel) view) : List.of();
    }

    public List<Boolean> enumFiles() {
        return when(DecidedModel::enumeration);
    }

    public List<Boolean> tupleFiles() {
        return when(d -> !d.enumeration() && d.positional());
    }

    public List<Boolean> classFiles() {
        return asClass(d -> true);
    }

    public List<Boolean> exclusiveUnions() {
        return asClass(DecidedModel::exclusiveUnion);
    }

    public List<Boolean> inclusiveUnions() {
        return asClass(DecidedModel::inclusiveUnion);
    }

    public List<Boolean> objects() {
        return asClass(DecidedModel::object);
    }

    public List<Boolean> deprecations() {
        return when(DecidedModel::notedDeprecated);
    }

    /** The class the model extends, as no item when it extends the SDK's own base. */
    public List<String> parents() {
        final Object view = model.vendorExtensions.get("decided");
        final String parent = view instanceof DecidedModel ? ((DecidedModel) view).parent() : null;
        return OptionalBlock.of(parent == null || parent.isEmpty() ? null : parent);
    }

    public boolean noParent() {
        return parents().isEmpty();
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    /** The wire name of the property that tells the variants of the model apart. */
    public String discriminatorName() {
        final Object view = model.vendorExtensions.get("decided");
        final String name = view instanceof DecidedModel ? ((DecidedModel) view).discriminator() : null;
        return name == null ? "" : name;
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
        return view instanceof DecidedModel ? membersOf((DecidedModel) view, memberDoc) : List.of();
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
        return view instanceof DecidedModel ? ((DecidedModel) view).discriminatorMapping() : List.of();
    }

    /** Every mapped value, including those that select a variant which is no model. */
    public List<DecidedModel.Mapping> discriminatorValues() {
        final Object view = model.vendorExtensions.get("decided");
        return view instanceof DecidedModel ? ((DecidedModel) view).allMapping() : List.of();
    }

    public List<Boolean> mappedUnions() {
        return when(DecidedModel::discriminatedByMapping);
    }

    public List<Boolean> validatedUnions() {
        return when(d -> !d.discriminatedByMapping());
    }

    /** The default variant of the discriminator, as no item or one. */
    public List<String> discriminatorDefaults() {
        final Object view = model.vendorExtensions.get("decided");
        final String value = view instanceof DecidedModel ? ((DecidedModel) view).discriminatorDefault() : null;
        return OptionalBlock.of(value == null || value.isEmpty() ? null : value);
    }

    public List<Boolean> nullableUnions() {
        return when(DecidedModel::nullableUnion);
    }

    public List<Boolean> composedBases() {
        return when(DecidedModel::composesBase);
    }

    public List<Boolean> discriminatedBases() {
        return when(DecidedModel::discriminatedBase);
    }

    public List<Boolean> openProperties() {
        return when(DecidedModel::openProperties);
    }

    public List<Boolean> declaredProperties() {
        return when(d -> !d.openProperties());
    }

    /** The declared type of one additional property, as no item when any value is admitted. */
    public List<String> additionalTypes() {
        final Object view = model.vendorExtensions.get("decided");
        return OptionalBlock.of(
                view instanceof DecidedModel && ((DecidedModel) view).typedAdditionalProperties()
                        ? String.valueOf(((DecidedModel) view).additionalPropertiesType())
                        : null);
    }

    public boolean untypedAdditional() {
        return additionalTypes().isEmpty();
    }

    public List<Boolean> nullWriters() {
        return when(DecidedModel::hasWritesNull);
    }

    public List<Boolean> closed() {
        return when(DecidedModel::closed);
    }
}
