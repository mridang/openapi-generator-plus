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

    @Test
    void aNumberWithNoFormatIsBigDecimal() {
        assertEquals("BigDecimal", JAVA.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.NUMBER));
    }

    @Test
    void aBinaryBodyIsAnInputStreamAndBase64IsAByteArray() {
        assertEquals("InputStream", JAVA.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BINARY));
        assertEquals("byte[]", JAVA.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.BYTES));
    }

    @Test
    void theContainersAreTheJavaUtilCollections() {
        assertEquals("List", JAVA.containerName(ModelDescriptor.Container.LIST));
        assertEquals("ArrayList", JAVA.instantiation(ModelDescriptor.Container.LIST));
        assertEquals("LinkedHashSet", JAVA.instantiation(ModelDescriptor.Container.SET));
        assertEquals("HashMap", JAVA.instantiation(ModelDescriptor.Container.MAP));
    }

    @Test
    void everyPropertyImportsTheJacksonPropertyAnnotations() {
        assertEquals(java.util.List.of("JsonProperty", "JsonInclude", "JsonTypeName"),
                JAVA.imports(ModelDescriptor.ImportRole.PROPERTY));
    }

    @Test
    void aDiscriminatedModelImportsTheJacksonSubtypeAnnotations() {
        assertEquals(java.util.List.of("JsonTypeInfo", "JsonSubTypes"),
                JAVA.imports(ModelDescriptor.ImportRole.DISCRIMINATED_MODEL));
    }

    @Test
    void everyRoleImportHasAnImportMapping() {
        for (ModelDescriptor.ImportRole role : ModelDescriptor.ImportRole.values()) {
            for (String name : JAVA.imports(role)) {
                assertTrue(JAVA.importFor().containsKey(name), role + " " + name);
            }
        }
    }

    @Test
    void aReferenceNamesTheModel() {
        assertTrue(JAVA.referencesNameTheModel());
    }
}
