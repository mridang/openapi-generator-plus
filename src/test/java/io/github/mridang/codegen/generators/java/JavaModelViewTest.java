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
    void aDescriptionIsWrittenAsAComment() {
        assertEquals(List.of(), view.description());
        assertEquals(true, view.undescribed());
        model.description = "A pet.";
        assertEquals(List.of("A pet."), view.description());
        assertEquals(false, view.undescribed());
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
    void equalsNamesTheUndeclaredPropertiesOnlyWhenTheClassKeepsThem() {
        assertEquals("", JavaModelView.equalsScopeOf(false));
        assertEquals(" (including\n   * the additionalProperties map)", JavaModelView.equalsScopeOf(true));
    }

    @Test
    void equalsStartsWithTrueOnlyWithoutProperties() {
        assertEquals("true", view.equalityStart());
        model.vars.add(new org.openapitools.codegen.CodegenProperty());
        assertEquals("", view.equalityStart());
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
