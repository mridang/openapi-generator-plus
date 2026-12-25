package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.Literal;
import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelDescriptor.DefaultForm;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.github.mridang.codegen.generators.model.TypeNode;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The Node descriptor applied to small schema trees: every expectation is an exact string. */
@SuppressWarnings("NullAway")
class NodeModelDescriptorTest {

    private static Map<String, DecidedModel> generate(Map<String, Schema<?>> components) {
        Map<String, DecidedModel> out = new LinkedHashMap<>();
        for (Map.Entry<ModelId, DecidedModel> e
                : SharedModelGenerator.generate(components, NodeModelDescriptor.DESCRIPTOR).models().entrySet()) {
            out.put(e.getKey().key(), e.getValue());
        }
        return out;
    }

    private static DecidedModel.Field field(DecidedModel model, String wire) {
        for (DecidedModel.Field f : model.fields()) {
            if (f.wireName().equals(wire)) {
                return f;
            }
        }
        throw new AssertionError("no field " + wire);
    }

    private static DecidedModel pet() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("id", primitive("integer", null));
        props.put("big", primitive("integer", "int64"));
        props.put("name", string(null));
        props.put("nick", nullable(string(null)));
        props.put("note", nullable(string(null)));
        props.put("tags", array(string(null)));
        props.put("counts", map(primitive("integer", "int32")));
        props.put("born", string("date"));
        props.put("seen", string("date-time"));
        props.put("token", string("uuid"));
        props.put("home", string("uri"));
        props.put("photo", string("byte"));
        props.put("price", primitive("number", "decimal"));
        props.put("anything", new Schema<>());
        props.put("status", ref("Status"));
        props.put("class", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(props, "id", "big", "nick", "status"));
        components.put("Status", enumOf("placed", "in-transit"));
        return generate(components).get("Pet");
    }

    @Test
    void casingIsPascalForTypesAndMembersIdentityForFieldsAndKebabForFiles() {
        assertEquals(NamingConvention.PASCAL_CASE, NodeModelDescriptor.DESCRIPTOR.casing(CasingKind.TYPE));
        assertEquals(NamingConvention.IDENTITY, NodeModelDescriptor.DESCRIPTOR.casing(CasingKind.FIELD));
        assertEquals(NamingConvention.PASCAL_CASE, NodeModelDescriptor.DESCRIPTOR.casing(CasingKind.ENUM_MEMBER));
        assertEquals(NamingConvention.KEBAB_CASE, NodeModelDescriptor.DESCRIPTOR.casing(CasingKind.FILE));
    }

    @Test
    void anUnformattedIntegerIsANumberAndAnInt64IsABigint() {
        DecidedModel pet = pet();
        assertEquals("number", field(pet, "id").typeText());
        assertEquals("bigint", field(pet, "big").typeText());
    }

    @Test
    void eachScalarKindPrintsItsTypeScriptType() {
        DecidedModel pet = pet();
        assertEquals("string", field(pet, "born").typeText());
        assertEquals("Date", field(pet, "seen").typeText());
        assertEquals("UUID", field(pet, "token").typeText());
        assertEquals("URI", field(pet, "home").typeText());
        assertEquals("Uint8Array", field(pet, "photo").typeText());
        assertEquals("Decimal", field(pet, "price").typeText());
        assertEquals("unknown", field(pet, "anything").typeText());
    }

    @Test
    void containersPrintAsArrayAndIndexSignature() {
        DecidedModel pet = pet();
        assertEquals("Array<string>", field(pet, "tags").typeText());
        assertEquals("{ [key: string]: number }", field(pet, "counts").typeText());
    }

    @Test
    void aUniqueArrayIsASet() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Schema<?> tags = array(string(null));
        tags.setUniqueItems(true);
        props.put("tags", tags);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Bag", object(props));
        assertEquals("Set<string>", generate(components).get("Bag").fields().get(0).typeText());
    }

    @Test
    void presenceSpellsNullAsAUnionAndOptionalAsAMarker() {
        DecidedModel pet = pet();
        assertEquals("string | null", field(pet, "nick").typeText());
        assertEquals("", field(pet, "nick").marker());
        assertEquals("string", field(pet, "name").typeText());
        assertEquals("?", field(pet, "name").marker());
        assertEquals("string | null", field(pet, "note").typeText());
        assertEquals("?", field(pet, "note").marker());
    }

    @Test
    void aFieldNamedLikeAReservedWordKeepsItsName() {
        assertEquals("class", field(pet(), "class").name());
    }

    @Test
    void aReferenceNamesTheModelAndItsMembersArePascalCase() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("status", ref("Status"));
        components.put("Order", object(props));
        components.put("Status", enumOf("placed", "in-transit"));
        Map<String, DecidedModel> models = generate(components);
        assertEquals("Status", field(models.get("Order"), "status").typeText());
        List<DecidedModel.Member> members = models.get("Status").members();
        assertEquals("Placed", members.get(0).name());
        assertEquals("InTransit", members.get(1).name());
        assertEquals("'in-transit'", members.get(1).literal());
    }

    @Test
    void aModelNamedLikeAGlobalTakesTheModelPrefix() {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("message", string(null));
        components.put("Error", object(props));
        components.put("Date", object(props));
        Map<String, DecidedModel> models = generate(components);
        assertEquals("ModelError", models.get("Error").typeName());
        assertEquals("ModelDate", models.get("Date").typeName());
    }

    @Test
    void defaultsPrintAsTypeScriptLiterals() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("big", withDefault(primitive("integer", "int64"), 10));
        props.put("kind", withDefault(string(null), "dry"));
        props.put("flag", withDefault(primitive("boolean", null), true));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Food", object(props));
        DecidedModel food = generate(components).get("Food");
        assertEquals("10n", field(food, "big").defaultText());
        assertEquals("'dry'", field(food, "kind").defaultText());
        assertEquals("true", field(food, "flag").defaultText());
    }

    @Test
    void anUnformattedIntegerDefaultIsANumberLiteralNotABigint() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("channels", withDefault(primitive("integer", null), 0));
        props.put("size", withDefault(primitive("integer", null), 5000000000L));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Recording", object(props));
        DecidedModel recording = generate(components).get("Recording");
        assertEquals("0", field(recording, "channels").defaultText());
        assertEquals("5000000000", field(recording, "size").defaultText());
    }

    @Test
    void aModelFileLivesUnderSrcModelsInKebabCase() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("PetOwner", object(props));
        assertEquals("src/models/pet-owner.ts", generate(components).get("PetOwner").path());
    }

    @Test
    void theTypeMappingIsTheNodeTypeOfEveryKey() {
        Map<String, String> mapping = new BetterNodeCodegen().typeMapping();
        assertEquals("number", mapping.get("integer"));
        assertEquals("bigint", mapping.get("long"));
        assertEquals("number", mapping.get("number"));
        assertEquals("Decimal", mapping.get("decimal"));
        assertEquals("string", mapping.get("date"));
        assertEquals("Date", mapping.get("DateTime"));
        assertEquals("Uint8Array", mapping.get("ByteArray"));
        assertEquals("Email", mapping.get("Email"));
        assertEquals("Temporal.PlainTime", mapping.get("time"));
        assertEquals("Temporal.Duration", mapping.get("duration"));
        assertEquals("object", mapping.get("object"));
        assertEquals("unknown", mapping.get("AnyType"));
        assertEquals("Array", mapping.get("array"));
        assertEquals("Set", mapping.get("set"));
        assertEquals("{ [key: string]: unknown }", mapping.get("map"));
    }

    @Test
    void compositeDefaultsAreTypeScriptExpressions() {
        io.github.mridang.codegen.generators.model.ModelDescriptor d = NodeModelDescriptor.DESCRIPTOR;
        assertEquals("OrderStatusEnum.Placed", d.defaultLiteral(DefaultForm.ENUM_MEMBER,
                "OrderStatusEnum", "Placed"));
        assertEquals("new Pet({ name: 'x' })", d.defaultLiteral(DefaultForm.MODEL, "Pet", "name: 'x'"));
        assertEquals("new Pet()", d.defaultLiteral(DefaultForm.MODEL_EMPTY, "Pet"));
        assertEquals("[1, 2]", d.defaultLiteral(DefaultForm.LIST, "1, 2"));
        assertEquals("new Set([1, 2])", d.defaultLiteral(DefaultForm.SET, "1, 2"));
        assertEquals("{ a: 1 }", d.defaultLiteral(DefaultForm.MAP,
                d.defaultLiteral(DefaultForm.MAP_ENTRY, "a", "1")));
        assertEquals("new Shape(3)", d.defaultLiteral(DefaultForm.UNION, "Shape", "3"));
        assertEquals("new Date('2024-01-02T03:04:05.000+00:00')", d.literal(Literal.Kind.DATE_TIME)
                .replace("{0}", "2024-01-02T03:04:05.000+00:00"));
    }

    @Test
    void aStringLiteralIsSingleQuotedOnOneLine() {
        assertEquals("it\\'s\\n", NodeModelDescriptor.DESCRIPTOR.escapeString("it's\n"));
        assertEquals('\'', NodeModelDescriptor.DESCRIPTOR.quoteChar());
    }

    @Test
    void aFieldMayNotTakeTheNameOfAModelMethodOrAnObjectPrototypeMethod() {
        assertEquals(new java.util.TreeSet<>(java.util.Arrays.asList("__validate", "constructor", "equals",
                "hasOwnProperty", "isPrototypeOf", "propertyIsEnumerable", "toLocaleString", "toString",
                "valueOf", "with")), new java.util.TreeSet<>(NodeModelDescriptor.DESCRIPTOR.reservedMembers()));
    }

    @Test
    void eachVariantInitialisesItsDiscriminatorWhichIsThenNotRequired() {
        org.junit.jupiter.api.Assertions.assertTrue(NodeModelDescriptor.DESCRIPTOR.discriminatorOnVariant());
        org.junit.jupiter.api.Assertions.assertTrue(NodeModelDescriptor.DESCRIPTOR.discriminatorDefaultOptional());
    }

    @Test
    void anArrayOfAnInlineEnumIsTypedAsAListOfItsOwnerQualifiedEnum() {
        org.junit.jupiter.api.Assertions.assertTrue(NodeModelDescriptor.DESCRIPTOR.typesInlineEnumArrays());
    }

    @Test
    void aNumericEnumMemberTakesTheMemberCasing() {
        BetterNodeCodegen codegen = new BetterNodeCodegen();
        assertEquals("Number1", codegen.toEnumVarName("1", "number"));
        assertEquals("NumberMinus2", codegen.toEnumVarName("-2", "number"));
        assertEquals("Empty", codegen.toEnumVarName("", "string"));
    }

    @Test
    void stringFormatsWithoutAScalarKindHaveTheirOwnTypes() {
        assertEquals("Email", NodeModelDescriptor.DESCRIPTOR.formats().get("email"));
        assertEquals("Temporal.PlainTime", NodeModelDescriptor.DESCRIPTOR.scalarText(TypeNode.ScalarKind.TIME));
        assertEquals("Temporal.Duration", NodeModelDescriptor.DESCRIPTOR.scalarText(TypeNode.ScalarKind.DURATION));
        assertFalse(NodeModelDescriptor.DESCRIPTOR.escapes(CasingKind.FIELD));
    }

    @Test
    void aReservedTypeNameTakesTheModelPrefixAndAnyOtherReservedNameTheUnderscore() {
        assertEquals("Model", NodeModelDescriptor.DESCRIPTOR.typeEscapePrefix());
        assertEquals("_default", io.github.mridang.codegen.generators.model.NamePipeline.escapeReserved("default",
                NodeModelDescriptor.DESCRIPTOR));
    }

    @Test
    void aUnionDefaultWrapsAnyBranchAndADiscriminatorDefaultStaysTheLiteral() {
        org.junit.jupiter.api.Assertions.assertTrue(NodeModelDescriptor.DESCRIPTOR.unionDefaultScalars().isEmpty());
        org.junit.jupiter.api.Assertions.assertTrue(NodeModelDescriptor.DESCRIPTOR.discriminatorDefaultIsLiteral());
        assertEquals("'{0}'", NodeModelDescriptor.DESCRIPTOR.defaultForm(DefaultForm.DISCRIMINATOR));
    }

    @Test
    void aStringOfATypedFormatIsBuiltFromItsTextAndNeverLeftBare() {
        assertTrue(NodeModelDescriptor.DESCRIPTOR.stringFormatDefault("email").contains("{0}"));
        for (DefaultForm form : List.of(DefaultForm.URI, DefaultForm.UUID, DefaultForm.DURATION, DefaultForm.TIME,
                DefaultForm.BYTES, DefaultForm.BINARY)) {
            assertTrue(NodeModelDescriptor.DESCRIPTOR.defaultForm(form).contains("{0}"), form.name());
        }
        assertEquals("'{0}' as UUID", NodeModelDescriptor.DESCRIPTOR.defaultForm(DefaultForm.UUID));
        assertEquals(null, NodeModelDescriptor.DESCRIPTOR.stringFormatDefault("date-time"));
    }

    private static List<String> usesOf(Map<String, Schema<?>> components, String name) {
        Map<ModelId, DecidedModel> all = SharedModelGenerator.generate(components, NodeModelDescriptor.DESCRIPTOR).models();
        return NodeModelDescriptor.fixedUses(all.get(ModelId.of(name)), all);
    }

    @Test
    void everyFieldIsExposed() {
        assertEquals(List.of("Expose", "invalidField"), usesOf(Map.of("Pet", ModelFixtures.object(Map.of("name", ModelFixtures.string(null)))), "Pet"));
    }

    @Test
    void aDateTimeFieldNeedsTheTypeAndTransformDecorators() {
        List<String> uses = usesOf(Map.of("Pet",
                ModelFixtures.object(Map.of("born", ModelFixtures.string("date-time")))), "Pet");
        assertEquals(List.of("Expose", "Type Transform isDateTime", "invalidField"), uses);
    }

    @Test
    void aFieldNeedsTheHelpersThatPutItsPathInAnError() {
        Schema<?> pet = ModelFixtures.object(Map.of("wait", ModelFixtures.string("duration")));
        assertTrue(usesOf(Map.of("Pet", pet), "Pet").containsAll(List.of("readField", "readAt", "invalidField")));
        Schema<?> names = ModelFixtures.object(Map.of("names", array(ModelFixtures.string(null))));
        assertTrue(usesOf(Map.of("Pet", names), "Pet").containsAll(List.of("checkItems", "invalidField")));
    }

    @Test
    void aMapOfModelsAtAnyDepthNeedsTheSerializerThatDecodesItsValues() {
        Schema<?> tag = ModelFixtures.object(Map.of("name", ModelFixtures.string(null)));
        Schema<?> ref = new Schema<>().$ref("#/components/schemas/Tag");
        for (Schema<?> schema : List.<Schema<?>>of(map(ref), map(map(ref)), map(array(ref)), array(map(ref)))) {
            assertTrue(usesOf(Map.of("Tag", tag, "Stats", ModelFixtures.object(Map.of("tags", schema))), "Stats")
                    .contains("Transform decodeWithSource ObjectSerializer"), schema.toString());
        }
        assertFalse(usesOf(Map.of("Tag", tag, "Stats", ModelFixtures.object(Map.of("tags", array(ref)))), "Stats")
                .contains("Transform decodeWithSource ObjectSerializer"));
    }

    @Test
    void anArrayOrAMapOfInt64NeedsTheSerializerThatDecodesItsElements() {
        for (Schema<?> schema : List.<Schema<?>>of(array(primitive("integer", "int64")), map(primitive("integer", "int64")))) {
            assertTrue(usesOf(Map.of("Stats", ModelFixtures.object(Map.of("counts", schema))), "Stats")
                    .contains("Transform decodeWithSource ObjectSerializer"), schema.toString());
        }
    }

    @Test
    void aBytesFieldNeedsTheBase64Codecs() {
        assertTrue(usesOf(Map.of("Pet", ModelFixtures.object(Map.of("photo", ModelFixtures.string("byte")))), "Pet")
                .contains("Transform decodeBase64 encodeBase64"));
    }

}
