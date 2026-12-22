package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.media.Schema;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.ArrayList;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor;
import io.github.mridang.codegen.generators.dart.DartModelDescriptor;
import io.github.mridang.codegen.generators.elixir.ElixirModelDescriptor;
import io.github.mridang.codegen.generators.go.GoModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor;
import io.github.mridang.codegen.generators.node.NodeModelDescriptor;
import io.github.mridang.codegen.generators.php.PhpModelDescriptor;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.ruby.RubyModelDescriptor;
import io.github.mridang.codegen.generators.rust.RustModelDescriptor;
import io.github.mridang.codegen.generators.swift.SwiftModelDescriptor;
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.io.IOException;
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
    void aDefaultOfAStringBackedValueTypeIsWrittenInTheFormTheDescriptorDeclaresForIt() {
        ModelDescriptor forms = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .scalar(TypeNode.ScalarKind.UUID, "UUID")
                .scalar(TypeNode.ScalarKind.TIME, "LocalTime")
                .scalar(TypeNode.ScalarKind.DURATION, "Duration")
                .scalar(TypeNode.ScalarKind.BYTES, "byte[]")
                .scalar(TypeNode.ScalarKind.BINARY, "InputStream")
                .defaultForm(ModelDescriptor.DefaultForm.UUID, "UUID.fromString(\"{0}\")")
                .defaultForm(ModelDescriptor.DefaultForm.TIME, "LocalTime.parse(\"{0}\")")
                .defaultForm(ModelDescriptor.DefaultForm.DURATION, "Duration.parse(\"{0}\")")
                .defaultForm(ModelDescriptor.DefaultForm.BYTES, "Base64.decode(\"{0}\")")
                .defaultForm(ModelDescriptor.DefaultForm.BINARY, "stream(\"{0}\")")
                .build();
        TypeNode.ScalarKind[] kinds = {TypeNode.ScalarKind.UUID, TypeNode.ScalarKind.TIME,
            TypeNode.ScalarKind.DURATION, TypeNode.ScalarKind.BYTES, TypeNode.ScalarKind.BINARY};
        String[] values = {"3f2504e0-4f89-11d3-9a0c-0305e82c3301", "03:04:05", "P1D", "eA==", "x"};
        java.util.List<Model.Field> fields = new java.util.ArrayList<>();
        for (int i = 0; i < kinds.length; i++) {
            fields.add(field("f" + i, TypeNode.Scalar.of(kinds[i], TypeNode.Wire.JSON_STRING), Presence.OPTIONAL,
                    Literal.of(Literal.Kind.STRING, values[i])));
        }
        DecidedModel d = render(graph(new ObjectModel(ModelId.of("Pet"), null, fields, null, null, null)), forms,
                ModelId.of("Pet"));
        assertEquals("UUID.fromString(\"3f2504e0-4f89-11d3-9a0c-0305e82c3301\")", d.fields().get(0).defaultText());
        assertEquals("LocalTime.parse(\"03:04:05\")", d.fields().get(1).defaultText());
        assertEquals("Duration.parse(\"P1D\")", d.fields().get(2).defaultText());
        assertEquals("Base64.decode(\"eA==\")", d.fields().get(3).defaultText());
        assertEquals("stream(\"x\")", d.fields().get(4).defaultText());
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
                .unionOwnsVariants(true).build();
        assertEquals(java.util.List.of(true, false),
                java.util.List.of(render(g, extending, ModelId.of("Pet")).variantsExtendIt(),
                        render(g, extending, ModelId.of("Titled")).variantsExtendIt()));
        assertFalse(render(g, java(), ModelId.of("Pet")).variantsExtendIt());
    }

    @Test
    void anAnyOfThatStandsAloneIsNotExtendedByItsVariants() {
        ObjectModel dog = new ObjectModel(ModelId.of("Dog"), null, Collections.<Model.Field>emptyList(), null, null, null);
        UnionModel pet = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(
                new Model.Variant("Dog", "woof", new TypeNode.Ref(ModelId.of("Dog")))), "kind", true);
        ModelDescriptor alone = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .unionOwnsVariants(true).inclusiveUnionsStandAlone(true).build();
        assertFalse(render(graph(dog, pet), alone, ModelId.of("Pet")).variantsExtendIt());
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

    private static io.github.mridang.codegen.generators.model.ModelDescriptor aliasing() {
        return io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .aliasesUnionsOfValues(true).build();
    }

    private static ObjectModel object(String name, Model.Field... fields) {
        return new ObjectModel(ModelId.of(name), null, Arrays.asList(fields), null, null, null);
    }

    private static Model.Variant to(String name) {
        return new Model.Variant(name, null, new TypeNode.Ref(ModelId.of(name)));
    }

    @Test
    void aUnionOfClassesIsAClassAndAUnionWithAValueIsAnAliasWhereTheLanguageAliasesThem() {
        UnionModel classes = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(to("Cat")), null);
        UnionModel mixed = new UnionModel(ModelId.of("Mixed"), null,
                Arrays.asList(to("Cat"), new Model.Variant("text", null, STRING)), null);
        ModelGraph g = graph(object("Cat"), classes, mixed);

        assertFalse(render(g, aliasing(), ModelId.of("Pet")).aliasUnion());
        assertTrue(render(g, aliasing(), ModelId.of("Mixed")).aliasUnion());
        assertEquals(Arrays.asList("Cat", "String"), render(g, aliasing(), ModelId.of("Mixed")).aliasTypes());
        assertEquals(true, render(g, aliasing(), ModelId.of("Pet")).variants().get(0).hasClass());
        assertFalse(render(g, java(), ModelId.of("Mixed")).aliasUnion());
    }

    @Test
    void anAliasLeavesOutAMemberThatOnlyLeadsBackToItThroughAliases() {
        UnionModel first = new UnionModel(ModelId.of("First"), null,
                Arrays.asList(to("Second"), new Model.Variant("text", null, STRING)), null);
        UnionModel second = new UnionModel(ModelId.of("Second"), null,
                Arrays.asList(to("First"), new Model.Variant("text", null, STRING)), null);

        assertEquals(Arrays.asList("String"),
                render(graph(first, second), aliasing(), ModelId.of("First")).aliasTypes());
    }

    @Test
    void aDiscriminatedUnionListsEveryMappedValueAndTheOwnValueOfAnUnmappedVariant() {
        java.util.Map<String, ModelId> explicit = new java.util.LinkedHashMap<>();
        explicit.put("puppy", ModelId.of("Dog"));
        explicit.put("hound", ModelId.of("Dog"));
        UnionModel pet = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(
                new Model.Variant("Dog", "hound", new TypeNode.Ref(ModelId.of("Dog"))),
                new Model.Variant("Cat", "Cat", new TypeNode.Ref(ModelId.of("Cat")))), "kind", false, explicit);

        java.util.List<String> entries = new java.util.ArrayList<>();
        for (DecidedModel.Mapping m
                : render(graph(object("Dog"), object("Cat"), pet), java(), ModelId.of("Pet")).discriminatorMapping()) {
            entries.add(m.value() + "=" + m.typeName() + (m.last() ? "." : ""));
        }
        assertEquals(Arrays.asList("Cat=Cat", "hound=Dog", "puppy=Dog."), entries);
    }

    @Test
    void aDocumentLargerThanOnePartRendersEachModelInCanonicalOrder() {
        Model[] models = new Model[1300];
        for (int i = 0; i < models.length; i++) {
            models[i] = object("Model" + (models.length - i), field("id", STRING, Presence.REQUIRED, null));
        }
        ModelGraph g = graph(models);
        Map<ModelId, DecidedModel> out = ModelRenderer.render(g, ModelDecisions.decide(g, java()), java());
        assertEquals(new ArrayList<>(g.models().keySet()), new ArrayList<>(out.keySet()));
        out.forEach((id, view) -> {
            assertEquals(id, view.id());
            assertEquals(id.key(), view.typeName());
            assertEquals(1, view.fields().size());
        });
    }

    @Test
    void everyDiscriminatedUnionOfADocumentNamesTheFilesOfItsOwnVariants() {
        UnionModel pet = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(
                new Model.Variant("Dog", "dog", new TypeNode.Ref(ModelId.of("Dog")))), "kind", false,
                Map.of("dog", ModelId.of("Dog")));
        UnionModel car = new UnionModel(ModelId.of("Vehicle"), null, Arrays.asList(
                new Model.Variant("Car", "car", new TypeNode.Ref(ModelId.of("Car")))), "kind", false,
                Map.of("car", ModelId.of("Car")));
        ModelGraph g = graph(object("Dog"), object("Car"), pet, car);
        Map<ModelId, DecidedModel> out = ModelRenderer.render(g, ModelDecisions.decide(g, java()), java());
        for (String[] pair : new String[][] {{"Pet", "Dog"}, {"Vehicle", "Car"}}) {
            assertEquals(java.util.Objects.requireNonNull(out.get(ModelId.of(pair[1]))).fileName(),
                    java.util.Objects.requireNonNull(out.get(ModelId.of(pair[0])))
                            .discriminatorMapping().get(0).fileName());
        }
    }

    @Test
    void aFieldCarriesTheShapeOfItsValueDownToTheItemsAndTheirNullability() {
        ObjectModel box = object("Box",
                field("rows", new TypeNode.ListOf(new TypeNode.ListOf(new TypeNode.Ref(ModelId.of("Cat")), false),
                        false, true), Presence.OPTIONAL, null),
                field("by_name", new TypeNode.MapOf(STRING, false, true), Presence.OPTIONAL, null));
        DecidedModel d = render(graph(object("Cat"), box), java(), ModelId.of("Box"));

        Shape rows = d.fields().get(0).shape();
        assertTrue(rows.list());
        assertTrue(rows.item().nullable());
        assertTrue(rows.element().object());
        assertEquals("Cat", rows.element().refName());
        assertTrue(d.fields().get(1).shape().map());
        assertTrue(d.fields().get(1).shape().item().nullable());
        assertTrue(d.fields().get(1).renamed());
        assertTrue(d.renamesAny());
    }

    @Test
    void aPasswordFieldIsReportedByTheModel() {
        TypeNode secret = TypeNode.Scalar.ofFormat(TypeNode.ScalarKind.STRING, TypeNode.Origin.DECLARED,
                TypeNode.Wire.JSON_STRING, "password");
        assertTrue(render(graph(object("Login", field("secret", secret, Presence.OPTIONAL, null))), java(),
                ModelId.of("Login")).hasPassword());
        assertFalse(render(graph(object("Open", field("name", STRING, Presence.OPTIONAL, null))), java(),
                ModelId.of("Open")).hasPassword());
    }

    @Test
    void typedAdditionalPropertiesCarryTheShapeOfTheirValues() {
        ObjectModel bag = new ObjectModel(ModelId.of("Bag"), null, Collections.<Model.Field>emptyList(), STRING,
                null, null);
        assertTrue(render(graph(bag), java(), ModelId.of("Bag")).additionalShape().text());
        assertEquals(null, render(graph(object("Cat")), java(), ModelId.of("Cat")).additionalShape());
    }

    @Test
    void aModelWithASecretOrExtraPropertiesNeedsAWrittenEquality() {
        TypeNode secret = TypeNode.Scalar.ofFormat(TypeNode.ScalarKind.STRING, TypeNode.Origin.DECLARED,
                TypeNode.Wire.JSON_STRING, "password");
        ObjectModel bag = new ObjectModel(ModelId.of("Bag"), null, Collections.<Model.Field>emptyList(), STRING,
                null, null);
        assertTrue(render(graph(bag), java(), ModelId.of("Bag")).writtenEquality());
        assertTrue(render(graph(object("Login", new Model.Field("secret", secret,
                        Presence.OPTIONAL, null, false, false, false, null, true))),
                io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor.DESCRIPTOR, ModelId.of("Login"))
                .writtenEquality());
        assertFalse(render(graph(object("Open", field("name", STRING, Presence.OPTIONAL, null))), java(),
                ModelId.of("Open")).writtenEquality());
    }

    @Test
    void onlyAFieldOfAnInlineEnumDeclaresIt() {
        EnumModel named = new EnumModel(ModelId.of("Colour"), null,
                Collections.singletonList(new Model.Member("red")), null, Literal.Kind.STRING, false);
        ModelId inline = ModelId.inline(ModelId.of("Cat"), "size");
        EnumModel size = new EnumModel(inline, null,
                Collections.singletonList(new Model.Member("big")), null, Literal.Kind.STRING, false);
        DecidedModel cat = render(graph(named, size, object("Cat",
                field("colour", new TypeNode.Ref(ModelId.of("Colour")), Presence.OPTIONAL, null),
                field("size", new TypeNode.Ref(inline), Presence.OPTIONAL, null),
                field("name", STRING, Presence.OPTIONAL, null))), java(), ModelId.of("Cat"));

        assertFalse(cat.fields().get(0).declaresEnum());
        assertTrue(cat.fields().get(1).declaresEnum());
        assertFalse(cat.fields().get(2).declaresEnum());
    }

    @Test
    void anInheritedFieldIsDeclaredAgainOnlyToTakeADefault() {
        DecidedModel.Field plain = render(graph(object("Cat", field("name", STRING, Presence.OPTIONAL, null))),
                java(), ModelId.of("Cat")).fields().get(0);

        assertTrue(plain.redeclared());
        assertFalse(plain.withInherited().redeclared());
        assertTrue(plain.withInherited().withDefault("\"x\"").redeclared());
    }

    @Test
    void aFreeFormUnionVariantIsListedToADecoderAsTheAnyType() {
        UnionModel choice = new UnionModel(ModelId.of("Choice"), null, Arrays.asList(
                new Model.Variant("free", null, new TypeNode.MapOf(
                        TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_STRING), true)),
                new Model.Variant("text", null, STRING)), null);
        java.util.List<DecidedModel.Variant> variants =
                render(graph(choice), java(), ModelId.of("Choice")).variants();

        assertEquals(java().scalarText(TypeNode.ScalarKind.ANY), variants.get(0).schemaText());
        assertEquals("String", variants.get(1).schemaText());
    }

    @Test
    void aNumberEnumIsShapedAsAnEnumAndNotAsADecimal() {
        EnumModel ratio = new EnumModel(ModelId.of("Ratio"), null,
                Collections.singletonList(new Model.Member("1.5")), null, Literal.Kind.FLOAT64, true);
        Shape shape = render(graph(ratio, object("Flags",
                        field("ratio", new TypeNode.Ref(ModelId.of("Ratio")), Presence.OPTIONAL, null))),
                java(), ModelId.of("Flags")).fields().get(0).shape();

        assertTrue(shape.enumeration());
        assertFalse(shape.decimal());
    }

    @Test
    void aReferenceToATupleModelIsShapedAsATupleAndNotAsAnObject() {
        ObjectModel point = new ObjectModel(ModelId.of("Point"), null, Collections.<Model.Field>emptyList(), null,
                null, null, Collections.<String>emptyList(), Collections.<String>emptySet(),
                Collections.<String, ModelId>emptyMap(), false, true);
        Shape shape = render(graph(point, object("Pin",
                        field("at", new TypeNode.Ref(ModelId.of("Point")), Presence.OPTIONAL, null))),
                java(), ModelId.of("Pin")).fields().get(0).shape();

        assertTrue(shape.tuple());
        assertFalse(shape.object());
        assertTrue(render(graph(point), java(), ModelId.of("Point")).positional());
    }

    @Test
    void aUnionWhoseDiscriminatorMapsNoValueListsNone() {
        UnionModel pet = new UnionModel(ModelId.of("Pet"), null, Arrays.asList(
                new Model.Variant("Dog", "Dog", new TypeNode.Ref(ModelId.of("Dog")))), "kind");

        assertTrue(render(graph(object("Dog"), pet), java(), ModelId.of("Pet")).discriminatorMapping().isEmpty());
    }

    private static Map<String, Schema<?>> discriminated(Map<String, String> mapping) {
        Map<String, Schema<?>> tag = new java.util.LinkedHashMap<>();
        tag.put("kind", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null));
        Map<String, Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Cat", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(tag));
        components.put("Dog", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(tag));
        Schema<?> pet = io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf("kind",
                io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Cat"),
                io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Dog"));
        if (!mapping.isEmpty()) {
            pet.getDiscriminator().setMapping(mapping);
        }
        components.put("Pet", pet);
        return components;
    }

    @Test
    void aDiscriminatorThatMapsNoVariantPicksNoneByMapping() {
        DecidedModel pet = SharedModelGenerator.generate(discriminated(Map.of()), java()).models().get(ModelId.of("Pet"));
        assertFalse(pet.discriminatedByMapping());
        assertFalse(pet.mapped());
    }

    @Test
    void aDiscriminatorWithAMappingPicksTheVariantByIt() {
        DecidedModel pet = SharedModelGenerator.generate(
                discriminated(Map.of("cat", "#/components/schemas/Cat")), java()).models().get(ModelId.of("Pet"));
        assertTrue(pet.discriminatedByMapping());
        assertTrue(pet.mapped());
        assertEquals(null, pet.discriminatorDefault());
    }

    @Test
    void aMappedValueOfAVariantThatIsNoModelIsKeptAsAPlainMapping() {
        Map<String, Schema<?>> components = discriminated(Map.of(
                "cat", "#/components/schemas/Cat", "bare", "#/components/schemas/Bare"));
        Schema<?> bare = io.github.mridang.codegen.generators.helpers.ModelFixtures.object(new java.util.LinkedHashMap<>());
        bare.setAdditionalProperties(false);
        components.put("Bare", bare);
        @SuppressWarnings("rawtypes")
        List<Schema> alternatives = new ArrayList<>();
        alternatives.add(io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Cat"));
        alternatives.add(io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Bare"));
        components.get("Pet").setOneOf(alternatives);

        DecidedModel pet = SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));

        assertEquals(List.of("cat"), pet.discriminatorMapping().stream().map(DecidedModel.Mapping::value)
                .collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of("bare"), pet.plainMapping().stream().map(DecidedModel.Mapping::value)
                .collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of("bare", "cat"), pet.allMapping().stream().map(DecidedModel.Mapping::value)
                .collect(java.util.stream.Collectors.toList()));
        assertTrue(pet.allMapping().get(1).last());
        assertFalse(pet.allMapping().get(0).last());
        assertTrue(pet.allMapping().get(0).plain());
        assertFalse(pet.allMapping().get(1).plain());
        assertFalse(pet.discriminatorMapping().get(0).plain());
    }

    @Test
    void aDefaultMappingIsTheVariantAnUnlistedValueFallsBackTo() {
        PipelineInput input = new PipelineInput(w -> w, Map.of(), java.util.Set.of(), Map.of(),
                java.util.function.UnaryOperator.identity(), Map.of("Pet", "Dog"));
        DecidedModel pet = SharedModelGenerator.generate(discriminated(Map.of()), java(), input).models().get(ModelId.of("Pet"));
        assertTrue(pet.discriminatedByMapping());
        assertFalse(pet.mapped());
        assertEquals("Dog", pet.discriminatorDefault());
    }

    private static Map<ModelId, DecidedModel> annotated(Model... models) {
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .scalar(TypeNode.ScalarKind.UUID, "String")
                .annotations("{module}.{0}.t()", "{0}.t()", ":{0}", " | ")
                .runtimeScalar(TypeNode.ScalarKind.UUID, "UUID")
                .build();
        ModelGraph g = graph(models);
        return ModelRenderer.render(g, ModelDecisions.decide(g, d), d, Map.of("moduleName", "Api"), Map.of());
    }

    @Test
    void anAnnotationNamesAModelThroughTheModuleWithThePresenceCellApplied() {
        ObjectModel tag = new ObjectModel(ModelId.of("Tag"), null, Collections.<Model.Field>emptyList(), null,
                null, null);
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("tags", new TypeNode.ListOf(new TypeNode.Ref(ModelId.of("Tag")), false),
                        Presence.REQUIRED_NULLABLE, null),
                field("id", TypeNode.Scalar.of(TypeNode.ScalarKind.UUID, TypeNode.Wire.JSON_STRING),
                        Presence.REQUIRED, null)), null, null, null);
        DecidedModel d = annotated(tag, pet).get(ModelId.of("Pet"));
        assertEquals("@Nullable List<Api.Tag.t()>", d.fields().get(0).typespec());
        assertEquals("List<Tag>", d.fields().get(0).runtimeType());
        assertEquals("String", d.fields().get(1).typespec());
        assertEquals("UUID", d.fields().get(1).runtimeType());
    }

    @Test
    void anInlineEnumInAContainerIsAnnotatedByItsMembersAndOpensTheContainerAroundItsDescriptor() {
        ModelId inline = ModelId.inline(ModelId.of("Pet"), "moods");
        EnumModel mood = new EnumModel(inline, null,
                Arrays.asList(new Model.Member("on"), new Model.Member("off")), null);
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("moods", new TypeNode.ListOf(new TypeNode.Ref(inline), false), Presence.REQUIRED, null),
                field("mood", new TypeNode.Ref(inline), Presence.REQUIRED, null)), null, null, null);
        DecidedModel d = annotated(pet, mood).get(ModelId.of("Pet"));
        DecidedModel.Field many = d.fields().get(0);
        assertEquals("List<:ON | :OFF>", many.typespec());
        assertEquals("List<", many.runtimeOpen());
        assertEquals(">", many.runtimeClose());
        assertEquals(d.fields().get(1).inlineEnum(), many.inlineEnum());
        assertEquals("", d.fields().get(1).runtimeOpen());
    }

    @Test
    void theDiscriminatorOfAVariantIsEnforcedAlthoughItHasADefault() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("kind", STRING, Presence.REQUIRED, Literal.of(Literal.Kind.STRING, "cat")),
                field("name", STRING, Presence.REQUIRED, null),
                field("nick", STRING, Presence.REQUIRED_NULLABLE, null)), null, null, null);
        DecidedModel d = render(graph(pet), java(), ModelId.of("Pet"));
        assertEquals(Arrays.asList("name", "nick"),
                d.enforcedFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
        assertEquals("kind", d.structFields().get(2).name());
        assertEquals(Arrays.asList("name"), d.requiredValueFields().stream().map(DecidedModel.Field::name)
                .collect(java.util.stream.Collectors.toList()));
        DecidedModel marked = d.withFields(Arrays.asList(d.fields().get(0).asDiscriminator(), d.fields().get(1),
                d.fields().get(2)));
        assertEquals(3, marked.enforcedFields().size());
    }

    @Test
    void aRequiredConstantIsEnforcedAlthoughItHasADefault() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("kind", STRING, Presence.REQUIRED, Literal.of(Literal.Kind.STRING, "cat")).asConstant(),
                field("size", STRING, Presence.REQUIRED, Literal.of(Literal.Kind.STRING, "big"))), null, null, null);
        DecidedModel d = render(graph(pet), java(), ModelId.of("Pet"));
        assertEquals(Arrays.asList("kind"),
                d.enforcedFields().stream().map(DecidedModel.Field::name).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aNumberWithNoFormatDefaultsToAFloatLiteralWhereTheNumberTypeIsTheDouble() {
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .scalar(TypeNode.ScalarKind.NUMBER, "Double")
                .scalar(TypeNode.ScalarKind.FLOAT64, "Double")
                .literal(Literal.Kind.FLOAT64, "{0}d")
                .literal(Literal.Kind.DECIMAL, "new BigDecimal({0})")
                .build();
        TypeNode unformatted = TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Origin.UNFORMATTED_NUMBER,
                TypeNode.Wire.JSON_NUMBER);
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Collections.singletonList(
                field("fee", unformatted, Presence.OPTIONAL, Literal.of(Literal.Kind.DECIMAL, "0.5"))),
                null, null, null);
        assertEquals("0.5d", render(graph(pet), d, ModelId.of("Pet")).fields().get(0).defaultText());
    }
    @Test
    void aModelDeclaresItsOwnInlineEnumsWithoutNestingThem() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                Map.of("status", io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf("on", "off"))));
        ModelDescriptor owning = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .inlineEnumTypeSuffix("Enum").declaresInlineEnumsInOwner(true).build();
        ModelGraph g = ModelResolver.resolve(c);
        DecidedModel view = ModelRenderer.render(g, ModelDecisions.decide(g, owning), owning, Map.of())
                .get(ModelId.of("Pet"));
        assertEquals(List.of("PetStatusEnum"),
                view.nestedEnums().stream().map(DecidedModel::typeName).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aUniqueListOfAnItemTheSetCannotHoldPrintsAsAList() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), null, Arrays.asList(
                field("weights", new TypeNode.ListOf(
                        TypeNode.Scalar.of(TypeNode.ScalarKind.FLOAT64, TypeNode.Wire.JSON_NUMBER), true),
                        Presence.REQUIRED, null),
                field("names", new TypeNode.ListOf(STRING, true), Presence.REQUIRED, null)), null, null, null);
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .unhashable(java.util.Set.of(TypeNode.ScalarKind.FLOAT64),
                        java.util.Set.of(ModelDescriptor.Container.SET))
                .set("Set<{0}>")
                .build();
        DecidedModel view = render(graph(pet), d, ModelId.of("Pet"));
        assertEquals("List<Double>", view.fields().get(0).typeText());
        assertTrue(view.fields().get(0).shape().uniqueAsList());
        assertFalse(view.fields().get(1).shape().uniqueAsList());
        assertEquals("Set<String>", view.fields().get(1).typeText());
    }

    @Test
    void aMappingValueSelectsTheVariantThatBoxesItsType() {
        ObjectModel leaf = new ObjectModel(ModelId.of("Leaf"), null, Collections.<Model.Field>emptyList(), null, null,
                null);
        ObjectModel branch = new ObjectModel(ModelId.of("Branch"), null, Collections.singletonList(
                field("child", new TypeNode.Ref(ModelId.of("Node")), Presence.REQUIRED, null)), null, null, null);
        UnionModel node = new UnionModel(ModelId.of("Node"), null, Arrays.asList(
                new Model.Variant("Leaf", "leaf", new TypeNode.Ref(ModelId.of("Leaf"))),
                new Model.Variant("Branch", "branch", new TypeNode.Ref(ModelId.of("Branch")))), "kind", false,
                Map.of("b", ModelId.of("Branch")));
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .boxing(ModelDescriptor.Boxing.INDIRECTION, "Box<{0}>")
                .boxesUnionVariants(true)
                .build();
        DecidedModel view = render(graph(leaf, branch, node), d, ModelId.of("Node"));
        assertEquals(Arrays.asList("b=Box<Branch>", "leaf=Leaf"), view.discriminatorMapping().stream()
                .map(m -> m.value() + "=" + m.variantType())
                .collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aDiscriminatedBaseWithSubtypesNamesModelsAndALoneObjectNamesNone() {
        ObjectModel base = new ObjectModel(ModelId.of("Base"), null, Collections.<Model.Field>emptyList(), null, null,
                "kind");
        ObjectModel child = new ObjectModel(ModelId.of("Child"), null, Collections.<Model.Field>emptyList(), null,
                ModelId.of("Base"), null);
        ObjectModel lone = new ObjectModel(ModelId.of("Lone"), null, Collections.<Model.Field>emptyList(), null, null,
                null);
        assertTrue(render(graph(base, child), java(), ModelId.of("Base")).namesModels());
        assertFalse(render(graph(lone), java(), ModelId.of("Lone")).namesModels());
    }

    @Test
    void aVariantThatIsItsOwnUnionIsBoxed() {
        UnionModel loop = new UnionModel(ModelId.of("Loop"), null, Arrays.asList(
                new Model.Variant("Loop", null, new TypeNode.Ref(ModelId.of("Loop"))),
                new Model.Variant("String", null, STRING)), null);
        ModelDescriptor d = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .boxing(ModelDescriptor.Boxing.INDIRECTION, "Box<{0}>")
                .boxesUnionVariants(true)
                .build();
        DecidedModel view = render(graph(loop), d, ModelId.of("Loop"));
        assertEquals("Box<Loop>", view.variants().get(0).typeText());
        assertEquals("String", view.variants().get(1).typeText());
    }


    @Test
    void theAnyTypeCarriesItsAnnotationInAFieldAndInTheValuesOfAFreeFormMap() {
        TypeNode any = TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_STRING);
        ObjectModel holder = object("Holder", field("one", any, Presence.REQUIRED, null),
                field("bag", new TypeNode.MapOf(any, true), Presence.REQUIRED, null));

        DecidedModel d = render(graph(holder),
                io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor.DESCRIPTOR, ModelId.of("Holder"));

        assertEquals("@Contextual Any?", d.fields().get(0).typeText());
        assertEquals("Map<String, @Contextual Any>", d.fields().get(1).typeText());
    }

    @Test
    void aVariantSaysWhetherItHoldsRawBytesOrAnyValue() {
        TypeNode bytes = TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING);
        TypeNode any = TypeNode.Scalar.of(TypeNode.ScalarKind.ANY, TypeNode.Wire.JSON_STRING);
        UnionModel choice = new UnionModel(ModelId.of("Choice"), null, Arrays.asList(
                new Model.Variant("blob", null, bytes),
                new Model.Variant("bag", null, new TypeNode.MapOf(any, false))), null);

        DecidedModel d = render(graph(choice),
                io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor.DESCRIPTOR, ModelId.of("Choice"));

        assertTrue(d.variants().get(0).rawBytes());
        assertFalse(d.variants().get(0).untyped());
        assertFalse(d.variants().get(1).rawBytes());
        assertTrue(d.variants().get(1).untyped());
    }

    @Test
    void anOpenObjectSaysWhetherAnExtraValueMayBeNull() {
        ObjectModel plain = new ObjectModel(ModelId.of("Plain"), null, Collections.<Model.Field>emptyList(), STRING,
                null, null);
        ObjectModel nullable = new ObjectModel(ModelId.of("Loose"), null, Collections.<Model.Field>emptyList(),
                STRING, null, null, List.of(), java.util.Set.of(), Map.of(), true);
        io.github.mridang.codegen.generators.model.ModelDescriptor kotlin =
                io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor.DESCRIPTOR;

        assertFalse(render(graph(plain), kotlin, ModelId.of("Plain")).additionalNullable());
        assertTrue(render(graph(nullable), kotlin, ModelId.of("Loose")).additionalNullable());
    }

    private static DecidedModel holderOfEnums(ModelDescriptor descriptor) {
        java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> props = new java.util.LinkedHashMap<>();
        io.swagger.v3.oas.models.media.Schema<?> mode = io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf("low", "high");
        io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault(mode, "low");
        props.put("mode", mode);
        props.put("modes", io.github.mridang.codegen.generators.helpers.ModelFixtures.array(io.github.mridang.codegen.generators.helpers.ModelFixtures.array(io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf("low", "high"))));
        props.put("name", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null));
        java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Pet", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(props));
        return SharedModelGenerator.generate(components, descriptor).models().get(ModelId.of("Pet"));
    }

    @Test
    void aNestedEnumDefaultAndTypeUseTheNestingSeparatorAndItsOwnModelWhenAsked() {
        ModelDescriptor qualified = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .nestsInlineEnums(true).inlineEnumName("{0}Enum")
                .nestingSeparator("::").qualifiesOwnNestedTypes(true).enumDefaultIsMember(true).build();
        DecidedModel pet = holderOfEnums(qualified);
        String type = pet.fields().get(0).typeText();
        assertTrue(type.startsWith("Pet::"), type);
        assertEquals("Pet::ModeEnum", type);
        assertEquals("ModeEnum::LOW", pet.fields().get(0).defaultText());

        DecidedModel unqualified = holderOfEnums(io.github.mridang.codegen.generators.helpers.ModelFixtures.java());
        assertFalse(unqualified.fields().get(0).typeText().contains("::"));
    }

    @Test
    void theStoredTypeOfAFieldReadsEachEnumAsItsRawType() {
        DecidedModel pet = holderOfEnums(io.github.mridang.codegen.generators.helpers.ModelFixtures.java());
        assertEquals("String", pet.fields().get(0).storedTypeText());
        assertEquals("List<List<String>>", pet.fields().get(1).storedTypeText());
        assertEquals(pet.fields().get(2).typeText(), pet.fields().get(2).storedTypeText());
    }

    @Test
    void variantsOfOneTypeAreNumberedInDeclarationOrder() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Code", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null));
        components.put("Id", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(null,
                io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null),
                io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Code")));
        List<DecidedModel.Variant> variants = SharedModelGenerator.generate(components, java())
                .models().get(ModelId.of("Id")).variants();
        assertEquals("String", variants.get(0).distinctTypeText());
        assertEquals("String2", variants.get(1).distinctTypeText());
    }

    @Test
    void anOptionalRecursiveGoFieldHoldsTheUnboxedValueBehindItsPointer() {
        ObjectModel node = object("Node",
                field("next", new TypeNode.Ref(ModelId.of("Node")), Presence.OPTIONAL, null),
                field("self", new TypeNode.Ref(ModelId.of("Node")), Presence.REQUIRED, null));
        DecidedModel view = render(graph(node), io.github.mridang.codegen.generators.go.GoModelDescriptor.DESCRIPTOR,
                ModelId.of("Node"));
        assertEquals("*Node", view.fields().get(0).typeText());
        assertEquals("Node", view.fields().get(0).valueTypeText());
        assertEquals("*Node", view.fields().get(1).typeText());
        assertEquals("*Node", view.fields().get(1).valueTypeText());
    }

    @Test
    void aDefaultThatBuildsAValueIsDeferredAndAScalarOneIsNot() {
        ObjectModel pet = new ObjectModel(ModelId.of("Pet"), "", Arrays.asList(
                field("size", STRING, Presence.OPTIONAL, Literal.of(Literal.Kind.STRING, "s")),
                field("born", TypeNode.Scalar.of(TypeNode.ScalarKind.DATE, TypeNode.Wire.JSON_STRING),
                        Presence.OPTIONAL, Literal.of(Literal.Kind.STRING, "2020-01-01"))), null, null, null);
        DecidedModel view = render(graph(pet), io.github.mridang.codegen.generators.python.PythonModelDescriptor.DESCRIPTOR, ModelId.of("Pet"));
        assertEquals(false, view.fields().get(0).deferredDefault());
        assertEquals(true, view.fields().get(1).deferredDefault());
    }

    @Test
    void anObjectThatComposesABaseNamesTheFileOfItsParent() {
        ObjectModel base = new ObjectModel(ModelId.of("BaseThing"), "", Arrays.asList(
                field("kind", STRING, Presence.REQUIRED, null)), null, null, "kind");
        ObjectModel child = new ObjectModel(ModelId.of("Child"), "", Arrays.asList(
                field("kind", STRING, Presence.REQUIRED, null)), null, ModelId.of("BaseThing"), null);
        ModelGraph g = graph(base, child);
        assertEquals("base_thing", render(g, io.github.mridang.codegen.generators.python.PythonModelDescriptor.DESCRIPTOR, ModelId.of("Child")).parentFile());
        assertEquals(null, render(g, io.github.mridang.codegen.generators.python.PythonModelDescriptor.DESCRIPTOR, ModelId.of("BaseThing")).parentFile());
    }

    private static final ModelDescriptor SWIFT = io.github.mridang.codegen.generators.swift.SwiftModelDescriptor.DESCRIPTOR;

    private static TypeNode scalar(TypeNode.ScalarKind kind) {
        return TypeNode.Scalar.of(kind, TypeNode.Wire.JSON_STRING);
    }

    @Test
    void aDateDefaultOfAFormThatTakesPartsIsBuiltFromThem() {
        ObjectModel pet = object("Pet",
                field("born", scalar(TypeNode.ScalarKind.DATE), Presence.OPTIONAL,
                        Literal.of(Literal.Kind.STRING, "2024-01-02")),
                field("seen", scalar(TypeNode.ScalarKind.DATE_TIME), Presence.OPTIONAL,
                        Literal.of(Literal.Kind.STRING, "2024-01-02T03:04:05Z")),
                field("id", scalar(TypeNode.ScalarKind.UUID), Presence.OPTIONAL,
                        Literal.of(Literal.Kind.STRING, "00000000-0000-0000-0000-000000000000")));
        DecidedModel d = render(graph(pet), SWIFT, ModelId.of("Pet"));
        assertEquals("DateComponents(year: 2024, month: 1, day: 2)", d.fields().get(0).defaultText());
        assertEquals("Date(timeIntervalSince1970: 1704164645)", d.fields().get(1).defaultText());
        assertEquals("UUID(uuid: (0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0))", d.fields().get(2).defaultText());
    }

    @Test
    void datesAndTimesInListsAndMapsAreTemporalButNotInSets() {
        TypeNode date = scalar(TypeNode.ScalarKind.DATE);
        ObjectModel pet = object("Pet",
                field("nested", new TypeNode.ListOf(new TypeNode.ListOf(date, false), false), Presence.REQUIRED, null),
                field("byKey", new TypeNode.MapOf(date, false), Presence.REQUIRED, null),
                field("unique", new TypeNode.ListOf(date, true), Presence.REQUIRED, null),
                field("name", STRING, Presence.REQUIRED, null));
        DecidedModel d = render(graph(pet), SWIFT, ModelId.of("Pet"));
        assertTrue(d.fields().get(0).holdsTemporal());
        assertTrue(d.fields().get(1).holdsTemporal());
        assertFalse(d.fields().get(2).holdsTemporal());
        assertFalse(d.fields().get(3).holdsTemporal());
    }

    @Test
    void aNumberStoredWiderThanTheWireAllowsNamesItsCheckedReader() {
        ObjectModel pet = object("Pet",
                field("age", TypeNode.Scalar.of(TypeNode.ScalarKind.INT32, TypeNode.Wire.JSON_NUMBER),
                        Presence.REQUIRED, null),
                field("price", TypeNode.Scalar.of(TypeNode.ScalarKind.DECIMAL, TypeNode.Wire.JSON_NUMBER),
                        Presence.REQUIRED, null),
                field("id", TypeNode.Scalar.of(TypeNode.ScalarKind.INT64, TypeNode.Wire.JSON_NUMBER),
                        Presence.REQUIRED, null));
        DecidedModel d = render(graph(pet), SWIFT, ModelId.of("Pet"));
        assertEquals("Int32", d.fields().get(0).checkedNumber());
        assertEquals("DecimalNumber", d.fields().get(1).checkedNumber());
        assertEquals(null, d.fields().get(2).checkedNumber());
    }

    @Test
    void aSwiftTupleFieldListsItsElementSlots() {
        ObjectModel point = new ObjectModel(ModelId.of("Point"), null,
                java.util.List.of(field("x", scalar(TypeNode.ScalarKind.STRING), Presence.REQUIRED, null),
                        field("y", scalar(TypeNode.ScalarKind.BOOL), Presence.REQUIRED, null)),
                null, null, null, Collections.<String>emptyList(), Collections.<String>emptySet(),
                Collections.<String, ModelId>emptyMap(), false, true);
        DecidedModel.Field at = render(graph(point, object("Pin",
                        field("at", new TypeNode.Ref(ModelId.of("Point")), Presence.REQUIRED, null))),
                SWIFT, ModelId.of("Pin")).fields().get(0);
        assertEquals(2, at.tupleArity());
        assertEquals(java.util.List.of("0", "1"), at.tupleSlots());
    }

    @Test
    void aSwiftIntegerWithNoFormatIsInt64AndIsNotReadAs32Bits() {
        ObjectModel pet = object("Pet", field("id", TypeNode.Scalar.of(TypeNode.ScalarKind.INT64,
                TypeNode.Origin.UNFORMATTED_INTEGER, TypeNode.Wire.JSON_NUMBER), Presence.REQUIRED, null));
        DecidedModel.Field id = render(graph(pet), SWIFT, ModelId.of("Pet")).fields().get(0);
        assertEquals("Int64", id.typeText());
        assertEquals(null, id.checkedNumber());
    }

    @Test
    void theRequiredFieldsComeFirstEachGroupInDeclaredOrder() {
        ObjectModel pet = object("Pet",
                field("nick", STRING, Presence.OPTIONAL, null),
                field("kind", STRING, Presence.REQUIRED, Literal.of(Literal.Kind.STRING, "cat")),
                field("name", STRING, Presence.REQUIRED, null));
        DecidedModel d = render(graph(pet), SWIFT, ModelId.of("Pet"));
        assertEquals(Arrays.asList("kind", "name", "nick"),
                d.requiredThenOptional().stream().map(DecidedModel.Field::name)
                        .collect(java.util.stream.Collectors.toList()));
        assertTrue(d.coded());
        assertFalse(d.hasTupleField());
    }

    private static final List<ModelDescriptor> EVERY_LANGUAGE = Arrays.asList(
            CSharpModelDescriptor.DESCRIPTOR, DartModelDescriptor.DESCRIPTOR, ElixirModelDescriptor.DESCRIPTOR,
            GoModelDescriptor.DESCRIPTOR, JavaModelDescriptor.DESCRIPTOR, KotlinModelDescriptor.DESCRIPTOR,
            NodeModelDescriptor.DESCRIPTOR, PhpModelDescriptor.DESCRIPTOR, PythonModelDescriptor.DESCRIPTOR,
            RubyModelDescriptor.DESCRIPTOR, RustModelDescriptor.DESCRIPTOR, SwiftModelDescriptor.DESCRIPTOR);

    /** Every scalar kind the language declares, in each container and tuple, and a reference to a model. */
    private static List<TypeNode> shapesOf(ModelDescriptor d) {
        List<TypeNode> out = new ArrayList<>();
        TypeNode ref = new TypeNode.Ref(ModelId.of("Pet"));
        for (TypeNode.ScalarKind kind : TypeNode.ScalarKind.values()) {
            if (!d.declaresScalar(kind) && kind.fallback() == null) {
                continue;
            }
            TypeNode scalar = TypeNode.Scalar.of(kind, TypeNode.Wire.JSON_STRING);
            out.add(scalar);
            out.add(new TypeNode.ListOf(scalar, false));
            out.add(new TypeNode.ListOf(scalar, true));
            out.add(new TypeNode.MapOf(scalar));
            if (d.tuplePattern() != null) {
                out.add(new TypeNode.Tuple(Arrays.asList(scalar, ref)));
            }
        }
        out.add(ref);
        out.add(new TypeNode.ListOf(ref, true));
        out.add(new TypeNode.MapOf(ref));
        return out;
    }

    /**
     * The import names the printed text named before the reference existed: the import of every word the text
     * prints, plus the import of every dotted path whose whole spelling is a key of the import table
     * ({@code uuid.UUID}). The old scan split a dotted path at its dots, so it never named those imports; the
     * planner does, and this is the only difference it is allowed to make.
     */
    private static Set<String> textScanImports(String text, ModelDescriptor d) {
        Set<String> out = new TreeSet<>();
        Matcher m = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*").matcher(text);
        while (m.find()) {
            String name = d.importFor().get(m.group());
            if (name != null) {
                out.add(name);
            }
        }
        Matcher dotted = Pattern.compile("(?<![\\w.:\\\\])[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)+").matcher(text);
        while (dotted.find()) {
            String name = d.importFor().get(dotted.group());
            if (name != null) {
                out.add(name);
            }
        }
        return out;
    }

    @Test
    void theReferenceNamesTheSameLibrariesTheTextScanNamedForEveryShapeInEveryLanguage() {
        ModelGraph g = graph(new ObjectModel(ModelId.of("Pet"), null, Collections.<Model.Field>emptyList(),
                null, null, null));
        ImportPlanner.Targets targets = new ImportPlanner.Targets() {
            @Override
            public String name(ModelId id) {
                return id.key();
            }

            @Override
            public String file(ModelId id) {
                return id.key().toLowerCase(java.util.Locale.ROOT);
            }
        };
        for (ModelDescriptor d : EVERY_LANGUAGE) {
            ModelDecisions decisions = ModelDecisions.decide(g, d);
            ImportPlanner planner = new ImportPlanner(d, "pkg", targets);
            for (TypeNode t : shapesOf(d)) {
                TypeRef ref = ModelRenderer.typeRefOf(g, decisions, d, t);
                assertEquals(textScanImports(ref.text(), d), planner.plan(Collections.singletonList(ref)).libraries(),
                        d.language() + " " + ref.text());
            }
        }
    }

    @Test
    void aModelsFileImportsTheOtherModelsItPrintsAndNeverItself() {
        ObjectModel tag = new ObjectModel(ModelId.of("Tag"), null, Collections.<Model.Field>emptyList(), null,
                null, null);
        ObjectModel node = new ObjectModel(ModelId.of("Node"), null, Arrays.asList(
                field("next", new TypeNode.Ref(ModelId.of("Node")), Presence.OPTIONAL, null),
                field("tags", new TypeNode.ListOf(new TypeNode.Ref(ModelId.of("Tag")), false), Presence.OPTIONAL,
                        null)), null, null, null);

        DecidedModel d = render(graph(node, tag), java(), ModelId.of("Node"));

        assertEquals(Collections.singletonList(ModelId.of("Tag")),
                d.typeRefs().stream().flatMap(ref -> ref.models().stream()).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aNumericEnumsFilePrintsItsRawType() {
        EnumModel price = new EnumModel(ModelId.of("Price"), null,
                Collections.singletonList(new Model.Member("1.5")), null, Literal.Kind.DECIMAL, true);

        DecidedModel d = render(graph(price), java(), ModelId.of("Price"));

        assertTrue(d.typeRefs().stream().anyMatch(ref -> ref.identifiers().contains("BigDecimal")));
    }

    @Test
    void theModelsRenderedOnThePoolAreTheOnesASerialRunRenders(@TempDir Path dir) throws IOException {
        assertRendersAsASerialRun(ModelResolver.resolve(ModelFixtures.matrixComponents(dir)), go());
    }

    /** Java nests an inline enum in its model, so the text of a field depends on the model being rendered. */
    @Test
    void theNestedEnumsRenderedOnThePoolAreTheOnesASerialRunRenders() {
        final Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        for (int i = 0; i < 1500; i++) {
            final Map<String, io.swagger.v3.oas.models.media.Schema<?>> fields = new java.util.LinkedHashMap<>();
            fields.put("status", ModelFixtures.enumOf("open", "closed" + i));
            fields.put("states", ModelFixtures.array(ModelFixtures.enumOf("on", "off")));
            fields.put("next", ModelFixtures.ref("Ticket" + (i - i % 10 + (i + 1) % 10)));
            components.put("Ticket" + i, ModelFixtures.object(fields, "status"));
        }
        assertRendersAsASerialRun(ModelResolver.resolve(components, JAVA), JAVA);
    }

    private static final ModelDescriptor JAVA =
            io.github.mridang.codegen.generators.java.JavaModelDescriptor.DESCRIPTOR;

    private static void assertRendersAsASerialRun(ModelGraph g, ModelDescriptor d) {
        assertTrue(g.models().size() > 2048, "models: " + g.models().size());
        final ModelDecisions decisions = ModelDecisions.decide(g, d);
        final String serial =
                GenerationPool.serially(() -> ModelFixtures.describe(ModelRenderer.render(g, decisions, d)));
        for (int run = 0; run < 5; run++) {
            assertEquals(serial, ModelFixtures.describe(ModelRenderer.render(g, decisions, d)));
        }
    }
}
