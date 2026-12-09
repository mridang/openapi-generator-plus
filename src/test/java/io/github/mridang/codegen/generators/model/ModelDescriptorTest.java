package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.goBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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
    void typeClashesWithoutAPrefixAreRejected() {
        assertRejected(javaBuilder().typeClashes("", Set.of("Error")), "typeClashPrefix");
    }

    @Test
    void enumMemberClashesWithoutASuffixAreRejected() {
        assertRejected(javaBuilder().enumMemberClashes(Set.of("index"), ""), "enumMemberClashSuffix");
    }

    @Test
    void aSetPatternWithoutTheItemHoleIsRejected() {
        assertRejected(javaBuilder().set("Set"), "set pattern must contain {0}");
    }

    @Test
    void theTypeVocabularyDefaultsToEmpty() {
        assertEquals("", java().setPattern());
        assertTrue(java().typeKeys().isEmpty());
        assertTrue(java().primitives().isEmpty());
        assertTrue(java().numericTypes().isEmpty());
    }

    @Test
    void theNamingDataDefaultsToNoRule() {
        assertTrue(java().reservedMembers().isEmpty());
        assertTrue(java().unreservedFields().isEmpty());
        assertTrue(java().memberMayShareTypeName());
        assertFalse(java().alwaysQualifyBuiltins());
        assertTrue(java().typeClashes().isEmpty());
        assertTrue(java().enumMemberClashes().isEmpty());
        assertTrue(java().reservedEnumMembers().isEmpty());
        assertNull(java().numericMemberPrefix());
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
