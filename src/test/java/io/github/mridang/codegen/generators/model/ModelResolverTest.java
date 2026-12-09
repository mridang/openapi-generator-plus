package io.github.mridang.codegen.generators.model;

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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.rules.NormalizeIntegerWidthRule;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

@SuppressWarnings("NullAway")
class ModelResolverTest {

    private static Map<String, Schema<?>> components() {
        return new LinkedHashMap<>();
    }

    private static Map<String, Schema<?>> props(Object... kv) {
        Map<String, Schema<?>> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], (Schema<?>) kv[i + 1]);
        }
        return m;
    }

    private static ObjectModel objectAt(ModelGraph g, String key) {
        return assertInstanceOf(ObjectModel.class, g.models().get(ModelId.of(key)));
    }

    private static Model.Field field(ObjectModel o, String wire) {
        return o.fields().stream().filter(f -> f.wireName().equals(wire)).findFirst().orElseThrow(AssertionError::new);
    }

    @Test
    void objectFieldsKeepDeclaredOrderAndPresence() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("name", string(null), "age", primitive("integer", "int32"),
                "zeta", nullable(string(null))), "name"));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals(Arrays.asList("name", "age", "zeta"),
                pet.fields().stream().map(Model.Field::wireName).collect(java.util.stream.Collectors.toList()));
        assertEquals(Presence.REQUIRED, field(pet, "name").presence());
        assertEquals(Presence.OPTIONAL, field(pet, "age").presence());
        assertEquals(Presence.OPTIONAL_NULLABLE, field(pet, "zeta").presence());
    }

    @Test
    void stringEnumOfDigitsKeepsTextRawKind() {
        Map<String, Schema<?>> c = components();
        c.put("Pin", enumOf("0000", "1234"));
        EnumModel pin = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Pin")));
        assertEquals(Literal.Kind.STRING, pin.rawKind());
        assertFalse(pin.numeric());
    }

    @Test
    void integerEnumHasAWholeRawKindAndNumericNames() {
        Map<String, Schema<?>> c = components();
        Schema<Object> s = new Schema<>();
        s.setType("integer");
        s.setEnum(java.util.Arrays.<Object>asList(1, 2, null));
        c.put("Level", s);
        EnumModel level = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Level")));
        assertEquals(Literal.Kind.INT32, level.rawKind());
        assertTrue(level.numeric());
        assertEquals(2, level.members().size());
    }

    @Test
    void authorMemberDescriptionsAreReadByWireValueAndUnescaped() {
        Map<String, Schema<?>> c = components();
        Schema<?> s = enumOf("a", "b");
        s.addExtension("x-enum-descriptions", Map.of("b", " Bee &amp; co "));
        c.put("Letter", s);
        EnumModel letter = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Letter")));
        assertNull(letter.members().get(0).doc());
        assertEquals("Bee & co", letter.members().get(1).doc());
    }

    @Test
    void anAllOfModelNamesItsMembersBeforeItsFields() {
        Map<String, Schema<?>> c = components();
        c.put("Key", object(props("object", string(null))));
        Schema<Object> child = new Schema<>();
        child.setAllOf(java.util.Arrays.asList(ref("Key"), object(props("value", string(null)))));
        c.put("KeyCreated", child);
        ObjectModel created = assertInstanceOf(ObjectModel.class,
                ModelResolver.resolve(c).models().get(ModelId.of("KeyCreated")));
        assertEquals(java.util.Arrays.asList("all_of_0", "all_of_1", "Key", "Object"), created.composedNames());
        ObjectModel key = assertInstanceOf(ObjectModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Key")));
        assertTrue(key.composedNames().isEmpty());
    }

    @Test
    void authorMemberNamesAreReadByPosition() {
        Map<String, Schema<?>> c = components();
        Schema<?> s = enumOf("a", "b");
        s.addExtension("x-enum-varnames", java.util.Arrays.asList("ALPHA", "  "));
        c.put("Letter", s);
        EnumModel letter = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Letter")));
        assertEquals("ALPHA", letter.members().get(0).authorName());
        assertNull(letter.members().get(1).authorName());
    }

    @Test
    void dateAliasIsNotAModelAndReferenceIsUnaliased() {
        Map<String, Schema<?>> c = components();
        c.put("Day", string("date"));
        c.put("Pet", object(props("when", ref("Day"))));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(1, g.models().size());
        TypeNode t = field(objectAt(g, "Pet"), "when").type();
        assertEquals(TypeNode.ScalarKind.DATE, assertInstanceOf(TypeNode.Scalar.class, t).kind());
    }

    @Test
    void arrayAliasIsUnaliasedToAList() {
        Map<String, Schema<?>> c = components();
        c.put("Tags", array(string(null)));
        c.put("Pet", object(props("tags", ref("Tags"))));
        TypeNode t = field(objectAt(ModelResolver.resolve(c), "Pet"), "tags").type();
        assertInstanceOf(TypeNode.ListOf.class, t);
    }

    @Test
    void referenceToFreeFormObjectIsAMapNotAModel() {
        Map<String, Schema<?>> c = components();
        c.put("Meta", map(string(null)));
        c.put("Pet", object(props("meta", ref("Meta"))));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(1, g.models().size());
        assertInstanceOf(TypeNode.MapOf.class, field(objectAt(g, "Pet"), "meta").type());
    }

    @Test
    void unionTakesDiscriminatorValuesFromItsMapping() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("name", string(null))));
        c.put("Cat", object(props("name", string(null))));
        Schema<?> pet = oneOf("kind", ref("Dog"), ref("Cat"));
        pet.setDiscriminator(new Discriminator().propertyName("kind").mapping("woof", "#/components/schemas/Dog"));
        c.put("Pet", pet);
        UnionModel u = assertInstanceOf(UnionModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Pet")));
        assertEquals("kind", u.discriminator());
        assertEquals("woof", u.variants().get(0).discriminatorValue());
        assertEquals("Cat", u.variants().get(1).discriminatorValue());
    }

    @Test
    void singleBranchOneOfIsAUnionWithOneVariant() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("name", string(null))));
        c.put("Pet", oneOf(null, ref("Dog")));
        UnionModel u = assertInstanceOf(UnionModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Pet")));
        assertEquals(1, u.variants().size());
        assertNull(u.variants().get(0).discriminatorValue());
    }

    @Test
    void inlineObjectPropertyBecomesANestedModel() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("owner", object(props("name", string(null))))));
        ModelGraph g = ModelResolver.resolve(c);
        assertNotNull(g.models().get(ModelId.of("Pet#owner")));
        assertEquals(new TypeNode.Ref(ModelId.of("Pet#owner")), field(objectAt(g, "Pet"), "owner").type());
    }

    @Test
    void defaultThatDoesNotFitItsTypeIsDroppedAndReported() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("age", withDefault(primitive("integer", "int32"), "old"))));
        ModelGraph g = ModelResolver.resolve(c);
        assertNull(field(objectAt(g, "Pet"), "age").defaultValue());
        assertTrue(g.diagnostics().stream().anyMatch(d -> d.startsWith("Pet.age")));
    }

    @Test
    void fittingDefaultIsKeptWithItsKind() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("age", withDefault(primitive("integer", "int32"), 4))));
        Literal def = field(objectAt(ModelResolver.resolve(c), "Pet"), "age").defaultValue();
        assertEquals(Literal.of(Literal.Kind.INT32, "4"), def);
    }

    @Test
    void enumDefaultIsAMemberWithTheRawKind() {
        Schema<?> status = enumOf("active", "closed");
        status.setDefault("active");
        Map<String, Schema<?>> c = components();
        c.put("Status", status);
        EnumModel en = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Status")));
        assertEquals(Literal.of(Literal.Kind.STRING, "active"), en.defaultValue());
    }

    @Test
    void integerWithoutFormatIsUnformattedWithoutTheNormalizer() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("count", primitive("integer", null))));
        TypeNode.Scalar count = assertInstanceOf(TypeNode.Scalar.class, field(objectAt(ModelResolver.resolve(c), "Pet"), "count").type());
        assertEquals(TypeNode.Origin.UNFORMATTED_INTEGER, count.origin());
    }

    @Test
    void aStringDecimalIsADecimalCarriedAsAJsonString() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("price", string("decimal"))));
        TypeNode.Scalar price = assertInstanceOf(TypeNode.Scalar.class, field(objectAt(ModelResolver.resolve(c), "Pet"), "price").type());
        assertEquals(TypeNode.ScalarKind.DECIMAL, price.kind());
        assertEquals(TypeNode.Wire.JSON_STRING, price.wire());
    }

    @Test
    void integerDeclaredInt64IsDeclaredWithoutTheNormalizer() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("count", primitive("integer", "int64"))));
        TypeNode.Scalar count = assertInstanceOf(TypeNode.Scalar.class, field(objectAt(ModelResolver.resolve(c), "Pet"), "count").type());
        assertEquals(TypeNode.Origin.DECLARED, count.origin());
    }

    @Test
    void integerWidenedByTheNormalizerIsAnUnformattedInteger() {
        OpenAPI api = new OpenAPIV3Parser().readContents("openapi: 3.0.3\ninfo: {title: t, version: '1'}\npaths: {}\n"
                + "components:\n  schemas:\n    Pet:\n      type: object\n      properties:\n"
                + "        count: {type: integer}\n        declared: {type: integer, format: int64}\n",
                null, null).getOpenAPI();
        new NormalizeIntegerWidthRule().apply(api, Map.of(), LoggerFactory.getLogger(ModelResolverTest.class));
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        api.getComponents().getSchemas().forEach((name, schema) -> c.put(name, schema));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals(TypeNode.Origin.UNFORMATTED_INTEGER,
                ((TypeNode.Scalar) field(pet, "count").type()).origin());
        assertEquals(TypeNode.Origin.DECLARED, ((TypeNode.Scalar) field(pet, "declared").type()).origin());
    }

    @Test
    void inlineEnumFieldDefaultIsKeptAsAMember() {
        Schema<?> status = withDefault(enumOf("active", "closed"), "active");
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("status", status)));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals(Literal.of(Literal.Kind.STRING, "active"), field(pet, "status").defaultValue());
    }

    @Test
    void referencedEnumFieldDefaultIsKeptAsAMember() {
        Map<String, Schema<?>> c = components();
        c.put("Status", enumOf("active", "closed"));
        c.put("Pet", object(props("status", withDefault(ref("Status"), "closed"))));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals(Literal.of(Literal.Kind.STRING, "closed"), field(pet, "status").defaultValue());
    }

    @Test
    void aDottedComponentKeyBesideAnInlineSchemaOfTheSameNameResolvesBothModels() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("photos", object(props("url", string(null))))));
        c.put("Pet.photos", object(props("id", string(null))));
        ModelGraph g = ModelResolver.resolve(c);
        assertNotNull(g.models().get(ModelId.of("Pet.photos")));
        assertNotNull(g.models().get(ModelId.inline(ModelId.of("Pet"), "photos")));
    }

    @Test
    void aComponentKeyThatClaimsAnInlineIdFailsTheResolution() {
        Map<String, Schema<?>> c = components();
        c.put("Pet#photos", object(props("id", string(null))));
        c.put("Pet", object(props("photos", object(props("url", string(null))))));
        assertThrows(IllegalStateException.class, () -> ModelResolver.resolve(c));
    }

    @Test
    void anInlineIdClaimedByAComponentReferencedFirstFailsTheResolution() {
        Map<String, Schema<?>> c = components();
        c.put("A", object(props("f", ref("Pet#photos"))));
        c.put("Pet#photos", object(props("id", string(null))));
        c.put("Pet", object(props("photos", object(props("url", string(null))))));
        assertThrows(IllegalStateException.class, () -> ModelResolver.resolve(c));
    }

    @Test
    void allOfFlattensTheReferencedProperties() {
        Map<String, Schema<?>> c = components();
        c.put("Base", object(props("id", string(null)), "id"));
        Schema<Object> thing = new Schema<>();
        thing.setAllOf(Arrays.asList(ref("Base"), object(props("name", string(null)))));
        c.put("Thing", thing);
        ObjectModel t = objectAt(ModelResolver.resolve(c), "Thing");
        assertEquals(2, t.fields().size());
        assertEquals(Presence.REQUIRED, field(t, "id").presence());
    }

    @Test
    void aLaterAllOfPartRedefinesAPropertyAndKeepsItsPosition() {
        Map<String, Schema<?>> c = components();
        c.put("Item", object(props("id", string(null))));
        c.put("Wrapper", object(props("data", array(primitive("object", null)), "extra", string(null))));
        Schema<Object> page = new Schema<>();
        page.setAllOf(Arrays.asList(ref("Wrapper"), object(props("data", array(ref("Item"))))));
        c.put("Page", page);
        ObjectModel p = objectAt(ModelResolver.resolve(c), "Page");
        assertEquals(Arrays.asList("data", "extra"),
                p.fields().stream().map(Model.Field::wireName).collect(java.util.stream.Collectors.toList()));
        TypeNode.ListOf data = assertInstanceOf(TypeNode.ListOf.class, field(p, "data").type());
        assertEquals(new TypeNode.Ref(ModelId.of("Item")), data.item());
    }

    @Test
    void anEnumThatNarrowsTheOneReferencedEnumIsTypedAsThatEnum() {
        Map<String, Schema<?>> c = components();
        c.put("Kind", enumOf("a", "b"));
        Schema<Object> narrowed = new Schema<>();
        narrowed.setType("string");
        narrowed.setEnum(Arrays.<Object>asList("a"));
        narrowed.setAllOf(Arrays.asList(ref("Kind")));
        c.put("Pet", object(props("kind", narrowed)));
        assertEquals(new TypeNode.Ref(ModelId.of("Kind")), field(objectAt(ModelResolver.resolve(c), "Pet"), "kind").type());
    }

    @Test
    void aRequiredFieldOfAnySchemaAdmitsNull() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("content", new Schema<Object>()), "content"));
        assertEquals(Presence.REQUIRED_NULLABLE,
                field(objectAt(ModelResolver.resolve(c), "Pet"), "content").presence());
    }

    @Test
    void aNumberWithAnUnknownFormatIsAsUnformattedAsOneWithNone() {
        Map<String, Schema<?>> c = components();
        Schema<?> unix = primitive("number", "unixtime");
        c.put("Pet", object(props("at", unix)));
        TypeNode.Scalar at = assertInstanceOf(TypeNode.Scalar.class,
                field(objectAt(ModelResolver.resolve(c), "Pet"), "at").type());
        assertEquals(TypeNode.Origin.UNFORMATTED_NUMBER, at.origin());
    }

    @Test
    void recursiveReferenceTerminatesWithASelfEdge() {
        Map<String, Schema<?>> c = components();
        c.put("Node", object(props("child", ref("Node"))));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(new TypeNode.Ref(ModelId.of("Node")), field(objectAt(g, "Node"), "child").type());
    }

    @Test
    void externalReferenceIsReportedAndTreatedAsAny() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("x", ref("other.yaml#/Thing"))));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(TypeNode.ScalarKind.ANY, assertInstanceOf(TypeNode.Scalar.class,
                field(objectAt(g, "Pet"), "x").type()).kind());
        assertFalse(g.diagnostics().isEmpty());
    }

    @Test
    void aliasCycleIsReportedAndNotModelled() {
        Map<String, Schema<?>> c = components();
        c.put("A", ref("B"));
        c.put("B", ref("A"));
        ModelGraph g = ModelResolver.resolve(c);
        assertTrue(g.models().isEmpty());
        assertTrue(g.diagnostics().stream().anyMatch(d -> d.contains("refers to itself")));
    }

    @Test
    void resolvingTheSameDocumentTwiceGivesEqualGraphs() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("owner", object(props("name", string(null))), "tags", array(string(null))), "tags"));
        c.put("Status", enumOf("a", "b"));
        assertEquals(ModelResolver.resolve(c), ModelResolver.resolve(c));
    }

    @Test
    void aNumberIsDecimalUnlessItNamesABinaryFloat() {
        assertEquals(TypeNode.ScalarKind.DECIMAL, ModelResolver.scalarOf(primitive("number", null)).kind());
        assertEquals(TypeNode.ScalarKind.DECIMAL, ModelResolver.scalarOf(primitive("number", "decimal")).kind());
        assertEquals(TypeNode.ScalarKind.FLOAT32, ModelResolver.scalarOf(primitive("number", "float")).kind());
        assertEquals(TypeNode.ScalarKind.FLOAT64, ModelResolver.scalarOf(primitive("number", "double")).kind());
    }

    @Test
    void timeAndDurationStringsHaveTheirOwnKinds() {
        assertEquals(TypeNode.ScalarKind.TIME, ModelResolver.scalarOf(string("time")).kind());
        assertEquals(TypeNode.ScalarKind.DURATION, ModelResolver.scalarOf(string("duration")).kind());
    }

    /* A decimal written as a JSON string is a decimal on the string wire. */
    @Test
    void aDecimalStringIsADecimalOnTheStringWire() {
        TypeNode.Scalar ledger = ModelResolver.scalarOf(string("decimal"));
        assertEquals(TypeNode.ScalarKind.DECIMAL, ledger.kind());
        assertEquals(TypeNode.Wire.JSON_STRING, ledger.wire());
    }

    /* OpenAPI 3.1 writes the type as a list; the one non-null entry is the type. */
    @Test
    void anOpenApi31TypeListResolvesLikeItsOneType() {
        Schema<Object> labels = new Schema<>();
        labels.setTypes(new java.util.LinkedHashSet<>(Arrays.asList("object", "null")));
        labels.setAdditionalProperties(string("byte"));
        Map<String, Schema<?>> c = components();
        c.put("Vault", object(props("labels", labels)));
        Model.Field f = field(objectAt(ModelResolver.resolve(c), "Vault"), "labels");
        assertEquals(new TypeNode.MapOf(TypeNode.Scalar.of(TypeNode.ScalarKind.BYTES, TypeNode.Wire.JSON_STRING)),
                f.type());
        assertNull(ModelResolver.typeOf(new Schema<Object>()));
    }

    /* The parser writes a $ref with a sibling description as an allOf of that one reference. */
    @Test
    @SuppressWarnings("rawtypes")
    void anAllOfOfOneReferenceIsThatReference() {
        Map<String, Schema<?>> c = components();
        c.put("Color", enumOf("red", "green"));
        Schema<Object> wrapped = new Schema<>();
        wrapped.setAllOf(java.util.Collections.<Schema>singletonList(ref("Color")));
        wrapped.setDescription("The colour.");
        c.put("Pet", object(props("color", wrapped), "color"));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(2, g.models().size());
        assertEquals(new TypeNode.Ref(ModelId.of("Color")), field(objectAt(g, "Pet"), "color").type());
    }

    /* A union of one schema and the null type is that schema, nullable. */
    @Test
    void aUnionOfOneSchemaAndNullIsThatSchemaAndNullable() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("name", string(null))));
        Schema<?> nullType = primitive("null", null);
        c.put("Pet", object(props("friend", oneOf(null, ref("Dog"), nullType)), "friend"));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(2, g.models().size());
        Model.Field friend = field(objectAt(g, "Pet"), "friend");
        assertEquals(new TypeNode.Ref(ModelId.of("Dog")), friend.type());
        assertEquals(Presence.REQUIRED_NULLABLE, friend.presence());
    }

    /* A reference to a schema that admits null makes the field nullable. */
    @Test
    void aReferenceToANullableSchemaIsNullable() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", nullable(object(props("name", string(null)))));
        c.put("Pet", object(props("friend", ref("Dog")), "friend"));
        assertEquals(Presence.REQUIRED_NULLABLE, field(objectAt(ModelResolver.resolve(c), "Pet"), "friend").presence());
    }

    /* A null among the values of an enum makes it nullable and is no member. */
    @Test
    void aNullEnumValueIsNoMember() {
        Schema<Object> level = new Schema<>();
        level.setType("string");
        level.setEnum(Arrays.<Object>asList("low", "high", null));
        Map<String, Schema<?>> c = components();
        c.put("Level", level);
        EnumModel e = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Level")));
        assertEquals(2, e.members().size());
    }

    /* An object that declares no property and no value schema is any object; a value schema types it. */
    @Test
    void anObjectWithoutPropertiesOrValueSchemaIsFreeForm() {
        Schema<Object> bare = new Schema<>();
        bare.setType("object");
        Schema<Object> anyValues = new Schema<>();
        anyValues.setType("object");
        anyValues.setAdditionalProperties(new Schema<Object>());
        Map<String, Schema<?>> c = components();
        c.put("Holder", object(props("bare", bare, "typed", anyValues, "strings", map(string(null)))));
        ObjectModel holder = objectAt(ModelResolver.resolve(c), "Holder");
        assertTrue(((TypeNode.MapOf) field(holder, "bare").type()).freeForm());
        assertFalse(((TypeNode.MapOf) field(holder, "typed").type()).freeForm());
        assertFalse(((TypeNode.MapOf) field(holder, "strings").type()).freeForm());
    }

    @Test
    void anObjectWithNoPropertiesAndNoAdditionalPropertiesIsAFreeFormMap() {
        Schema<Object> free = new Schema<>();
        free.setType("object");
        Schema<Object> open = new Schema<>();
        open.setType("object");
        open.setAdditionalProperties(true);
        Map<String, Schema<?>> c = components();
        c.put("Tier", object(props("meta", free, "extra", open)));
        ObjectModel tier = objectAt(ModelResolver.resolve(c), "Tier");
        assertTrue(((TypeNode.MapOf) field(tier, "meta").type()).freeForm());
        assertFalse(((TypeNode.MapOf) field(tier, "extra").type()).freeForm());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aSingleReferenceWrappedInAllOfWithADefaultResolvesToTheReference() {
        Schema<Object> wrapped = new Schema<>();
        wrapped.setAllOf(new java.util.ArrayList<Schema>(java.util.Collections.singletonList((Schema) ref("Availability"))));
        wrapped.setDefault("on-hold");
        Map<String, Schema<?>> c = components();
        c.put("Availability", enumOf("on-hold", "sold"));
        c.put("StockItem", object(props("availability", wrapped)));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(new TypeNode.Ref(ModelId.of("Availability")), field(objectAt(g, "StockItem"), "availability").type());
        assertFalse(g.models().containsKey(ModelId.of("StockItem#availability")));
    }

    @Test
    void aNumberWithNoFormatRecordsThatItHadNone() {
        assertEquals(TypeNode.Origin.UNFORMATTED_NUMBER, ModelResolver.scalarOf(primitive("number", null)).origin());
        assertEquals(TypeNode.Origin.DECLARED, ModelResolver.scalarOf(primitive("number", "double")).origin());
    }
}
