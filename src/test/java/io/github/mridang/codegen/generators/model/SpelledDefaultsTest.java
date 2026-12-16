package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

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
}
