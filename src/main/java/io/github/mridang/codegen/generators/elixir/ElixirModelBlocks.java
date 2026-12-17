package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedModel.Field;
import io.github.mridang.codegen.generators.model.DecidedModel.Member;
import io.github.mridang.codegen.generators.model.DecidedModel.Variant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * The blocks of the Elixir model template: which module a schema becomes and which of its optional parts
 * are written, as lists the logicless template loops over.
 */
public final class ElixirModelBlocks {

    private final CodegenModel model;

    @Nullable
    private final DecidedModel decided;

    private final UnaryOperator<String> singleLine;

    ElixirModelBlocks(CodegenModel model, UnaryOperator<String> singleLine) {
        this.model = model;
        final Object view = model.vendorExtensions.get("decided");
        this.decided = view instanceof DecidedModel ? (DecidedModel) view : null;
        this.singleLine = singleLine;
    }

    public List<Boolean> enumerations() {
        return OptionalBlock.when(decided != null && decided.enumeration());
    }

    public List<Boolean> exclusiveUnions() {
        return OptionalBlock.when(decided != null && !decided.enumeration() && decided.exclusiveUnion());
    }

    public List<Boolean> inclusiveUnions() {
        return OptionalBlock.when(decided != null && !decided.enumeration() && !decided.exclusiveUnion()
                && decided.inclusiveUnion());
    }

    private boolean plain() {
        return decided != null && !decided.enumeration() && !decided.exclusiveUnion() && !decided.inclusiveUnion();
    }

    public List<Boolean> tuples() {
        return OptionalBlock.when(plain() && decided != null && decided.positional());
    }

    public List<Boolean> records() {
        return OptionalBlock.when(plain() && decided != null && !decided.positional() && decided.hasFields());
    }

    /** A schema with no fields, and one that only renames another and so has no decided view. */
    public List<Boolean> fieldless() {
        return OptionalBlock.when(decided == null || (plain() && !decided.positional() && !decided.hasFields()));
    }

    public List<Boolean> deprecations() {
        return OptionalBlock.when(decided != null && decided.notedDeprecated());
    }

    public List<String> descriptions() {
        return OptionalBlock.of(model.description);
    }

    public List<Boolean> undescribed() {
        return OptionalBlock.when(model.description == null);
    }

    public List<String> descriptionLines() {
        final String description = model.description;
        return description == null ? Collections.emptyList() : List.of(singleLine.apply(description));
    }

    public List<Map<String, Object>> externalDocs() {
        if (model.externalDocumentation == null) {
            return Collections.emptyList();
        }
        final Map<String, Object> docs = new HashMap<>();
        put(docs, "text", model.vendorExtensions.get("externalDocText"));
        put(docs, "url", model.externalDocumentation.getUrl());
        return List.of(docs);
    }

    private static void put(Map<String, Object> row, String key, @Nullable Object value) {
        row.put(key, value == null ? "" : value);
    }

    private DecidedModel view() {
        if (decided == null) {
            throw new IllegalStateException("No decided view for " + model.classname);
        }
        return decided;
    }

    public List<Map<String, Object>> members() {
        return memberRows(view());
    }

    public List<Map<String, Object>> firstMembers() {
        final List<Map<String, Object>> rows = members();
        return rows.isEmpty() ? rows : rows.subList(0, 1);
    }

    public List<Map<String, Object>> valueTypes() {
        return valueTypes(view());
    }

    static List<Map<String, Object>> memberRows(DecidedModel owner) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Member> members = owner.members();
        for (int i = 0; i < members.size(); i++) {
            final Member member = members.get(i);
            final boolean last = i == members.size() - 1;
            final Map<String, Object> row = new HashMap<>();
            row.put("name", member.name());
            row.put("literal", member.literal());
            row.put("memberWireToken", member.memberWireToken());
            row.put("pipe", last ? "" : " | ");
            row.put("comma", last ? "" : ",");
            row.put("spacedComma", last ? "" : ", ");
            row.put("docs", ElixirTemplateView.isSet(member.doc()) ? OptionalBlock.of(member.docLine())
                    : Collections.emptyList());
            row.put("undocumented", OptionalBlock.when(!ElixirTemplateView.isSet(member.doc())));
            rows.add(row);
        }
        return rows;
    }

    /** The members of the typespec of value/1: the literals of a number or boolean enum, otherwise the raw type. */
    static List<Map<String, Object>> valueTypes(DecidedModel owner) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (owner.integerEnum() || owner.booleanValued()) {
            final List<Member> members = owner.members();
            for (int i = 0; i < members.size(); i++) {
                rows.add(Map.of("text", members.get(i).literal(), "pipe", i == members.size() - 1 ? "" : " | "));
            }
        } else {
            final Map<String, Object> row = new HashMap<>();
            put(row, "text", owner.rawType());
            row.put("pipe", "");
            rows.add(row);
        }
        return rows;
    }

    public List<Map<String, Object>> variants() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Variant> variants = view().variants();
        for (int i = 0; i < variants.size(); i++) {
            final Variant variant = variants.get(i);
            final boolean last = i == variants.size() - 1;
            final Map<String, Object> row = new HashMap<>();
            put(row, "typeText", variant.typeText());
            put(row, "listedType", variant.anyType() ? "AnyType" : variant.typeText());
            row.put("pipe", last ? "" : " | ");
            row.put("comma", last ? "" : ",");
            rows.add(row);
        }
        return rows;
    }

    public List<Variant> classVariants() {
        final List<Variant> rows = new ArrayList<>();
        for (final Variant variant : view().variants()) {
            if (variant.hasClass()) {
                rows.add(variant);
            }
        }
        return rows;
    }

    public List<Boolean> mappedVariantLists() {
        return OptionalBlock.when(view().discriminator() != null && !view().variants().isEmpty());
    }

    public List<Boolean> openVariantLists() {
        return OptionalBlock.when(view().discriminator() == null && !view().variants().isEmpty());
    }

    public List<Boolean> variantLists() {
        return OptionalBlock.when(!view().variants().isEmpty());
    }

    public List<String> discriminators() {
        return OptionalBlock.of(view().discriminator());
    }

    public List<Boolean> undiscriminated() {
        return OptionalBlock.when(view().discriminator() == null);
    }

    public List<String> discriminatorDefaults() {
        return OptionalBlock.of(view().discriminatorDefault());
    }

    public List<Boolean> noDiscriminatorDefaults() {
        return OptionalBlock.when(view().discriminatorDefault() == null);
    }

    public List<Boolean> mappingBlocks() {
        return OptionalBlock.when(!view().discriminatorMapping().isEmpty());
    }

    public List<Boolean> noMappings() {
        return OptionalBlock.when(view().discriminatorMapping().isEmpty());
    }

    public List<Map<String, Object>> mappings() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<DecidedModel.Mapping> mappings = view().discriminatorMapping();
        for (int i = 0; i < mappings.size(); i++) {
            final boolean last = i == mappings.size() - 1;
            final Map<String, Object> row = new HashMap<>();
            put(row, "value", mappings.get(i).value());
            put(row, "typeName", mappings.get(i).typeName());
            row.put("pipe", last ? "" : " | ");
            row.put("comma", last ? "" : ",");
            rows.add(row);
        }
        return rows;
    }

    public List<Boolean> discriminatedBases() {
        return OptionalBlock.when(view().discriminatedBase());
    }

    public int arity() {
        return view().arity();
    }

    public String additionalTypespec() {
        return view().additionalTypespec();
    }

    public List<Field> secretFields() {
        return view().secretFields();
    }

    public List<Field> int32Fields() {
        return view().int32Fields();
    }

    public List<Field> requiredValueFields() {
        return view().requiredValueFields();
    }

    public List<Field> requiredNullableFields() {
        return view().requiredNullableFields();
    }

    public List<Field> nullWrittenFields() {
        return view().nullWrittenFields();
    }

    /** The properties that carry examples, each with its examples. */
    public List<Map<String, Object>> exampleSets() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (model.vars == null) {
            return rows;
        }
        for (final CodegenProperty property : model.vars) {
            final Object examples = property.vendorExtensions.get("pluralExamples");
            if (examples != null && ElixirTemplateView.isSet(examples)) {
                rows.add(Map.of("examples", examples));
            }
        }
        return rows;
    }

    public List<Map<String, Object>> exFields() {
        return fieldRows(view().fields());
    }

    public List<Map<String, Object>> structFields() {
        return fieldRows(view().structFields());
    }

    private List<Map<String, Object>> fieldRows(List<Field> fields) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < fields.size(); i++) {
            final Field field = fields.get(i);
            final boolean last = i == fields.size() - 1;
            final Map<String, Object> row = new HashMap<>();
            row.put("name", field.name());
            put(row, "typespec", field.typespec());
            put(row, "wireLiteral", field.wireLiteral());
            row.put("runtimeType", String.valueOf(field.runtimeType()));
            row.put("comma", last ? "" : ",");
            row.put("structComma", !last || view().openProperties() ? "," : "");
            row.put("deprecations", OptionalBlock.when(field.deprecated()));
            row.put("readOnlys", OptionalBlock.when(field.readOnly()));
            row.put("writeOnlys", OptionalBlock.when(field.writeOnly()));
            final String defaultText = field.defaultText();
            row.put("defaults", ElixirTemplateView.isSet(defaultText) ? OptionalBlock.of(defaultText)
                    : Collections.emptyList());
            row.put("undefaulted", OptionalBlock.when(!ElixirTemplateView.isSet(defaultText)));
            final DecidedModel inline = field.inlineEnum();
            if (inline == null) {
                row.put("inlineTypes", Collections.emptyList());
                row.put("plainTypes", List.of(String.valueOf(field.runtimeType())));
            } else {
                final Map<String, Object> type = new HashMap<>();
                put(type, "runtimeOpen", field.runtimeOpen());
                put(type, "runtimeClose", field.runtimeClose());
                type.put("members", memberRows(inline));
                row.put("inlineTypes", List.of(type));
                row.put("plainTypes", Collections.emptyList());
            }
            rows.add(row);
        }
        return rows;
    }

    /** The modules nested in the model for the fields that hold one value of an inline enum. */
    public List<Map<String, Object>> inlineEnums() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Field field : view().structFields()) {
            final DecidedModel inline = field.inlineEnum();
            if (field.container() || inline == null) {
                continue;
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("typeName", inline.typeName());
            put(row, "wireLiteral", field.wireLiteral());
            row.put("members", memberRows(inline));
            row.put("valueTypes", valueTypes(inline));
            rows.add(row);
        }
        return rows;
    }

    public List<Boolean> exOpenProperties() {
        return OptionalBlock.when(view().openProperties());
    }

    public List<Map<String, Object>> typedAdditionalProperties() {
        if (!view().typedAdditionalProperties()) {
            return Collections.emptyList();
        }
        final Map<String, Object> row = new HashMap<>();
        put(row, "additionalValueType", view().additionalValueType());
        row.put("int32s", OptionalBlock.when(view().additionalShape() != null && view().additionalShape().int32()));
        row.put("nullables",
                OptionalBlock.when(view().additionalShape() != null && view().additionalShape().nullable()));
        return List.of(row);
    }

    public List<Boolean> closures() {
        return OptionalBlock.when(view().closed());
    }

    public List<Boolean> requiredBlocks() {
        return OptionalBlock.when(view().hasRequired());
    }

    public List<Map<String, Object>> enforcedFields() {
        return fieldRows(view().enforcedFields());
    }

    public List<Boolean> secretBlocks() {
        return OptionalBlock.when(view().hasSecrets());
    }
}
