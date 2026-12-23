package io.github.mridang.codegen.generators.python;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class PythonPropertyViewTest {

    private final CodegenProperty property = new CodegenProperty();

    private PythonPropertyView view() {
        return new PythonPropertyView(
                property, text -> "c:" + text, text -> "d:" + text, text -> "'" + text + "'", "Pet");
    }

    private static DecidedModel.Field field(String... required) {
        final Map<String, Schema<?>> properties = new LinkedHashMap<>();
        properties.put("name", string(null));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(properties, required));
        return Objects.requireNonNull(
                        SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet")))
                .fields()
                .get(0);
    }

    private PythonPropertyView with(DecidedModel.Field field) {
        property.vendorExtensions.put("decided", field);
        return view();
    }

    @Test
    void aFieldWithASpelledDefaultPrintsIt() {
        assertEquals("default='x', ", with(field().withDefault("'x'")).defaultArgText());
    }

    @Test
    void aFieldWhoseDefaultBuildsAValuePrintsItAsADefaultFactory() {
        final Map<String, Schema<?>> properties = new LinkedHashMap<>();
        properties.put("born", withDefault(string("date"), "2020-01-01"));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(properties));
        final DecidedModel.Field born = Objects.requireNonNull(
                        SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet")))
                .fields()
                .get(0);
        assertEquals(true, born.deferredDefault());
        assertEquals("default_factory=lambda: " + born.defaultText() + ", ", with(born).defaultArgText());
    }

    @Test
    void anOptionalFieldWithoutADefaultDefaultsToNone() {
        assertEquals("default=None, ", with(field().withDefault("")).defaultArgText());
    }

    @Test
    void aRequiredFieldWithoutADefaultPrintsNone() {
        assertEquals("", with(field("name").withDefault("")).defaultArgText());
    }

    @Test
    void theAccessMarksChooseOneExtra() {
        final DecidedModel.Field plain = field();
        assertEquals(false, with(plain).readOnlyOnly());
        assertEquals(false, view().writeOnlyOnly());
        assertEquals(false, view().readAndWriteOnly());
    }

    @Test
    void flagsThatAreNotSetPrintNothing() {
        assertEquals(false, with(field()).deprecations());
        assertEquals(false, view().writesNull());
        assertEquals(field().annotationLines(), view().annotationLines());
        property.vendorExtensions.clear();
        assertEquals(List.of(), view().annotationLines());
    }

    @Test
    void theFieldNameIsPrintedAsAQuotedLiteral() {
        assertEquals("'" + field().name() + "'", with(field()).nameLiteral());
        property.vendorExtensions.clear();
        assertEquals("", view().nameLiteral());
    }

    @Test
    void theFieldIsTheContextOfItsDeclaration() {
        final DecidedModel.Field field = field();
        assertEquals(List.of(field), with(field).fields());
        property.vendorExtensions.clear();
        assertEquals(List.of(), view().fields());
    }

    @Test
    void anExampleIsAnOptionalComment() {
        assertEquals(List.of(), view().exampleComments());
        property.example = "rex";
        assertEquals(List.of("c:rex"), view().exampleComments());
        assertEquals(List.of(), view().examples());
    }

    @Test
    void aDescriptionIsAnOptionalArgument() {
        assertEquals(List.of(), view().descriptions());
        property.description = "the name";
        assertEquals(List.of("the name"), view().descriptions());
    }

    @Test
    void anInlineEnumIsAnOptionalClass() {
        assertEquals(List.of(), view().inlineEnums());
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Level", enumOf("low"));
        final DecidedModel level = Objects.requireNonNull(
                SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Level")));
        property.vendorExtensions.put("decidedEnum", level);
        assertEquals(1, view().inlineEnums().size());
        assertEquals(level.typeName(), view().inlineEnums().get(0).get("typeName"));
    }

    private static DecidedModel.Field fieldOf(Schema<?> schema) {
        final Map<String, Schema<?>> properties = new LinkedHashMap<>();
        properties.put("name", schema);
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(properties));
        return Objects.requireNonNull(
                        SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet")))
                .fields()
                .get(0);
    }

    @Test
    void aReadOnlyField() {
        final Schema<?> schema = string(null);
        schema.setReadOnly(true);
        assertEquals(true, with(fieldOf(schema)).readOnlyOnly());
        assertEquals(false, view().writeOnlyOnly());
        assertEquals(false, view().readAndWriteOnly());
    }

    @Test
    void aWriteOnlyField() {
        final Schema<?> schema = string(null);
        schema.setWriteOnly(true);
        assertEquals(true, with(fieldOf(schema)).writeOnlyOnly());
        assertEquals(false, view().readOnlyOnly());
    }

    @Test
    void aDeprecatedField() {
        final Schema<?> schema = string(null);
        schema.setDeprecated(true);
        assertEquals(true, with(fieldOf(schema)).deprecations());
    }

    @Test
    void theDefaultArgumentIsPlainOptionalOrAbsent() {
        assertEquals("", view().defaultArgText());
    }

    @Test
    void theJsonSchemaExtraIsOneOfTheThreeAccessForms() {
        final Schema<?> readOnly = string(null);
        readOnly.setReadOnly(true);
        assertEquals(", json_schema_extra={\"readOnly\": True}", with(fieldOf(readOnly)).jsonSchemaExtraText());
        final Schema<?> both = string(null);
        both.setReadOnly(true);
        both.setWriteOnly(true);
        assertEquals(
                ", json_schema_extra={\"readOnly\": True, \"writeOnly\": True}",
                with(fieldOf(both)).jsonSchemaExtraText());
        final Schema<?> writeOnly = string(null);
        writeOnly.setWriteOnly(true);
        assertEquals(", json_schema_extra={\"writeOnly\": True}", with(fieldOf(writeOnly)).jsonSchemaExtraText());
        assertEquals("", with(field()).jsonSchemaExtraText());
    }

    @Test
    void theDeprecatedArgumentNamesTheFieldAndTheModel() {
        final Schema<?> schema = string(null);
        schema.setDeprecated(true);
        assertEquals(
                ", deprecated=\"field 'name' on Pet is deprecated\"",
                with(fieldOf(schema)).deprecatedArgText());
        assertEquals("", with(field()).deprecatedArgText());
    }

    @Test
    void theDeprecatedNoteIsOneLineOnlyForADeprecatedField() {
        assertEquals(List.of(), with(field()).deprecatedNoteLines());
        final Schema<?> schema = string(null);
        schema.setDeprecated(true);
        assertEquals(List.of(true), with(fieldOf(schema)).deprecatedNoteLines());
    }

    @Test
    void theWriteNullLineIsWrittenExactlyWhenTheFieldWritesNull() {
        assertEquals(List.of(), view().writesNullLines());
        assertEquals(view().writesNull(), !view().writesNullLines().isEmpty());
    }
}
