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
    void anUndeclaredAddedKindTakesTheTextOfItsFallback() {
        assertEquals("Integer", java().scalarText(TypeNode.ScalarKind.INT16));
        assertEquals("byte[]", java().scalarText(TypeNode.ScalarKind.BINARY));
    }

    @Test
    void aDeclaredAddedKindKeepsItsOwnText() {
        assertEquals("Short", javaBuilder().scalar(TypeNode.ScalarKind.INT16, "Short").build()
                .scalarText(TypeNode.ScalarKind.INT16));
    }

    @Test
    void aContainerDeclaresItsNameAndItsInstantiation() {
        ModelDescriptor d = javaBuilder().container(ModelDescriptor.Container.SET, "Set", "LinkedHashSet").build();
        assertEquals("Set", d.containerName(ModelDescriptor.Container.SET));
        assertEquals("LinkedHashSet", d.instantiation(ModelDescriptor.Container.SET));
        org.junit.jupiter.api.Assertions.assertNull(d.containerName(ModelDescriptor.Container.MAP));
    }

    @Test
    void aRoleWithNoImportsIsEmpty() {
        assertTrue(java().imports(ModelDescriptor.ImportRole.UNION_MODEL).isEmpty());
    }

    @Test
    void aRoleKeepsItsImportsInOrder() {
        ModelDescriptor d = javaBuilder().imports(ModelDescriptor.ImportRole.PROPERTY, List.of("B", "A")).build();
        assertEquals(List.of("B", "A"), d.imports(ModelDescriptor.ImportRole.PROPERTY));
    }

    @Test
    void referencesDoNotNameTheModelUnlessDeclared() {
        org.junit.jupiter.api.Assertions.assertFalse(java().referencesNameTheModel());
        assertTrue(javaBuilder().referencesNameTheModel(true).build().referencesNameTheModel());
    }

    @Test
    void primitivesAreDeclaredData() {
        assertEquals(Set.of("int"), javaBuilder().primitives(Set.of("int")).build().primitives());
    }

    @Test
    void theDefaultStringEscapeTouchesOnlyTheQuoteAndTheBackslash() {
        assertEquals("a\\\\b\\\"c\nd", java().escapeString("a\\b\"c\nd"));
    }

    @Test
    void theControlCharacterEscapeWritesNewlinesAndControlsAsEscapes() {
        ModelDescriptor d = javaBuilder().stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS).build();
        assertEquals("a\\nb\\tc\\u0001", d.escapeString("a\nb\tc\u0001"));
    }

    @Test
    void anUndeclaredDefaultFormIsAbsent() {
        org.junit.jupiter.api.Assertions.assertNull(java().defaultForm(ModelDescriptor.DefaultForm.MODEL));
    }

    @Test
    void enumRawTypesAndDefaultFlagsAreDeclaredData() {
        ModelDescriptor d = javaBuilder().enumRawType(Literal.Kind.INT64, "long").inlineEnumDefaults(true)
                .enumDefaultIsMember(true).build();
        assertEquals("long", d.enumRawType(Literal.Kind.INT64));
        assertTrue(d.inlineEnumDefaults());
        assertTrue(d.enumDefaultIsMember());
        org.junit.jupiter.api.Assertions.assertFalse(java().enumDefaultIsMember());
    }

    @Test
    void aChildIsComposedAndCarriesNoVariantDiscriminatorUnlessDeclared() {
        assertEquals(ModelDescriptor.ParentForm.COMPOSITION, java().parentForm());
        org.junit.jupiter.api.Assertions.assertFalse(java().discriminatorOnVariant());
    }

    @Test
    void theParentFormAndVariantDiscriminatorAreDeclaredData() {
        ModelDescriptor d = javaBuilder().parentForm(ModelDescriptor.ParentForm.EXTENDS)
                .discriminatorOnVariant(true).build();
        assertEquals(ModelDescriptor.ParentForm.EXTENDS, d.parentForm());
        assertTrue(d.discriminatorOnVariant());
    }
}
