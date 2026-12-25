package io.github.mridang.codegen.generators.elixir;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedModel.Field;
import io.github.mridang.codegen.generators.model.DecidedModel.Member;
import io.github.mridang.codegen.generators.model.DecidedModel.Variant;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelSentence;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

/**
 * The blocks of the Elixir model template: which module a schema becomes and which of its optional parts
 * are written, as lists the logicless template loops over.
 */
public final class ElixirModelBlocks {

    /** A name Elixir reads as one word. */
    private static final Pattern BARE_ATOM = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private final CodegenModel model;

    @Nullable
    private final DecidedModel decided;

    private final String moduleName;

    private final UnaryOperator<String> singleLine;

    ElixirModelBlocks(CodegenModel model, String moduleName, UnaryOperator<String> singleLine) {
        this.model = model;
        this.moduleName = moduleName;
        final Object view = model.vendorExtensions.get("decided");
        this.decided = view instanceof DecidedModel decidedModel ? decidedModel : null;
        this.singleLine = singleLine;
    }

    public boolean exEnumerations() {
        return decided != null && decided.enumeration();
    }

    public boolean exExclusiveUnions() {
        return decided != null && !decided.enumeration() && decided.exclusiveUnion();
    }

    public boolean exInclusiveUnions() {
        return decided != null && !decided.enumeration() && !decided.exclusiveUnion()
                && decided.inclusiveUnion();
    }

    private boolean plain() {
        return decided != null && !decided.enumeration() && !decided.exclusiveUnion() && !decided.inclusiveUnion();
    }

    public boolean exTuples() {
        return plain() && decided != null && decided.positional();
    }

    public boolean exRecords() {
        return plain() && decided != null && !decided.positional() && decided.hasFields();
    }

    /** A schema with no fields, and one that only renames another and so has no decided view. */
    public boolean exFieldless() {
        return decided == null || (plain() && !decided.positional() && !decided.hasFields());
    }

    /** The attribute that marks the module of a deprecated schema, none for any other. */
    public List<String> exDeprecations() {
        return OptionalBlock.of(decided != null && decided.notedDeprecated()
                ? "@moduledoc deprecated: \"This schema is deprecated.\"" : null);
    }

    /** What the moduledoc of a model says: its description, or the sentence of its kind. */
    public String exDoc() {
        return model.description == null ? ModelSentence.of(decided).about(classname()) : model.description;
    }

    public List<String> exDescriptionLines() {
        final String description = model.description;
        return description == null ? Collections.emptyList() : List.of(singleLine.apply(description));
    }

    /** The first line of the moduledoc of an enumeration: its description, or the sentence that stands for it. */
    public String exEnumerationDocLine() {
        return docLine(ModelSentence.ENUMERATION.about(classname()));
    }

    /** The first line of the moduledoc of a tuple model: its description, or the sentence that stands for it. */
    public String exTupleDocLine() {
        return docLine("Tuple model for " + classname() + ": a JSON array of exactly " + arity()
                + " elements, held as an Elixir tuple of the same arity.");
    }

    private String docLine(final String fallback) {
        final List<String> lines = exDescriptionLines();
        return lines.isEmpty() ? fallback : lines.get(0);
    }

    private String classname() {
        return Objects.toString(model.classname, "");
    }

    public List<Map<String, Object>> exExternalDocs() {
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

    public List<Map<String, Object>> exFirstMembers() {
        final List<Map<String, Object>> rows = members();
        return rows.isEmpty() ? rows : rows.subList(0, 1);
    }

    public List<Map<String, Object>> exValueTypes() {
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
            row.put("exDocs", OptionalBlock.isSet(member.doc()) ? OptionalBlock.of(member.docLine())
                    : Collections.emptyList());
            row.put("exValueNotes", OptionalBlock.of(OptionalBlock.isSet(member.doc()) ? null
                    : ElixirModelDescriptor.DESCRIPTOR.stringLiteral(ModelSentence.aboutValue(member.literal()))));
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

    public List<Variant> exClassVariants() {
        final List<Variant> rows = new ArrayList<>();
        for (final Variant variant : view().variants()) {
            if (variant.hasClass()) {
                rows.add(variant);
            }
        }
        return rows;
    }

    public boolean exMappedVariantLists() {
        return view().discriminator() != null && !view().variants().isEmpty();
    }

    public boolean exOpenVariantLists() {
        return view().discriminator() == null && !view().variants().isEmpty();
    }

    public boolean exVariantLists() {
        return !view().variants().isEmpty();
    }

    /** Whether the model is a discriminated union, which reads its variant by the discriminator's key. */
    public boolean exDiscriminated() {
        return view().discriminator() != null;
    }

    @javax.annotation.Nullable
    public String exDiscriminators() {
        final String name = view().discriminator();
        return name == null ? null : atom(name);
    }

    /** The atom that spells {@code name}: bare when Elixir reads the name as one word, quoted otherwise. */
    static String atom(final String name) {
        return BARE_ATOM.matcher(name).matches() ? ":" + name
                : ":" + ElixirModelDescriptor.DESCRIPTOR.stringLiteral(name);
    }

    /** The values of this view by name, as blocks of one item or none. */
    public java.util.Map<String, List<Object>> opt() {
        return io.github.mridang.codegen.generators.DecidedFlags.value(this);
    }

    public boolean exUndiscriminated() {
        return view().discriminator() == null;
    }

    /** The typespec of the argument of build/1: the map, list or nil of a discriminated union, or term(). */
    public String exBuildTypespec() {
        return view().discriminator() == null ? "term()" : "map() | list() | nil";
    }

    @javax.annotation.Nullable
    public String exDiscriminatorDefaults() {
        return view().discriminatorDefault();
    }

    public boolean exNoDiscriminatorDefaults() {
        return view().discriminatorDefault() == null;
    }

    public boolean exMappingBlocks() {
        return !view().allMapping().isEmpty();
    }

    public boolean exNoMappings() {
        return view().allMapping().isEmpty();
    }

    public List<Map<String, Object>> exMappings() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<DecidedModel.Mapping> mappings = view().allMapping();
        for (int i = 0; i < mappings.size(); i++) {
            final boolean last = i == mappings.size() - 1;
            final Map<String, Object> row = new HashMap<>();
            put(row, "valueLiteral", mappings.get(i).valueLiteral());
            /* A variant that is no model is the atom of its type text, such as :"map()". */
            put(row, "atom", mappings.get(i).plain()
                    ? ":\"" + mappings.get(i).typeName() + "\""
                    : ":" + mappings.get(i).typeName());
            row.put("pipe", last ? "" : " | ");
            row.put("comma", last ? "" : ",");
            rows.add(row);
        }
        return rows;
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(decided, this);
    }

    public int arity() {
        return view().arity();
    }

    /** The entry of the additional properties in the type of the struct, none for a closed schema. */
    public List<String> exAdditionalTypes() {
        return OptionalBlock.of(view().openProperties()
                ? "additional_properties: %{String.t() => " + view().additionalTypespec() + "}" : null);
    }

    /** The entry of the additional properties in the struct, none for a closed schema. */
    public List<String> exAdditionalEntries() {
        return OptionalBlock.of(view().openProperties() ? "additional_properties: %{}" : null);
    }

    /** The alias of the type that masks a secret, none for a schema without a secret field. */
    public List<String> exSecretAliases() {
        return OptionalBlock.of(view().hasSecrets() ? "alias " + moduleName + ".SecretString" : null);
    }

    public List<Field> exSecretFields() {
        return view().secretFields();
    }

    public List<Field> exInt32Fields() {
        return view().int32Fields();
    }

    public List<Field> exRequiredValueFields() {
        return view().requiredValueFields();
    }

    public List<Field> exRequiredNullableFields() {
        return view().requiredNullableFields();
    }

    public List<Field> exNullWrittenFields() {
        return view().nullWrittenFields();
    }

    /** The properties that carry examples, each with its examples. */
    public List<Map<String, Object>> exExampleSets() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        if (model.vars == null) {
            return rows;
        }
        for (final CodegenProperty property : model.vars) {
            final Object examples = property.vendorExtensions.get("pluralExamples");
            if (examples != null && OptionalBlock.isSet(examples)) {
                rows.add(Map.of("exExamples", examples));
            }
        }
        return rows;
    }

    public List<Map<String, Object>> exFields() {
        return fieldRows(view().fields());
    }

    public List<Map<String, Object>> exStructFields() {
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
            row.put("exDeprecations", OptionalBlock.of(field.deprecated()
                    ? "**Deprecated field** `" + field.name() + "` — this property is deprecated." : null));
            row.put("exReadOnlys", OptionalBlock.of(field.readOnly() ? "**Read-only field** `" + field.name()
                    + "` — set by the server; it is sent and received like any other field." : null));
            row.put("exWriteOnlys", OptionalBlock.of(field.writeOnly() ? "**Write-only field** `" + field.name()
                    + "` — never returned by the server; it is sent and received like any other field." : null));
            // Elixir takes no bare name after a name with a value, so a struct with a three-state field gives every
            // field its value (D460).
            final String declared = field.defaultText();
            final String defaultText = !OptionalBlock.isSet(declared) && !field.threeState()
                    && fields.stream().anyMatch(Field::threeState) ? "nil" : declared;
            row.put("structEntry", structEntry(field, defaultText));
            final DecidedModel inline = field.inlineEnum();
            if (inline == null) {
                row.put("exInlineTypes", Collections.emptyList());
                row.put("exPlainTypes", List.of(String.valueOf(field.runtimeType())));
            } else {
                final Map<String, Object> type = new HashMap<>();
                put(type, "runtimeOpen", field.runtimeOpen());
                put(type, "runtimeClose", field.runtimeClose());
                type.put("members", memberRows(inline));
                row.put("exInlineTypes", List.of(type));
                row.put("exPlainTypes", Collections.emptyList());
            }
            rows.add(row);
        }
        return rows;
    }

    /** The entry of a field in the struct: the name with the value it starts with, or the bare name. */
    private String structEntry(Field field, @Nullable String defaultText) {
        if (field.threeState()) {
            return field.name() + ": " + moduleName + "." + ModelDescriptor.THREE_STATE_TYPE + ".absent()";
        }
        return OptionalBlock.isSet(defaultText) ? field.name() + ": " + defaultText : ":" + field.name();
    }

    /** The modules nested in the model for the fields that hold one value of an inline enum. */
    public List<Map<String, Object>> exInlineEnums() {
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
            row.put("exValueTypes", valueTypes(inline));
            rows.add(row);
        }
        return rows;
    }

    public List<Map<String, Object>> exTypedAdditionalProperties() {
        if (!view().typedAdditionalProperties()) {
            return Collections.emptyList();
        }
        final Map<String, Object> row = new HashMap<>();
        put(row, "additionalValueType", view().additionalValueType());
        row.put("exInt32s", OptionalBlock.when(view().additionalShape() != null && view().additionalShape().int32()));
        row.put("exNullables",
                OptionalBlock.when(view().additionalShape() != null && view().additionalShape().nullable()));
        return List.of(row);
    }

    public List<Map<String, Object>> exEnforcedFields() {
        return fieldRows(view().enforcedFields());
    }
}
