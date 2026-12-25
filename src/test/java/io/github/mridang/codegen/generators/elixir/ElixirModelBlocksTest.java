package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.PipelineInput;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

class ElixirModelBlocksTest {

    private final CodegenModel model = new CodegenModel();

    private ElixirModelBlocks discriminated(String name) {
        final ObjectSchema base = new ObjectSchema();
        base.addProperty("kind", new StringSchema());
        final io.swagger.v3.oas.models.media.Discriminator discriminator =
                new io.swagger.v3.oas.models.media.Discriminator();
        discriminator.setPropertyName("kind");
        base.setDiscriminator(discriminator);
        final ObjectSchema legs = new ObjectSchema();
        legs.addProperty("legs", new StringSchema());
        final io.swagger.v3.oas.models.media.ComposedSchema child =
                new io.swagger.v3.oas.models.media.ComposedSchema();
        child.setAllOf(List.of(io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Animal"), legs));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Animal", base);
        components.put("Dog", child);
        return of(components, name);
    }

    private ElixirModelBlocks blocks(String name) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        final ObjectSchema owner = new ObjectSchema();
        final StringSchema state = new StringSchema();
        state.setEnum(List.of("on", "off"));
        owner.addProperty("name", new StringSchema());
        owner.addProperty("state", state);
        owner.addProperty("size", new IntegerSchema()._default(3));
        owner.setRequired(List.of("name"));
        components.put("Owner", owner);
        final StringSchema mode = new StringSchema();
        mode.setEnum(List.of("low", "high"));
        components.put("Mode", mode);
        final IntegerSchema level = new IntegerSchema();
        level.setEnum(List.of(1, 2));
        components.put("Level", level);
        return of(components, name);
    }

    private ElixirModelBlocks of(Map<String, Schema<?>> components, String name) {
        final DecidedModel decided = Objects.requireNonNull(
                SharedModelGenerator.generate(components, ElixirModelDescriptor.DESCRIPTOR)
                        .models().get(ModelId.of(name)));
        decided.fields().forEach(field -> field.note(field.deprecated(), field.readOnly(), field.writeOnly()));
        model.vendorExtensions.put("decided", decided);
        return new ElixirModelBlocks(model, "Acme", text -> "<" + text + ">");
    }

    @Test
    void aDiscriminatedModelReadsItsVariantByTheDiscriminatorOnly() {
        assertThat(discriminated("Animal").exDiscriminated()).isTrue();
        assertThat(blocks("Owner").exDiscriminated()).isFalse();
    }

    @Test
    void theBuildArgumentIsTheUnionTypesOnlyWithADiscriminator() {
        assertThat(blocks("Owner").exBuildTypespec()).isEqualTo("term()");
        assertThat(discriminated("Animal").exBuildTypespec()).isEqualTo("map() | list() | nil");
    }

    @Test
    void aSchemaIsWrittenAsExactlyOneKindOfModule() {
        final ElixirModelBlocks mode = blocks("Mode");
        assertThat(mode.when().getOrDefault("exEnumerations", java.util.List.of())).containsExactly(true);
        assertThat(mode.when().getOrDefault("exRecords", java.util.List.of())).isEmpty();
        assertThat(mode.when().getOrDefault("exFieldless", java.util.List.of())).isEmpty();
        assertThat(mode.when().getOrDefault("exTuples", java.util.List.of())).isEmpty();
        assertThat(mode.when().getOrDefault("exExclusiveUnions", java.util.List.of())).isEmpty();
        assertThat(mode.when().getOrDefault("exInclusiveUnions", java.util.List.of())).isEmpty();
        assertThat(blocks("Owner").when().getOrDefault("exRecords", java.util.List.of())).containsExactly(true);
        blocks("Owner");
        model.vendorExtensions.put("decided",
                ((DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"))).withFields(List.of()));
        assertThat(new ElixirModelBlocks(model, "Acme", text -> text).when().getOrDefault("exFieldless", java.util.List.of())).containsExactly(true);
    }

    @Test
    void aSchemaWithoutADecidedViewIsFieldless() {
        assertThat(new ElixirModelBlocks(new CodegenModel(), "Acme", text -> text).when().getOrDefault("exFieldless", java.util.List.of())).containsExactly(true);
    }

    @Test
    void theDescriptionIsEitherWrittenOrReplaced() {
        model.classname = "Mode";
        assertThat(blocks("Mode").exDoc()).isEqualTo("Mode is an enumeration of allowed values.");
        assertThat(blocks("Mode").exDescriptionLines()).isEmpty();
        model.description = "a mode";
        assertThat(blocks("Mode").exDoc()).isEqualTo("a mode");
        assertThat(blocks("Mode").exDescriptionLines()).containsExactly("<a mode>");
    }

    @Test
    void theFirstDocLineIsTheDescriptionOrTheSentenceThatStandsForIt() {
        model.classname = "Mode";
        assertThat(blocks("Mode").exEnumerationDocLine()).isEqualTo("Mode is an enumeration of allowed values.");
        model.classname = "Owner";
        assertThat(blocks("Owner").exTupleDocLine())
                .isEqualTo("Tuple model for Owner: a JSON array of exactly 3 elements, held as an Elixir tuple of"
                        + " the same arity.");
        model.description = "a mode";
        assertThat(blocks("Mode").exEnumerationDocLine()).isEqualTo("<a mode>");
        assertThat(blocks("Owner").exTupleDocLine()).isEqualTo("<a mode>");
    }

    @Test
    void externalDocumentationIsABlockOnlyWhenDeclared() {
        assertThat(blocks("Mode").exExternalDocs()).isEmpty();
        model.externalDocumentation = new ExternalDocumentation().url("u");
        model.vendorExtensions.put("externalDocText", "more");
        assertThat(blocks("Mode").exExternalDocs()).containsExactly(Map.of("text", "more", "url", "u"));
    }

    @Test
    void membersCarryTheirSeparators() {
        final List<Map<String, Object>> members = blocks("Mode").members();
        assertThat(members.get(0)).containsEntry("name", "low").containsEntry("pipe", " | ")
                .containsEntry("comma", ",").containsEntry("spacedComma", ", ")
                .containsEntry("exValueNotes", List.of("\"Represents the value \\\"low\\\".\""));
        assertThat(members.get(1)).containsEntry("pipe", "").containsEntry("comma", "");
        assertThat(blocks("Mode").exFirstMembers()).containsExactly(members.get(0));
    }

    @Test
    void theValueTypeIsTheLiteralsOfANumberEnumAndOtherwiseTheRawType() {
        assertThat(blocks("Mode").exValueTypes()).containsExactly(Map.of("text", "String.t()", "pipe", ""));
        assertThat(blocks("Level").exValueTypes()).containsExactly(
                Map.of("text", "1", "pipe", " | "), Map.of("text", "2", "pipe", ""));
    }

    @Test
    void theStructEntryOfAFieldHoldsItsDefault() {
        final List<Map<String, Object>> fields = blocks("Owner").exStructFields();
        assertThat(fields.get(0)).containsEntry("structEntry", ":" + fields.get(0).get("name"));
        assertThat(fields.get(2)).containsEntry("structEntry", fields.get(2).get("name") + ": 3")
                .containsEntry("structComma", "").containsEntry("comma", "");
    }

    @Test
    void anInlineEnumBecomesANestedModuleAndAnEnumRuntimeType() {
        final ElixirModelBlocks owner = blocks("Owner");
        assertThat(owner.exInlineEnums()).extracting(row -> row.get("wireLiteral")).containsExactly("state");
        assertThat(owner.exFields().get(0)).containsEntry("exInlineTypes", List.of());
        assertThat(owner.exFields().get(1)).containsEntry("exPlainTypes", List.of());
    }

    private ElixirModelBlocks owner(Schema<?> property, Object additional) {
        final ObjectSchema owner = new ObjectSchema();
        owner.addProperty("field", property);
        owner.setAdditionalProperties(additional);
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Owner", owner);
        return of(components, "Owner");
    }

    @Test
    void anOpenSchemaHasAnEntryForItsAdditionalProperties() {
        final ElixirModelBlocks open = owner(new StringSchema(), new IntegerSchema());
        assertThat(open.exAdditionalTypes()).singleElement().asString()
                .startsWith("additional_properties: %{String.t() => ").endsWith("}");
        assertThat(open.exAdditionalEntries()).containsExactly("additional_properties: %{}");
        final ElixirModelBlocks closed = owner(new StringSchema(), false);
        assertThat(closed.exAdditionalTypes()).isEmpty();
        assertThat(closed.exAdditionalEntries()).isEmpty();
    }

    @Test
    void aSecretFieldNeedsTheAliasOfItsType() {
        assertThat(owner(new StringSchema().format("password"), false).exSecretAliases())
                .containsExactly("alias Acme.SecretString");
        assertThat(owner(new StringSchema(), false).exSecretAliases()).isEmpty();
    }

    @Test
    void aFieldSaysItIsDeprecatedReadOnlyOrWriteOnly() {
        final StringSchema marked = new StringSchema();
        marked.setDeprecated(true);
        marked.setReadOnly(true);
        assertThat(owner(marked, false).exStructFields().get(0))
                .containsEntry("exDeprecations", List.of("**Deprecated field** `field` — this property is deprecated."))
                .containsEntry("exReadOnlys", List.of("`field` — Read-only: set by the server, and still sent and"
                        + " received like any other property."))
                .containsEntry("exWriteOnlys", List.of());
        final StringSchema written = new StringSchema();
        written.setWriteOnly(true);
        assertThat(owner(written, false).exStructFields().get(0))
                .containsEntry("exDeprecations", List.of()).containsEntry("exReadOnlys", List.of())
                .containsEntry("exWriteOnlys", List.of("`field` — Write-only: never returned by the server, and still"
                        + " sent and received like any other property."));
    }

    @Test
    void aThreeStateFieldStartsAbsentAndGivesEveryFieldAValue() {
        final ObjectSchema patch = new ObjectSchema();
        final StringSchema cleared = new StringSchema();
        cleared.setNullable(true);
        patch.addProperty("cleared", cleared);
        patch.addProperty("plain", new StringSchema());
        final PipelineInput input = new PipelineInput(UnaryOperator.identity(), Map.of(), Set.of(), Map.of(),
                UnaryOperator.identity(), Map.of(), Set.of("Patch"));
        model.vendorExtensions.put("decided", Objects.requireNonNull(SharedModelGenerator
                .generate(Map.<String, Schema<?>>of("Patch", patch), ElixirModelDescriptor.DESCRIPTOR, input)
                .models().get(ModelId.of("Patch"))));
        assertThat(new ElixirModelBlocks(model, "Acme", text -> text).exStructFields())
                .extracting(row -> row.get("structEntry"))
                .containsExactly("cleared: Acme.PatchValue.absent()", "plain: nil");
    }

    @Test
    void onlyADeprecatedSchemaCarriesTheAttribute() {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        final ObjectSchema old = new ObjectSchema();
        old.addProperty("name", new StringSchema());
        components.put("Old", old);
        final ElixirModelBlocks blocks = of(components, "Old");
        ((DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"))).note(true, List.of());
        assertThat(blocks.exDeprecations())
                .containsExactly("@moduledoc deprecated: \"This schema is deprecated.\"");
        assertThat(blocks("Owner").exDeprecations()).isEmpty();
    }

    @Test
    void onlyRequiredSchemasEnforceKeys() {
        assertThat(blocks("Owner").when().getOrDefault("hasRequired", List.of())).containsExactly(true);
        assertThat(blocks("Owner").exEnforcedFields()).extracting(row -> row.get("name")).containsExactly("name");
        assertThat(blocks("Owner").when().getOrDefault("hasSecrets", List.of())).isEmpty();
        assertThat(blocks("Owner").when().getOrDefault("closed", List.of())).isEmpty();
        assertThat(blocks("Owner").exTypedAdditionalProperties()).isEmpty();
    }

    @Test
    void anObjectWithoutADiscriminatorHasNoMappingOrBase() {
        final ElixirModelBlocks owner = blocks("Owner");
        assertThat(owner.opt().getOrDefault("exDiscriminators", java.util.List.of())).isEmpty();
        assertThat(owner.when().getOrDefault("exUndiscriminated", java.util.List.of())).containsExactly(true);
        assertThat(owner.when().getOrDefault("exNoMappings", java.util.List.of())).containsExactly(true);
        assertThat(owner.when().getOrDefault("exMappingBlocks", java.util.List.of())).isEmpty();
        assertThat(owner.exMappings()).isEmpty();
        assertThat(owner.when().getOrDefault("discriminatedBase", List.of())).isEmpty();
        assertThat(owner.when().getOrDefault("exNoDiscriminatorDefaults", java.util.List.of())).containsExactly(true);
        assertThat(owner.variants()).isEmpty();
        assertThat(owner.exClassVariants()).isEmpty();
        assertThat(owner.when().getOrDefault("exVariantLists", java.util.List.of())).isEmpty();
    }

    @Test
    void examplesAreGroupedByTheirProperty() {
        final CodegenProperty plain = new CodegenProperty();
        final CodegenProperty shown = new CodegenProperty();
        shown.vendorExtensions.put("pluralExamples", List.of("one"));
        model.vars = List.of(plain, shown);
        assertThat(blocks("Owner").exExampleSets()).containsExactly(Map.of("exExamples", List.of("one")));
    }

    @Test
    void anAtomIsQuotedWhenItsNameIsNotOneWord() {
        assertThat(ElixirModelBlocks.atom("kind")).isEqualTo(":kind");
        assertThat(ElixirModelBlocks.atom("pet-type")).isEqualTo(":\"pet-type\"");
        assertThat(ElixirModelBlocks.atom("@a\"#{b}")).isEqualTo(":\"@a\\\"\\#{b}\"");
    }
}
