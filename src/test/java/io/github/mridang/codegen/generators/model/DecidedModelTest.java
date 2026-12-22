package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class DecidedModelTest {

    private static DecidedModel.Field tags() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("tags", array(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet")).fields().get(0);
    }

    @Test
    void aFieldWithASpelledDefaultKeepsItsMarks() {
        DecidedModel.Field field = tags();
        assertEquals(field.annotations(), field.withDefault("new ArrayList<>()").annotations());
        assertEquals(field.copyKind(), field.withDefault("new ArrayList<>()").copyKind());
    }

    /** A union on {@code name} whose mapping value is {@code value}, as one of the twelve languages decides it. */
    private static DecidedModel union(ModelDescriptor language, String name, String value) {
        Map<String, Schema<?>> tag = new LinkedHashMap<>();
        tag.put(name, string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Cat", object(tag, name));
        components.put("Dog", object(tag, name));
        Schema<?> pet = oneOf(name, ref("Cat"), ref("Dog"));
        pet.getDiscriminator().setMapping(Map.of(value, "#/components/schemas/Cat"));
        components.put("Pet", pet);
        return SharedModelGenerator.generate(components, language).models().get(ModelId.of("Pet"));
    }

    private static String valueOfCat(java.util.List<DecidedModel.Mapping> mapping) {
        return mapping.stream().filter(entry -> entry.typeName().equals("Cat")).findFirst().orElseThrow().valueLiteral();
    }

    @Test
    void theDiscriminatorIsWrittenTheWayTheLanguageEscapesALiteral() {
        DecidedModel pet = union(java(), "a\"b\\c&='$", "x\"y&=");
        assertEquals("a\\\"b\\\\c&='$", pet.discriminatorLiteral());
        assertEquals("a\\\"b\\\\c&='$", pet.discriminatorLiteralDouble());
        assertEquals("x\\\"y&=", valueOfCat(pet.discriminatorMapping()));
        assertEquals("x\\\"y&=", valueOfCat(pet.allMapping()));
        assertEquals("a\\\"b\\\\c&='$", pet.withFields(pet.fields()).discriminatorLiteral());
    }

    @Test
    void theDiscriminatorEscapesTheQuoteAndTheInterpolationOfItsLanguage() {
        ModelDescriptor dollar = javaBuilder().stringEscapesDollar(true).build();
        assertEquals("\\$type", union(dollar, "$type", "a").discriminatorLiteral());
        ModelDescriptor hash = javaBuilder().stringReplacement("#{", "\\#{").build();
        assertEquals("\\#{x}", union(hash, "#{x}", "a").discriminatorLiteral());
        ModelDescriptor single = javaBuilder().literal(Literal.Kind.STRING, "'{0}'").build();
        DecidedModel pet = union(single, "a'b\"c", "d'e\"f");
        assertEquals("a\\'b\"c", pet.discriminatorLiteral());
        assertEquals("a'b\\\"c", pet.discriminatorLiteralDouble());
        assertEquals("d\\'e\"f", valueOfCat(pet.discriminatorMapping()));
    }

    @Test
    void aModelWithoutADiscriminatorHasAnEmptyLiteral() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        assertEquals("", pet.discriminatorLiteral());
        assertEquals("", pet.discriminatorLiteralDouble());
        assertEquals("", pet.parentDiscriminatorLiteral());
    }

    @Test
    void anInheritedFieldKeepsItsMarks() {
        DecidedModel.Field field = tags();
        assertEquals(field.annotations(), field.withInherited().annotations());
        assertEquals(field.copyKind(), field.withInherited().copyKind());
    }

    @Test
    void aCopiedFieldKeepsTheSpellingOfTheLanguage() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("tags", array(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        pet.spellNames(name -> "bare:" + name, value -> "some:" + value, literal -> literal);
        DecidedModel.Field field = pet.fields().get(0);
        for (DecidedModel.Field copy : java.util.List.of(
                field.withDefault("x"), field.withInherited().withDefault("x"), field.duplicate().withDefault("x"))) {
            assertEquals("bare:tags", copy.fieldBareName());
            assertEquals("some:x", copy.fieldOptionalDefault());
        }
    }

    @Test
    void descriptionsAreSpelledAsTheLanguageWritesOneLine() {
        Schema<?> nameSchema = string(null);
        nameSchema.setDescription("The name");
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", nameSchema);
        Schema<?> described = object(props);
        described.setDescription("A pet");
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", described);
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        pet.spellDocs(text -> "doc:" + text);
        assertEquals("doc:" + pet.doc(), pet.docLine());
        DecidedModel.Field name = pet.fields().get(0);
        assertEquals("doc:" + name.doc(), name.docLine());
        assertEquals("doc:" + name.doc(), name.withDefault("x").docLine());
    }

    @Test
    void anEnumMemberPrintsItsLiteralAsTheLanguagesToken() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Status", enumOf("open"));
        DecidedModel status = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Status"));
        status.spellNames(name -> name, value -> value, literal -> "token:" + literal);
        assertEquals("token:" + status.members().get(0).literal(), status.members().get(0).memberWireToken());
    }

    @Test
    void aModelWithReplacedFieldsKeepsTheEnumsItDeclares() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("status", enumOf("open", "closed"));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        ModelDescriptor nesting = javaBuilder().nestsInlineEnums(true).inlineEnumName("{0}Enum").build();
        DecidedModel pet = SharedModelGenerator.generate(components, nesting).models().get(ModelId.of("Pet"));
        assertEquals(1, pet.nestedEnums().size());
        assertEquals(pet.nestedEnums(), pet.withFields(pet.fields()).nestedEnums());
    }

    @Test
    void anAdoptedFieldIsACopyWithTheCopyArgumentsOfItsNewModel() {
        Map<String, Schema<?>> petProps = new LinkedHashMap<>();
        petProps.put("a", string(null));
        petProps.put("b", string(null));
        Map<String, Schema<?>> otherProps = new LinkedHashMap<>();
        otherProps.put("x", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(petProps));
        components.put("Other", object(otherProps));
        ModelDescriptor copying = javaBuilder().copyArgumentForms("{0}: keep", "{0}: new").build();
        Map<ModelId, DecidedModel> models = SharedModelGenerator.generate(components, copying).models();
        DecidedModel pet = models.get(ModelId.of("Pet"));
        DecidedModel other = models.get(ModelId.of("Other"));
        other.adoptFields(pet.fields());
        assertEquals(2, other.fields().size());
        assertEquals(java.util.Arrays.asList("a: new", "b: keep"), other.fields().get(0).copyArguments());
        assertEquals(java.util.Arrays.asList("a: keep", "b: new"), pet.fields().get(1).copyArguments());
    }

    @Test
    void theRequiredFieldsWithoutADefaultComeBeforeTheOnesWithOne() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault(string(null), "x"));
        props.put("b", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props, "a", "b"));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        assertEquals(java.util.Arrays.asList("b", "a"),
                pet.requiredFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
        assertEquals(0, pet.optionalFields().size());
    }

    private static DecidedModel enumModel(Schema<?> schema) {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Level", schema);
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Level"));
    }

    @Test
    void anEnumOfStringsIsStringValued() {
        DecidedModel level = enumModel(enumOf("open", "closed"));
        assertTrue(level.stringValued());
        assertFalse(level.int32Valued());
        assertFalse(level.int64Valued());
    }

    @Test
    void anEnumOfWholeNumbersNamesItsWidth() {
        IntegerSchema narrow = new IntegerSchema();
        narrow.setEnum(java.util.Arrays.asList(1, 2));
        IntegerSchema wide = new IntegerSchema();
        wide.setFormat("int64");
        wide.setEnum(java.util.Arrays.asList(1L, 5000000000L));
        assertTrue(enumModel(narrow).int32Valued());
        assertFalse(enumModel(narrow).stringValued());
        assertTrue(enumModel(wide).int64Valued());
        assertFalse(enumModel(wide).int32Valued());
    }

    private static Map<ModelId, DecidedModel> family(boolean discriminated) {
        Map<String, Schema<?>> baseProps = new LinkedHashMap<>();
        baseProps.put("kind", string(null));
        baseProps.put("name", string(null));
        Schema<?> base = object(baseProps, "kind");
        if (discriminated) {
            io.swagger.v3.oas.models.media.Discriminator discriminator = new io.swagger.v3.oas.models.media.Discriminator();
            discriminator.setPropertyName("kind");
            base.setDiscriminator(discriminator);
        }
        Map<String, Schema<?>> childProps = new LinkedHashMap<>();
        childProps.put("legs", string(null));
        io.swagger.v3.oas.models.media.ComposedSchema child = new io.swagger.v3.oas.models.media.ComposedSchema();
        child.setAllOf(java.util.Arrays.asList(
                io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Animal"), object(childProps)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Animal", base);
        components.put("Dog", child);
        return SharedModelGenerator.generate(components, java()).models();
    }

    @Test
    void aSubtypeNamesTheDiscriminatorOfItsParent() {
        assertEquals("kind", family(true).get(ModelId.of("Dog")).parentDiscriminator());
    }

    @Test
    void aSubtypeOfAParentWithoutADiscriminatorNamesNone() {
        assertEquals(null, family(false).get(ModelId.of("Dog")).parentDiscriminator());
    }

    @Test
    void aModelWithoutAParentNamesNoParentDiscriminator() {
        assertEquals(null, family(true).get(ModelId.of("Animal")).parentDiscriminator());
    }

    @Test
    void theInheritedFieldsAreTheOnesTheParentDeclares() {
        DecidedModel dog = family(true).get(ModelId.of("Dog"));
        assertEquals(java.util.Arrays.asList("kind", "name"),
                dog.inheritedFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
        assertEquals(0, family(true).get(ModelId.of("Animal")).inheritedFields().size());
    }

    @Test
    void theValueTypeOfAdditionalPropertiesCarriesNoNullWrapper() {
        Map<String, Schema<?>> one = new LinkedHashMap<>();
        one.put("a", string(null));
        Schema<?> open = object(one);
        open.setAdditionalProperties(string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Bag", open);
        components.put("Closed", object(one));
        Map<ModelId, DecidedModel> models = SharedModelGenerator.generate(components, java()).models();
        assertEquals("String", models.get(ModelId.of("Bag")).additionalValueType());
        assertEquals(null, models.get(ModelId.of("Closed")).additionalValueType());
    }

    @Test
    void everyFieldKnowsItsPositionInItsModel() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", string(null));
        props.put("b", string(null));
        props.put("c", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        assertEquals(java.util.Arrays.asList(0, 1, 2),
                pet.fields().stream().map(DecidedModel.Field::index).collect(java.util.stream.Collectors.toList()));
        assertEquals(1, pet.fields().get(1).withDefault("x").index());
        assertEquals(2, pet.fields().get(2).withInherited().index());
    }

    @Test
    void aDiscriminatorIsHeldOnlyWhenThereIsAValueToWrite() {
        DecidedModel.Field field = tags().asDiscriminator();
        assertFalse(field.holdsDiscriminator());
        assertTrue(field.withDefault("\"cat\"").holdsDiscriminator());
    }

    @Test
    void theModelsADefaultNamesAreListedButNotNestedEnumsNorItself() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("tags", array(io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Tag")));
        props.put("others", array(io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Label")));
        props.put("plain", array(string(null)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        components.put("Tag", enumOf("a"));
        components.put("Label", enumOf("b"));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        DecidedModel spelled = pet.withFields(java.util.Arrays.asList(
                pet.fields().get(0).withDefault("[Tag.A]"),
                pet.fields().get(1).withDefault("[]"),
                pet.fields().get(2).withDefault("[\"Label\"]")));
        java.util.Set<String> names = java.util.Set.of("Pet", "Tag", "Label", "Choice");
        spelled.resolveDefaultedTypes(names);
        assertEquals(java.util.Collections.singletonList("Tag"), spelled.defaultedTypes());
        DecidedModel union = pet.withFields(java.util.Arrays.asList(
                pet.fields().get(0).withDefault("Choice::AUTO"),
                pet.fields().get(1).withDefault("Label.new(name: 'Tag::A')"),
                pet.fields().get(2).withDefault("Pet::Kind::A")));
        union.resolveDefaultedTypes(names);
        assertEquals(java.util.List.of("Choice", "Label"), union.defaultedTypes());
    }

    @Test
    void anEmptyCollectionDefaultIsMarkedOnlyWhenAsked() {
        assertFalse(tags().emptyDefault());
        assertTrue(tags().withDefault("[]").emptyDefault(true).emptyDefault());
    }

    @Test
    void aFieldKnowsItsPositionAndWhetherItIsStrict() {
        Map<String, Schema<?>> properties = new LinkedHashMap<>();
        properties.put("a", string(null));
        properties.put("b", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(properties, "a"));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        assertTrue(pet.fields().get(0).strict());
        assertFalse(pet.fields().get(1).strict());
        assertEquals(1, pet.fields().get(0).position());
        assertEquals(2, pet.fields().get(1).position());
        assertFalse(pet.single());
    }

    @Test
    void aSpelledDefaultParsedAtRunTimeIsNoConstantAndAContainerTakesThePrefix() {
        ModelDescriptor constants = javaBuilder()
                .constantDefaults("const ", java.util.Set.of("parse("))
                .build();
        assertEquals("const []", tags().withSpelledDefault("[]", true, constants).constantDefault());
        assertEquals("[]", tags().withSpelledDefault("[]", false, constants).constantDefault());
        DecidedModel.Field parsed = tags().withSpelledDefault("[parse()]", true, constants);
        assertEquals("[parse()]", parsed.defaultText());
        assertEquals(null, parsed.constantDefault());
        assertEquals("[]", tags().withSpelledDefault("[]", true, null).defaultText());
    }

    @Test
    void aUnionOfScalarsIsAValueUnionAndOneNamingAModelIsNot() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        Map<String, Schema<?>> named = new LinkedHashMap<>();
        named.put("name", string(null));
        components.put("Cat", object(named));
        components.put("Id", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(
                null, string(null), new IntegerSchema()));
        components.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(
                null, io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Cat"), string(null)));
        Map<ModelId, DecidedModel> models = SharedModelGenerator.generate(components, java()).models();
        assertTrue(models.get(ModelId.of("Id")).valueUnion());
        assertFalse(models.get(ModelId.of("Pet")).valueUnion());
        assertEquals(java.util.Collections.singletonList("Cat"),
                models.get(ModelId.of("Pet")).modelFiles().stream()
                        .map(f -> f.substring(f.lastIndexOf('/') + 1).replace(".java", ""))
                        .collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aDiscriminatorWithNoMappingMapsNothing() {
        Map<String, Schema<?>> named = new LinkedHashMap<>();
        named.put("kind", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Cat", object(named, "kind"));
        components.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(
                "kind", io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Cat")));
        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
        assertFalse(pet.mapsDiscriminator());
    }

    private static DecidedModel.Field goField(TypeNode type) {
        ObjectModel holder = new ObjectModel(ModelId.of("Holder"), null, java.util.Arrays.asList(
                new Model.Field("value", type, Presence.REQUIRED, null, false, false, null)), null, null, null);
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(holder), java.util.Collections.<String>emptyList());
        DecidedModel view = java.util.Objects.requireNonNull(ModelRenderer.render(g,
                ModelDecisions.decide(g, io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR), io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR)
                .get(ModelId.of("Holder")));
        return view.fields().get(0);
    }

    @Test
    void aFieldTellsWhichWireCheckItNeedsThroughItsContainers() {
        assertEquals("DecimalString", goField(new TypeNode.ListOf(TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_STRING), false)).wireCheck());
        assertEquals("Base64", goField(new TypeNode.ListOf(TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING), false)).wireCheck());
        assertEquals("Uuid", goField(TypeNode.Scalar.of(TypeNode.ScalarKind.UUID, TypeNode.Wire.JSON_STRING)).wireCheck());
        assertEquals(null, goField(new TypeNode.ListOf(TypeNode.Scalar.of(TypeNode.ScalarKind.UUID, TypeNode.Wire.JSON_STRING), false)).wireCheck());
    }

    @Test
    void aPlainNumberIsNoDeclaredDecimal() {
        TypeNode plain = TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Origin.UNFORMATTED_NUMBER,
                TypeNode.Wire.JSON_NUMBER);
        assertFalse(goField(plain).holdsDecimal());
        assertTrue(goField(TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER)).holdsDecimal());
        assertTrue(goField(new TypeNode.ListOf(TypeNode.Scalar.of(TypeNode.ScalarKind.DURATION, TypeNode.Wire.JSON_STRING), false)).holdsDuration());
    }

    @Test
    void aConstructorTakesRequiredFieldsAndSetsTheRestFromTheirDefaults() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, java.util.Arrays.asList(
                new Model.Field("kind", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING), Presence.OPTIONAL, Literal.of(Literal.Kind.STRING, "cat"), false, false, null),
                new Model.Field("name", TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING), Presence.REQUIRED, null, false, false, null)), null, null, null);
        ModelGraph g = ModelGraph.of(java.util.Arrays.<Model>asList(pet), java.util.Collections.<String>emptyList());
        DecidedModel view = java.util.Objects.requireNonNull(ModelRenderer.render(g,
                ModelDecisions.decide(g, io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR), io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR)
                .get(ModelId.of("Pet")));
        assertEquals("Name", view.constructorFields().get(0).name());
        assertEquals("Kind", view.presetFields().get(0).name());
        assertTrue(view.defaultsOptionalFields());
    }

    @Test
    void aModelKeepsTheDeprecationAndRequiredFieldsItIsToldAbout() {
        DecidedModel level = enumModel(enumOf("open", "closed"));
        assertFalse(level.notedDeprecated());
        assertFalse(level.hasNotedRequired());
        DecidedModel.Field tags = tags();
        level.note(true, java.util.Collections.singletonList(tags));
        assertTrue(level.notedDeprecated());
        assertTrue(level.hasNotedRequired());
        assertSame(tags, level.notedRequired().get(0));
    }

    @Test
    void aFieldKeepsTheDocumentationFlagsItIsToldAbout() {
        DecidedModel.Field field = tags();
        assertFalse(field.notedDeprecated());
        assertFalse(field.notedReadOnly());
        assertFalse(field.notedWriteOnly());
        field.note(true, false, true);
        assertTrue(field.notedDeprecated());
        assertFalse(field.notedReadOnly());
        assertTrue(field.notedWriteOnly());
    }

    @Test
    void aTupleVariantIsTestedByItsValueTupleName() {
        assertEquals("System.ValueTuple<string, long>",
                new DecidedModel.Variant("StringLong", "w", null, "(string, long)", false).patternText());
        assertEquals("string", new DecidedModel.Variant("Text", "w", null, "string", false).patternText());
    }

    @Test
    void theEnumsDeclaredInsideAModelAreNoted() {
        org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        org.openapitools.codegen.CodegenProperty kind = new org.openapitools.codegen.CodegenProperty();
        kind.isEnum = true;
        kind.enumName = "KindEnum";
        model.vars = java.util.List.of(kind, new org.openapitools.codegen.CodegenProperty());
        DecidedModel view = noteTarget();
        view.noteModel(model);
        assertEquals(java.util.List.of("KindEnum"), view.declaredEnumNames());
    }

    @Test
    void theNameOfALocalDeclarationIsTheTypeNameInCamelCase() {
        assertEquals("pet", noteTarget().variableName());
    }

    @Test
    void aVariantKeepsTheNameOfItsLocalVariable() {
        DecidedModel.Variant variant = new DecidedModel.Variant("Text", "w", null, "string", false);
        variant.localName("textValue");
        assertEquals("textValue", variant.localName());
    }

    @Test
    void aModelWithoutAdditionalPropertiesHoldsNeitherDurationsNorBytes() {
        DecidedModel view = noteTarget();
        assertFalse(view.additionalDurations());
        assertFalse(view.additionalBytes());
    }

    private static DecidedModel noteTarget() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props));
        return java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, javaBuilder().build()).models().get(ModelId.of("Pet")));
    }

    @Test
    void anUndescribedModelIsDocumentedByItsKind() {
        assertEquals("Level is an enumeration of allowed values.", enumModel(enumOf("a")).fallbackDoc("Level"));
        assertEquals("Pet is a model class generated from the OpenAPI schema.", noteTarget().fallbackDoc("Pet"));
        assertEquals("Pet is a union type (oneOf).", union(java(), "type", "a").fallbackDoc("Pet"));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Any", new Schema<Object>().addAnyOfItem(string(null)).addAnyOfItem(new IntegerSchema()));
        assertEquals("Any is a union type (anyOf).", java.util.Objects.requireNonNull(
                SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Any"))).fallbackDoc("Any"));
    }

    @Test
    void anUndescribedMemberIsDocumentedByItsValue() {
        assertEquals("Represents the value \"on\".", DecidedModel.Member.fallbackDoc("\"on\""));
    }
}
