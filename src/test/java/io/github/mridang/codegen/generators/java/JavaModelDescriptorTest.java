package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.NamePipeline;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import io.swagger.v3.oas.models.media.Schema;

@SuppressWarnings("NullAway")
class JavaModelDescriptorTest {

    private static final ModelDescriptor JAVA = JavaModelDescriptor.DESCRIPTOR;

    @Test
    void anEnumValueIsComparedByIdentityOnlyWhenIntegralOrBoolean() {
        assertEquals(java.util.List.of(true, true, false, false),
                java.util.List.of(JAVA.comparedByIdentity().contains("int"), JAVA.comparedByIdentity().contains("boolean"),
                        JAVA.comparedByIdentity().contains("double"), JAVA.comparedByIdentity().contains("float")));
    }

    @Test
    void aReservedFieldTakesTheValueSuffix() {
        assertEquals("defaultValue", NamePipeline.apply("default", CasingKind.FIELD, JAVA, "Pet.default"));
    }

    @Test
    void aFieldNamedLikeAPackageRootDoesNotHideThePackage() {
        assertEquals("javaValue", NamePipeline.apply("java", CasingKind.FIELD, JAVA, "Crs.java"));
        assertEquals("comValue", NamePipeline.apply("com", CasingKind.FIELD, JAVA, "Crs.com"));
        assertEquals("Java", NamePipeline.apply("java", CasingKind.TYPE, JAVA, "java"));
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
    void aModelNamedRuntimeTakesTheModelPrefix() {
        assertEquals("ModelRuntime", NamePipeline.apply("Runtime", CasingKind.TYPE, JAVA, "Runtime"));
    }

    /**
     * The shadow list is java.lang as the generated pom compiles against it (--release 21), so a type
     * of a later release keeps its name. Module is the one type JavaLangClash does not report.
     */
    @Test
    void everyJavaLangTypeThatClashesIsShadowed() throws java.io.IOException {
        com.sun.source.util.JavacTask task = (com.sun.source.util.JavacTask) javax.tools.ToolProvider
                .getSystemJavaCompiler()
                .getTask(null, null, null, java.util.List.of("--release", "21"), null,
                        java.util.List.of(new javax.tools.SimpleJavaFileObject(
                                java.net.URI.create("string:///Probe.java"),
                                javax.tools.JavaFileObject.Kind.SOURCE) {
                            @Override
                            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                                return "class Probe {}";
                            }
                        }));
        task.analyze();
        TreeSet<String> types = new TreeSet<>();
        for (javax.lang.model.element.Element type
                : task.getElements().getPackageElement("java.lang").getEnclosedElements()) {
            if (type.getModifiers().contains(javax.lang.model.element.Modifier.PUBLIC)) {
                types.add(type.getSimpleName().toString());
            }
        }
        types.remove("Module");
        assertEquals(types, new TreeSet<>(JavaModelDescriptor.JAVA_LANG_CLASHES));
    }

    @Test
    void aModelNamedLikeAnImportedTypeTakesTheModelPrefix() {
        assertEquals("ModelDuration", NamePipeline.apply("Duration", CasingKind.TYPE, JAVA, "Duration"));
    }

    /** The shadow list is the imported types: a new importFor entry without a shadow is a defect. */
    @Test
    void everyImportedTypeIsShadowed() {
        // PatchValue is imported only under threeStateOptional, and only then no model may take its name
        // (AbstractBetterCodegenTest covers it), so a run without the option keeps a schema of that name.
        final TreeSet<String> imported = new TreeSet<>(JAVA.importFor().keySet());
        imported.remove(ModelDescriptor.THREE_STATE_TYPE);
        assertEquals(imported, new TreeSet<>(JavaModelDescriptor.IMPORTED_TYPES));
        for (String name : imported) {
            assertEquals("Model" + name, JAVA.shadowedBuiltins().get(name));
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

    @Test
    void aCollectionFieldIsCopiedIntoItsMutableClassAndAScalarIsNot() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("tags", array(string(null)));
        props.put("counts", map(primitive("integer", "int32")));
        props.put("name", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        DecidedModel holder = java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, JAVA).models().get(ModelId.of("Holder")));
        DecidedModel.Field tags = holder.fields().get(0);
        DecidedModel.Field counts = holder.fields().get(1);
        DecidedModel.Field name = holder.fields().get(2);
        assertEquals("List", tags.copyKind());
        assertEquals("ArrayList", tags.copyImpl());
        assertEquals("Map", counts.copyKind());
        assertEquals("LinkedHashMap", counts.copyImpl());
        assertNull(name.copyKind());
    }

    @Test
    void aFieldCarriesItsJacksonAnnotationsAndANullableMark() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        Schema<?> maybe = string(null);
        maybe.setNullable(true);
        props.put("nick", maybe);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props, "name"));
        DecidedModel holder = java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, JAVA).models().get(ModelId.of("Holder")));
        assertEquals("@JsonProperty(\"name\")", holder.fields().get(0).annotations().get("wireName"));
        assertNull(holder.fields().get(0).annotations().get("nullable"));
        assertEquals("@Nullable", holder.fields().get(1).annotations().get("nullable"));
        assertNull(holder.fields().get(1).annotations().get("writesNull"));
    }

    @Test
    void aDecimalIsComparedByValueAndAnArrayByContent() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("amount", primitive("string", "decimal"));
        props.put("blob", primitive("string", "byte"));
        props.put("label", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        DecidedModel holder = java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, JAVA).models().get(ModelId.of("Holder")));
        assertTrue(holder.fields().get(0).equality().equalsText()
                .endsWith("ObjectSerializer.structuralEquals(this.amount, other.amount)"));
        assertEquals("java.util.Arrays.equals(this.blob, other.blob)", holder.fields().get(1).equality().equalsText());
        assertEquals("java.util.Objects.equals(this.label, other.label)", holder.fields().get(2).equality().equalsText());
    }

    @Test
    void aUniqueListIsCopiedIntoALinkedHashSet() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Schema<?> unique = array(string(null));
        unique.setUniqueItems(true);
        props.put("tags", unique);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        DecidedModel.Field tags = java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, JAVA).models().get(ModelId.of("Holder"))).fields().get(0);
        assertEquals("Set", tags.copyKind());
        assertEquals("LinkedHashSet", tags.copyImpl());
    }

    @Test
    void aPropertyIsCopiedAsItsShapeRequires() {
        Schema<?> unique = array(string(null));
        unique.setUniqueItems(true);
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("blob", primitive("string", "byte"));
        props.put("tags", array(string(null)));
        props.put("seen", unique);
        props.put("counts", map(primitive("integer", "int32")));
        props.put("name", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        java.util.List<DecidedModel.Field> fields = java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, JAVA).models().get(ModelId.of("Holder"))).fields();
        Map<String, String> blob = fields.get(0).coded();
        assertEquals("blob.clone()", blob.get("copyParameter"));
        assertEquals("blob == null ? null : blob.clone()", blob.get("copyNullableParameter"));
        assertEquals("builder.blob == null ? null : builder.blob.clone()", blob.get("copyNullableProperty"));
        assertEquals("java.util.Objects.requireNonNull(builder.blob, \"blob is required\").clone()",
                blob.get("copyRequiredProperty"));
        assertEquals("java.util.Collections.unmodifiableList(new java.util.ArrayList<>(tags))",
                fields.get(1).coded().get("copyParameter"));
        assertEquals("seen == null ? null : java.util.Collections.unmodifiableSet("
                        + "new java.util.LinkedHashSet<>(seen))",
                fields.get(2).coded().get("copySetterArgument"));
        assertEquals("java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>("
                        + "java.util.Objects.requireNonNull(builder.counts, \"counts is required\")))",
                fields.get(3).coded().get("copyRequiredProperty"));
        assertEquals("name", fields.get(4).coded().get("copySetterArgument"));
    }

    private static java.util.List<String> usesOf(Map<String, Schema<?>> components, String name) {
        Map<ModelId, DecidedModel> all = SharedModelGenerator.generate(components, JAVA).models();
        return JavaModelDescriptor.fixedUses(all.get(ModelId.of(name)), all);
    }

    @Test
    void anObjectWithFieldsNamesNullable() {
        assertTrue(usesOf(Map.of("Pet", object(Map.of("name", string(null)))), "Pet").contains("@Nullable"));
    }

    @Test
    void aTopLevelEnumNamesNothing() {
        assertTrue(usesOf(Map.of("Color", ModelFixtures.enumOf("red", "green")), "Color").isEmpty());
    }


    @Test
    void aPasswordIsTheSecretTypeOfTheSdkAndItsKeyIsInTheTypeTable() {
        assertEquals("SecretString", JAVA.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.PASSWORD));
    }
}
