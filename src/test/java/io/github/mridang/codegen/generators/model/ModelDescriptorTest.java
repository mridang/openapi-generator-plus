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
    void aSetPatternWithoutTheItemHoleIsRejected() {
        assertRejected(javaBuilder().set("Set"), "set pattern must contain {0}");
    }

    @Test
    void aSetPatternDefaultsToTheListPattern() {
        assertEquals("List<{0}>", java().setPattern());
    }

    @Test
    void aFreeFormObjectIsAMapOfAnyUnlessDeclared() {
        assertEquals("Map<String, Object>", java().freeFormObject());
        assertEquals("Object", javaBuilder().freeFormObject("Object").build().freeFormObject());
    }

    @Test
    void aDefaultPatternWithoutTheHoleIsRejected() {
        assertRejected(javaBuilder().defaultPattern(ModelDescriptor.DefaultForm.LIST, "[]"),
                "default LIST pattern must contain {0}");
    }

    @Test
    void defaultsAreUndeclaredAndStringsEscapeOnlyTheBackslashAndQuoteUnlessDeclared() {
        assertEquals(null, java().defaultPattern(ModelDescriptor.DefaultForm.UNION));
        assertEquals(ModelDescriptor.StringEscape.BACKSLASH, java().stringEscape());
        assertEquals("", java().dateTimeWire());
    }

    @Test
    void reservedMembersAndTheDiscriminatorRuleAreNoneUnlessDeclared() {
        assertEquals(Set.of(), java().reservedMembers());
        assertEquals(false, java().discriminatorOnVariant());
        assertEquals(false, java().defaultedDiscriminatorOptional());
        ModelDescriptor d = javaBuilder().reservedMembers(Set.of("equals")).discriminator(true, false).build();
        assertEquals(Set.of("equals"), d.reservedMembers());
        assertTrue(d.discriminatorOnVariant());
        assertEquals(false, d.defaultedDiscriminatorOptional());
    }

    @Test
    void inlineEnumArraysAreUntypedUnlessDeclared() {
        assertEquals(false, java().typesInlineEnumArrays());
        assertTrue(javaBuilder().typesInlineEnumArrays(true).build().typesInlineEnumArrays());
    }

    @Test
    void aFormatWithoutTextIsRejected() {
        assertRejected(javaBuilder().format("email", ""), "format email is missing");
    }

    @Test
    void reservedFieldsAreEscapedUnlessTheLanguageSaysOtherwise() {
        assertTrue(java().escapesReservedFields());
        assertEquals(false, javaBuilder().escapesReservedFields(false).build().escapesReservedFields());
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
}
