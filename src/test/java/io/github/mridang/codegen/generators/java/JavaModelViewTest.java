package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

class JavaModelViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();
    private final CodegenModel model = new CodegenModel();
    private final JavaModelView view = new JavaModelView(model, new DocText(JavaModelDescriptor.DESCRIPTOR));

    @Test
    void theImportBlockIsPrintedOnlyWithImports() {
        assertEquals(NO, view.when().getOrDefault("importBlocks", java.util.List.of()));
        model.vendorExtensions.put("hasImportLines", true);
        assertEquals(YES, view.when().getOrDefault("importBlocks", java.util.List.of()));
    }

    @Test
    void theNameIsTheOnlyDocCommentWhenThereIsNoDescription() {
        model.vendorExtensions.put("decided", decidedObject());
        model.classname = "Pet";
        assertEquals(List.of("Pet"), view.nameDocLines());
        model.description = "A pet.";
        assertEquals(List.of(), view.nameDocLines());
    }

    @Test
    void aPlainModelHasItsOwnBodyAndItsOwnDeserializer() {
        model.vendorExtensions.put("decided", decidedObject());
        assertEquals(YES, view.when().getOrDefault("plainClassBody", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("customDeserializer", java.util.List.of()));
    }

    @Test
    void aModelWithoutAParentDeclaresNoPlainSubtypeAnnotation() {
        model.vendorExtensions.put("decided", decidedObject());
        assertEquals(List.of(), view.plainSubtypeLines());
    }

    @Test
    @SuppressWarnings("NullAway")
    void anUndeclaredPropertyOfAPrimitiveTypeIsTypedAndMayNotBeNull() {
        final io.swagger.v3.oas.models.media.Schema<?> pet = io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                Map.of("name", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null)));
        pet.setAdditionalProperties(io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive("integer", null));
        model.vendorExtensions.put("decided", io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                        Map.of("Pet", pet), JavaModelDescriptor.DESCRIPTOR)
                .models()
                .get(io.github.mridang.codegen.generators.model.ModelId.of("Pet")));
        assertEquals(List.of("@com.fasterxml.jackson.annotation.JsonAnySetter"), view.typedAnySetterLines());
        assertEquals(List.of("throw new IllegalArgumentException(\"additional property value must not be null\");"),
                view.nullRejectionLines());
    }

    @Test
    void aDescriptionIsWrittenAsAComment() {
        model.classname = "Status";
        assertEquals(List.of(), view.description());
        assertEquals("Status is an enumeration of allowed values.", view.enumDoc());
        model.description = "A pet.";
        assertEquals(List.of("A pet."), view.description());
        assertEquals("A pet.", view.enumDoc());
    }

    @Test
    void withoutPropertiesNothingSeparatesTheUndeclaredOnes() {
        assertEquals("", view.extrasLead());
        assertEquals(YES, view.when().getOrDefault("propertyless", java.util.List.of()));
        assertEquals(List.of(), view.properties());
        assertEquals(List.of(), view.elements());
        model.vars.add(new org.openapitools.codegen.CodegenProperty());
        assertEquals(", ", view.extrasLead());
        assertEquals(" other", view.otherBinding());
        assertEquals(NO, view.when().getOrDefault("propertyless", java.util.List.of()));
    }

    @Test
    void anEnumComparesAPrimitiveWithDoubleEqualsAndAnObjectWithEquals() {
        assertEquals("b.value == value", JavaModelView.matchTestOf(true));
        assertEquals("java.util.Objects.equals(b.value, value)", JavaModelView.matchTestOf(false));
    }

    @Test
    void aUnionVariantIsHeldByNotNullWhenAnyAndByInstanceOfWhenTyped() {
        assertEquals("actualInstance != null", JavaModelView.holdsTest(true, "Object", "actualInstance"));
        assertEquals("instance != null", JavaModelView.holdsTest(true, null, "instance"));
        assertEquals("instance instanceof Map<String, Integer>",
                JavaModelView.holdsTest(false, "Map<String, Integer>", "instance"));
        assertEquals("actualInstance instanceof String",
                JavaModelView.holdsTest(false, "String", "actualInstance"));
    }

    @Test
    @SuppressWarnings("NullAway")
    void eachUnionVariantRowCarriesTheTestsOfItsHeldAndRetainedValue() {
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Id", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(null,
                io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null),
                new io.swagger.v3.oas.models.media.Schema<>()));
        final CodegenModel codegen = new CodegenModel();
        codegen.vendorExtensions.put("decided", java.util.Objects.requireNonNull(
                io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                        components, JavaModelDescriptor.DESCRIPTOR).models()
                        .get(io.github.mridang.codegen.generators.model.ModelId.of("Id"))));
        final List<Map<String, Object>> rows = new JavaModelView(codegen, new DocText(JavaModelDescriptor.DESCRIPTOR))
                .variants();
        assertEquals(2, rows.size());
        assertEquals("actualInstance instanceof String", rows.get(0).get("heldTest"));
        assertEquals("instance instanceof String", rows.get(0).get("retainedTest"));
        assertEquals("actualInstance != null", rows.get(1).get("heldTest"));
        assertEquals("instance != null", rows.get(1).get("retainedTest"));
        assertEquals(List.of(), rows.get(0).get("untypedVariantBlocks"));
        assertEquals(List.of(true), rows.get(0).get("typedVariantBlocks"));
        assertEquals(List.of(true), rows.get(1).get("untypedVariantBlocks"));
        assertEquals(List.of(), rows.get(1).get("typedVariantBlocks"));
    }

    @Test
    @SuppressWarnings("NullAway")
    void aUnionHasOneMatchCasePerVariantAndAListVariantLeavesItWithout() {
        final List<Map<String, Object>> cases = unionView(
                        io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null), io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive("integer", "int64"))
                .matchCases();
        assertEquals(List.of("isString()", "isLong()"), cases.stream().map(row -> row.get("test")).toList());
        assertEquals("asString().orElseThrow()", cases.getFirst().get("held"));
        assertEquals(List.of(",", ") {"), cases.stream().map(row -> row.get("end")).toList());
        assertEquals(1, unionView(io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null)).matches().size());
        assertEquals(List.of(), unionView(
                        io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null),
                        io.github.mridang.codegen.generators.helpers.ModelFixtures.array(io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null)))
                .matches());
    }

    @SuppressWarnings("NullAway")
    private static JavaModelView unionView(io.swagger.v3.oas.models.media.Schema<?>... variants) {
        final CodegenModel codegen = new CodegenModel();
        codegen.vendorExtensions.put("decided", java.util.Objects.requireNonNull(
                io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                        Map.of("Id", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(null, variants)),
                        JavaModelDescriptor.DESCRIPTOR).models()
                        .get(io.github.mridang.codegen.generators.model.ModelId.of("Id"))));
        return new JavaModelView(codegen, new DocText(JavaModelDescriptor.DESCRIPTOR));
    }

    @Test
    void equalsStartsWithTrueOnlyWithoutProperties() {
        assertEquals("true", view.equalityStart());
        model.vars.add(new org.openapitools.codegen.CodegenProperty());
        assertEquals("", view.equalityStart());
    }

    @Test
    void theNoteOfAMemberCannotEndItsComment() {
        final io.github.mridang.codegen.generators.model.DecidedModel decided = java.util.Objects.requireNonNull(
                io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                        Map.of("Range", io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf("*/*", "a")),
                        JavaModelDescriptor.DESCRIPTOR).models()
                        .get(io.github.mridang.codegen.generators.model.ModelId.of("Range")));
        final List<Map<String, Object>> rows =
                JavaModelView.memberRows(decided.members(), new DocText(JavaModelDescriptor.DESCRIPTOR));
        assertEquals("Represents the value \"*{@literal /}*\".", rows.get(0).get("doc"));
        assertEquals("Represents the value \"a\".", rows.get(1).get("doc"));
    }

    @Test
    void anEmptyListOfMembersGivesNoRows() {
        assertEquals(List.of(), JavaModelView.memberRows(List.of(), new DocText(JavaModelDescriptor.DESCRIPTOR)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aLinkCarriesItsAddress() throws Exception {
        model.externalDocumentation = new ExternalDocumentation().url("https://example.com");
        final var links = JavaModelView.class.getDeclaredMethod("links");
        links.setAccessible(true);
        final List<Map<String, Object>> rows = (List<Map<String, Object>>) links.invoke(view);
        assertTrue(rows.get(0).containsValue("https://example.com"));
    }

    @Test
    void aDescribedModelWithALinkIsCommentedWithItsDescription() {
        model.description = "A pet.";
        model.externalDocumentation = new ExternalDocumentation().url("https://example.com").description("More");
        model.vendorExtensions.put("decided", decidedObject());
        assertEquals("A pet.", view.describedLinkedDoc().get(0).get("commentText"));
    }

    @Test
    void anEnumMatchesItsWireValueByTheTestOfItsRawType() {
        final Map<io.github.mridang.codegen.generators.model.ModelId, io.github.mridang.codegen.generators.model.DecidedModel> models =
                enumModels();
        assertEquals("b.value == value", enumView(models, "Level").valueMatchTest());
        assertEquals("java.util.Objects.equals(b.value, value)", enumView(models, "Status").valueMatchTest());
    }

    @Test
    void aNestedEnumCarriesTheWholeMatchCheckOfItsRawType() {
        final Map<io.github.mridang.codegen.generators.model.ModelId, io.github.mridang.codegen.generators.model.DecidedModel> models =
                enumModels();
        final Map<String, Map<String, Object>> byType = new java.util.HashMap<>();
        for (final Map<String, Object> row : enumView(models, "Holder").nestedEnums()) {
            byType.put(String.valueOf(row.get("typeName")), row);
        }
        assertEquals(2, byType.size());
        final List<Object> checks = new java.util.ArrayList<>();
        for (final Map<String, Object> row : byType.values()) {
            checks.add(row.get("matchCheck"));
        }
        assertTrue(checks.contains("if (b.value == value) "));
        assertTrue(checks.contains("if (java.util.Objects.equals(b.value, value)) "));
    }

    private JavaModelView enumView(
            Map<io.github.mridang.codegen.generators.model.ModelId, io.github.mridang.codegen.generators.model.DecidedModel> models,
            String name) {
        final CodegenModel codegen = new CodegenModel();
        codegen.vendorExtensions.put("decided",
                java.util.Objects.requireNonNull(models.get(io.github.mridang.codegen.generators.model.ModelId.of(name))));
        return new JavaModelView(codegen, new DocText(JavaModelDescriptor.DESCRIPTOR));
    }

    @SuppressWarnings("NullAway")
    private static Map<io.github.mridang.codegen.generators.model.ModelId, io.github.mridang.codegen.generators.model.DecidedModel> enumModels() {
        final io.swagger.v3.oas.models.media.Schema<Object> level = new io.swagger.v3.oas.models.media.Schema<>();
        level.setType("integer");
        level.setEnum(List.of(1, 2));
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> props = new java.util.LinkedHashMap<>();
        props.put("level", level);
        props.put("status", io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf("open", "closed"));
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Level", level);
        components.put("Status", io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf("open", "closed"));
        components.put("Holder", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(props));
        return io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                components, JavaModelDescriptor.DESCRIPTOR).models();
    }

    @SuppressWarnings("NullAway")
    private static io.github.mridang.codegen.generators.model.DecidedModel decidedObject() {
        return io.github.mridang.codegen.generators.model.SharedModelGenerator.generate(
                        Map.of("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                                Map.of("name", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null)))),
                        JavaModelDescriptor.DESCRIPTOR)
                .models()
                .get(io.github.mridang.codegen.generators.model.ModelId.of("Pet"));
    }
}
