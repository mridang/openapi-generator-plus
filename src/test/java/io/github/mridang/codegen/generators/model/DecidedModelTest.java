package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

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
        ModelDescriptor nesting = javaBuilder().nestsInlineEnums(true).nestedEnumsBareInOwner(true)
                .inlineEnumTypeSuffix("Enum").build();
        DecidedModel pet = SharedModelGenerator.generate(components, nesting).models().get(ModelId.of("Pet"));
        assertEquals(1, pet.nestedEnums().size());
        assertEquals(pet.nestedEnums(), pet.withFields(pet.fields()).nestedEnums());
    }
}
