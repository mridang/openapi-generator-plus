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
        assertRejected(javaBuilder().set("Set"), "set pattern");
    }

    @Test
    void aDefaultPatternWithoutTheValueHoleIsRejected() {
        assertRejected(javaBuilder().defaultPattern(ModelDescriptor.DefaultForm.MAP, "mapOf()"), "default MAP");
    }

    @Test
    void noDefaultIsWrittenUnlessDeclared() {
        for (ModelDescriptor.DefaultForm form : ModelDescriptor.DefaultForm.values()) {
            assertEquals(null, java().defaultPattern(form), form.name());
        }
        assertTrue(!java().inlineEnumDefaults() && !java().discriminatorDefaultOnChildren()
                && !java().enumDefaultIsMember());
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
    void everyKindIsEscapedAndNoNameIsAPrimitiveUnlessDeclared() {
        for (ModelDescriptor.CasingKind kind : ModelDescriptor.CasingKind.values()) {
            assertTrue(java().escapes(kind), kind.name());
        }
        assertTrue(java().primitives().isEmpty());
        assertEquals(ModelDescriptor.AllCapsRule.APPLY_CASING, java().allCapsFields());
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
    void aKindWithoutItsOwnReservedWordsFallsBackToTheLanguageWideSetAndEscape() {
        ModelDescriptor d = java();
        assertEquals(d.reserved(), d.reserved(ModelDescriptor.CasingKind.FIELD));
        assertEquals(d.escape(), d.escape(ModelDescriptor.CasingKind.FIELD));
        assertEquals(d.escapeText(), d.escapeText(ModelDescriptor.CasingKind.FIELD));
    }

    @Test
    void aKindWithItsOwnReservedWordsKeepsThemApartFromTheOtherKinds() {
        ModelDescriptor d = javaBuilder()
                .reservedFor(ModelDescriptor.CasingKind.FIELD, Set.of("hash"), ModelDescriptor.EscapeRule.PREFIX, "_")
                .build();
        assertEquals(Set.of("hash"), d.reserved(ModelDescriptor.CasingKind.FIELD));
        assertEquals(ModelDescriptor.EscapeRule.PREFIX, d.escape(ModelDescriptor.CasingKind.FIELD));
        assertEquals(d.reserved(), d.reserved(ModelDescriptor.CasingKind.TYPE));
    }

    @Test
    void aKindWithAnEmptyEscapeTextIsRejected() {
        assertRejected(javaBuilder().reservedFor(ModelDescriptor.CasingKind.FIELD, Set.of("hash"),
                ModelDescriptor.EscapeRule.PREFIX, ""), "escapeText of FIELD");
    }

    @Test
    void theTakenNamesOfAKindAreEmptyUnlessDeclared() {
        assertTrue(java().taken(ModelDescriptor.CasingKind.ENUM_MEMBER).isEmpty());
        assertEquals(Set.of("VALUES"), javaBuilder().taken(ModelDescriptor.CasingKind.ENUM_MEMBER, Set.of("VALUES"))
                .build().taken(ModelDescriptor.CasingKind.ENUM_MEMBER));
    }

    @Test
    void anEnumRawTypeIsTheScalarTextUnlessDeclared() {
        assertEquals("Boolean", java().enumRawText(TypeNode.ScalarKind.BOOL));
        assertEquals("bool", javaBuilder().enumRaw(TypeNode.ScalarKind.BOOL, "bool").build()
                .enumRawText(TypeNode.ScalarKind.BOOL));
        assertEquals(null, java().unformattedNumber());
    }

    @Test
    void aWholeDefaultNeedsNoHoleAndADateTimeMayWriteTheRfc3339Hole() {
        ModelDescriptor d = javaBuilder()
                .defaultPattern(ModelDescriptor.DefaultForm.EMPTY_MAP, "{}")
                .defaultPattern(ModelDescriptor.DefaultForm.NULL, "nil")
                .defaultPattern(ModelDescriptor.DefaultForm.DATE_TIME, "Time.iso8601('{1}')")
                .build();
        assertEquals("nil", d.defaultPattern(ModelDescriptor.DefaultForm.NULL));
        assertRejected(javaBuilder().defaultPattern(ModelDescriptor.DefaultForm.ARRAY, "[]"), "default ARRAY");
    }

    @Test
    void everyFieldStartIsAValidTypeStartUnlessDeclared() {
        assertEquals("", java().invalidTypeStart());
        assertEquals("_", javaBuilder().invalidTypeStart("_").build().invalidTypeStart());
    }
}
