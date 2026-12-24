package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NamePipelineTest {

    private static final ModelDescriptor JAVA = ModelFixtures.java();

    private static final PipelineInput INPUT =
            new PipelineInput(s -> s.replace("-", "_").replaceAll("\\W", ""), Map.of("+", "plus"), java.util.Set.of());

    @Test
    void namesNumericMembersWithTheNumberPrefix() {
        assertEquals("NUMBER_2", NamePipeline.enumMember("2", true, JAVA, INPUT));
        assertEquals("NUMBER_MINUS_1_DOT_5", NamePipeline.enumMember("-1.5", true, JAVA, INPUT));
    }

    @Test
    void namesTextMembersFromTheirValue() {
        assertEquals("EMPTY", NamePipeline.enumMember("", false, JAVA, INPUT));
        assertEquals("PLUS", NamePipeline.enumMember("+", false, JAVA, INPUT));
        assertEquals("N5XX", NamePipeline.enumMember("5xx", false, JAVA, INPUT));
        assertEquals("ON_HOLD", NamePipeline.enumMember("_on-hold_", false, JAVA, INPUT));
        assertEquals("VALUE_0040_0040", NamePipeline.enumMember("@@", false, JAVA, INPUT));
        assertEquals("SPACE_2", NamePipeline.enumMember("  ", false, JAVA, INPUT));
    }

    @Test
    void dedupesMembersWithoutRegardToCaseAndAppliesAuthorNames() {
        List<String> names = NamePipeline.enumMembers(java.util.Arrays.asList(new Model.Member("a-b"),
                new Model.Member("a_b"), new Model.Member("x", "code 5xx")), false, JAVA, INPUT);
        assertEquals(java.util.Arrays.asList("A_B", "A_B_2", "CODE5XX"), names);
    }

    @Test
    void namesATypeLikeTheGeneratorAndSettlesClashesInDeclaredOrder() {
        assertEquals("ModelClass", NamePipeline.typeName("Class", JAVA, INPUT));
        assertEquals("Model2fast", NamePipeline.typeName("2fast", JAVA, INPUT));
        assertEquals("Model2STATUSR1126ValueValue", NamePipeline.typeName("_2STATUS_r1126_value_value", JAVA, INPUT));
        assertEquals(java.util.Arrays.asList("Status", "STATUS2", "Status3"),
                NamePipeline.uniqueTypes(java.util.Arrays.asList("Status", "STATUS", "Status")));
    }

    @Test
    void namesAFieldFromTheSanitisedWireName() {
        assertEquals("parent", NamePipeline.fieldName("$parent", JAVA, INPUT));
        assertEquals("n2fa", NamePipeline.fieldName("2fa", JAVA, INPUT));
        assertEquals("class_", NamePipeline.fieldName("class", JAVA, INPUT));
        assertEquals("ab", NamePipeline.fieldName("a.b", JAVA, INPUT));
    }

    @Test
    void aFieldDigitLeftByCasingGetsTheDigitWord() {
        PipelineInput keepsUnderscore =
                new PipelineInput(s -> s.replaceAll("[^A-Za-z0-9_]", "_"), Map.of("+", "plus", "-", "minus"),
                        java.util.Set.of());
        assertEquals("n1", NamePipeline.fieldName("%1", JAVA, keepsUnderscore));
        assertEquals("plus1", NamePipeline.fieldName("+1", JAVA, keepsUnderscore));
        assertEquals("minus1", NamePipeline.fieldName("-1", JAVA, keepsUnderscore));
    }

    @Test
    void appliesTheCasingOfTheKind() {
        assertEquals("PetStore", NamePipeline.apply("pet_store", NamingConvention.PASCAL_CASE, JAVA, "pet_store"));
    }

    @Test
    void upperSnakeMembers() {
        assertEquals("ACTIVE", NamePipeline.apply("active", NamingConvention.UPPER_SNAKE_CASE, JAVA, "Status.active"));
    }

    @Test
    void prefixesALeadingDigit() {
        assertEquals("_2fast", NamePipeline.apply("2fast", NamingConvention.PASCAL_CASE, JAVA, "Car.2fast"));
    }

    @Test
    void escapesAReservedWord() {
        assertEquals("class_", NamePipeline.apply("class", NamingConvention.CAMEL_CASE, JAVA, "Pet.class"));
    }

    @Test
    void keepsAReservedWordOfAKindTheDescriptorLeavesUnescaped() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .unescaped(ModelDescriptor.CasingKind.FIELD).build();
        assertEquals("class", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, d, "Pet.class"));
        assertEquals("class_", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, JAVA, "Pet.class"));
    }

    @Test
    void qualifiesAShadowedBuiltin() {
        assertEquals("java.lang.Object", NamePipeline.apply("object", NamingConvention.PASCAL_CASE, JAVA, "object"));
    }

    @Test
    void replacesCharactersTheLanguageCannotUse() {
        String name = NamePipeline.apply("active$now", NamingConvention.UPPER_SNAKE_CASE, JAVA, "S.a$now");
        assertTrue(name.matches("[A-Z_]+"), name);
    }

    @Test
    void truncatesALongNameWithAStableHashOfItsKey() {
        String raw = new String(new char[300]).replace('\0', 'a');
        String name = NamePipeline.apply(raw, NamingConvention.PASCAL_CASE, JAVA, "Owner.key");
        assertEquals(255, name.length());
        assertEquals("A" + new String(new char[245]).replace('\0', 'a') + "_d3ab5529", name);
    }

    @Test
    void aTypeNameKeepsEveryWordOfADottedAndHyphenatedKey() {
        PipelineInput separators =
                new PipelineInput(s -> s.replaceAll("[.\\-]", "_").replaceAll("\\W", ""), Map.of(), java.util.Set.of());
        assertEquals("FooBarBaz", NamePipeline.typeName("Foo.Bar.Baz", JAVA, separators));
        assertEquals("LinksSelf", NamePipeline.typeName("Links-Self", JAVA, separators));
        String twilio = "api.v2010.account.incoming_phone_number.incoming_phone_number_assigned_add_on"
                + ".incoming_phone_number_assigned_add_on_extension";
        assertEquals("ApiV2010AccountIncomingPhoneNumberIncomingPhoneNumberAssignedAddOn"
                + "IncomingPhoneNumberAssignedAddOnExtension", NamePipeline.typeName(twilio, JAVA, separators));
    }

    @Test
    void accentedLatinLettersLoseTheirMarksAndNoLetterIsDropped() {
        assertEquals("Cafe", NamePipeline.latinised("Caf\u00e9"));
        assertEquals("AO", NamePipeline.latinised("\u00c4\u00d6"));
        assertEquals("Strasse", NamePipeline.latinised("Stra\u00dfe"));
        assertEquals("Orsted", NamePipeline.latinised("\u00d8rsted"));
        assertEquals("plain", NamePipeline.latinised("plain"));
        assertEquals("Cafe", NamePipeline.typeName("Caf\u00e9", JAVA, INPUT));
        assertEquals("Cafe", NamePipeline.sanitizeTypeName("Caf\u00e9", JAVA));
    }

    @Test
    void aKeyWithNothingToNameATypeFromGetsTheEscapeWordAndAHashOfTheKey() {
        String chinese = NamePipeline.typeName("\u7528\u6237", JAVA, INPUT);
        assertTrue(chinese.matches("Model[0-9a-f]{8}"), chinese);
        assertEquals(chinese, NamePipeline.typeName("\u7528\u6237", JAVA, INPUT));
        assertTrue(!chinese.equals(NamePipeline.typeName("\u4e2d\u6587", JAVA, INPUT)));
        assertEquals(chinese, NamePipeline.apply("\u7528\u6237", ModelDescriptor.CasingKind.TYPE, JAVA, "k"));
    }

    @Test
    void aTypeNameLongerThanTheLimitKeepsItsStartAndAHashOfTheWholeName() {
        String raw = "Abcd".repeat(40);
        String name = NamePipeline.typeName(raw, JAVA, INPUT);
        assertEquals(NamePipeline.MAX_TYPE_NAME_LENGTH, name.length());
        assertTrue(name.startsWith("AbcdAbcd"), name);
        assertTrue(name.matches("[A-Za-z]+_[0-9a-f]{8}"), name);
        assertEquals(name, NamePipeline.apply(raw, ModelDescriptor.CasingKind.TYPE, JAVA, "another.key"));
        assertEquals(name, NamePipeline.apply(raw, ModelDescriptor.CasingKind.FILE, JAVA, "another.key"));
    }

    @Test
    void aTypeNameAtTheLimitIsKept() {
        String raw = "A".repeat(NamePipeline.MAX_TYPE_NAME_LENGTH);
        assertEquals(raw, NamePipeline.typeName(raw, JAVA, INPUT));
    }

    @Test
    void clashingTypeNamesAreNumberedInKeyOrderWhateverTheDocumentOrder() {
        assertEquals(List.of("Model", "Model2"),
                NamePipeline.uniqueTypes(List.of("Model", "Model"), List.of("Model", "model")));
        assertEquals(List.of("Model2", "Model"),
                NamePipeline.uniqueTypes(List.of("Model", "Model"), List.of("model", "Model")));
    }

    @Test
    void sameKeyGivesSameNameOnEveryRun() {
        String raw = new String(new char[300]).replace('\0', 'b');
        assertEquals(NamePipeline.apply(raw, NamingConvention.PASCAL_CASE, JAVA, "K"),
                NamePipeline.apply(raw, NamingConvention.PASCAL_CASE, JAVA, "K"));
    }

    @Test
    void collisionsGetTheNextNumberInCanonicalOrder() {
        Map<String, String> candidates = new LinkedHashMap<>();
        candidates.put("c", "Status");
        candidates.put("a", "Status");
        candidates.put("b", "Status");
        Map<String, String> resolved = NamePipeline.resolveCollisions(candidates, JAVA, false);
        assertEquals("Status", resolved.get("a"));
        assertEquals("Status2", resolved.get("b"));
        assertEquals("Status3", resolved.get("c"));
    }

    @Test
    void declaredOrderDecidesTheNumberPastTheTenthCollidingSibling() {
        List<String> out = NamePipeline.resolveInOrder(Collections.nCopies(12, "Status"), JAVA, false);
        assertEquals("Status", out.get(0));
        assertEquals("Status2", out.get(1));
        assertEquals("Status11", out.get(10));
        assertEquals("Status12", out.get(11));
    }

    @Test
    void fileCollisionsIgnoreCaseWhenFilesAreCaseInsensitive() {
        Map<String, String> candidates = new LinkedHashMap<>();
        candidates.put("a", "Pet");
        candidates.put("b", "pet");
        assertEquals("pet2", NamePipeline.resolveCollisions(candidates, JAVA, true).get("b"));
    }

    @Test
    void noCollisionKeepsEveryName() {
        assertEquals(Collections.singletonMap("a", "Pet"),
                NamePipeline.resolveCollisions(Collections.singletonMap("a", "Pet"), JAVA, false));
    }

    private static final ModelDescriptor CASED = ModelFixtures.javaBuilder()
            .escape(ModelDescriptor.EscapeRule.CASED_SUFFIX, "Value")
            .uppercaseNames(ModelDescriptor.UppercaseNames.PRESERVE)
            .build();

    @Test
    void casedSuffixEscapesALowerCaseWordWithTheText() {
        assertEquals("defaultValue", NamePipeline.escapeReserved("default", CASED));
    }

    @Test
    void casedSuffixEscapesAnUpperCaseWordWithTheUpperCaseText() {
        assertEquals("TRY_VALUE", NamePipeline.escapeReserved("TRY", CASED));
    }

    @Test
    void casedSuffixDropsLeadingUnderscores() {
        assertEquals("classValue", NamePipeline.escapeReserved("__class", CASED));
    }

    @Test
    void casedSuffixNamesABareUnderscore() {
        assertEquals("underscoreValue", NamePipeline.escapeReserved("_", CASED));
    }

    @Test
    void casedSuffixAppliesInTheFieldPipeline() {
        assertEquals("newValue", NamePipeline.apply("new", ModelDescriptor.CasingKind.FIELD, CASED, "Pet.new"));
    }

    @Test
    void suffixEscapeIsUnchanged() {
        assertEquals("class_", NamePipeline.escapeReserved("class", JAVA));
    }

    @Test
    void preserveKeepsAConstantStyleFieldName() {
        assertEquals("MAX_RETRIES", NamePipeline.caseField("MAX_RETRIES", CASED));
    }

    @Test
    void preserveStillCasesAMixedCaseFieldName() {
        assertEquals("maxRetries", NamePipeline.caseField("max_retries", CASED));
    }

    @Test
    void applyCasingCasesAConstantStyleFieldName() {
        assertEquals(NamingConvention.CAMEL_CASE.apply("MAX_RETRIES"), NamePipeline.caseField("MAX_RETRIES", JAVA));
    }

    @Test
    void lowercaseFirstLowersAConstantStyleFieldNameBeforeCasing() {
        ModelDescriptor lower = ModelFixtures.javaBuilder()
                .casing(ModelDescriptor.CasingKind.FIELD, NamingConvention.SNAKE_CASE)
                .uppercaseNames(ModelDescriptor.UppercaseNames.LOWERCASE_FIRST)
                .build();
        assertEquals("http_method", NamePipeline.caseField("HTTP_METHOD", lower));
    }

    @Test
    void fieldKindAppliesTheUppercaseRule() {
        assertEquals("MAX_RETRIES", NamePipeline.apply("MAX_RETRIES", ModelDescriptor.CasingKind.FIELD, CASED,
                "Pet.MAX_RETRIES"));
    }

    @Test
    void aKebabCaseNameKeepsItsHyphens() {
        ModelDescriptor d = ModelFixtures.javaBuilder().casing(ModelDescriptor.CasingKind.FILE,
                io.github.mridang.codegen.generators.NamingConvention.KEBAB_CASE).build();
        assertEquals("pet-owner", NamePipeline.apply("PetOwner", ModelDescriptor.CasingKind.FILE, d, "PetOwner"));
        assertEquals("pet_owner", NamePipeline.apply("pet owner",
                io.github.mridang.codegen.generators.NamingConvention.SNAKE_CASE, ModelFixtures.javaBuilder().build(),
                "x"));
    }

    @Test
    void aKindWithItsOwnReservedSetEscapesOnlyThoseWords() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .reservedFor(ModelDescriptor.CasingKind.FIELD, java.util.Set.of("this")).build();
        assertEquals("class", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, d, "Pet.class"));
        assertEquals("this_", NamePipeline.apply("this", ModelDescriptor.CasingKind.FIELD, d, "Pet.this"));
    }

    @Test
    void aKindWithoutItsOwnReservedSetUsesTheSharedOne() {
        assertEquals("class_", NamePipeline.apply("class", ModelDescriptor.CasingKind.FIELD, JAVA, "Pet.class"));
    }

    @Test
    void aForbiddenTypeNameTakesThePrefixInAnyLetterCase() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .forbiddenTypeNames(java.util.Set.of("string"), "Model").build();
        assertEquals("ModelString", NamePipeline.freeForbiddenTypeName("String", d));
        assertEquals("ModelString", NamePipeline.apply("string", ModelDescriptor.CasingKind.TYPE, d, "string"));
    }

    @Test
    void theNameOfATypeDecidedFromItsKeyTakesTheForbiddenPrefix() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .forbiddenTypeNames(java.util.Set.of("string"), "Model").build();
        assertEquals("ModelString", NamePipeline.typeName("String", d, INPUT));
        assertEquals("ModelString", NamePipeline.typeName("ModelString", d, INPUT));
    }

    @Test
    void aTypeNameThatIsNotForbiddenIsKept() {
        assertEquals("Strings", NamePipeline.freeForbiddenTypeName("Strings", JAVA));
    }

    @Test
    void theForbiddenPrefixIsNotAppliedToAField() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .forbiddenTypeNames(java.util.Set.of("string"), "Model").build();
        assertEquals("string", NamePipeline.apply("string", ModelDescriptor.CasingKind.FIELD, d, "Pet.string"));
    }

    @Test
    void typeNameSanitizersRunInDeclaredOrder() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .typeNameSanitizer("\\]", "").typeNameSanitizer("[^\\w]+", "_").build();
        assertEquals("a_b", NamePipeline.sanitizeTypeName("a[b]", d));
    }

    @Test
    void theSanitizerPatternsOfADescriptorAreCompiledOnceAndKept() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .typeNameSanitizer("[#]{2}type-rule", "").fieldNameSanitizer("[#]{2}field-rule", "").build();

        NamePipeline.sanitizeTypeName("a", d);
        NamePipeline.sanitizeFieldName("a", d);

        assertTrue(Regexes.holds("[#]{2}type-rule"));
        assertTrue(Regexes.holds("[#]{2}field-rule"));
    }

    @Test
    void escapeReservedAppliesThePrefixRule() {
        ModelDescriptor prefixed = ModelFixtures.javaBuilder().escape(ModelDescriptor.EscapeRule.PREFIX, "r#").build();
        assertEquals("r#type", NamePipeline.escapeReserved("type", prefixed));
    }

    @Test
    void escapeReservedAppliesTheSuffixRule() {
        assertEquals("class_", NamePipeline.escapeReserved("class", JAVA));
    }

    @Test
    void aReservedTypeNameTakesTheTypePrefixAndAnotherReservedNameTheGeneralEscape() {
        ModelDescriptor d = ModelFixtures.javaBuilder()
                .reserved(java.util.Set.of("default"))
                .escape(ModelDescriptor.EscapeRule.PREFIX, "_")
                .typeEscapePrefix("Model")
                .build();
        assertEquals("Modeldefault", NamePipeline.apply("default", ModelDescriptor.CasingKind.TYPE,
                ModelFixtures.javaBuilder().reserved(java.util.Set.of("default"))
                        .casing(ModelDescriptor.CasingKind.TYPE,
                                io.github.mridang.codegen.generators.NamingConvention.IDENTITY)
                        .escape(ModelDescriptor.EscapeRule.PREFIX, "_").typeEscapePrefix("Model").build(),
                "default"));
        assertEquals("_default", NamePipeline.escapeReserved("default", d));
    }

    @Test
    void fieldNameSanitizersRunBeforeTheFieldIsCased() {
        ModelDescriptor d = ModelFixtures.javaBuilder().fieldNameSanitizer("^[^A-Za-z0-9_]+", "").build();
        assertEquals("parent", NamePipeline.apply("$parent", ModelDescriptor.CasingKind.FIELD, d, "Pet.$parent"));
        assertEquals("type", NamePipeline.apply("@type", ModelDescriptor.CasingKind.FIELD, d, "Pet.@type"));
        assertEquals("$", NamePipeline.sanitizeFieldName("$", d));
    }

    @Test
    void aFieldNamedLikeAReservedMemberIsNumbered() {
        ModelDescriptor d = ModelFixtures.javaBuilder().reservedMembers(java.util.Set.of("GetType", "ToString")).build();
        assertEquals(java.util.List.of("GetType2", "Name", "ToString2"),
                NamePipeline.resolveFields(java.util.List.of("GetType", "Name", "ToString"),
                        java.util.List.of(false, false, false), java.util.List.of(), d));
    }

    @Test
    void aFieldNamedLikeTheHolderOfUndeclaredPropertiesIsNumbered() {
        ModelDescriptor d = ModelFixtures.javaBuilder().build();
        assertEquals(java.util.List.of("additionalProperties2", "name"),
                NamePipeline.resolveFields(java.util.List.of("additionalProperties", "name"),
                        java.util.List.of(false, false), java.util.List.of(), d));
    }

    @Test
    void lowersEveryMemberOfALanguageThatSpellsMembersInLowerCase() {
        ModelDescriptor lower = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .enumMemberSpelling(ModelDescriptor.EnumMemberSpelling.LOWER_CASE)
                .build();
        List<String> names = NamePipeline.enumMembers(java.util.Arrays.asList(new Model.Member("onHold"),
                new Model.Member("x", "Given")), false, lower, INPUT);
        assertEquals(java.util.Arrays.asList("on_hold", "given"), names);
    }
    @Test
    void aReservedWordTheEscapeCannotSpellTakesTheFallbackPrefix() {
        ModelDescriptor raw = ModelFixtures.javaBuilder()
                .escape(ModelDescriptor.EscapeRule.PREFIX, "r#")
                .escapeFallback(java.util.Set.of("class"), "_")
                .build();
        assertEquals("_class", NamePipeline.fieldName("class", raw, INPUT));
        assertEquals("r#int", NamePipeline.fieldName("int", raw, INPUT));
    }

    @Test
    void anUnreservedFieldKeepsAReservedWord() {
        ModelDescriptor unreserved = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .unreservedFields(java.util.Set.of("class"))
                .build();
        assertEquals("class", NamePipeline.fieldName("class", unreserved, INPUT));
    }

    @Test
    void aNumericMemberPrefixNamesANumberInLowerCase() {
        ModelDescriptor prefixed = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .numericMemberPrefix("number")
                .build();
        assertEquals("number1_dot_5", NamePipeline.enumMember("1.5", true, prefixed, INPUT));
        assertEquals("numberminus_1", NamePipeline.enumMember("-1", true, prefixed, INPUT));
    }

    @Test
    void aGoSchemaCalledErrorKeepsItsName() {
        ObjectModel error = new ObjectModel(ModelId.of("Error"), null, java.util.Arrays.asList(
                new Model.Field("code", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING), Presence.REQUIRED, null, false, false, null)), null, null, null);
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(error), java.util.Collections.<String>emptyList());
        DecidedModel view = java.util.Objects.requireNonNull(ModelRenderer.render(g,
                ModelDecisions.decide(g, io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR), io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR)
                .get(ModelId.of("Error")));
        assertEquals("Error", view.typeName());
    }

    @Test
    void aFieldNamedLikeAnInheritedMemberIsEscaped() {
        ModelDescriptor inheriting = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .inheritedMembers(java.util.Set.of("schema"))
                .build();
        assertEquals("schema_", NamePipeline.fieldName("schema", inheriting, INPUT));
    }
}
