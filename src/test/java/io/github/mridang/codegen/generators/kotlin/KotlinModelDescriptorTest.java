package io.github.mridang.codegen.generators.kotlin;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class KotlinModelDescriptorTest {

    private static final ModelDescriptor KOTLIN = KotlinModelDescriptor.DESCRIPTOR;

    private static Map<ModelId, DecidedModel> generate() {
        Map<String, Schema<?>> pet = new LinkedHashMap<>();
        pet.put("id", primitive("integer", "int64"));
        pet.put("name", string(null));
        pet.put("nick", nullable(string(null)));
        pet.put("tags", array(string(null)));
        pet.put("labels", map(primitive("integer", "int32")));
        pet.put("born", string("date"));
        pet.put("error", ref("Error"));
        pet.put("status", ref("Status"));
        Map<String, Schema<?>> error = new LinkedHashMap<>();
        error.put("message", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(pet, "name", "nick"));
        components.put("Error", object(error));
        components.put("Status", enumOf("try", "available"));
        return SharedModelGenerator.generate(components, KOTLIN).models();
    }

    @Test
    void fieldsPrintKotlinTypesWithTheNullableMark() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("Long?", pet.fields().get(0).typeText());
        assertEquals("String", pet.fields().get(1).typeText());
        assertEquals("String?", pet.fields().get(2).typeText());
        assertEquals("List<String>?", pet.fields().get(3).typeText());
        assertEquals("Map<String, Int>?", pet.fields().get(4).typeText());
        assertEquals("LocalDate?", pet.fields().get(5).typeText());
    }

    @Test
    void aModelNamedLikeAStandardLibraryTypeTakesTheModelPrefix() {
        Map<ModelId, DecidedModel> models = generate();
        assertEquals("ModelError", models.get(ModelId.of("Error")).typeName());
        assertEquals("ModelError?", models.get(ModelId.of("Pet")).fields().get(6).typeText());
    }

    @Test
    void anEnumEntryNamedLikeAKeywordIsNotEscaped() {
        DecidedModel status = generate().get(ModelId.of("Status"));
        assertEquals("TRY", status.members().get(0).name());
        assertEquals("\"try\"", status.members().get(0).literal());
        assertFalse(KOTLIN.escapes(CasingKind.ENUM_MEMBER));
    }

    @Test
    void aFieldNamedLikeAKeywordTakesTheLeadingUnderscore() {
        assertTrue(KOTLIN.escapes(CasingKind.FIELD));
        assertTrue(KOTLIN.reserved().contains("val"));
        assertEquals("_val", io.github.mridang.codegen.generators.model.NamePipeline.apply(
                "val", CasingKind.FIELD, KOTLIN, "Pet#val"));
    }

    @Test
    void importsAreTheKotlinPackagesOfThePrintedTypes() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals(new TreeSet<>(Arrays.asList("java.time.LocalDate", "kotlin.collections.List",
                "kotlin.collections.Map")), pet.imports());
    }

    @Test
    void theModelFileIsTheKotlinSourceOfItsName() {
        assertEquals("src/main/kotlin/{package}/Pet.kt", generate().get(ModelId.of("Pet")).path());
    }

    @Test
    void floatAndDoubleDefaultsAreLiteralsOfTheFieldTypeWithADecimalPoint() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("ratio", withDefault(primitive("number", "float"), 2));
        props.put("scale", withDefault(primitive("number", "double"), 3));
        props.put("half", withDefault(primitive("number", "float"), 0.5));
        props.put("big", withDefault(primitive("number", "double"), 1e300));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Sizes", object(props));
        DecidedModel sizes = SharedModelGenerator.generate(components, KOTLIN).models().get(ModelId.of("Sizes"));
        assertEquals("2.0f", sizes.fields().get(0).defaultText());
        assertEquals("3.0", sizes.fields().get(1).defaultText());
        assertEquals("0.5f", sizes.fields().get(2).defaultText());
        assertEquals("1.0E300", sizes.fields().get(3).defaultText());
    }
}
