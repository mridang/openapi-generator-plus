package io.github.mridang.codegen.generators.model;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.goBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.node.NodeModelDescriptor;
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
            String.class, boolean.class, int.class, Map.class, Set.class, List.class, ShapeCodec.class,
            ModelDescriptor.FieldCell.class));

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
        assertTrue(!java().discriminatorOnVariant()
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
    void enumMemberClashesWithoutASuffixAreRejected() {
        assertRejected(javaBuilder().enumMemberClashes(Set.of("index"), ""), "enumMemberClashSuffix");
    }

    @Test
    void aDefaultFormFillsItsPlaceholdersAndKeepsOtherBraces() {
        ModelDescriptor d = javaBuilder().defaultForm(ModelDescriptor.DefaultForm.SET, "<{1}>{{0}}").build();
        assertEquals("<int>{1, 2}", d.defaultLiteral(ModelDescriptor.DefaultForm.SET, "1, 2", "int"));
    }

    @Test
    void aDefaultFormFillsAnArgumentThatHoldsAPlaceholderVerbatim() {
        ModelDescriptor d = javaBuilder().defaultForm(ModelDescriptor.DefaultForm.MAP_ENTRY, "{0}: {1}").build();
        assertEquals("'{1}': 'x'", d.defaultLiteral(ModelDescriptor.DefaultForm.MAP_ENTRY, "'{1}'", "'x'"));
    }

    @Test
    void theDartVocabularyDefaultsToNoRule() {
        assertFalse(java().inlineEnumsNamedByOwner());
        assertTrue(java().primitiveUnionMembers());
        assertTrue(java().unreservedFields().isEmpty());
        assertFalse(java().alwaysQualifyBuiltins());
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
    void onlyJavaEndsAModelSummaryWithAPeriodAndOnlyNodeFlattensComposition() {
        assertTrue(JavaModelDescriptor.DESCRIPTOR.summaryEndsWithPeriod());
        assertFalse(JavaModelDescriptor.DESCRIPTOR.flattensComposition());
        assertTrue(NodeModelDescriptor.DESCRIPTOR.flattensComposition());
        assertFalse(go().summaryEndsWithPeriod());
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
        assertTrue(java().imports(ModelDescriptor.ImportRole.DATE_DEFAULT).isEmpty());
    }

    @Test
    void aRoleKeepsItsImportsInOrder() {
        ModelDescriptor d = javaBuilder().imports(ModelDescriptor.ImportRole.DATE_DEFAULT, List.of("B", "A")).build();
        assertEquals(List.of("B", "A"), d.imports(ModelDescriptor.ImportRole.DATE_DEFAULT));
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
    void aKindWithNoContentEqualityOrAnnotationTakesTheOneOfItsFallback() {
        ModelDescriptor d = javaBuilder().contentEquality(TypeNode.ScalarKind.BYTES, ModelDescriptor.ContentEquality.IDENTITY)
                .equalityPattern(ModelDescriptor.EqualityRole.CONTENT_EQUALS, "eq({a},{b})")
                .equalityPattern(ModelDescriptor.EqualityRole.LIST_EQUALS, "l({a},{b},{0})")
                .equalityPattern(ModelDescriptor.EqualityRole.LIST_LEFT, "{a}[{d}]")
                .equalityPattern(ModelDescriptor.EqualityRole.LIST_RIGHT, "{b}[{d}]")
                .equalityPattern(ModelDescriptor.EqualityRole.MAP_EQUALS, "m({a},{b},{0})")
                .equalityPattern(ModelDescriptor.EqualityRole.MAP_LEFT, "{a}[{d}]")
                .equalityPattern(ModelDescriptor.EqualityRole.MAP_RIGHT, "{b}[{d}]")
                .equalityPattern(ModelDescriptor.EqualityRole.PLAIN_EQUALS, "p({a},{b})")
                .equalityPattern(ModelDescriptor.EqualityRole.CONTENT_HASH, "h({a})")
                .equalityPattern(ModelDescriptor.EqualityRole.PLAIN_HASH, "h({a})")
                .equalityPattern(ModelDescriptor.EqualityRole.LIST_HASH, "h({0})")
                .equalityPattern(ModelDescriptor.EqualityRole.LIST_HASH_ITEM, "i")
                .equalityPattern(ModelDescriptor.EqualityRole.MAP_HASH, "h({0})")
                .equalityPattern(ModelDescriptor.EqualityRole.MAP_HASH_ITEM, "i")
                .equalityPattern(ModelDescriptor.EqualityRole.OTHER_FIELD, "o.{a}")
                .equalityPattern(ModelDescriptor.EqualityRole.IMPLICIT_VALUE, "it")
                .fieldAnnotation(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING, "@S")
                .elementAnnotation(TypeNode.ScalarKind.DATE, "@C")
                .fieldTypeAnnotation(TypeNode.ScalarKind.ANY, "@F").build();
        assertEquals(ModelDescriptor.ContentEquality.IDENTITY, d.contentEquality(TypeNode.ScalarKind.BINARY));
        assertEquals("@S", d.fieldAnnotation(TypeNode.ScalarKind.IPV4, TypeNode.Wire.JSON_STRING));
        assertEquals("@C", d.elementAnnotation(TypeNode.ScalarKind.DATE));
        assertEquals("@F", d.fieldTypeAnnotation(TypeNode.ScalarKind.ANY));
        org.junit.jupiter.api.Assertions.assertNull(d.fieldTypeAnnotation(TypeNode.ScalarKind.DATE));
        org.junit.jupiter.api.Assertions.assertNull(d.elementAnnotation(TypeNode.ScalarKind.STRING));
        org.junit.jupiter.api.Assertions.assertNull(java().contentEquality(TypeNode.ScalarKind.TIME));
    }

    @Test
    void theInlineEnumNameIsDeclaredData() {
        org.junit.jupiter.api.Assertions.assertNull(java().inlineEnumName());
        ModelDescriptor d = javaBuilder().inlineEnumName("{0}Enum").build();
        assertEquals("{0}Enum", d.inlineEnumName());
        assertRejected(javaBuilder().inlineEnumName("Enum"), "inline enum name pattern must contain {0}");
    }

    void aSingleQuotedStringPatternEscapesTheSingleQuoteAndLeavesTheDoubleQuote() {
        ModelDescriptor d = javaBuilder().stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS).literal(Literal.Kind.STRING, "'{0}'").build();
        assertEquals("it\\'s \"q\" \\\\ \\n", d.escapeString("it's \"q\" \\ \n"));
    }

    @Test
    void anUndeclaredDefaultFormIsAbsent() {
        org.junit.jupiter.api.Assertions.assertNull(java().defaultForm(ModelDescriptor.DefaultForm.MODEL));
    }

    @Test
    void enumRawTypesAndDefaultFlagsAreDeclaredData() {
        ModelDescriptor d = javaBuilder().enumRawType(Literal.Kind.INT64, "long")
                .enumDefaultIsMember(true).build();
        assertEquals("long", d.enumRawType(Literal.Kind.INT64));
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
    void anUnformattedIntegerTakesTheSixtyFourBitPatternWhenTheLanguageDeclaresNone() {
        assertEquals("{0}L", javaBuilder().literal(Literal.Kind.INT64, "{0}L").build()
                .literal(Literal.Kind.UNFORMATTED_INTEGER));
    }

    @Test
    void anUnformattedIntegerKeepsItsOwnPatternWhenTheLanguageDeclaresOne() {
        assertEquals("{0}", javaBuilder().literal(Literal.Kind.INT64, "{0}L")
                .literal(Literal.Kind.UNFORMATTED_INTEGER, "{0}").build()
                .literal(Literal.Kind.UNFORMATTED_INTEGER));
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
    void anEcmascriptStringEscapeEscapesTheOpeningQuoteAndLineTerminators() {
        ModelDescriptor d = javaBuilder().literal(Literal.Kind.STRING, "'{0}'")
                .stringEscape(ModelDescriptor.StringEscape.ECMASCRIPT).build();
        assertEquals('\'', d.quoteChar());
        assertEquals("it\\'s \"q\" \\\\ \\n\\r\\t\\u2028", d.escapeString("it's \"q\" \\ \n\r\t" + (char) 0x2028));
    }

    @Test
    void aDoubleQuotedEscapeLeavesASingleQuoteAlone() {
        assertEquals("it's", java().escapeString("it's"));
        assertEquals('"', java().quoteChar());
    }

    @Test
    void aFormatTypeAndAFreeFormObjectAreDeclaredData() {
        ModelDescriptor d = javaBuilder().format("email", "Email").freeFormObject("object")
                .typesInlineEnumArrays(true).build();
        assertEquals("Email", d.formats().get("email"));
        assertEquals("object", d.freeFormObject());
        assertTrue(d.typesInlineEnumArrays());
        assertEquals("Map<String, Object>", java().freeFormObject());
        assertTrue(!java().typesInlineEnumArrays());
    }

    @Test
    void aFormatWithoutTextIsRejected() {
        assertRejected(javaBuilder().format("email", ""), "format email");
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
                .ownTypeNames(Set.of("ApiClient"))
                .primitives(Set.of("String"))
                .numericTypes(Set.of("Integer"))
                .build();
        assertEquals(List.of(Set.of("hashCode"), Set.of("ApiClient"), Set.of("String"),
                Set.of("Integer")), List.of(d.inheritedMembers(), d.ownTypeNames(),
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

    @Test
    void aReservedWordIsMatchedIgnoringCaseOnlyWhereTheLanguageSaysSo() {
        java.util.Set<String> words = java.util.Set.of("goto");
        assertEquals(List.of(false, true), List.of(java().isReserved(words, "goTo"),
                javaBuilder().reservedIgnoresCase(true).build().isReserved(words, "goTo")));
    }

    @Test
    void nestedEnumsAreBareInTheirOwnerOnlyWhereDeclared() {
        ModelDescriptor d = javaBuilder().nestsInlineEnums(true).nestedEnumsBareInOwner(true)
                .comparedByIdentity(java.util.Set.of("int")).build();
        assertEquals(List.of(true, true, false),
                List.of(d.nestsInlineEnums(), d.nestedEnumsBareInOwner(),
                        d.comparedByIdentity().contains("long")));
    }

    @Test
    void unionsOfValuesAreClassesUnlessTheLanguageAliasesThem() {
        org.junit.jupiter.api.Assertions.assertFalse(java().aliasesUnionsOfValues());
        assertTrue(io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .aliasesUnionsOfValues(true).build().aliasesUnionsOfValues());
    }

    @Test
    void aBackedEnumTypeIsAnyTypeUnlessTheLanguageNamesThem() {
        assertTrue(java().backedEnumType("float"));
        ModelDescriptor php = javaBuilder().backedEnumTypes(java.util.Set.of("string", "int")).build();
        assertTrue(php.backedEnumType("int"));
        assertFalse(php.backedEnumType("bool"));
    }

    @Test
    void aVariantTestIsAbsentUnlessTheLanguageDeclaresIt() {
        assertNull(java().variantTest(TypeNode.ScalarKind.STRING));
        ModelDescriptor d = javaBuilder().variantTest(TypeNode.ScalarKind.STRING, "String", "is_string($value)")
                .variantModelTest("$value instanceof {0}").build();
        assertEquals("String", d.variantTest(TypeNode.ScalarKind.STRING)[0]);
        assertEquals("$value instanceof {0}", d.variantModelTest());
    }

    @Test
    void theCopyArgumentFormsAndTheDocNullSuffixAreDeclared() {
        ModelDescriptor d = javaBuilder().copyArgumentForms("{0}: $this->{0}", "{0}: ${0}").docNullSuffix("|null").build();
        assertEquals("{0}: $this->{0}", d.copyKept());
        assertEquals("{0}: ${0}", d.copyReplaced());
        assertEquals("|null", d.docNullSuffix());
        assertEquals("", java().docNullSuffix());
    }

    @Test
    void aControlCharacterTakesTheFormTheLanguageDeclaresAndADollarIsEscapedOnRequest() {
        ModelDescriptor d = javaBuilder().stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS)
                .literal(Literal.Kind.STRING, "'{0}'").controlStringPattern("\"{0}\"")
                .controlCharacterForm("\\x%02X").controlEscapesDollar(true).build();
        assertEquals("\"a\\x01b\\$c\"", d.stringLiteral("a\u0001b$c"));
    }

    @Test
    void aBuilderDeclaresNoFreeFormObjectsInContainersUnlessAsked() {
        assertFalse(java().freeFormObjectInContainers());
    }

    @Test
    void aLiteralEscapesTheDollarSignOnlyWhenTheLanguageAsksForIt() {
        assertEquals("a$b", javaBuilder().build().escapeString("a$b"));
        assertEquals("a\\$b", javaBuilder().stringEscapesDollar(true).build().escapeString("a$b"));
    }

    @Test
    void aLiteralEscapesAnInvisibleFormatCharacterOnlyWhenTheLanguageAsksForIt() {
        assertEquals("a\uFEFFb", javaBuilder().build().escapeString("a\uFEFFb"));
        assertEquals("a\\uFEFFb", javaBuilder().stringEscapesInvisible(true).build().escapeString("a\uFEFFb"));
    }

    @Test
    void aStringReplacementAppliesAfterTheOtherEscapes() {
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .stringReplacement("#{", "\\#{")
                .build();
        assertEquals("a \\\"\\#{x}", d.escapeString("a \"#{x}"));
    }

    @Test
    void aRuntimeScalarNamesADecimalOnlyWhenItIsCarriedAsAString() {
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .runtimeScalar(TypeNode.ScalarKind.DECIMAL, "DecimalString")
                .build();
        assertEquals("DecimalString",
                d.runtimeScalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_STRING));
        assertEquals(null, d.runtimeScalar(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER));
        assertEquals(null, d.runtimeScalar(TypeNode.ScalarKind.UUID, TypeNode.Wire.JSON_STRING));
    }

    @Test
    void ownNestedTypesAreQualifiedOnlyWhenDeclared() {
        assertFalse(javaBuilder().build().qualifiesOwnNestedTypes());
        assertTrue(javaBuilder().qualifiesOwnNestedTypes(true).build().qualifiesOwnNestedTypes());
    }

    @Test
    void constantDefaultsDeclareThePrefixAndTheCallsThatAreNotConstant() {
        ModelDescriptor d = javaBuilder().constantDefaults("const ", Set.of("parse(")).build();
        assertEquals("const ", d.constantPrefix());
        assertEquals(Set.of("parse("), d.runtimeCalls());
        assertEquals("", java().constantPrefix());
        assertTrue(java().runtimeCalls().isEmpty());
    }

    @Test
    void anUnreservedFieldIsMatchedWhateverItsCase() {
        ModelDescriptor d = javaBuilder().unreservedFields(Set.of("type")).build();
        assertTrue(d.isUnreservedField("Type"));
        assertFalse(d.isUnreservedField("class"));
    }

    @Test
    void aGoUnionVariantIsNamedFromItsType() {
        ModelDescriptor go = io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR;
        assertEquals("DryFood", go.variantBaseName("DryFood"));
        assertEquals("String", go.variantBaseName("string"));
        assertEquals("ByteSlice", go.variantBaseName("[]byte"));
        assertEquals("ByteSliceSlice", go.variantBaseName("[][]byte"));
        assertEquals("Int32Map", go.variantBaseName("map[string]int32"));
        assertEquals("UUID", go.variantBaseName("uuid.UUID"));
        assertEquals("Pet", go.variantBaseName("*Pet"));
    }

    @Test
    void aSuffixedContainerVariantIsNamedAfterItsElementAndItsKind() {
        ModelDescriptor swift = io.github.mridang.codegen.generators.swift.SwiftModelDescriptor.DESCRIPTOR;
        assertEquals("StringList", swift.variantBaseName("[String]"));
        assertEquals("StringIntMap", swift.variantBaseName("[String: Int]"));
        assertEquals("Pet", swift.variantBaseName("Pet"));
    }

    @Test
    void aTupleHasAGenericTypeOnlyInTheArityTheLanguageCovers() {
        ModelDescriptor go = io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR;
        assertTrue(go.hasGenericTuple(2));
        assertTrue(go.hasGenericTuple(8));
        assertFalse(go.hasGenericTuple(1));
        assertFalse(go.hasGenericTuple(9));
        assertFalse(java().hasGenericTuple(2));
    }

    /**
     * Names of the openapi-generator model and property members that carry a model decision: a kind
     * flag, a type text, a presence, a default or a raw schema list.
     */
    private static final Set<String> LEGACY_DECISION_FIELDS = Set.of(
            "allOf", "allowableValues", "anyOf", "additionalProperties", "baseType", "complexType",
            "dataType", "datatype", "datatypeWithEnum", "defaultValue", "deprecated", "discriminator", "enumVars",
            "hasChildren", "hasRequired", "hasVars", "interfaces", "isAdditionalPropertiesTrue", "isAlias",
            "isAnyType", "isArray", "isBinary", "isBoolean", "isByteArray", "isContainer", "isDate",
            "isDateTime", "isDecimal", "isDeprecated", "isEnum", "isEnumRef", "isFreeFormObject",
            "isInteger", "isLong", "isMap", "isModel", "isNullable", "isNumber", "isPrimitiveType",
            "isReadOnly", "isString", "isUnevaluatedPropertiesFalse", "isUuid", "isWriteOnly", "items",
            "oneOf", "optionalVars", "parent", "parentModel", "required", "requiredVars");

    /** Sections that put a raw openapi-generator object on the context stack. */
    private static final Set<String> RAW_CONTEXTS = Set.of("models", "model", "vars", "allVars", "requiredVars");

    private static final Pattern TAG = Pattern.compile("\\{\\{\\{?\\s*([#^/&>]?)\\s*([^{}]*?)\\s*\\}?\\}\\}");

    private static final Pattern COMMENT = Pattern.compile("(?s)\\{\\{!.*?\\}\\}");

    @Test
    void noModelTemplateReadsALegacyDecisionField() throws IOException {
        List<String> found = new ArrayList<>();
        for (String language : List.of("java", "kotlin", "csharp", "php", "python", "ruby",
                "node", "dart", "go", "rust", "swift", "elixir")) {
            Path root = Path.of("src/main/resources/templates", language);
            List<String> reads = new ArrayList<>();
            List<Path> templates;
            try (Stream<Path> files = Files.list(root.resolve("models"))) {
                templates = files.collect(Collectors.toList());
            }
            StringBuilder text = new StringBuilder();
            for (Path file : templates) {
                text.append(Files.readString(file));
            }
            for (Path file : templates) {
                String name = String.valueOf(file.getFileName()).replace(".mustache", "");
                /* A partial is read where it is included, in that context. */
                if (!Pattern.compile("\\{\\{>\\s*(models/)?" + name + "\\s*}}").matcher(text).find()) {
                    legacyReads(root, file, false, new ArrayDeque<>(), reads);
                }
            }
            reads.forEach(read -> found.add(language + "/" + read));
        }
        assertEquals(List.of(), found.stream().distinct().sorted().collect(Collectors.toList()));
    }

    @Test
    void aLegacyFlagIsFoundOutsideAndInsideTheDecidedViewButNotAsOneOfItsComponents(@TempDir Path dir)
            throws IOException {
        Path template = dir.resolve("model.mustache");
        Files.writeString(template, "{{! {{isEnum}} }}{{#isEnum}}{{/isEnum}}"
                + "{{#vendorExtensions.decided}}{{required}}{{dataType}}"
                + "{{#vars}}{{required}}{{/vars}}{{/vendorExtensions.decided}}"
                + "{{#vars}}{{^vendorExtensions.decided.inherited}}{{deprecated}}{{/vendorExtensions.decided.inherited}}{{/vars}}"
                + "{{vendorExtensions.decided.required}}{{> part}}");
        Files.writeString(dir.resolve("part.mustache"), "{{#vendorExtensions.x.isMap}}{{/vendorExtensions.x.isMap}}");
        List<String> found = new ArrayList<>();
        legacyReads(dir, template, false, new ArrayDeque<>(), found);
        assertEquals(
                List.of("model.mustache: isEnum", "model.mustache: dataType", "model.mustache: required",
                        "model.mustache: deprecated", "part.mustache: vendorExtensions.x.isMap"),
                found);
    }

    private static void legacyReads(
            Path root, Path file, boolean decidedContext, Deque<Path> including, List<String> found)
            throws IOException {
        if (including.contains(file)) {
            return;
        }
        including.push(file);
        Set<String> components = decidedComponents(false);
        Set<String> objects = decidedComponents(true);
        Deque<Boolean> context = new ArrayDeque<>();
        context.push(decidedContext);
        Matcher tag = TAG.matcher(COMMENT.matcher(Files.readString(file)).replaceAll(""));
        while (tag.find()) {
            String kind = tag.group(1);
            String name = tag.group(2);
            boolean inside = context.getFirst();
            if (kind.equals("/")) {
                context.pop();
                continue;
            }
            if (kind.equals(">")) {
                Path partial = root.resolve(name + ".mustache");
                if (!Files.exists(partial)) {
                    partial = root.resolve("models").resolve(name + ".mustache");
                }
                if (Files.exists(partial)) {
                    legacyReads(root, partial, inside, including, found);
                }
                continue;
            }
            boolean decidedPath = name.startsWith("vendorExtensions.decided") || name.matches("(.*\\.)?(when|unless|opt)\\.\\w+");
            String last = name.substring(name.lastIndexOf('.') + 1);
            if (!decidedPath && LEGACY_DECISION_FIELDS.contains(last)
                    && !(inside && components.contains(last))) {
                found.add(file.getFileName() + ": " + name);
            }
            if (kind.equals("#") || kind.equals("^")) {
                /* Only a section over an object or a list changes what a bare name resolves against; a
                 * flag, a text and an inverted section leave the context as it is. */
                boolean state = inside;
                if (kind.equals("#") && RAW_CONTEXTS.contains(name)) {
                    state = false;
                } else if (kind.equals("#") && (name.equals("vendorExtensions.decided")
                        || (objects.contains(last) && (decidedPath || inside)))) {
                    state = true;
                }
                context.push(state);
            }
        }
        including.pop();
    }

    /**
     * The names a template can read off the decided view; with {@code objectsOnly}, only those whose
     * value is an object or a list, over which a section moves the context.
     */
    private static Set<String> decidedComponents(boolean objectsOnly) {
        Set<String> names = new HashSet<>();
        Deque<Class<?>> types = new ArrayDeque<>(List.of(DecidedModel.class, DecidedTuple.class, Shape.class));
        while (!types.isEmpty()) {
            Class<?> type = types.pop();
            types.addAll(List.of(type.getDeclaredClasses()));
            for (java.lang.reflect.Method method : type.getMethods()) {
                boolean leaf = method.getReturnType().isPrimitive()
                        || method.getReturnType() == String.class
                        || method.getReturnType() == Integer.class;
                if (method.getParameterCount() == 0 && method.getDeclaringClass() != Object.class
                        && !(objectsOnly && leaf)) {
                    names.add(method.getName());
                }
            }
        }
        return names;
    }

    @Test
    void anApiFolderDefaultsToTheApiPackageUnderTheSourceFolder() {
        assertEquals("{sourceFolder}/{apiPackagePath}", java().apiDir());
    }

    @Test
    void anApiFolderCanBeDeclared() {
        assertEquals("src/api", javaBuilder()
                .apiLayout("src/api").build().apiDir());
    }

    private static ModelDescriptor singleAndDouble() {
        return javaBuilder().literal(Literal.Kind.STRING, "'{0}'").controlStringPattern("\"{0}\"")
                .controlEscapesDollar(true).build();
    }

    @Test
    void aStringBodyOfTheLanguagesOwnQuoteEscapesThatQuote() {
        assertEquals("o\\'clock", singleAndDouble().stringBody("o'clock"));
        assertEquals("say \"hi\"", singleAndDouble().stringBody("say \"hi\""));
    }

    @Test
    void aStringBodyOfTheInterpolatingQuoteEscapesTheSigilAndThatQuote() {
        assertEquals("\\$parent", singleAndDouble().stringBody("$parent", '"'));
        assertEquals("say \\\"hi\\\"", singleAndDouble().stringBody("say \"hi\"", '"'));
        assertEquals("a\\nb", singleAndDouble().stringBody("a\nb", '"'));
    }

    @Test
    void aStringBodyOfAnyOtherQuoteIsEscapedByTheLanguagesPlainRule() {
        assertEquals("o\\'clock", java().stringBody("o'clock", '\''));
        assertEquals("say \"hi\"", java().stringBody("say \"hi\"", '\''));
    }

    @Test
    void aFieldWithADefaultTakesTheDefaultedCellOnlyWhenItsPresenceDeclaresOne() {
        final ModelDescriptor described = javaBuilder()
                .defaultedFieldCell(Presence.OPTIONAL_NULLABLE, new ModelDescriptor.FieldCell("Nullable[{0}]", "",
                        ModelDescriptor.IfIndirect.SKIP))
                .build();
        assertEquals("Nullable[{0}]", described.fieldCell(Presence.OPTIONAL_NULLABLE, true).type());
        assertEquals(described.fieldCell(Presence.OPTIONAL_NULLABLE).type(),
                described.fieldCell(Presence.OPTIONAL_NULLABLE, false).type());
        assertEquals(described.fieldCell(Presence.OPTIONAL).type(),
                described.fieldCell(Presence.OPTIONAL, true).type());
    }

    @Test
    void aLanguageWithoutADefaultedCellPrintsItsPresenceCellForEveryField() {
        assertEquals(java().fieldCell(Presence.OPTIONAL_NULLABLE).type(),
                java().fieldCell(Presence.OPTIONAL_NULLABLE, true).type());
    }

    @Test
    void aDefaultedCellWithoutTheValueHoleIsRejected() {
        assertRejected(goBuilder().defaultedFieldCell(Presence.OPTIONAL_NULLABLE,
                new ModelDescriptor.FieldCell("Nullable", "", ModelDescriptor.IfIndirect.SKIP)),
                "defaulted field cell pattern must contain {0}");
    }

    @Test
    void aThreeStateFieldTakesItsOwnCellAndIsReadThroughIt() {
        final ModelDescriptor described = javaBuilder()
                .threeStateFieldCell(new ModelDescriptor.FieldCell("PatchValue<{0}>", "",
                        ModelDescriptor.IfIndirect.SKIP), "{0}.value()")
                .build();
        assertEquals("PatchValue<{0}>", described.threeStateFieldCell().type());
        assertEquals("name.value()", described.threeStateValue("name"));
    }

    @Test
    void aLanguageThatTellsTheThreeStatesApartByItselfKeepsItsNullableCell() {
        final ModelDescriptor described = javaBuilder().build();
        assertEquals(described.fieldCell(Presence.OPTIONAL_NULLABLE).type(), described.threeStateFieldCell().type());
        assertEquals("name", described.threeStateValue("name"));
    }

    @Test
    void aThreeStateCellWithoutTheValueHoleIsRejected() {
        assertRejected(goBuilder().threeStateFieldCell(
                new ModelDescriptor.FieldCell("PatchValue", "", ModelDescriptor.IfIndirect.SKIP), "{0}"),
                "three-state field cell pattern must contain {0}");
    }
}
