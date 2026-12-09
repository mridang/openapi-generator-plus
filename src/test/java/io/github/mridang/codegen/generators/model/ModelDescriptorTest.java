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
        assertRejected(javaBuilder().defaultForm(ModelDescriptor.DefaultForm.MAP, "mapOf()"), "default form MAP");
    }

    @Test
    void noDefaultIsWrittenUnlessDeclared() {
        for (ModelDescriptor.DefaultForm form : ModelDescriptor.DefaultForm.values()) {
            assertEquals(null, java().defaultForm(form), form.name());
        }
        assertTrue(!java().inlineEnumDefaults() && !java().discriminatorOnVariant()
                && !java().enumDefaultIsMember());
    }

    @Test
    void enumMembersAreBareNumbersUnlessTypedLiteralsAreDeclared() {
        org.junit.jupiter.api.Assertions.assertFalse(java().typedEnumLiterals());
        assertTrue(javaBuilder().typedEnumLiterals(true).build().typedEnumLiterals());
    }

    @Test
    void aVariantDiscriminatorStaysRequiredUnlessDeclaredOptional() {
        ModelDescriptor d = javaBuilder().discriminatorOnVariant(true).build();
        assertTrue(d.discriminatorOnVariant());
        org.junit.jupiter.api.Assertions.assertFalse(d.discriminatorDefaultOptional());
        assertTrue(javaBuilder().discriminator(true, true).build().discriminatorDefaultOptional());
    }

    @Test
    void modelFieldsAreJoinedByTheDeclaredSeparator() {
        assertEquals("", java().modelFieldSeparator());
        assertEquals(", ", javaBuilder().modelFieldSeparator(", ").build().modelFieldSeparator());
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
        assertEquals(ModelDescriptor.UppercaseNames.APPLY_CASING, java().uppercaseNames());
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
    void fillReplacesEachPlaceholderOnceAndKeepsOtherBraces() {
        assertEquals("new M { A = \"{1}\" }",
                ModelDescriptor.fill("new {0} { {1} }", "M", "A = \"{1}\""));
    }

    @Test
    void aPlaceholderWithoutAPartIsKept() {
        assertEquals("x {1}", ModelDescriptor.fill("{0} {1}", "x"));
    }

    @Test
    void aDefaultLiteralIsNullWhenTheLanguageDeclaresNoPattern() {
        assertEquals(null, java().defaultLiteral(ModelDescriptor.DefaultForm.DATE, "2024-01-02"));
    }

    @Test
    void aDefaultPatternWithoutAHoleIsRejected() {
        assertRejected(javaBuilder().defaultForm(ModelDescriptor.DefaultForm.LIST, "[]"), "default form LIST");
    }

    @Test
    void theNameRulesDefaultToEscapingAndSharingTheTypeName() {
        assertTrue(java().escapes(ModelDescriptor.CasingKind.FIELD));
        assertTrue(java().memberMayShareTypeName());
        assertEquals("EMPTY", java().emptyEnumMember());
    }

    @Test
    void aLanguageReadsDefaultsThroughAliasesOnlyUnlessItFollowsReferences() {
        assertTrue(!java().followsReferencedDefaults());
        assertTrue(javaBuilder().followsReferencedDefaults(true).build().followsReferencedDefaults());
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

    @Test
    void aDescriptorWithoutASetPatternDeclaresNoSetPattern() {
        assertEquals(null, java().setPattern());
        assertEquals("List<{0}>", java().listPattern());
    }

    @Test
    void aDeclaredSetPatternIsKept() {
        assertEquals("Set<{0}>", javaBuilder().set("Set<{0}>").build().setPattern());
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
    void extraTypesKeepTheirDeclaredOrder() {
        ModelDescriptor d = javaBuilder().extraType("string", "String").extraType("integer", "Integer").build();
        assertEquals(List.of("string", "integer"), new java.util.ArrayList<>(d.extraTypes().keySet()));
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
    void aDefaultFormWithoutItsHoleIsRejected() {
        assertRejected(javaBuilder().defaultForm(ModelDescriptor.DefaultForm.LIST, "[]"), "default form LIST");
    }

    @Test
    void theEmptySetAndTheSeparatorAreTakenAsTheyAre() {
        ModelDescriptor d = javaBuilder().defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET, "set()")
                .defaultSeparator("; ").build();
        assertEquals("set()", d.defaultForm(ModelDescriptor.DefaultForm.EMPTY_SET));
        assertEquals("; ", d.defaultSeparator());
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
