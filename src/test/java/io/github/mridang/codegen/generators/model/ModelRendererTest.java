package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class ModelRendererTest {

    private static final TypeNode STRING = TypeNode.Scalar.of(TypeNode.ScalarKind.STRING, TypeNode.Wire.JSON_STRING);

    private static Model.Field field(String wire, TypeNode type, Presence presence, Literal def) {
        return new Model.Field(wire, type, presence, def, false, false, null);
    }

    private static DecidedModel render(ModelGraph g, io.github.mridang.codegen.generators.model.ModelDescriptor d,
            ModelId id) {
        ModelDecisions decisions = ModelDecisions.decide(g, d);
        ModelInvariants.check(g, decisions, d);
        return ModelRenderer.render(g, decisions, d).get(id);
    }

    private static ModelGraph graph(Model... models) {
        return ModelGraph.of(Arrays.asList(models), Collections.<String>emptyList());
    }

    @Test
    void javaFieldsPrintTheirDecidedTypes() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), "A pet.", Arrays.asList(
                field("name", STRING, Presence.REQUIRED, null),
                field("tags", new TypeNode.ListOf(STRING, false), Presence.OPTIONAL, null),
                field("nick", STRING, Presence.REQUIRED_NULLABLE, null),
                field("born", TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING),
                        Presence.OPTIONAL, null)), null, null, null);
        DecidedModel d = render(graph(pet), java(), ModelId.of("Pet"));
        assertEquals("String", d.fields().get(0).typeText());
        assertEquals("List<String>", d.fields().get(1).typeText());
        assertEquals("@Nullable String", d.fields().get(2).typeText());
        assertEquals("LocalDate", d.fields().get(3).typeText());
    }

    @Test
    void javaImportsAreTheIdentifiersThePrintedTypesUse() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("tags", new TypeNode.ListOf(STRING, false), Presence.REQUIRED, null),
                field("born", TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED, null)), null, null, null);
        DecidedModel d = render(graph(pet), java(), ModelId.of("Pet"));
        assertEquals(new TreeSet<>(Arrays.asList("java.time.LocalDate", "java.util.List")), d.imports());
    }

    @Test
    void javaPathIsTheLayoutOfTheDescriptor() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Collections.<Model.Field>emptyList(), null,
                null, null);
        assertEquals("src/main/java/models/Pet.java", render(graph(pet), java(), ModelId.of("Pet")).path());
    }

    @Test
    void javaDefaultsPrintThroughTheLiteralPatterns() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("count", TypeNode.Scalar.of(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER),
                        Presence.OPTIONAL, Literal.of(Literal.Kind.INT64, "5")),
                field("label", STRING, Presence.OPTIONAL, Literal.of(Literal.Kind.STRING, "say \"hi\""))),
                null, null, null);
        DecidedModel d = render(graph(pet), java(), ModelId.of("Pet"));
        assertEquals("5L", d.fields().get(0).defaultText());
        assertEquals("\"say \\\"hi\\\"\"", d.fields().get(1).defaultText());
    }

    @Test
    void javaEnumPrintsItsMembersAndDefault() {
        EnumModel status = new EnumModel(ModelId.of("Status"), null, Arrays.asList(new Model.Member("active"),
                new Model.Member("closed")), Literal.of(Literal.Kind.STRING, "active"));
        DecidedModel d = render(graph(status), java(), ModelId.of("Status"));
        assertEquals(DecidedModel.Kind.ENUM, d.kind());
        assertEquals("ACTIVE", d.members().get(0).name());
        assertEquals("\"closed\"", d.members().get(1).literal());
        assertEquals("\"active\"", d.defaultText());
    }

    @Test
    void memberLiteralEscapesTheBackslashControlCharactersAndItsQuote() {
        EnumModel clock = new EnumModel(ModelId.of("Clock"), null, Arrays.asList(new Model.Member("o\"clock"),
                new Model.Member("a\\b\n")), null);
        ModelDescriptor escaping = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .stringEscape(ModelDescriptor.StringEscape.CONTROL_CHARACTERS).build();
        DecidedModel d = render(graph(clock), escaping, ModelId.of("Clock"));
        assertEquals("\"o\\\"clock\"", d.members().get(0).literal());
        assertEquals("\"a\\\\b\\n\"", d.members().get(1).literal());
        ModelDescriptor raw = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder().build();
        assertEquals("\"a\\\\b\n\"", render(graph(clock), raw, ModelId.of("Clock")).members().get(1).literal());
    }

    @Test
    void javaUnionPrintsVariantsWithTheirDiscriminatorValues() {
        ObjectModel dog = new ObjectModel(ModelId.of("Dog"), null, Collections.<Model.Field>emptyList(), null, null, null);
        ObjectModel cat = new ObjectModel(ModelId.of("Cat"), null, Collections.<Model.Field>emptyList(), null, null, null);
        UnionModel pet = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(
                new Model.Variant("Dog", "woof", new TypeNode.Ref(ModelId.of("Dog"))),
                new Model.Variant("Cat", "meow", new TypeNode.Ref(ModelId.of("Cat")))), "kind");
        DecidedModel d = render(graph(dog, cat, pet), java(), ModelId.of("Pet"));
        assertEquals("Dog", d.variants().get(0).typeText());
        assertEquals("woof", d.variants().get(0).discriminatorValue());
        assertEquals("kind", d.discriminator());
    }

    @Test
    void goBoxesARecursiveOptionalFieldAsAPointer() {
        ObjectModel node = new ObjectModel(ModelId.of("Node"), null, Collections.singletonList(
                field("child", new TypeNode.Ref(ModelId.of("Node")), Presence.OPTIONAL, null)), null, null, null);
        DecidedModel d = render(graph(node), go(), ModelId.of("Node"));
        assertEquals("*Node", d.fields().get(0).typeText());
        assertTrue(d.fields().get(0).boxed());
        assertEquals("models/node.go", d.path());
    }

    @Test
    void goRequiredRecursiveFieldIsAPointerOnce() {
        ObjectModel node = new ObjectModel(ModelId.of("Node"), null, Collections.singletonList(
                field("parent", new TypeNode.Ref(ModelId.of("Node")), Presence.REQUIRED, null)), null, null, null);
        assertEquals("*Node", render(graph(node), go(), ModelId.of("Node")).fields().get(0).typeText());
    }

    @Test
    void goNilableContainerIsASliceNotAPointer() {
        ObjectModel node = new ObjectModel(ModelId.of("Node"), null, Collections.singletonList(
                field("children", new TypeNode.ListOf(new TypeNode.Ref(ModelId.of("Node")), false),
                        Presence.OPTIONAL, null)), null, null, null);
        DecidedModel d = render(graph(node), go(), ModelId.of("Node"));
        assertEquals("[]Node", d.fields().get(0).typeText());
        assertFalse(d.fields().get(0).boxed());
    }

    @Test
    void goDateAndMapUseTheirPatternsAndTheTimeImport() {
        ObjectModel holder = new ObjectModel(ModelId.of("Holder"), null, Arrays.asList(
                field("when", TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING),
                        Presence.OPTIONAL, null),
                field("meta", new TypeNode.MapOf(STRING), Presence.REQUIRED, null)), null, null, null);
        DecidedModel d = render(graph(holder), go(), ModelId.of("Holder"));
        assertEquals("*time.Time", d.fields().get(0).typeText());
        assertEquals("map[string]string", d.fields().get(1).typeText());
        assertEquals(new TreeSet<>(Collections.singletonList("time")), d.imports());
    }

    @Test
    void stringLiteralsEscapeQuotesAndBackslashes() {
        assertEquals("a\\\"b\\\\c", ModelRenderer.escape("a\"b\\c"));
    }

    @Test
    void theRenderedMapOfEveryModelIsKeyedInCanonicalOrder() {
        ObjectModel b = new ObjectModel(ModelId.of("b"), null, Collections.<Model.Field>emptyList(), null, null, null);
        ObjectModel a = new ObjectModel(ModelId.of("a"), null, Collections.<Model.Field>emptyList(), null, null, null);
        Map<ModelId, DecidedModel> out = ModelRenderer.render(graph(b, a), ModelDecisions.decide(graph(b, a), java()), java());
        assertEquals(Arrays.asList(ModelId.of("a"), ModelId.of("b")), Arrays.asList(out.keySet().toArray()));
    }

    @Test
    void aFloat32FieldTakesTheFloat32LiteralAndAnIntegralFloatGainsADecimalPoint() {
        io.github.mridang.codegen.generators.model.ModelDescriptor d = io.github.mridang.codegen.generators
                .helpers.ModelFixtures.javaBuilder()
                .literal(Literal.Kind.FLOAT32, "{0}f")
                .decimalPoint(Literal.Kind.FLOAT32)
                .build();
        ObjectModel sizes = new ObjectModel(ModelId.of("Sizes"), null, Arrays.asList(
                field("ratio", TypeNode.Scalar.of(TypeNode.ScalarKind.FLOAT32, TypeNode.Wire.JSON_NUMBER),
                        Presence.OPTIONAL, Literal.of(Literal.Kind.FLOAT64, "2")),
                field("scale", TypeNode.Scalar.of(TypeNode.ScalarKind.FLOAT64, TypeNode.Wire.JSON_NUMBER),
                        Presence.OPTIONAL, Literal.of(Literal.Kind.FLOAT64, "2"))), null, null, null);
        DecidedModel out = render(graph(sizes), d, ModelId.of("Sizes"));
        assertEquals("2.0f", out.fields().get(0).defaultText());
        assertEquals("2d", out.fields().get(1).defaultText());
    }

    @Test
    void aLanguageWithoutContentEqualityKeepsTheDerivedComparison() {
        ObjectModel blob = new ObjectModel(ModelId.of("Blob"), null, Arrays.asList(
                field("data", TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(blob), java(), ModelId.of("Blob"));
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, out.fields().get(0).equality().mode());
        assertFalse(out.fields().get(0).equality().custom());
    }

    @Test
    void aBooleanDefaultIsSpelledWithTheDescriptorKeywords() {
        ObjectModel flags = new ObjectModel(ModelId.of("Flags"), null, Arrays.asList(
                field("on", TypeNode.Scalar.of(TypeNode.ScalarKind.BOOL, TypeNode.Wire.JSON_NUMBER), Presence.OPTIONAL,
                        Literal.of(Literal.Kind.BOOL, "true")),
                field("off", TypeNode.Scalar.of(TypeNode.ScalarKind.BOOL, TypeNode.Wire.JSON_NUMBER),
                        Presence.OPTIONAL, Literal.of(Literal.Kind.BOOL, "false"))), null, null, null);
        DecidedModel d = render(graph(flags),
                io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                        .keywords("None", "True", "False").build(), ModelId.of("Flags"));
        assertEquals(Arrays.asList("True", "False"),
                Arrays.asList(d.fields().get(0).defaultText(), d.fields().get(1).defaultText()));
    }

    @Test
    void aUniqueItemsFieldTakesTheDescriptorsSetTypeAndExposesTheTypeWithoutItsPresenceWrapper() {
        io.github.mridang.codegen.generators.model.ModelDescriptor d = io.github.mridang.codegen.generators
                .helpers.ModelFixtures.javaBuilder().uniqueItemsField("Set<{0}>").build();
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("tags", new TypeNode.ListOf(STRING, true), Presence.REQUIRED, null),
                field("labels", new TypeNode.ListOf(STRING, false), Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals("Set<String>", out.fields().get(0).typeText());
        assertEquals("Set<String>", out.fields().get(0).valueTypeText());
        assertEquals("List<String>", out.fields().get(1).typeText());
    }

    @Test
    void anUnformattedNumberTakesTheNumberTextWhereTheLanguageDeclaresOne() {
        io.github.mridang.codegen.generators.model.ModelDescriptor d = io.github.mridang.codegen.generators
                .helpers.ModelFixtures.javaBuilder().scalar(TypeNode.ScalarKind.NUMBER, "Double").build();
        TypeNode bare = TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Origin.UNFORMATTED_NUMBER,
                TypeNode.Wire.JSON_NUMBER);
        TypeNode decimal = TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER);
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("ratio", bare, Presence.REQUIRED, null),
                field("fee", decimal, Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals("Double", out.fields().get(0).typeText());
        assertEquals(d.scalarText(TypeNode.ScalarKind.DECIMAL), out.fields().get(1).typeText());
    }

    @Test
    void aFreeFormMapTakesTheDescriptorsFreeFormTypeAndAnOpenMapKeepsTheMapPattern() {
        io.github.mridang.codegen.generators.model.ModelDescriptor d = io.github.mridang.codegen.generators
                .helpers.ModelFixtures.javaBuilder().freeFormObject("AnyCodable").build();
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("meta", new TypeNode.MapOf(STRING, true), Presence.REQUIRED, null),
                field("extra", new TypeNode.MapOf(STRING, false), Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals("AnyCodable", out.fields().get(0).typeText());
        assertEquals("Map<String, String>", out.fields().get(1).typeText());
    }

    private static ModelDescriptor.Builder javaWith() {
        return io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder();
    }

    @Test
    void aCopyMethodNamesEveryFieldAndTakesTheParameterForItsOwn() {
        ModelDescriptor d = javaWith().copyMethods("with", "{0}: this.{0}", "{0}: {0}", "extra: this.extra").build();
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("name", STRING, Presence.REQUIRED, null),
                field("age", STRING, Presence.OPTIONAL, null)), new TypeNode.MapOf(STRING, false), null, null);
        DecidedModel out = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals("withName", out.fields().get(0).copyMethod());
        assertEquals(Arrays.asList("name: name", "age: this.age", "extra: this.extra"),
                out.fields().get(0).copyArguments());
        assertEquals(Arrays.asList("name: this.name", "age: age", "extra: this.extra"),
                out.fields().get(1).copyArguments());
    }

    @Test
    void aLanguageWithNoCopyMethodGivesNone() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("name", STRING, Presence.REQUIRED, null)), null, null, null);
        assertEquals(null, render(graph(pet), java(), ModelId.of("Pet")).fields().get(0).copyMethod());
    }

    @Test
    void anOptionalFieldWithNoDefaultTakesTheAbsentDefaultInTheConstructor() {
        ModelDescriptor d = javaWith().absentDefault("null").build();
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("name", STRING, Presence.REQUIRED, null),
                field("nick", STRING, Presence.OPTIONAL, null)), null, null, null);
        DecidedModel out = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals(null, out.fields().get(0).ctorDefault());
        assertEquals("null", out.fields().get(1).ctorDefault());
        assertEquals("String", out.fields().get(1).ctorType());
    }

    @Test
    void aWireFieldIsFlaggedByItsKindForTheSerializer() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("blob", TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED, null),
                field("blobs", new TypeNode.ListOf(
                        TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING), false),
                        Presence.REQUIRED, null),
                field("blobMap", new TypeNode.MapOf(
                        TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING), false),
                        Presence.REQUIRED, null),
                field("count", TypeNode.Scalar.of(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER),
                        Presence.REQUIRED, null),
                field("day", TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED, null),
                field("days", new TypeNode.ListOf(
                        TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING), false),
                        Presence.REQUIRED, null),
                field("moments", new TypeNode.ListOf(
                        TypeNode.Scalar.of(TypeNode.ScalarKind.DATE_TIME, TypeNode.Wire.JSON_STRING), false),
                        Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(pet), java(), ModelId.of("Pet"));
        assertEquals("scalar", out.fields().get(0).byteKind());
        assertEquals("list", out.fields().get(1).byteKind());
        assertEquals("map", out.fields().get(2).byteKind());
        assertTrue(out.fields().get(3).int32());
        assertTrue(out.fields().get(4).date());
        assertTrue(out.fields().get(5).date());
        assertTrue(out.fields().get(6).dateTimeItems());
        assertTrue(out.hasByteFields() && out.hasInt32Fields() && out.hasDateFields()
                && out.hasDateTimeItemFields());
        assertFalse(out.hasPasswordFields());
    }

    @Test
    void aNullableFieldWritesItsNullWhenRequiredOrDefaultedButNotWhenOptional() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("a", STRING, Presence.REQUIRED_NULLABLE, null),
                field("b", STRING, Presence.OPTIONAL_NULLABLE, null),
                field("c", STRING, Presence.OPTIONAL_NULLABLE, Literal.of(Literal.Kind.STRING, "x")),
                field("d", STRING, Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(pet), java(), ModelId.of("Pet"));
        assertTrue(out.fields().get(0).writesNull());
        assertFalse(out.fields().get(1).writesNull());
        assertTrue(out.fields().get(2).writesNull());
        assertFalse(out.fields().get(3).writesNull());
        assertTrue(out.hasWritesNullFields());
    }

    @Test
    void aPasswordFieldIsMasked() {
        ObjectModel user = new ObjectModel(ModelId.of("User"), null, Arrays.asList(
                new Model.Field("secret", STRING, Presence.REQUIRED, null, false, false, false, null, true)),
                null, null, null);
        DecidedModel out = render(graph(user), java(), ModelId.of("User"));
        assertTrue(out.fields().get(0).password());
        assertTrue(out.hasPasswordFields());
    }

    @Test
    void aUnionGetsAnAccessorForEachVariantTheLanguageCanTestAndNoneTwice() {
        ModelDescriptor d = javaWith().variantCheck(TypeNode.ScalarKind.STRING, "is_string($v)")
                .variantCheck(TypeNode.ScalarKind.BYTES, "is_string($v)").scalar(TypeNode.ScalarKind.BYTES, "String")
                .refVariantCheck("$v instanceof {0}").build();
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Collections.<Model.Field>emptyList(), null,
                null, null);
        UnionModel union = new UnionModel(ModelId.of("Any"), null, Arrays.asList(
                new Model.Variant("Variant0", null, STRING, true),
                new Model.Variant("Variant1", null,
                        TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING), true),
                new Model.Variant("Pet", null, new TypeNode.Ref(ModelId.of("Pet"))),
                new Model.Variant("Variant3", null, new TypeNode.ListOf(STRING, false), true)), null, false);
        DecidedModel out = render(graph(pet, union), d, ModelId.of("Any"));
        assertTrue(out.oneOf());
        assertFalse(out.anyOf());
        assertEquals("is_string($v)", out.variants().get(0).check());
        assertTrue(out.variants().get(0).accessor());
        assertFalse(out.variants().get(1).accessor());
        assertEquals("$v instanceof Pet", out.variants().get(2).check());
        assertTrue(out.variants().get(2).accessor());
        assertEquals(null, out.variants().get(3).check());
        assertTrue(out.variants().get(3).list());
        assertTrue(out.variants().get(1).bytes());
        assertTrue(out.hasByteVariants());
    }

    @Test
    void aUnionListedUnderAnyOfIsFlaggedSo() {
        UnionModel union = new UnionModel(ModelId.of("Any"), null,
                Arrays.asList(new Model.Variant("Variant0", null, STRING, true)), null, true);
        DecidedModel out = render(graph(union), java(), ModelId.of("Any"));
        assertTrue(out.anyOf());
        assertFalse(out.oneOf());
    }

    @Test
    void aDiscriminatedBaseListsItsSubtypesWithTheValueTheMappingGivesThem() {
        ObjectModel base = new ObjectModel(ModelId.of("Shape"), null, Arrays.asList(
                field("kind", STRING, Presence.REQUIRED, null)), null, null, "kind", Collections.<String>emptyList(),
                java.util.Set.of(), Map.of("Circle", "round"));
        ObjectModel circle = new ObjectModel(ModelId.of("Circle"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("Shape"), null);
        ObjectModel square = new ObjectModel(ModelId.of("Square"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("Shape"), null);
        DecidedModel out = render(graph(base, circle, square), java(), ModelId.of("Shape"));
        assertEquals(2, out.mappedVariants().size());
        assertEquals("round", out.mappedVariants().get(0).discriminatorValue());
        assertEquals("Square", out.mappedVariants().get(1).discriminatorValue());
        assertTrue(out.hasMappedVariants());
    }
}
