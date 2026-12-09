package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.NamePipeline;
import org.junit.jupiter.api.Test;

class JavaModelDescriptorTest {

    private static final ModelDescriptor JAVA = JavaModelDescriptor.DESCRIPTOR;

    @Test
    void aReservedFieldTakesTheValueSuffix() {
        assertEquals("defaultValue", NamePipeline.apply("default", CasingKind.FIELD, JAVA, "Pet.default"));
    }

    @Test
    void aReservedUpperCaseNameTakesTheUpperCaseSuffix() {
        assertEquals("TRY_VALUE", NamePipeline.escapeReserved("TRY", JAVA));
    }

    @Test
    void aBareUnderscoreIsNamedUnderscoreValue() {
        assertEquals("underscoreValue", NamePipeline.escapeReserved("_", JAVA));
    }

    @Test
    void theLiteralsAreReserved() {
        assertTrue(JAVA.reserved().containsAll(java.util.Set.of("null", "true", "false", "_", "yield")));
    }

    @Test
    void aConstantStyleFieldNameIsKept() {
        assertEquals("MAX_RETRIES", NamePipeline.caseField("MAX_RETRIES", JAVA));
    }

    @Test
    void aSnakeCaseFieldIsCamelCased() {
        assertEquals("petName", NamePipeline.caseField("pet_name", JAVA));
    }

    @Test
    void aModelNamedLikeAJavaLangTypeTakesTheModelPrefix() {
        assertEquals("ModelError", NamePipeline.apply("Error", CasingKind.TYPE, JAVA, "Error"));
    }

    @Test
    void everyJavaLangClashIsShadowed() {
        for (String clash : JavaModelDescriptor.JAVA_LANG_CLASHES) {
            assertEquals("Model" + clash, JAVA.shadowedBuiltins().get(clash));
        }
    }

    @Test
    void resultIsNotShadowed() {
        assertEquals("Result", NamePipeline.apply("Result", CasingKind.TYPE, JAVA, "Result"));
    }

    @Test
    void enumMembersAreUpperSnakeCase() {
        assertEquals("PENDING_REVIEW", NamePipeline.apply("pendingReview", CasingKind.ENUM_MEMBER, JAVA,
                "Status.pendingReview"));
    }
}
