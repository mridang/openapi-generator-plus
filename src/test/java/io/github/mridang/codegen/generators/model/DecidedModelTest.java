package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class DecidedModelTest {

    private static DecidedModel.Field tags() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("tags", array(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet")).fields().get(0);
    }

    @Test
    void aFieldWithASpelledDefaultKeepsItsMarks() {
        DecidedModel.Field field = tags();
        assertEquals(field.annotations(), field.withDefault("new ArrayList<>()").annotations());
        assertEquals(field.copyKind(), field.withDefault("new ArrayList<>()").copyKind());
    }

    @Test
    void anInheritedFieldKeepsItsMarks() {
        DecidedModel.Field field = tags();
        assertEquals(field.annotations(), field.withInherited().annotations());
        assertEquals(field.copyKind(), field.withInherited().copyKind());
    }

    @Test
    void aModelWithReplacedFieldsKeepsTheEnumsItDeclares() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("status", enumOf("open", "closed"));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        ModelDescriptor nesting = javaBuilder().nestsInlineEnums(true).inlineEnumName("{0}Enum").build();
        DecidedModel pet = SharedModelGenerator.generate(components, nesting).models().get(ModelId.of("Pet"));
        assertEquals(1, pet.nestedEnums().size());
        assertEquals(pet.nestedEnums(), pet.withFields(pet.fields()).nestedEnums());
    }

    @Test
    void anAdoptedFieldIsACopyWithTheCopyArgumentsOfItsNewModel() {
        Map<String, Schema<?>> petProps = new LinkedHashMap<>();
        petProps.put("a", string(null));
        petProps.put("b", string(null));
        Map<String, Schema<?>> otherProps = new LinkedHashMap<>();
        otherProps.put("x", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(petProps));
        components.put("Other", object(otherProps));
        ModelDescriptor copying = javaBuilder().copyArgumentForms("{0}: keep", "{0}: new").build();
        Map<ModelId, DecidedModel> models = SharedModelGenerator.generate(components, copying).models();
        DecidedModel pet = models.get(ModelId.of("Pet"));
        DecidedModel other = models.get(ModelId.of("Other"));
        other.adoptFields(pet.fields());
        assertEquals(2, other.fields().size());
        assertEquals(java.util.Arrays.asList("a: new", "b: keep"), other.fields().get(0).copyArguments());
        assertEquals(java.util.Arrays.asList("a: keep", "b: new"), pet.fields().get(1).copyArguments());
    }

    @Test
    void theRequiredFieldsWithoutADefaultComeBeforeTheOnesWithOne() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault(string(null), "x"));
        props.put("b", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props, "a", "b"));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        assertEquals(java.util.Arrays.asList("b", "a"),
                pet.requiredFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
        assertEquals(0, pet.optionalFields().size());
    }

    private static DecidedModel enumModel(Schema<?> schema) {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Level", schema);
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Level"));
    }

    @Test
    void anEnumOfStringsIsStringValued() {
        DecidedModel level = enumModel(enumOf("open", "closed"));
        assertTrue(level.stringValued());
        assertFalse(level.int32Valued());
        assertFalse(level.int64Valued());
    }

    @Test
    void anEnumOfWholeNumbersNamesItsWidth() {
        IntegerSchema narrow = new IntegerSchema();
        narrow.setEnum(java.util.Arrays.asList(1, 2));
        IntegerSchema wide = new IntegerSchema();
        wide.setFormat("int64");
        wide.setEnum(java.util.Arrays.asList(1L, 5000000000L));
        assertTrue(enumModel(narrow).int32Valued());
        assertFalse(enumModel(narrow).stringValued());
        assertTrue(enumModel(wide).int64Valued());
        assertFalse(enumModel(wide).int32Valued());
    }
}
