package io.github.mridang.codegen.generators.csharp;

import io.github.mridang.codegen.generators.model.EnumValueKind;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DecidedTuple;
import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode.ScalarKind;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class CSharpModelDescriptorTest {

    private static final ModelDescriptor CSHARP = CSharpModelDescriptor.DESCRIPTOR;

    private static Map<String, DecidedModel> render(Map<String, Schema<?>> components) {
        Map<String, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, DecidedModel> e : SharedModelGenerator.generate(components, CSHARP)
                .models().entrySet()) {
            out.put(e.getKey().key(), e.getValue());
        }
        return out;
    }

    private static Map<String, Schema<?>> petComponents() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("id", primitive("integer", "int64"));
        props.put("name", string(null));
        props.put("nickname", nullable(string(null)));
        props.put("photoUrls", array(string(null)));
        props.put("scores", map(primitive("integer", "int32")));
        props.put("status", ref("Status"));
        props.put("price", withDefault(primitive("number", "decimal"), 1.5));
        props.put("born", primitive("string", "date"));
        props.put("token", primitive("string", "uuid"));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props, "id", "name", "nickname"));
        c.put("Status", enumOf("available", "sold"));
        return c;
    }

    private static List<String> fields(DecidedModel model) {
        List<String> out = new ArrayList<>();
        for (DecidedModel.Field f : model.fields()) {
            out.add(f.typeText() + " " + f.name() + (f.defaultText() == null ? "" : " = " + f.defaultText()));
        }
        return out;
    }

    @Test
    void spellsEveryFieldOfAnObjectWithItsPresence() {
        assertEquals(List.of(
                "long Id",
                "string Name",
                "string? Nickname",
                "List<string>? PhotoUrls",
                "Dictionary<string, int>? Scores",
                "Status? Status",
                "decimal? Price = 1.5m",
                "DateOnly? Born",
                "Guid? Token"), fields(render(petComponents()).get("Pet")));
    }

    @Test
    void namesAndQuotesEveryEnumMember() {
        DecidedModel status = render(petComponents()).get("Status");
        List<String> members = new ArrayList<>();
        for (DecidedModel.Member m : status.members()) {
            members.add(m.name() + "=" + m.literal());
        }
        assertEquals(List.of("Available=\"available\"", "Sold=\"sold\""), members);
    }

    @Test
    void writesEachModelToItsOwnFileUnderThePackage() {
        assertEquals("{sourceFolder}/{packagePath}/{modelPackage}/Pet.cs",
                render(petComponents()).get("Pet").path());
    }

    @Test
    void theScalarTextsAreTheCSharpKeywordsAndValueTypes() {
        assertEquals(List.of("int", "long", "double", "bool", "string", "Guid", "DateTimeOffset"),
                List.of(CSHARP.scalarText(ScalarKind.INT32), CSHARP.scalarText(ScalarKind.INT64),
                        CSHARP.scalarText(ScalarKind.FLOAT64), CSHARP.scalarText(ScalarKind.BOOL),
                        CSHARP.scalarText(ScalarKind.STRING), CSHARP.scalarText(ScalarKind.UUID),
                        CSHARP.scalarText(ScalarKind.DATE_TIME)));
    }

    @Test
    void aPropertyMayNotShareTheNameOfItsModel() {
        assertFalse(CSHARP.memberMayShareTypeName());
    }

    @Test
    void aPascalCaseFieldNamedLikeAKeywordKeepsItsName() {
        assertFalse(CSHARP.escapes(CasingKind.FIELD));
    }

    @Test
    void theShadowableBuiltinsAreQualifiedGlobally() {
        assertEquals(Map.of(
                "Task", "global::System.Threading.Tasks.Task",
                "Stream", "global::System.IO.Stream",
                "Uri", "global::System.Uri",
                "File", "global::System.IO.File",
                "Type", "global::System.Type",
                "Thread", "global::System.Threading.Thread",
                "Environment", "global::System.Environment"), CSHARP.qualifiedBuiltins());
    }

    @Test
    void theObjectMembersCloneHashCodeAndTheSystemNamespaceAreReservedMemberNames() {
        assertEquals(Set.of("ToString", "Equals", "GetHashCode", "GetType", "MemberwiseClone", "Finalize",
                "Clone", "HashCode", "System"), CSHARP.reservedMembers());
    }

    @Test
    void aPropertyNamedMatchIsRenamedOnlyInAVariantOfADiscriminatedUnion() {
        final java.util.Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        for (final String name : java.util.List.of("Cat", "Query")) {
            components.put(name, object(java.util.Map.of(
                    "match", primitive("integer", "int64"),
                    "kind", primitive("integer", "int32"))));
        }
        components.put("Animal", oneOf("kind", ref("Cat")));
        final java.util.Map<ModelId, DecidedModel> models =
                SharedModelGenerator.generate(components, CSHARP).models();
        assertTrue(propertyNames(models, "Cat").contains("MatchValue"));
        assertTrue(propertyNames(models, "Query").contains("Match"));
    }

    private static java.util.List<String> propertyNames(java.util.Map<ModelId, DecidedModel> models, String model) {
        return java.util.Objects.requireNonNull(models.get(ModelId.of(model))).fields().stream()
                .map(DecidedModel.Field::name)
                .toList();
    }

    @Test
    void aDateDefaultParsesTheIsoTextInvariantly() {
        assertEquals("global::System.DateOnly.Parse(\"2024-01-02\","
                + " global::System.Globalization.CultureInfo.InvariantCulture)",
                CSHARP.defaultLiteral(DefaultForm.DATE, "2024-01-02"));
    }

    @Test
    void aMapDefaultIsATargetTypedNewWithIndexedEntries() {
        String entry = CSHARP.defaultLiteral(DefaultForm.MAP_ENTRY, "\"a\"", "1");
        assertEquals("new() { [\"a\"] = 1 }", CSHARP.defaultLiteral(DefaultForm.MAP, entry));
    }

    @Test
    void aUriDefaultIsASystemUriAndAFloatDefaultTakesTheFloatSuffix() {
        assertEquals(List.of("new global::System.Uri(\"https://x\")", "1.5f", "TypeEnum.Sqs"),
                List.of(CSHARP.defaultLiteral(DefaultForm.URI, "https://x"),
                        ModelDescriptor.fill(CSHARP.literal(Literal.Kind.FLOAT32), "1.5"),
                        CSHARP.defaultLiteral(DefaultForm.DISCRIMINATOR_MEMBER, "TypeEnum", "Sqs")));
    }

    @Test
    void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
        assertEquals("new ReadingLevel((object)\"high\")",
                CSHARP.defaultLiteral(DefaultForm.UNION, "ReadingLevel", "\"high\""));
    }

    @Test
    void aLongLiteralCarriesItsSuffixSoAUnionDefaultBoxesItAsALong() {
        assertEquals("7L", ModelDescriptor.fill(CSHARP.literal(Literal.Kind.INT64), "7"));
        org.junit.jupiter.api.Assertions.assertTrue(CSHARP.unionDefaultScalars().contains(ScalarKind.STRING));
        org.junit.jupiter.api.Assertions.assertFalse(CSHARP.unionDefaultScalars().contains(ScalarKind.BYTES));
    }

    @Test
    void stringDefaultsEscapeControlCharacters() {
        assertEquals("a\\tb\\u0001", CSHARP.escapeString("a\tb\u0001"));
    }

    private static Map<String, Schema<?>> shapes() {
        Schema<?> unique = array(string(null));
        unique.setUniqueItems(true);
        Schema<?> freeForm = new Schema<>();
        freeForm.setType("object");
        Schema<?> anyOf = new Schema<>();
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("tags", unique);
        props.put("file", string("binary"));
        props.put("blob", string("byte"));
        props.put("addr", string("ipv4"));
        props.put("at", string("time"));
        props.put("wait", string("duration"));
        props.put("meta", freeForm);
        props.put("any", anyOf);
        props.put("count", primitive("integer", null));
        props.put("items", array(string(null)));
        props.put("name", string(null));
        props.put("state", enumOf("on", "off"));
        props.put("states", array(enumOf("on", "off")));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Shapes", object(props));
        return c;
    }

    @Test
    void spellsTheNativeFormatsAndTheCollectionKindsTheTemplatesPrint() {
        assertEquals(List.of("HashSet<string>? Tags", "System.IO.Stream? File", "byte[]? Blob",
                "System.Net.IPAddress? Addr", "TimeOnly? At", "TimeSpan? Wait", "object? Meta", "object? Any",
                "long? Count", "List<string>? Items", "string? Name", "StateEnum? State",
                "List<StatesEnum>? States"), fields(render(shapes()).get("Shapes")));
    }

    @Test
    void anInlineEnumIsNamedAfterItsFieldAndIsUniqueOnlyWithinItsOwner() {
        Map<String, Schema<?>> c = shapes();
        Map<String, Schema<?>> other = new LinkedHashMap<>();
        other.put("state", enumOf("a", "b"));
        c.put("Other", object(other));
        Map<String, DecidedModel> models = render(c);
        assertEquals("StateEnum", models.get("Shapes#state").typeName());
        assertEquals("StateEnum", models.get("Other#state").typeName());
        assertEquals("StatesEnum", models.get("Shapes#statesItem").typeName());
    }

    @Test
    void containersBytesAndTheAnyTypeAreComparedStructurallyAndTheRestByTheirType() {
        Map<String, DecidedModel.Equality.Mode> modes = new LinkedHashMap<>();
        for (DecidedModel.Field f : render(shapes()).get("Shapes").fields()) {
            modes.put(f.name(), f.equality().mode());
        }
        DecidedModel.Equality.Mode structural = DecidedModel.Equality.Mode.CONTENT;
        DecidedModel.Equality.Mode plain = DecidedModel.Equality.Mode.DEFAULT;
        assertEquals(List.of(structural, structural, structural, plain, plain, plain, structural, structural, plain,
                structural, plain, plain, structural), new ArrayList<>(modes.values()));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, Schema<?>> presenceComponents() {
        Schema<?> oldRequired = string(null);
        oldRequired.setDeprecated(true);
        Schema<?> oldOptional = string(null);
        oldOptional.setDeprecated(true);
        Schema<?> oldDefaulted = withDefault(string(null), "dog");
        oldDefaulted.setDeprecated(true);
        Schema<?> tuple = new Schema<>();
        tuple.setType("object");
        tuple.addExtension(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE, true);
        Map<String, Schema<?>> items = new LinkedHashMap<>();
        items.put("0", string(null));
        items.put("1", primitive("integer", "int32"));
        tuple.setProperties((Map) items);
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("oldRequired", oldRequired);
        props.put("oldOptional", oldOptional);
        props.put("oldDefaulted", oldDefaulted);
        props.put("name", string(null));
        props.put("born", primitive("string", "date"));
        props.put("tags", array(string(null)));
        props.put("state", ref("Status"));
        props.put("meta", new Schema<>().type("object"));
        props.put("pair", ref("Pair"));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props, "oldRequired", "oldDefaulted", "name", "born", "tags", "state", "meta", "pair"));
        c.put("Status", enumOf("on", "off"));
        c.put("Pair", tuple);
        return c;
    }

    private static DecidedModel.Field field(String name) {
        for (DecidedModel.Field f : render(presenceComponents()).get("Pet").fields()) {
            if (f.name().equals(name)) {
                return f;
            }
        }
        throw new AssertionError(name);
    }

    @Test
    void aDeprecatedRequiredMemberKeepsItsDeprecationInTheDocOnly() {
        assertEquals(List.of(false, true, true),
                List.of(field("OldRequired").obsolete(), field("OldOptional").obsolete(),
                        field("OldDefaulted").obsolete()));
    }

    @Test
    void onlyARequiredNonNullReferenceWithoutADefaultIsGuardedAtDecode() {
        assertEquals(List.of(true, true, false, false, false, false),
                List.of(field("Name").guarded(), field("Tags").guarded(), field("Born").guarded(),
                        field("State").guarded(), field("Pair").guarded(), field("OldDefaulted").guarded()));
    }

    @Test
    void aTupleIsAValueTupleAndAFreeFormObjectIsComparedByContent() {
        assertEquals(List.of("(string, int)", "object"),
                List.of(field("Pair").typeText(), field("Meta").typeText()));
        org.junit.jupiter.api.Assertions.assertTrue(field("Meta").equality().content());
        org.junit.jupiter.api.Assertions.assertTrue(field("Tags").equality().content());
        org.junit.jupiter.api.Assertions.assertFalse(field("Name").equality().content());
    }

    @Test
    void enumWireValuesAreEscapedUnquotedForTheTemplateAndQuotedWhenPrintedWhole() {
        BetterCSharpCodegen codegen = new BetterCSharpCodegen();
        assertEquals("a\\\"b\\n", codegen.toEnumValue("a\"b\n", "String"));
        assertEquals("\"a\\\"b\\n\"",
                codegen.formatEnumLiteral(EnumValueKind.STRING, "a\"b\n"));
    }

    @Test
    void aTupleComponentHasNoModelAndIsDecidedWithItsPositionalTypeAndSamples() {
        SharedModelGenerator.Result result = SharedModelGenerator.generate(presenceComponents(), CSHARP);
        org.junit.jupiter.api.Assertions.assertFalse(result.models().containsKey(ModelId.of("Pair")));
        DecidedTuple pair = result.tuples().get("Pair");
        assertEquals("(string, int)", pair.typeText());
        assertEquals(List.of("\"sample\"", "7"), List.of(pair.items().get(0).sample(), pair.items().get(1).sample()));
        assertEquals(List.of(false, true), List.of(pair.items().get(0).last(), pair.items().get(1).last()));
        org.junit.jupiter.api.Assertions.assertFalse(pair.single());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aTupleOfOneItemIsAValueTupleAndAnItemWithNoSampleLiteralTakesTheDefaultSample() {
        Schema<?> tuple = new Schema<>();
        tuple.setType("object");
        tuple.addExtension(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE, true);
        Map<String, Schema<?>> items = new LinkedHashMap<>();
        items.put("0", array(string(null)));
        tuple.setProperties((Map) items);
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Solo", tuple);
        DecidedTuple solo = SharedModelGenerator.generate(c, CSHARP).tuples().get("Solo");
        assertEquals("ValueTuple<List<string>>", solo.typeText());
        assertEquals("default(List<string>)", solo.items().get(0).sample());
        org.junit.jupiter.api.Assertions.assertTrue(solo.single());
    }

    private static Map<String, Schema<?>> props(Object... kv) {
        Map<String, Schema<?>> out = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            out.put((String) kv[i], (Schema<?>) kv[i + 1]);
        }
        return out;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aDiscriminatedUnionOwnsItsVariantsOnlyWhenItCanClaimAllOfThem() {
        Schema<?> food = object(props("kind", string(null), "name", string(null)), "kind");
        food.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("kind"));
        Schema<Object> dry = new Schema<>();
        dry.setAllOf(new ArrayList<Schema>(List.of((Schema) ref("Food"), (Schema) object(props("fat", string(null))))));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Food", food);
        c.put("Dry", dry);
        c.put("Wet", object(props("kind", string(null), "water", string(null)), "kind"));
        c.put("Either", oneOf("kind", ref("Dry"), ref("Wet")));
        c.put("Left", object(props("kind", string(null)), "kind"));
        c.put("Right", object(props("kind", string(null)), "kind"));
        c.put("Both", oneOf("kind", ref("Left"), ref("Right")));
        Map<String, DecidedModel> out = render(c);
        assertEquals(null, out.get("Either").discriminator());
        assertEquals(List.of(false, false), List.of(out.get("Either").variants().get(0).derived(),
                out.get("Either").variants().get(1).derived()));
        assertEquals("kind", out.get("Both").discriminator());
        assertEquals(List.of(true, true), List.of(out.get("Both").variants().get(0).derived(),
                out.get("Both").variants().get(1).derived()));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void anAnyOfIsNotTheParentOfItsVariantsButAOneOfIs() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Text", object(props("type", string(null), "text", string(null)), "type"));
        c.put("Lines", object(props("type", string(null), "lines", array(string(null))), "type"));
        Schema<Object> journal = new Schema<>();
        journal.setAnyOf(new ArrayList<Schema>(List.of((Schema) ref("Text"), (Schema) ref("Lines"))));
        journal.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("type"));
        c.put("Journal", journal);
        c.put("Left", object(props("type", string(null)), "type"));
        c.put("Right", object(props("type", string(null)), "type"));
        c.put("Either", oneOf("type", ref("Left"), ref("Right")));
        Map<String, DecidedModel> out = render(c);
        assertFalse(out.get("Journal").variantsExtendIt());
        assertEquals(null, out.get("Text").parent());
        assertEquals("Either", out.get("Left").parent());
        assertEquals(true, out.get("Either").variantsExtendIt());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aRequiredListThatMayBeNullKeepsItsNullWhenASpelledDefaultIsLaidOverIt() {
        Schema<Object> maybe = new Schema<>();
        maybe.setAnyOf(new ArrayList<Schema>(List.of((Schema) array(string(null)), new Schema<>().type("null"))));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Bag", object(props("items", maybe), "items"));
        DecidedModel.Field items = render(c).get("Bag").fields().get(0);
        org.junit.jupiter.api.Assertions.assertTrue(items.nullable());
        org.junit.jupiter.api.Assertions.assertTrue(items.withDefault("[]").nullable());
    }

    @Test
    void aPasswordIsTheSecretTypeOfTheSdkAndItsKeyIsInTheTypeTable() {
        org.junit.jupiter.api.Assertions.assertEquals("SecretString",
                CSHARP.scalarText(io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.PASSWORD));
    }
}
