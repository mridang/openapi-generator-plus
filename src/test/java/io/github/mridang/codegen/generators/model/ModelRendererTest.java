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
    void aVariantAlreadyClaimedByAnEarlierUnionIsNotExtendedByASecondOne() {
        ObjectModel dog = new ObjectModel(ModelId.of("Dog"), null, Collections.<Model.Field>emptyList(), null, null, null);
        ObjectModel cat = new ObjectModel(ModelId.of("Cat"), null, Collections.<Model.Field>emptyList(), null, null, null);
        UnionModel first = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(
                new Model.Variant("Dog", "woof", new TypeNode.Ref(ModelId.of("Dog"))),
                new Model.Variant("Cat", "meow", new TypeNode.Ref(ModelId.of("Cat")))), "kind");
        UnionModel second = new UnionModel(ModelId.of("Titled"), null, Arrays.asList(
                new Model.Variant("Dog", "Dog", new TypeNode.Ref(ModelId.of("Dog")))), "kind");
        ModelGraph g = graph(dog, cat, second, first);
        ModelDescriptor extending = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .variantsExtendTheirUnion(true).build();
        assertEquals(java.util.List.of(true, false),
                java.util.List.of(render(g, extending, ModelId.of("Pet")).variantsExtendIt(),
                        render(g, extending, ModelId.of("Titled")).variantsExtendIt()));
        assertFalse(render(g, java(), ModelId.of("Pet")).variantsExtendIt());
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

    @Test
    void aFreeFormMapHeldInAContainerIsTheMapPatternNotTheDeclaredFreeFormType() {
        io.github.mridang.codegen.generators.model.ModelDescriptor d = io.github.mridang.codegen.generators
                .helpers.ModelFixtures.javaBuilder().freeFormObject("object").build();
        TypeNode bag = new TypeNode.MapOf(STRING, true);
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("bags", new TypeNode.ListOf(bag, false), Presence.REQUIRED, null),
                field("bagsByName", new TypeNode.MapOf(bag, false), Presence.REQUIRED, null),
                field("bag", bag, Presence.REQUIRED, null)), null, null, null);
        DecidedModel out = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals("List<Map<String, String>>", out.fields().get(0).typeText());
        assertEquals("Map<String, Map<String, String>>", out.fields().get(1).typeText());
        assertEquals("object", out.fields().get(2).typeText());
    }
}
