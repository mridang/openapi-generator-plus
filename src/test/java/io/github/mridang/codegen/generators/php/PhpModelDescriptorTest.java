package io.github.mridang.codegen.generators.php;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class PhpModelDescriptorTest {

    private static final ModelDescriptor PHP = PhpModelDescriptor.DESCRIPTOR;

    private static String name(String raw, CasingKind kind) {
        return NamePipeline.apply(raw, kind, PHP, raw);
    }

    @Test
    void aTypeIsPascalCase() {
        assertEquals("PetStore", name("pet_store", CasingKind.TYPE));
    }

    @Test
    void aTypeNamedLikeAPhpTypeTakesTheModelPrefix() {
        assertEquals("ModelString", name("string", CasingKind.TYPE));
    }

    @Test
    void aTypeNamedLikeAPhpTypeInUpperCaseTakesTheModelPrefix() {
        assertEquals("ModelOBJECT", NamePipeline.freeForbiddenTypeName("OBJECT", PHP));
    }

    @Test
    void errorAndResultKeepTheirNames() {
        assertEquals("Result", name("result", CasingKind.TYPE));
    }

    @Test
    void aTypeNameDropsADollarAndABracket() {
        assertEquals("a_b", NamePipeline.sanitizeTypeName("a[$b]", PHP));
    }

    @Test
    void aFieldIsCamelCase() {
        assertEquals("petName", name("pet_name", CasingKind.FIELD));
    }

    @Test
    void aFieldMayBeAKeyword() {
        assertEquals("class", name("class", CasingKind.FIELD));
    }

    @Test
    void aFieldNamedThisTakesATrailingUnderscore() {
        assertEquals("this_", name("this", CasingKind.FIELD));
    }

    @Test
    void anEnumMemberIsUpperSnakeCase() {
        assertEquals("IN_STOCK", name("inStock", CasingKind.ENUM_MEMBER));
    }

    @Test
    void anEnumMemberThatIsAKeywordTakesATrailingUnderscore() {
        assertEquals("class_", NamePipeline.escape("class", PHP));
    }

    @Test
    void theReservedWordsAreThePhpKeywords() {
        assertEquals(true, PHP.reserved().contains("function"));
    }

    private static DecidedModel holder(Schema<?> field) {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", field);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props, "value"));
        return SharedModelGenerator.generate(components, PHP).models().get(ModelId.of("Holder"));
    }

    @Test
    void aListIsADsVectorOfItsItem() {
        assertEquals("\\Ds\\Vector<string>", holder(array(string(null))).fields().get(0).typeText());
    }

    @Test
    void aMapIsADsMapWithStringKeys() {
        assertEquals("\\Ds\\Map<string, int>", holder(map(primitive("integer", "int32"))).fields().get(0).typeText());
    }

    @Test
    void aDateTimeIsADateTime() {
        assertEquals("\\DateTime", holder(string("date-time")).fields().get(0).typeText());
    }

    @Test
    void aModelFileIsUnderLibModels() {
        assertEquals("lib/Models/Holder.php", holder(string(null)).path());
    }
}
