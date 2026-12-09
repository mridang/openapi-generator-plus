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

    @Test
    void aModelDefaultIsBuiltWithItsBuilder() {
        assertEquals("{0}.builder(){1}.build()", JAVA.defaultForm(ModelDescriptor.DefaultForm.MODEL));
        assertEquals(".{0}({1})", JAVA.defaultForm(ModelDescriptor.DefaultForm.MODEL_FIELD));
    }

    @Test
    void containerDefaultsAreTheJavaUtilFactories() {
        assertEquals("new java.util.ArrayList<>(java.util.List.of({0}))",
                JAVA.defaultForm(ModelDescriptor.DefaultForm.LIST));
        assertEquals("new java.util.HashMap<>(java.util.Map.ofEntries({0}))",
                JAVA.defaultForm(ModelDescriptor.DefaultForm.MAP));
        assertEquals("java.util.Map.entry({0}, {1})", JAVA.defaultForm(ModelDescriptor.DefaultForm.MAP_ENTRY));
    }

    @Test
    void numericLiteralsCarryTheirJavaSuffix() {
        assertEquals("{0}L", JAVA.literal(io.github.mridang.codegen.generators.model.Literal.Kind.INT64));
        assertEquals("{0}F", JAVA.literal(io.github.mridang.codegen.generators.model.Literal.Kind.FLOAT32));
        assertEquals("{0}D", JAVA.literal(io.github.mridang.codegen.generators.model.Literal.Kind.FLOAT64));
    }

    @Test
    void aStringDefaultEscapesControlCharacters() {
        assertEquals("tab\\there", JAVA.escapeString("tab\there"));
    }

    @Test
    void anEnumDefaultStaysTheMemberReference() {
        assertTrue(JAVA.enumDefaultIsMember());
        assertTrue(JAVA.inlineEnumDefaults());
    }

    @Test
    void aUnionVariantIsNamedFromItsJavaTypeText() {
        assertEquals(ModelDescriptor.VariantNaming.TYPE_TEXT, JAVA.variantNaming());
        assertEquals("String", JAVA.variantBaseName("String"));
        assertEquals("ListOfString", JAVA.variantBaseName("List<String>"));
        assertEquals("ByteArray", JAVA.variantBaseName("byte[]"));
        assertEquals("MapOfStringObject", JAVA.variantBaseName("Map<String, Object>"));
        assertEquals("JavaUtilUUID", JAVA.variantBaseName("java.util.UUID"));
    }

    @Test
    void onlyABareNamedTypeCanBeTestedByItsTypeAndObjectByANullCheck() {
        assertTrue(JAVA.isPlainVariantType("Reservation"));
        assertTrue(JAVA.isPlainVariantType("Object"));
        assertTrue(JAVA.isAnyVariantType("Object"));
        assertEquals(false, JAVA.isPlainVariantType("List<String>"));
        assertEquals(false, JAVA.isPlainVariantType("byte[]"));
        assertEquals(false, JAVA.isAnyVariantType("Reservation"));
    }
}
