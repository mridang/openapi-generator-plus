package io.github.mridang.codegen.generators.dart;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.NamingConvention;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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
        assertEquals(Set.of("int", "double", "num", "bool", "dynamic", "override"), DART.reservedMembers());
        assertFalse(DART.memberMayShareTypeName());
        assertEquals(Map.of("File", "io.File"), DART.qualifiedBuiltins());
        assertTrue(DART.alwaysQualifyBuiltins());
        assertEquals("ModelError", DART.shadowedBuiltins().get("Error"));
        assertEquals("2", DART.enumMemberClashSuffix());
        assertTrue(DART.enumMemberClashes().contains("index"));
        assertEquals(Set.of("value"), DART.reservedEnumMembers());
        assertTrue(DART.casesNumericMembers());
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
    void aFieldNamedLikeAMemberOfTheClassOrAReservedWordInAnyCaseIsEscaped() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Holder", object(props("hashCode", string(null), "runtimeType", string(null),
                "type", string(null), "function", string(null), "int", string(null))));
        DecidedModel holder = generate(c).get(ModelId.of("Holder"));
        assertEquals(List.of("hashCode_", "runtimeType_", "type", "function", "int_"),
                holder.fields().stream().map(DecidedModel.Field::name).collect(Collectors.toList()));
    }

    @Test
    void aUnionVariantIsNamedAfterItsTypeAndTwoOfOneTypeAreNumbered() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("id", string(null))));
        c.put("Choice", oneOf(null, string(null), string("uuid"), string(null), ref("Pet"),
                array(primitive("integer", "int32")), map(primitive("integer", "int32"))));
        DecidedModel choice = generate(c).get(ModelId.of("Choice"));
        assertEquals(List.of("String", "UuidValue", "String2", "Pet", "ListInt", "MapStringInt"),
                choice.variants().stream().map(DecidedModel.Variant::name).collect(Collectors.toList()));
    }

    @Test
    void aRequiredFieldIsTypedWithoutANullMarkerAndSaysSo() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Pet", object(props("id", string(null), "tag", string(null)), "id"));
        DecidedModel pet = generate(c).get(ModelId.of("Pet"));
        assertEquals("String", pet.fields().get(0).typeText());
        assertTrue(pet.fields().get(0).strictRequired());
        assertEquals("String?", pet.fields().get(1).typeText());
        assertFalse(pet.fields().get(1).required());
    }

    @Test
    void aFieldIsReadAndWrittenThroughTheCodecOfItsType() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Tag", object(props("name", string(null)), "name"));
        c.put("Pet", object(props("id", string(null), "tags", array(ref("Tag")), "at", string("date-time"),
                "ip", string("ipv4"), "tag", ref("Tag")), "id", "tag"));
        DecidedModel pet = generate(c).get(ModelId.of("Pet"));
        Map<String, DecidedModel.Field> f = pet.fields().stream()
                .collect(Collectors.toMap(DecidedModel.Field::wireName, x -> x));
        assertEquals("json['id'] as String", f.get("id").decode());
        assertEquals("Tag.fromJson(json['tag'] as Map<String, dynamic>)", f.get("tag").decode());
        assertEquals("json['tags'] != null ? deserializeArray(json['tags'] as List, "
                + "(Object? e) => Tag.fromJson(e as Map<String, dynamic>)) : null", f.get("tags").decode());
        assertEquals("json['at'] != null ? parseDateTime(json['at'] as String) : null", f.get("at").decode());
        assertEquals("json['ip'] != null ? parseIpv4Address(json['ip'] as String) : null", f.get("ip").decode());
        assertEquals("tag.toJson()", f.get("tag").encode());
        assertEquals("wireList(tags!, tags!.map((e) => e.toJson()))", f.get("tags").encode());
        assertEquals("formatDateTimeOffset(at!)", f.get("at").encode());
        assertEquals("'id'", f.get("id").wireKey());
    }
}
