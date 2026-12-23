package io.github.mridang.codegen.generators.dart;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.NumberSchema;
import io.swagger.v3.oas.models.media.Schema;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class DartModelDescriptorTest {

    private static final ModelDescriptor DART = DartModelDescriptor.DESCRIPTOR;

    private static Map<String, Schema<?>> props(Object... kv) {
        Map<String, Schema<?>> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], (Schema<?>) kv[i + 1]);
        }
        return m;
    }

    private static Map<ModelId, DecidedModel> generate(Map<String, Schema<?>> components) {
        return SharedModelGenerator.generate(components, DART).models();
    }

    @Test
    void identifiersAreCasedPerKind() {
        assertEquals(NamingConvention.PASCAL_CASE, DART.casing(CasingKind.TYPE));
        assertEquals(NamingConvention.CAMEL_CASE, DART.casing(CasingKind.FIELD));
        assertEquals(NamingConvention.CAMEL_CASE, DART.casing(CasingKind.ENUM_MEMBER));
        assertEquals(NamingConvention.SNAKE_CASE, DART.casing(CasingKind.FILE));
    }

    @Test
    void theNamingRulesAreDartsData() {
        assertTrue(DART.reserved().contains("class"));
        assertTrue(DART.reserved().contains("tostring"));
        assertEquals(Set.of("type", "function"), DART.unreservedFields());
        assertEquals(Set.of("int", "double", "num", "bool", "dynamic", "override", "json"), DART.reservedMembers());
        assertFalse(DART.memberMayShareTypeName());
        assertEquals(Map.of("File", "io.File", "Platform", "io.Platform"), DART.qualifiedBuiltins());
        assertTrue(DART.alwaysQualifyBuiltins());
        assertEquals("ModelError", DART.shadowedBuiltins().get("Error"));
        assertEquals("2", DART.enumMemberClashSuffix());
        assertTrue(DART.enumMemberClashes().contains("index"));
        assertTrue(DART.enumMemberClashes().contains("override"));
        assertEquals(Set.of("value"), DART.reservedEnumMembers());
        assertEquals("number", DART.numericMemberPrefix());
    }

    @Test
    void theModelNamingPassRenamesAnEnumMemberThatAnEnumAlreadyHolds() {
        // An enum constant named index clashes with the Enum.index getter every Dart enum inherits;
        // the model naming pass reads taken(), so it must hold the inherited members too.
        assertTrue(DART.taken(ModelDescriptor.CasingKind.ENUM_MEMBER).contains("index"));
        assertTrue(DART.taken(ModelDescriptor.CasingKind.ENUM_MEMBER).contains("value"));
        // A constant named override hides the @override annotation inside the enum body.
        assertTrue(DART.taken(ModelDescriptor.CasingKind.ENUM_MEMBER).contains("override"));
    }

    @Test
    void fieldsPrintTheDartTypeOfTheirNodeAndPresence() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props(
                "name", string(null),
                "tags", array(string(null)),
                "id", nullable(primitive("integer", "int64")),
                "token", string("uuid"),
                "photo", string("binary"),
                "born", string("date-time"),
                "price", string("decimal"),
                "labels", map(string(null))), "name", "id"));
        DecidedModel pet = generate(c).get(ModelId.of("Pet"));
        assertEquals("String", pet.fields().get(0).typeText());
        assertEquals("List<String>?", pet.fields().get(1).typeText());
        assertEquals("int?", pet.fields().get(2).typeText());
        assertEquals("UuidValue?", pet.fields().get(3).typeText());
        assertEquals("Uint8List?", pet.fields().get(4).typeText());
        assertEquals("DateTime?", pet.fields().get(5).typeText());
        assertEquals("Decimal?", pet.fields().get(6).typeText());
        assertEquals("Map<String, String>?", pet.fields().get(7).typeText());
        assertEquals(Set.of("dart:typed_data"), pet.imports());
    }

    @Test
    void aModelNamedLikeACoreTypeTakesTheModelPrefix() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Error", object(props("code", string(null))));
        c.put("Holder", object(props("error", ref("Error")), "error"));
        Map<ModelId, DecidedModel> models = generate(c);
        assertEquals("ModelError", models.get(ModelId.of("Error")).typeName());
        assertEquals("ModelError", models.get(ModelId.of("Holder")).fields().get(0).typeText());
    }

    @Test
    void namesAreCasedAndReservedFieldsTakeTheSuffix() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("pet_owner", object(props("first_name", string(null), "class", string(null))));
        c.put("Status", enumOf("available", "on_hold"));
        Map<ModelId, DecidedModel> models = generate(c);
        DecidedModel owner = models.get(ModelId.of("pet_owner"));
        assertEquals("PetOwner", owner.typeName());
        assertEquals("lib/src/models/pet_owner.dart", owner.path());
        assertEquals("firstName", owner.fields().get(0).name());
        assertEquals("class_", owner.fields().get(1).name());
        DecidedModel status = models.get(ModelId.of("Status"));
        assertEquals("available", status.members().get(0).name());
        assertEquals("onHold", status.members().get(1).name());
        assertEquals("'on_hold'", status.members().get(1).literal());
    }

    @Test
    void anEnumReferenceTakesItsSiblingDefault() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Status", enumOf("active", "on-hold"));
        c.put("Color", withDefault(enumOf("red", "green"), "green"));
        c.put("Pet", object(props(
                "status", withDefault(ref("Status"), "on-hold"),
                "color", withDefault(ref("Color"), "red"),
                "owner", withDefault(ref("Owner"), "x")), "status", "color", "owner"));
        c.put("Owner", object(props("name", string(null))));
        DecidedModel pet = generate(c).get(ModelId.of("Pet"));
        assertEquals("Status.onHold", pet.fields().get(0).defaultText());
        assertEquals("Color.red", pet.fields().get(1).defaultText());
        assertNull(pet.fields().get(2).defaultText());
    }

    @Test
    void unionVariantsCarryTheShapeThatDecodesThem() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Cat", object(props("name", string(null))));
        c.put("Status", enumOf("on", "off"));
        c.put("Mixed", oneOf(null, ref("Cat"), string(null), ref("Status"), map(primitive("integer", "int32"))));
        List<DecidedModel.Variant> variants = generate(c).get(ModelId.of("Mixed")).variants();
        assertTrue(variants.get(0).shape().object());
        assertTrue(variants.get(1).shape().castable());
        assertTrue(variants.get(2).shape().enumeration());
        assertTrue(variants.get(3).shape().map());
        assertTrue(variants.get(3).shape().item().int32());
    }

    @Test
    void aSpelledContainerDefaultIsConstantUnlessItIsParsedAtRunTime() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Defaults", object(props("names", array(string(null)), "price", string("decimal"))));
        List<DecidedModel.Field> fields = generate(c).get(ModelId.of("Defaults")).fields();
        assertEquals("const <String>['a']",
                fields.get(0).withSpelledDefault("<String>['a']", true, DART).constantDefault());
        DecidedModel.Field parsed = fields.get(1).withSpelledDefault("Decimal.parse('1.5')", false, DART);
        assertEquals("Decimal.parse('1.5')", parsed.defaultText());
        assertNull(parsed.constantDefault());
    }

    @Test
    void aNumberEnumReadsAnyNumberTokenAndAnIntegerEnumCastsToItsRawType() {
        NumberSchema ratio = new NumberSchema();
        ratio.setEnum(List.of(new BigDecimal("1.5"), new BigDecimal("2.5")));
        IntegerSchema level = new IntegerSchema();
        level.setEnum(List.of(0, 1));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Ratio", ratio);
        c.put("Level", level);
        c.put("Holder", object(props("ratio", ref("Ratio"), "level", ref("Level"), "ratios", array(ref("Ratio")))));
        List<DecidedModel.Field> fields = generate(c).get(ModelId.of("Holder")).fields();
        assertTrue(fields.get(0).shape().floatBacked());
        assertEquals("(Object? e) => Ratio.fromJson(readDouble(e))", fields.get(0).shape().coded().get("decode"));
        assertFalse(fields.get(1).shape().floatBacked());
        assertEquals("(Object? e) => Level.fromJson(e as int)", fields.get(1).shape().coded().get("decode"));
        assertEquals("(Object? e) => Ratio.fromJson(readDouble(e))",
                fields.get(2).shape().item().coded().get("decode"));
    }

    @Test
    void arraysAndSetsOfEnumsAreTypedByTheEnum() {
        Schema<?> unique = array(ref("ChannelKind"));
        unique.setUniqueItems(true);
        IntegerSchema kind = new IntegerSchema();
        kind.setEnum(List.of(0, 1));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("ChannelKind", kind);
        c.put("Holder", object(props(
                "modes", array(enumOf("low", "high")),
                "kinds", array(ref("ChannelKind")),
                "unique", unique)));
        List<DecidedModel.Field> fields = generate(c).get(ModelId.of("Holder")).fields();
        assertEquals("List<HolderModesEnum>?", fields.get(0).typeText());
        assertEquals("List<ChannelKind>?", fields.get(1).typeText());
        assertTrue(fields.get(1).shape().item().enumeration());
        assertEquals("Set<ChannelKind>?", fields.get(2).typeText());
    }

    @Test
    void aFieldTakesTheDefaultOfTheEnumItReferencesAndAUnionDefaultIsConstant() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Swatch", withDefault(enumOf("red", "green"), "green"));
        c.put("Measure", oneOf(null, string(null), primitive("integer", "int64")));
        c.put("Holder", object(props("swatch", ref("Swatch"), "measure", ref("Measure"))));
        List<DecidedModel.Field> fields = generate(c).get(ModelId.of("Holder")).fields();
        assertEquals("Swatch.green", fields.get(0).constantDefault());
        assertEquals("const Measure.int(7)",
                fields.get(1).withSpelledDefault("Measure.int(7)", false, DART).constantDefault());
    }

    private static List<String> usesOf(Map<String, Schema<?>> components, String name) {
        Map<ModelId, DecidedModel> all = generate(components);
        return DartModelDescriptor.fixedUses(all.get(ModelId.of(name)), all);
    }

    @Test
    void everyModelFileImportsTheSupportLibrary() {
        assertEquals(List.of("ObjectSerializer"), usesOf(Map.of("Pet", object(props("name", string(null)))), "Pet"));
    }

    @Test
    void anObjectWithABytesFieldEncodesItAsBase64() {
        assertTrue(usesOf(Map.of("Pet", object(props("photo", string("byte")))), "Pet").contains("base64Encode"));
    }

    @Test
    void anObjectOfPlainFieldsNeedsNoCollectionEquality() {
        assertFalse(usesOf(Map.of("Pet", object(props("name", string(null)))), "Pet").contains("DeepCollectionEquality"));
    }

}
