package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class DescriptorTypesTest {

    private static ModelDescriptor withCollections() {
        return ModelFixtures.javaBuilder()
                .collections("List", "Set", "Map")
                .extraType("time", "LocalTime")
                .extraType("binary", "File")
                .primitiveKeywords(Set.of("integer"))
                .build();
    }

    @Test
    void eachScalarSourceNameMapsToItsText() {
        Map<String, String> m = DescriptorTypes.typeMapping(ModelFixtures.java());
        assertEquals("Long", m.get("long"));
        assertEquals("Double", m.get("number"));
        assertEquals("LocalDate", m.get("Date"));
    }

    @Test
    void anExtraTypeWinsOverAScalarOfTheSameSourceName() {
        assertEquals("File", DescriptorTypes.typeMapping(withCollections()).get("binary"));
    }

    @Test
    void anExtraTypeWithoutAScalarIsMapped() {
        assertEquals("LocalTime", DescriptorTypes.typeMapping(withCollections()).get("time"));
    }

    @Test
    void theCollectionNamesAreMapped() {
        Map<String, String> m = DescriptorTypes.typeMapping(withCollections());
        assertEquals("List", m.get("array"));
        assertEquals("Set", m.get("set"));
        assertEquals("Map", m.get("Map"));
    }

    @Test
    void noCollectionIsMappedWhenNoneIsDeclared() {
        assertFalse(DescriptorTypes.typeMapping(ModelFixtures.java()).containsKey("array"));
    }

    @Test
    void theInstantiationTypesAreTheCollections() {
        assertEquals(Map.of("array", "List", "list", "List", "set", "Set", "map", "Map"),
                DescriptorTypes.instantiationTypes(withCollections()));
    }

    @Test
    void thePrimitivesHoldEveryTextAndTheKeywords() {
        Set<String> p = DescriptorTypes.primitives(withCollections());
        assertTrue(p.contains("Void"));
        assertTrue(p.contains("LocalTime"));
        assertTrue(p.contains("integer"));
    }

    private static final Set<String> PRIMITIVES = Set.of("String", "Double");

    private static String schemaType(Schema<?> schema, String mapped) {
        return DescriptorTypes.schemaType(schema, mapped, ModelFixtures.java(), PRIMITIVES, n -> "M" + n);
    }

    @Test
    void anUnknownTypeIsNamedSo() {
        assertEquals("UNKNOWN_OPENAPI_TYPE", schemaType(new StringSchema(), null));
    }

    @Test
    void aDecimalNumberIsTheDecimalScalar() {
        NumberSchema s = new NumberSchema();
        s.setFormat("decimal");
        assertEquals("BigDecimal", schemaType(s, "Double"));
    }

    @Test
    void aPrimitiveIsItself() {
        assertEquals("String", schemaType(new StringSchema(), "String"));
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aComposedSchemaKeepsItsType() {
        ComposedSchema s = new ComposedSchema();
        s.setOneOf(List.<Schema>of(new StringSchema()));
        assertEquals("Pet", schemaType(s, "Pet"));
    }

    @Test
    void anyOtherTypeNamesAModel() {
        assertEquals("MPet", schemaType(new Schema<Object>(), "Pet"));
    }

    @Test
    void aModelReferenceFillsThePackageAndTheName() {
        ModelDescriptor d = ModelFixtures.javaBuilder().declaresTypes(false, "{package}.{0}").build();
        assertEquals("org.models.Pet", DescriptorTypes.modelReference("Pet", d, "org.models"));
    }

    @Test
    void theNumericTypesAreTheIntegerAndFloatTexts() {
        assertEquals(Set.of("Integer", "Long", "Float", "Double"), DescriptorTypes.numericTypes(ModelFixtures.java()));
    }

    @Test
    void aFormatTemplateDoublesPercentSigns() {
        assertEquals("%%List<%2$s>", DescriptorTypes.formatTemplate("%List<{0}>", "%2$s"));
    }

    @Test
    void fillReplacesEachHoleOnce() {
        assertEquals("a {1} b", DescriptorTypes.fill("{0} b", "a {1}"));
    }

    @Test
    void fillKeepsAHoleWithoutAnArgument() {
        assertEquals("x {1}", DescriptorTypes.fill("{0} {1}", "x"));
    }

    @Test
    void anIntegerEnumOfLongValuesIsTheInt64Text() {
        assertEquals("Long", DescriptorTypes.enumRawType(ModelFixtures.java(),
                AbstractBetterCodegen.EnumValueKind.INTEGER, true));
    }

    @Test
    void aNumberEnumIsTheFloat64Text() {
        assertEquals("Double", DescriptorTypes.enumRawType(ModelFixtures.java(),
                AbstractBetterCodegen.EnumValueKind.NUMBER, false));
    }

    @Test
    void aUnionDefaultWrapsOnlyTheDeclaredScalars() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .defaultForm(ModelDescriptor.DefaultForm.UNION, "new {0}({1})")
                .unionDefaultScalars(Set.of(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.STRING))
                .build();
        assertEquals(List.of(true, false), List.of(DescriptorTypes.wrapsUnionDefault(d, "String"),
                DescriptorTypes.wrapsUnionDefault(d, "Long")));
    }
}
