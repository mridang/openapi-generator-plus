package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class SpelledDefaultsTest {

    private static final ModelDescriptor JAVA = JavaModelDescriptor.DESCRIPTOR;

    @Test
    void theEmptyListLiteralIsAnEmptyCollectionDefault() {
        String empty = ModelDescriptor.fill(
                String.valueOf(JAVA.defaultForm(ModelDescriptor.DefaultForm.LIST)), "", "");
        assertTrue(SpelledDefaults.isEmptyCollectionDefault(JAVA, UnaryOperator.identity(), empty));
    }

    @Test
    void aScalarOrAbsentDefaultIsNoEmptyCollection() {
        assertFalse(SpelledDefaults.isEmptyCollectionDefault(JAVA, UnaryOperator.identity(), "1"));
        assertFalse(SpelledDefaults.isEmptyCollectionDefault(JAVA, UnaryOperator.identity(), null));
    }

    @Test
    void aRequiredContainerNeverHasAnImplicitDefault() {
        CodegenProperty prop = new CodegenProperty();
        prop.isContainer = true;
        prop.required = true;
        assertFalse(SpelledDefaults.isImplicitContainerDefault(JAVA, prop));
    }

    @Test
    void aDeclaredContainerDefaultIsNotImplicit() {
        CodegenProperty prop = new CodegenProperty();
        prop.isContainer = true;
        prop.vendorExtensions.put("containerDefault", true);
        assertFalse(SpelledDefaults.isImplicitContainerDefault(JAVA, prop));
    }

    @Test
    void aDefaultTakenFromAReferencedEnumIsTheEnumsMemberNotTheRawValue() {
        CodegenProperty prop = new CodegenProperty();
        prop.defaultValue = "100L";
        prop.vendorExtensions.put("siblingDefaultIsEnum", true);
        prop.vendorExtensions.put("siblingDefaultEnumType", "UploadSize");
        prop.vendorExtensions.put("siblingDefaultEnumVar", "Number100");
        String expected = ModelDescriptor.fill(
                String.valueOf(JAVA.defaultForm(ModelDescriptor.DefaultForm.ENUM_MEMBER)), "UploadSize", "Number100");
        assertEquals(expected, SpelledDefaults.enumMemberDefault(JAVA, UnaryOperator.identity(), prop));
    }

    @Test
    void aDefaultThatIsNotAReferencedEnumsKeepsTheValueTheBaseClassWrote() {
        CodegenProperty prop = new CodegenProperty();
        prop.defaultValue = "100L";
        assertEquals("100L", SpelledDefaults.enumMemberDefault(JAVA, UnaryOperator.identity(), prop));
    }

    @Test
    void anImplicitEmptyListIsNoDefaultOfAFieldThatIsNotAList() {
        Map<String, Schema<?>> union = new LinkedHashMap<>();
        union.put("Either", new ComposedSchema().addAnyOfItem(string(null)).addAnyOfItem(array(string(null))));
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("result", new Schema<>().$ref("#/components/schemas/Either"));
        props.put("tags", array(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>(union);
        components.put("Holder", object(props));
        List<DecidedModel.Field> fields =
                SharedModelGenerator.generate(components, ModelFixtures.java()).models().get(ModelId.of("Holder")).fields();
        DecidedModel.Field result = fields.stream().filter(f -> f.wireName().equals("result")).findFirst().orElseThrow();
        DecidedModel.Field tags = fields.stream().filter(f -> f.wireName().equals("tags")).findFirst().orElseThrow();

        assertTrue(SpelledDefaults.isImplicitContainerOnNonContainer(true, true, result));
        assertFalse(SpelledDefaults.isImplicitContainerOnNonContainer(true, true, tags));
        assertFalse(SpelledDefaults.isImplicitContainerOnNonContainer(true, false, result));
    }

    @Test
    void aFieldThatHoldsAModelTakesNoSpelledDefault() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("element", new Schema<>().$ref("#/components/schemas/Node"));
        props.put("tags", array(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        Map<String, Schema<?>> nodeProps = new LinkedHashMap<>();
        nodeProps.put("key", string(null));
        components.put("Node", object(nodeProps));
        components.put("Holder", object(props));
        List<DecidedModel.Field> fields =
                SharedModelGenerator.generate(components, ModelFixtures.java()).models().get(ModelId.of("Holder")).fields();
        DecidedModel.Field element = fields.stream().filter(f -> f.wireName().equals("element")).findFirst().orElseThrow();
        DecidedModel.Field tags = fields.stream().filter(f -> f.wireName().equals("tags")).findFirst().orElseThrow();

        assertTrue(SpelledDefaults.isObjectModelField(element));
        assertFalse(SpelledDefaults.isObjectModelField(tags));
    }
}
