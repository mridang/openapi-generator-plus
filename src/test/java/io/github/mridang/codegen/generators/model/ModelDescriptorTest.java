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
    void aDescriptorWithoutASetPatternSpellsAUniqueListAsAList() {
        assertEquals("List<{0}>", java().setPattern());
    }

    @Test
    void aDeclaredSetPatternIsKept() {
        assertEquals("Set<{0}>", javaBuilder().set("Set<{0}>").build().setPattern());
    }

    @Test
    void aSetPatternWithoutTheItemHoleIsRejected() {
        assertRejected(javaBuilder().set("Set"), "set pattern must contain {0}");
    }

    @Test
    void theKeywordsDefaultToTheCFamilySpelling() {
        assertEquals(List.of("null", "true", "false"),
                List.of(java().nullLiteral(), java().trueLiteral(), java().falseLiteral()));
    }

    @Test
    void anEmptyKeywordIsRejected() {
        assertRejected(javaBuilder().keywords("", "true", "false"), "nullLiteral");
    }

    @Test
    void aModelImportWithoutTheNameIsRejected() {
        assertRejected(javaBuilder().modelImport("import {package}"), "model import pattern");
    }

    @Test
    void importsForReplacesTheBasePlaceholder() {
        ModelDescriptor d = javaBuilder().importFor("Clock", "{base}.time.Clock").build();
        assertEquals("shop.time.Clock", d.importsFor("shop").get("Clock"));
    }

    @Test
    void typeMappingsKeepTheirDeclaredOrder() {
        ModelDescriptor d = javaBuilder().typeMapping("string", "String").typeMapping("integer", "Integer").build();
        assertEquals(List.of("string", "integer"), new java.util.ArrayList<>(d.typeMappings().keySet()));
    }

    @Test
    void theNameSetsAreKeptAsDeclared() {
        ModelDescriptor d = javaBuilder()
                .inheritedMembers(Set.of("hashCode"))
                .classScopeNames(Set.of("String"))
                .ownTypeNames(Set.of("ApiClient"))
                .primitives(Set.of("String"))
                .numericTypes(Set.of("Integer"))
                .build();
        assertEquals(List.of(Set.of("hashCode"), Set.of("String"), Set.of("ApiClient"), Set.of("String"),
                Set.of("Integer")), List.of(d.inheritedMembers(), d.classScopeNames(), d.ownTypeNames(),
                d.primitives(), d.numericTypes()));
    }

    @Test
    void anEnumClauseHoldsTheRawTypeOfItsKind() {
        ModelDescriptor d = javaBuilder().enumRawType(Literal.Kind.STRING, "str").enumClause("{0}, Enum", "Enum").build();
        assertEquals(List.of("str, Enum", "Enum"),
                List.of(d.enumClause(Literal.Kind.STRING), d.enumClause(Literal.Kind.BOOL)));
    }

    @Test
    void anEnumClauseWithoutTheRawTypeHoleIsRejected() {
        assertRejected(javaBuilder().enumClause("Enum", "Enum"), "enum clause pattern must contain {0}");
    }

    @Test
    void anUndeclaredDefaultFormIsAbsent() {
        assertEquals(null, java().defaultForm(ModelDescriptor.DefaultForm.LIST));
    }

    @Test
    void aDefaultFormWithoutItsHoleIsRejected() {
        assertRejected(javaBuilder().defaultForm(ModelDescriptor.DefaultForm.LIST, "[]"), "default LIST");
    }

    @Test
    void theEmptySetAndTheSeparatorAreTakenAsTheyAre() {
        ModelDescriptor d = javaBuilder().defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET, "set()")
                .defaultForm(ModelDescriptor.DefaultForm.SEPARATOR, ", ").build();
        assertEquals("set()", d.defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET));
    }

    @Test
    void aVariantCarriesNoTagUnlessDeclared() {
        assertEquals(List.of(false, true), List.of(java().discriminatorOnVariant(),
                javaBuilder().discriminatorOnVariant(true).build().discriminatorOnVariant()));
    }

    @Test
    void aModelFormatKeepsItsTextsItsRuleAndItsDeclaredOrder() {
        ModelDescriptor d = javaBuilder()
                .modelFormat("date-time", ModelDescriptor.ModelFormatRule.TOKEN, "OffsetDateTime", "Instant")
                .modelFormat("password", ModelDescriptor.ModelFormatRule.FORMAT, "String", "Secret")
                .build();
        assertEquals(List.of("date-time", "password"), new java.util.ArrayList<>(d.modelFormats()));
        assertEquals(List.of("OffsetDateTime", "Instant", "Secret"), List.of(d.modelFormatSource("date-time"),
                d.modelFormatType("date-time"), d.modelFormatType("password")));
        assertEquals(List.of(ModelDescriptor.ModelFormatRule.TOKEN, ModelDescriptor.ModelFormatRule.FORMAT),
                List.of(d.modelFormatRule("date-time"), d.modelFormatRule("password")));
    }
}
