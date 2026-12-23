package io.github.mridang.codegen.generators.elixir;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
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
        model.vendorExtensions.put("decided", decided);
        return new ElixirModelBlocks(model, text -> "<" + text + ">");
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
        assertThat(new ElixirModelBlocks(model, text -> text).when().getOrDefault("exFieldless", java.util.List.of())).containsExactly(true);
    }

    @Test
    void aSchemaWithoutADecidedViewIsFieldless() {
        assertThat(new ElixirModelBlocks(new CodegenModel(), text -> text).when().getOrDefault("exFieldless", java.util.List.of())).containsExactly(true);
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
    void aFieldKnowsWhetherItHasADefault() {
        final List<Map<String, Object>> fields = blocks("Owner").exStructFields();
        assertThat(fields.get(0)).containsEntry("exUndefaulted", List.of(true)).containsEntry("exDefaults", List.of());
        assertThat(fields.get(2)).containsEntry("exUndefaulted", List.of()).containsEntry("exDefaults", List.of("3"))
                .containsEntry("structComma", "").containsEntry("comma", "");
    }

    @Test
    void anInlineEnumBecomesANestedModuleAndAnEnumRuntimeType() {
        final ElixirModelBlocks owner = blocks("Owner");
        assertThat(owner.exInlineEnums()).extracting(row -> row.get("wireLiteral")).containsExactly("state");
        assertThat(owner.exFields().get(0)).containsEntry("exInlineTypes", List.of());
        assertThat(owner.exFields().get(1)).containsEntry("exPlainTypes", List.of());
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
