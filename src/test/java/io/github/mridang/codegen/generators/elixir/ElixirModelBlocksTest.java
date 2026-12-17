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
        final DecidedModel decided = Objects.requireNonNull(
                SharedModelGenerator.generate(components, ElixirModelDescriptor.DESCRIPTOR)
                        .models().get(ModelId.of(name)));
        model.vendorExtensions.put("decided", decided);
        return new ElixirModelBlocks(model, text -> "<" + text + ">");
    }

    @Test
    void aSchemaIsWrittenAsExactlyOneKindOfModule() {
        final ElixirModelBlocks mode = blocks("Mode");
        assertThat(mode.enumerations()).containsExactly(true);
        assertThat(mode.records()).isEmpty();
        assertThat(mode.fieldless()).isEmpty();
        assertThat(mode.tuples()).isEmpty();
        assertThat(mode.exclusiveUnions()).isEmpty();
        assertThat(mode.inclusiveUnions()).isEmpty();
        assertThat(blocks("Owner").records()).containsExactly(true);
        blocks("Owner");
        model.vendorExtensions.put("decided",
                ((DecidedModel) Objects.requireNonNull(model.vendorExtensions.get("decided"))).withFields(List.of()));
        assertThat(new ElixirModelBlocks(model, text -> text).fieldless()).containsExactly(true);
    }

    @Test
    void aSchemaWithoutADecidedViewIsFieldless() {
        assertThat(new ElixirModelBlocks(new CodegenModel(), text -> text).fieldless()).containsExactly(true);
    }

    @Test
    void theDescriptionIsEitherWrittenOrReplaced() {
        assertThat(blocks("Mode").undescribed()).containsExactly(true);
        assertThat(blocks("Mode").descriptionLines()).isEmpty();
        model.description = "a mode";
        assertThat(blocks("Mode").undescribed()).isEmpty();
        assertThat(blocks("Mode").descriptions()).containsExactly("a mode");
        assertThat(blocks("Mode").descriptionLines()).containsExactly("<a mode>");
    }

    @Test
    void externalDocumentationIsABlockOnlyWhenDeclared() {
        assertThat(blocks("Mode").externalDocs()).isEmpty();
        model.externalDocumentation = new ExternalDocumentation().url("u");
        model.vendorExtensions.put("externalDocText", "more");
        assertThat(blocks("Mode").externalDocs()).containsExactly(Map.of("text", "more", "url", "u"));
    }

    @Test
    void membersCarryTheirSeparators() {
        final List<Map<String, Object>> members = blocks("Mode").members();
        assertThat(members.get(0)).containsEntry("name", "low").containsEntry("pipe", " | ")
                .containsEntry("comma", ",").containsEntry("spacedComma", ", ")
                .containsEntry("undocumented", List.of(true));
        assertThat(members.get(1)).containsEntry("pipe", "").containsEntry("comma", "");
        assertThat(blocks("Mode").firstMembers()).containsExactly(members.get(0));
    }

    @Test
    void theValueTypeIsTheLiteralsOfANumberEnumAndOtherwiseTheRawType() {
        assertThat(blocks("Mode").valueTypes()).containsExactly(Map.of("text", "String.t()", "pipe", ""));
        assertThat(blocks("Level").valueTypes()).containsExactly(
                Map.of("text", "1", "pipe", " | "), Map.of("text", "2", "pipe", ""));
    }

    @Test
    void aFieldKnowsWhetherItHasADefault() {
        final List<Map<String, Object>> fields = blocks("Owner").structFields();
        assertThat(fields.get(0)).containsEntry("undefaulted", List.of(true)).containsEntry("defaults", List.of());
        assertThat(fields.get(2)).containsEntry("undefaulted", List.of()).containsEntry("defaults", List.of("3"))
                .containsEntry("structComma", "").containsEntry("comma", "");
    }

    @Test
    void anInlineEnumBecomesANestedModuleAndAnEnumRuntimeType() {
        final ElixirModelBlocks owner = blocks("Owner");
        assertThat(owner.inlineEnums()).extracting(row -> row.get("wireLiteral")).containsExactly("state");
        assertThat(owner.exFields().get(0)).containsEntry("inlineTypes", List.of());
        assertThat(owner.exFields().get(1)).containsEntry("plainTypes", List.of());
    }

    @Test
    void onlyRequiredSchemasEnforceKeys() {
        assertThat(blocks("Owner").requiredBlocks()).containsExactly(true);
        assertThat(blocks("Owner").enforcedFields()).extracting(row -> row.get("name")).containsExactly("name");
        assertThat(blocks("Owner").secretBlocks()).isEmpty();
        assertThat(blocks("Owner").closures()).isEmpty();
        assertThat(blocks("Owner").typedAdditionalProperties()).isEmpty();
    }

    @Test
    void anObjectWithoutADiscriminatorHasNoMappingOrBase() {
        final ElixirModelBlocks owner = blocks("Owner");
        assertThat(owner.discriminators()).isEmpty();
        assertThat(owner.undiscriminated()).containsExactly(true);
        assertThat(owner.noMappings()).containsExactly(true);
        assertThat(owner.mappingBlocks()).isEmpty();
        assertThat(owner.mappings()).isEmpty();
        assertThat(owner.discriminatedBases()).isEmpty();
        assertThat(owner.noDiscriminatorDefaults()).containsExactly(true);
        assertThat(owner.variants()).isEmpty();
        assertThat(owner.classVariants()).isEmpty();
        assertThat(owner.variantLists()).isEmpty();
    }

    @Test
    void examplesAreGroupedByTheirProperty() {
        final CodegenProperty plain = new CodegenProperty();
        final CodegenProperty shown = new CodegenProperty();
        shown.vendorExtensions.put("pluralExamples", List.of("one"));
        model.vars = List.of(plain, shown);
        assertThat(blocks("Owner").exampleSets()).containsExactly(Map.of("examples", List.of("one")));
    }
}
