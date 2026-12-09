package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.goBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.ModelDescriptor.Boxing;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class ModelDescriptorTest {

    private static final Set<Class<?>> CLOSED_SET = new java.util.HashSet<>(Arrays.<Class<?>>asList(
            String.class, boolean.class, int.class, Map.class, Set.class, List.class));

    private static void assertRejected(ModelDescriptor.Builder b, String message) {
        IllegalStateException e = assertThrows(IllegalStateException.class, b::build);
        assertTrue(String.valueOf(e.getMessage()).contains(message), e.getMessage());
    }

    @Test
    void theJavaDescriptorIsComplete() {
        assertEquals("java", java().language());
    }

    @Test
    void anEmptyBuilderIsRejected() {
        assertRejected(ModelDescriptor.builder("x"), "no casing");
    }

    @Test
    void aListPatternWithoutTheItemHoleIsRejected() {
        assertRejected(javaBuilder().list("List"), "list pattern must contain {0}");
    }

    @Test
    void aBoxingRuleWithoutTheHoleIsRejected() {
        assertRejected(goBuilder().boxing(Boxing.INDIRECTION, "*"), "boxing pattern must contain {0}");
    }

    @Test
    void aNilableContainerPatternWithoutTheHoleIsRejected() {
        assertRejected(goBuilder().ifNilableContainer(Presence.OPTIONAL, "list"), "nilable container");
    }

    @Test
    void aFileLayoutWithoutTheNameIsRejected() {
        assertRejected(javaBuilder().layout("models", "Pet.java"), "{Name}");
    }

    @Test
    void aMaxLengthBelowSixteenIsRejected() {
        assertRejected(javaBuilder().maxLength(15), "maxLength");
    }

    @Test
    void theGoDescriptorIsCompleteWithItsNilableContainers() {
        assertTrue(go().nilableContainers());
        assertEquals("*{0}", go().boxingPattern());
    }

    @Test
    void everyFieldIsFinalAndOfAClosedType() {
        for (Field f : ModelDescriptor.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) {
                continue;
            }
            assertTrue(Modifier.isFinal(f.getModifiers()), f.getName() + " must be final");
            boolean closed = CLOSED_SET.contains(f.getType()) || f.getType().isEnum();
            assertTrue(closed, f.getName() + " has an open type " + f.getType());
        }
    }

    @Test
    void reservedOfAKindFallsBackToTheSharedSet() {
        assertTrue(java().reserved(ModelDescriptor.CasingKind.FIELD).contains("class"));
    }

    @Test
    void reservedOfAKindIsItsOwnSetWhenDeclared() {
        ModelDescriptor d = javaBuilder().reservedFor(ModelDescriptor.CasingKind.FIELD, Set.of("this")).build();
        assertEquals(Set.of("this"), d.reserved(ModelDescriptor.CasingKind.FIELD));
    }

    @Test
    void forbiddenTypeNamesAreLowerCased() {
        ModelDescriptor d = javaBuilder().forbiddenTypeNames(Set.of("String"), "Model").build();
        assertEquals(Set.of("string"), d.forbiddenTypeNames());
    }

    @Test
    void forbiddenTypeNamesWithoutAPrefixAreRejected() {
        assertRejected(javaBuilder().forbiddenTypeNames(Set.of("string"), ""), "forbiddenTypePrefix");
    }

    @Test
    void typeNameSanitizersKeepTheirOrder() {
        ModelDescriptor d = javaBuilder().typeNameSanitizer("b", "1").typeNameSanitizer("a", "2").build();
        assertEquals(Arrays.asList("b", "a"), new java.util.ArrayList<>(d.typeNameSanitizers().keySet()));
    }

    @Test
    void collectionNamesAreEmptyUnlessDeclared() {
        assertEquals("", java().listName());
    }

    @Test
    void collectionNamesAreKept() {
        ModelDescriptor d = javaBuilder().collections("List", "Set", "Map").build();
        assertEquals(Arrays.asList("List", "Set", "Map"), Arrays.asList(d.listName(), d.setName(), d.mapName()));
    }

    @Test
    void extraTypesAreKept() {
        assertEquals(Map.of("time", "LocalTime"), javaBuilder().extraType("time", "LocalTime").build().extraTypes());
    }

    @Test
    void primitiveKeywordsAreKept() {
        assertEquals(Set.of("integer"), javaBuilder().primitiveKeywords(Set.of("integer")).build().primitiveKeywords());
    }

    @Test
    void typesAreNotDeclaredUnlessAsked() {
        assertEquals(Arrays.asList(false, false, "{0}"),
                Arrays.asList(java().declaresTypes(), java().erasesContainerItems(), java().modelReference()));
    }

    @Test
    void erasedContainersNeedTheirNames() {
        assertRejected(javaBuilder().declaresTypes(true, "{0}"), "listName");
    }

    @Test
    void aModelReferenceWithoutAHoleIsRejected() {
        assertRejected(javaBuilder().declaresTypes(false, "Pet"), "modelReference");
    }

    @Test
    void anUndeclaredDefaultFormIsNull() {
        assertEquals(null, java().defaultForm(ModelDescriptor.DefaultForm.DATE));
    }

    @Test
    void aDefaultFormWithoutAHoleIsRejected() {
        assertRejected(javaBuilder().defaultForm(ModelDescriptor.DefaultForm.DATE, "today"), "default form DATE");
    }

    @Test
    void unionDefaultScalarsNeedTheUnionForm() {
        assertRejected(javaBuilder().unionDefaultScalars(Set.of(TypeNode.ScalarKind.STRING)), "UNION");
    }

    @Test
    void inlineEnumDefaultsAreOffUnlessDeclared() {
        assertEquals(false, java().inlineEnumDefaults());
    }

    @Test
    void fieldsAreInDeclaredOrderUnlessDeclaredOtherwise() {
        assertEquals(ModelDescriptor.FieldOrder.DECLARED, java().fieldOrder());
    }

    @Test
    void theDiscriminatorIsNotOnTheVariantUnlessDeclared() {
        assertEquals(Arrays.asList(false, false),
                Arrays.asList(java().discriminatorOnVariant(), java().discriminatorDefaultOptional()));
    }

    @Test
    void inlineEnumsNamedByOwnerNeedTheEnumMemberForm() {
        assertRejected(javaBuilder().inlineEnumsNamedByOwner(true), "ENUM_MEMBER");
    }
}
