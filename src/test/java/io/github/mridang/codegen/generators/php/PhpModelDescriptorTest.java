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
        assertEquals("class_", NamePipeline.escapeReserved("class", PHP));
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
        DecidedModel.Field field = holder(array(string(null))).fields().get(0);
        assertEquals("\\Ds\\Vector", field.typeText());
        assertEquals("\\Ds\\Vector<string>", field.docTypeText());
    }

    @Test
    void aMapIsADsMapWithStringKeys() {
        DecidedModel.Field field = holder(map(primitive("integer", "int32"))).fields().get(0);
        assertEquals("\\Ds\\Map", field.typeText());
        assertEquals("\\Ds\\Map<string, int>", field.docTypeText());
    }

    @Test
    void aDateTimeIsADateTime() {
        assertEquals("\\DateTime", holder(string("date-time")).fields().get(0).typeText());
    }

    @Test
    void aModelFileIsUnderLibModels() {
        assertEquals("lib/Models/Holder.php", holder(string(null)).path());
    }

    @Test
    void theTypeMappingIsThePhpTypeTable() {
        Map<String, String> expected = new java.util.HashMap<>();
        for (String t : new String[] {"integer", "long"}) {
            expected.put(t, "int");
        }
        for (String t : new String[] {"float", "double", "number"}) {
            expected.put(t, "float");
        }
        expected.put("decimal", "\\Brick\\Math\\BigDecimal");
        expected.put("boolean", "bool");
        for (String t : new String[] {"string", "byte", "binary", "ByteArray", "URI"}) {
            expected.put(t, "string");
        }
        for (String t : new String[] {"date", "Date", "DateTime"}) {
            expected.put(t, "\\DateTime");
        }
        expected.put("time", "\\DateTimeImmutable");
        expected.put("duration", "\\DateInterval");
        expected.put("UUID", "\\Symfony\\Component\\Uid\\Uuid");
        expected.put("object", "object");
        expected.put("AnyType", "mixed");
        expected.put("array", "\\Ds\\Vector");
        expected.put("list", "\\Ds\\Vector");
        expected.put("set", "\\Ds\\Set");
        expected.put("map", "\\Ds\\Map");
        expected.put("Map", "\\Ds\\Map");
        expected.put("file", "\\SplFileObject");
        expected.put("File", "\\SplFileObject");
        assertEquals(expected, io.github.mridang.codegen.generators.DescriptorTypes.typeMapping(PHP));
    }

    @Test
    void thePrimitivesAreThePhpBuiltInTypes() {
        assertEquals(java.util.Set.of("int", "integer", "float", "string", "bool", "boolean", "object", "array",
                "mixed", "void", "null", "byte", "number", "\\DateTime", "\\DateTimeImmutable", "\\DateInterval",
                "\\Brick\\Math\\BigDecimal", "\\SplFileObject", "\\Symfony\\Component\\Uid\\Uuid",
                "\\Ds\\Vector", "\\Ds\\Set", "\\Ds\\Map"),
                io.github.mridang.codegen.generators.DescriptorTypes.primitives(PHP));
    }

    @Test
    void aModelIsReferencedByItsFullyQualifiedName() {
        assertEquals("\\Acme\\Models\\Pet",
                io.github.mridang.codegen.generators.DescriptorTypes.modelReference("Pet", PHP, "Acme\\Models"));
    }

    @Test
    void aContainerDeclarationIsTheBareCollection() {
        assertEquals(true, PHP.erasesContainerItems());
    }

    @Test
    void theNumericTypesAreIntAndFloat() {
        assertEquals(java.util.Set.of("int", "float"), PHP.numericTypes());
    }

    private static String form(ModelDescriptor.DefaultForm form, String... args) {
        return ModelDescriptor.fill(PHP.defaultForm(form), args);
    }

    @Test
    void aDateDefaultIsMidnightUtc() {
        assertEquals("new \\DateTime('2024-01-02T00:00:00+00:00')", form(ModelDescriptor.DefaultForm.DATE, "2024-01-02"));
    }

    @Test
    void aSetDefaultIsADsSet() {
        assertEquals("new \\Ds\\Set([1, 2])", form(ModelDescriptor.DefaultForm.SET, "1, 2"));
    }

    @Test
    void aMapEntryIsAnArrow() {
        assertEquals("'a' => 1", form(ModelDescriptor.DefaultForm.MAP_ENTRY, "'a'", "1"));
    }

    @Test
    void aModelDefaultUsesNamedArguments() {
        assertEquals("new \\M\\Pet(name: 'x')", form(ModelDescriptor.DefaultForm.MODEL, "\\M\\Pet",
                form(ModelDescriptor.DefaultForm.MODEL_FIELD, "name", "'x'")));
    }

    @Test
    void anEnumDefaultIsAMemberOfTheEnum() {
        assertEquals("\\M\\Status::ON", form(ModelDescriptor.DefaultForm.ENUM_MEMBER, "\\M\\Status", "ON"));
    }

    @Test
    void aUnionDefaultWrapsAStringOrAnInt() {
        assertEquals(java.util.List.of(true, true, false), java.util.List.of(
                io.github.mridang.codegen.generators.DescriptorTypes.wrapsUnionDefault(PHP, "string"),
                io.github.mridang.codegen.generators.DescriptorTypes.wrapsUnionDefault(PHP, "int"),
                io.github.mridang.codegen.generators.DescriptorTypes.wrapsUnionDefault(PHP, "float")));
    }

    @Test
    void aBooleanEnumHasTheBoolRawType() {
        assertEquals("bool", PHP.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BOOL));
    }

    @Test
    void fieldsWithADefaultComeLast() {
        assertEquals(ModelDescriptor.FieldOrder.DEFAULT_VALUE_LAST, PHP.fieldOrder());
    }

    @Test
    void aSubtypeCarriesAnOptionalDiscriminatorDefault() {
        assertEquals(java.util.List.of(true, true),
                java.util.List.of(PHP.discriminatorOnVariant(), PHP.discriminatorDefaultOptional()));
    }

    @Test
    void aDiscriminatorDefaultIsSingleQuoted() {
        assertEquals("'dog'", form(ModelDescriptor.DefaultForm.DISCRIMINATOR, "dog"));
    }

    @Test
    void anInlineEnumIsNamedByItsOwner() {
        assertEquals(true, PHP.inlineEnumsNamedByOwner());
    }
}
