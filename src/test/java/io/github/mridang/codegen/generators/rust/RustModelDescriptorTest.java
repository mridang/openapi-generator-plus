package io.github.mridang.codegen.generators.rust;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class RustModelDescriptorTest {

    private static final ModelDescriptor RUST = RustModelDescriptor.DESCRIPTOR;

    private static Map<ModelId, DecidedModel> generate() {
        Map<String, Schema<?>> pet = new LinkedHashMap<>();
        pet.put("id", primitive("integer", "int64"));
        pet.put("name", string(null));
        pet.put("nick", nullable(string(null)));
        pet.put("tags", array(string(null)));
        pet.put("labels", map(primitive("integer", "int32")));
        pet.put("born", string("date"));
        pet.put("type", string(null));
        pet.put("self", string(null));
        pet.put("result", ref("Result"));
        pet.put("status", ref("Status"));
        pet.put("parent", ref("Pet"));
        Map<String, Schema<?>> result = new LinkedHashMap<>();
        result.put("message", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(pet, "name", "nick"));
        components.put("Result", object(result));
        components.put("Status", enumOf("available", "on-hold"));
        return SharedModelGenerator.generate(components, RUST).models();
    }

    @Test
    void fieldsPrintRustTypesWithTheOptionCell() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("Option<i64>", pet.fields().get(0).typeText());
        assertEquals("String", pet.fields().get(1).typeText());
        assertEquals("Option<String>", pet.fields().get(2).typeText());
        assertEquals("Option<Vec<String>>", pet.fields().get(3).typeText());
        assertEquals("Option<std::collections::HashMap<String, i32>>", pet.fields().get(4).typeText());
        assertEquals("Option<chrono::NaiveDate>", pet.fields().get(5).typeText());
    }

    @Test
    void aKeywordFieldIsARawIdentifier() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("r#type", pet.fields().get(6).name());
    }

    @Test
    void aKeywordThatCannotBeRawTakesTheUnderscore() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("_self", pet.fields().get(7).name());
        assertEquals("_crate", NamePipeline.escapeReserved("crate", RUST));
        assertEquals("_2fa", NamePipeline.escapeReserved("2fa", RUST));
    }

    @Test
    void aModelNamedLikeAPreludeTypeTakesTheModelPrefix() {
        Map<ModelId, DecidedModel> models = generate();
        assertEquals("ModelResult", models.get(ModelId.of("Result")).typeName());
        assertEquals("Option<ModelResult>", models.get(ModelId.of("Pet")).fields().get(8).typeText());
    }

    @Test
    void enumMembersArePascalCase() {
        DecidedModel status = generate().get(ModelId.of("Status"));
        assertEquals("Available", status.members().get(0).name());
        assertEquals("OnHold", status.members().get(1).name());
        assertEquals("String::from(\"on-hold\")", status.members().get(1).literal());
    }

    @Test
    void aRecursiveFieldIsBoxedInsideTheOption() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("Option<Box<Pet>>", pet.fields().get(10).typeText());
    }
}
