package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.goBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    void aDescriptorDeclaresNoNamingExceptionUnlessAsked() {
        assertTrue(java().escapes(ModelDescriptor.CasingKind.FIELD, "type"));
        assertTrue(java().reservedEnumMembers().isEmpty());
        assertEquals(ModelDescriptor.AllCapsRule.APPLY_CASING, java().numericEnumMembers());
        assertTrue(java().qualifiedBuiltins().isEmpty());
        assertTrue(java().suffixedTypeNames().isEmpty());
        assertTrue(java().fieldMayShareTypeName());
    }

    @Test
    void theNamingExceptionsAreKeptAsDeclared() {
        ModelDescriptor d = javaBuilder()
                .unescapedWord(ModelDescriptor.CasingKind.FIELD, "type")
                .reservedEnumMembers(Set.of("description"))
                .numericEnumMembers(ModelDescriptor.AllCapsRule.LOWERCASE_FIRST)
                .qualifiedBuiltin("Task", "_Concurrency.Task")
                .suffixedTypeNames(Set.of("Duration"))
                .fieldMayShareTypeName(false)
                .build();
        assertFalse(d.escapes(ModelDescriptor.CasingKind.FIELD, "type"));
        assertTrue(d.escapes(ModelDescriptor.CasingKind.ENUM_MEMBER, "type"));
        assertEquals(Set.of("description"), d.reservedEnumMembers());
        assertEquals(ModelDescriptor.AllCapsRule.LOWERCASE_FIRST, d.numericEnumMembers());
        assertEquals("_Concurrency.Task", d.qualifiedBuiltins().get("Task"));
        assertEquals(Set.of("Duration"), d.suffixedTypeNames());
        assertFalse(d.fieldMayShareTypeName());
    }

    @Test
    void aFormatChangesAScalarOnlyForItsTypeKey() {
        ModelDescriptor d = javaBuilder().formatScalar("number", "decimal", TypeNode.ScalarKind.DECIMAL).build();
        assertEquals(TypeNode.ScalarKind.DECIMAL, d.formatScalar("number", "decimal"));
        assertEquals(null, d.formatScalar("string", "decimal"));
        assertEquals(null, d.formatScalar("number", null));
        assertEquals(null, java().formatScalar("number", "decimal"));
    }

    @Test
    void anEnumRawTypeIsTheScalarTextUnlessDeclared() {
        ModelDescriptor d = javaBuilder().enumRawText(TypeNode.ScalarKind.BOOL, "").build();
        assertEquals("", d.enumRawText(TypeNode.ScalarKind.BOOL));
        assertEquals(d.scalarText(TypeNode.ScalarKind.STRING), d.enumRawText(TypeNode.ScalarKind.STRING));
    }

    @Test
    void aUniqueItemsFieldPatternNeedsItsItemHole() {
        assertEquals(null, java().uniqueItemsField());
        assertEquals("Set<{0}>", javaBuilder().uniqueItemsField("Set<{0}>").build().uniqueItemsField());
        assertThrows(IllegalStateException.class, () -> javaBuilder().uniqueItemsField("Set").build());
    }

    @Test
    void unionAndBoxingRulesAreOffUnlessDeclared() {
        assertFalse(java().boxesUnionVariants());
        assertFalse(java().parentAsUnion());
        assertEquals("", java().variantListSuffix());
        assertEquals("", java().variantMapSuffix());
        ModelDescriptor d = javaBuilder().boxesUnionVariants(true).parentAsUnion(true)
                .variantContainerSuffixes("List", "Map").build();
        assertTrue(d.boxesUnionVariants());
        assertTrue(d.parentAsUnion());
        assertEquals("List", d.variantListSuffix());
        assertEquals("Map", d.variantMapSuffix());
    }

    @Test
    void theDefaultRulesAreOffUnlessDeclared() {
        assertFalse(java().literalDefaults());
        assertFalse(java().rawEnumDefaults());
        assertFalse(java().requiredArgumentsFirst());
        assertFalse(java().inlineEnumsInModel());
        assertTrue(java().unionDefaultBranches().isEmpty());
    }

    @Test
    void aDatePatternMayNameItsPartsAndAConstantFormNeedsNoHole() {
        ModelDescriptor d = javaBuilder()
                .defaultPattern(ModelDescriptor.DefaultForm.DATE, "D(y: {year}, m: {month}, d: {day})")
                .defaultPattern(ModelDescriptor.DefaultForm.DATE_TIME, "T({epochSeconds})")
                .defaultPattern(ModelDescriptor.DefaultForm.NULL, "nil")
                .defaultPattern(ModelDescriptor.DefaultForm.EMPTY_MAP, "[:]")
                .build();
        assertEquals("nil", d.defaultPattern(ModelDescriptor.DefaultForm.NULL));
        assertThrows(IllegalStateException.class,
                () -> javaBuilder().defaultPattern(ModelDescriptor.DefaultForm.DATE, "D({year})").build());
        assertThrows(IllegalStateException.class,
                () -> javaBuilder().defaultPattern(ModelDescriptor.DefaultForm.ARRAY, "[]").build());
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
}
