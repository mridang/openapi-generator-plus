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
    void anUndeclaredTimeOrDurationPrintsTheStringText() {
        assertEquals("String", java().scalarText(TypeNode.ScalarKind.TIME));
        assertEquals("String", java().scalarText(TypeNode.ScalarKind.DURATION));
        assertTrue(!java().declaresScalar(TypeNode.ScalarKind.TIME));
    }

    @Test
    void anIdentityKindNeedsEveryEqualityPattern() {
        ModelDescriptor.Builder b = javaBuilder()
                .contentEquality(TypeNode.ScalarKind.BYTES, ModelDescriptor.ContentEquality.IDENTITY);
        IllegalStateException e = assertThrows(IllegalStateException.class, b::build);
        assertTrue(e.getMessage().contains("equality pattern"), e.getMessage());
    }

    @Test
    void aTypeAnnotationWithoutTheNameHoleIsRejected() {
        assertRejected(javaBuilder().typeAnnotation("Object", ModelDescriptor.TypeAnnotationPlace.ELEMENT, "@Ctx"),
                "type annotation Object");
    }

    @Test
    void aPrintedTypeTakesItsAnnotationsOnceAtTheirPlaces() {
        ModelDescriptor d = javaBuilder()
                .typeAnnotation("LocalDate", ModelDescriptor.TypeAnnotationPlace.ELEMENT, "@Ctx {0}")
                .typeAnnotation("Object", ModelDescriptor.TypeAnnotationPlace.EVERYWHERE, "@Ctx {0}")
                .build();
        assertEquals("LocalDate", d.annotateTypeText("LocalDate"));
        assertEquals("Map<String, List<@Ctx LocalDate>>", d.annotateTypeText("Map<String, List<LocalDate>>"));
        assertEquals("List<LocalDateRange>", d.annotateTypeText("List<LocalDateRange>"));
        assertEquals("@Ctx Object", d.annotateTypeText("Object"));
        assertEquals("Map<String, @Ctx Object>", d.annotateTypeText("Map<String, Object>"));
        assertEquals("List<MyObject>", d.annotateTypeText("List<MyObject>"));
        assertEquals("@Ctx Object", d.annotateTypeText(d.annotateTypeText("Object")));
        assertEquals("List<@Ctx LocalDate>", d.annotateTypeText(d.annotateTypeText("List<LocalDate>")));
    }

    @Test
    void aVariantNamedByItsTypeTextTakesOneCapitalisedWordPerRun() {
        ModelDescriptor kotlin = javaBuilder()
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "Of", true).build();
        assertEquals("String", kotlin.variantBaseName("String"));
        assertEquals("ListOfString", kotlin.variantBaseName("List<String>"));
        assertEquals("MapOfStringAny", kotlin.variantBaseName("Map<String, Any>"));
        assertEquals("ListOfListOfLong", kotlin.variantBaseName("List<List<Long>>"));
        assertEquals("UUID", kotlin.variantBaseName("java.util.UUID"));
        assertEquals("", kotlin.variantBaseName("[]"));
        ModelDescriptor plain = javaBuilder()
                .variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "", false).build();
        assertEquals("ListString", plain.variantBaseName("List<String>"));
        assertEquals("JavaUtilUUID", plain.variantBaseName("java.util.UUID"));
        assertEquals(ModelDescriptor.VariantNaming.WIRE_NAME, javaBuilder().build().variantNaming());
    }

    @Test
    void aBareNamedTypeThatIsNotTheAnyTypeCanBeTestedByItsType() {
        ModelDescriptor d = javaBuilder().variantNaming(ModelDescriptor.VariantNaming.TYPE_TEXT, "Of", true)
                .scalar(TypeNode.ScalarKind.ANY, "Any").build();
        assertTrue(d.isPlainVariantType("Reservation"));
        assertTrue(d.isPlainVariantType("ByteArray"));
        assertTrue(d.isPlainVariantType("java.util.UUID"));
        assertFalse(d.isPlainVariantType("List<String>"));
        assertFalse(d.isPlainVariantType("Map<String, Any>"));
        assertFalse(d.isPlainVariantType("Any"));
    }

    @Test
    void aUnionVariantDefaultPatternWithoutTheValueHoleIsRejected() {
        assertRejected(javaBuilder().defaultPattern(ModelDescriptor.DefaultForm.UNION_VARIANT, "{type}.of{variant}()"),
                "default UNION_VARIANT");
    }
}
