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

import io.github.mridang.codegen.generators.helpers.ModelFixtures;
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

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aFieldThatReferencesAUnionWithANullBranchIsNullable() {
        Schema<Object> nullBranch = new Schema<>();
        nullBranch.setType("null");
        Schema<Object> maybe = new Schema<>();
        maybe.setAnyOf(new java.util.ArrayList<Schema>(Arrays.asList((Schema) ref("Name"), (Schema) nullBranch)));
        Map<String, Schema<?>> c = components();
        c.put("Name", enumOf("a", "b"));
        c.put("Maybe", maybe);
        c.put("Pet", object(props("model", ref("Maybe"), "plain", ref("Name")), "model", "plain"));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals(Presence.REQUIRED_NULLABLE, field(pet, "model").presence());
        assertEquals(Presence.REQUIRED, field(pet, "plain").presence());
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void aWrapperOfAScalarAliasDeclaresNoModel() {
        Map<String, Schema<?>> c = components();
        c.put("Anchor", string(null));
        Schema<Object> wrapper = new Schema<>();
        wrapper.setAllOf(new java.util.ArrayList<>(Arrays.asList((Schema) ref("Anchor"))));
        c.put("Wrapped", wrapper);
        c.put("Choice", oneOf(null, ref("Wrapped"), ref("Anchor")));
        ModelGraph g = ModelResolver.resolve(c);
        assertNull(g.models().get(ModelId.of("Wrapped")));
        UnionModel choice = assertInstanceOf(UnionModel.class, g.models().get(ModelId.of("Choice")));
        assertInstanceOf(TypeNode.Scalar.class, choice.variants().get(0).type());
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
    void aValueAnEnumListsTwiceIsOneMemberAndTheFirstListingWins() {
        Map<String, Schema<?>> c = components();
        Schema<?> s = enumOf("a", "b", "a", "c", "b");
        s.addExtension("x-enum-varnames", java.util.Arrays.asList("ALPHA", "BETA", "AGAIN", "GAMMA", "BETA_2"));
        c.put("Letter", s);
        EnumModel letter = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Letter")));
        assertEquals(java.util.Arrays.asList("a", "b", "c"),
                letter.members().stream().map(Model.Member::wireValue).collect(java.util.stream.Collectors.toList()));
        assertEquals("GAMMA", letter.members().get(2).authorName());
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
    void anArrayDefaultIsNotReportedAsDropped() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("tags", withDefault(array(string(null)), Arrays.asList("a")))));
        ModelGraph g = ModelResolver.resolve(c);
        assertTrue(g.diagnostics().stream().noneMatch(d -> d.contains("the default is dropped")));
    }

    @Test
    void fittingDefaultIsKeptWithItsKind() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("age", withDefault(primitive("integer", "int32"), 4))));
        Literal def = field(objectAt(ModelResolver.resolve(c), "Pet"), "age").defaultValue();
        assertEquals(Literal.of(Literal.Kind.INT32, "4"), def);
    }

    @Test
    void unformattedIntegerDefaultIsAnUnformattedIntegerLiteral() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("age", withDefault(primitive("integer", null), 4))));
        Literal def = field(objectAt(ModelResolver.resolve(c), "Pet"), "age").defaultValue();
        assertEquals(Literal.of(Literal.Kind.UNFORMATTED_INTEGER, "4"), def);
    }

    @Test
    void declaredInt64DefaultStaysAnInt64Literal() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("age", withDefault(primitive("integer", "int64"), 4))));
        Literal def = field(objectAt(ModelResolver.resolve(c), "Pet"), "age").defaultValue();
        assertEquals(Literal.of(Literal.Kind.INT64, "4"), def);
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
    void anEnumOfOnlyNullIsItsTypeNotAnEnumModel() {
        Schema<Object> result = new Schema<>();
        result.setType("object");
        result.setNullable(true);
        result.setEnum(Arrays.<Object>asList((Object) null));
        Map<String, Schema<?>> c = components();
        c.put("Failure", object(props("result", result), "result"));
        ModelGraph g = ModelResolver.resolve(c);
        assertTrue(g.models().values().stream().noneMatch(EnumModel.class::isInstance));
        assertFalse(field(objectAt(g, "Failure"), "result").type() instanceof TypeNode.Ref);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void aOneBranchWrapperOfAReferenceInAUnionIsFlattenedToThatReference() {
        Schema<Object> wrapper = new Schema<>();
        wrapper.setOneOf(Arrays.<Schema>asList(ref("EffortEnum")));
        Schema<Object> nothing = new Schema<>();
        nothing.setType("null");
        Schema<Object> effort = new Schema<>();
        effort.setAnyOf(Arrays.<Schema>asList(wrapper, nothing));
        Map<String, Schema<?>> c = components();
        c.put("EffortEnum", enumOf("low", "high"));
        c.put("Effort", effort);
        ModelGraph g = ModelResolver.resolve(c);
        UnionModel union = assertInstanceOf(UnionModel.class, g.models().get(ModelId.of("Effort")));
        assertEquals(1, union.variants().size());
        assertEquals(ModelId.of("EffortEnum"), assertInstanceOf(TypeNode.Ref.class, union.variants().get(0).type()).target());
    }

    @Test
    @SuppressWarnings("rawtypes")
    void anArrayOfInlineEnumInAUnionIsItsScalarWhereTheLanguageCannotNestAnEnum() {
        Schema<Object> items = new Schema<>();
        items.setType("string");
        items.setEnum(Arrays.<Object>asList("visa", "mastercard"));
        Schema<Object> array = new Schema<>();
        array.setType("array");
        array.setItems(items);
        Schema<Object> blocked = new Schema<>();
        blocked.setOneOf(Arrays.<Schema>asList(array, enumOf("all")));
        Map<String, Schema<?>> c = components();
        c.put("Params", object(props("blocked", blocked)));
        ModelGraph g = ModelResolver.resolve(c, ModelFixtures.go());
        assertTrue(g.models().values().stream().noneMatch(EnumModel.class::isInstance));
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
        OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                """
                                                         openapi: 3.0.3
                                                         info: {title: t, version: '1'}
                                                         paths: {}
                                                         components:
                                                           schemas:
                                                             Pet:
                                                               type: object
                                                               properties:
                                                                 count: {type: integer}
                                                                 declared: {type: integer, format: int64}
                                                         """,
                                null,
                                null)
                        .getOpenAPI();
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
    void aLaterAllOfMemberRestatesAPropertyOfTheBaseAtTheBasesPlace() {
        Map<String, Schema<?>> c = components();
        c.put("Base", object(props("id", string(null), "data", array(object(props("x", string(null)))))));
        Schema<Object> thing = new Schema<>();
        thing.setAllOf(Arrays.asList(ref("Base"), object(props("data", array(ref("Item"))))));
        c.put("Item", object(props("name", string(null))));
        c.put("Thing", thing);
        ObjectModel t = objectAt(ModelResolver.resolve(c), "Thing");
        assertEquals("id", t.fields().get(0).wireName());
        TypeNode.ListOf data = assertInstanceOf(TypeNode.ListOf.class, field(t, "data").type());
        assertEquals(new TypeNode.Ref(ModelId.of("Item")), data.item());
    }

    @Test
    void aFieldIsNullableWhenItsReferencedSchemaAcceptsNull() {
        Map<String, Schema<?>> c = components();
        Schema<Object> nullType = new Schema<>();
        nullType.setType("null");
        Schema<Object> choice = new Schema<>();
        choice.setAnyOf(Arrays.asList(ref("Pet"), string(null), nullType));
        c.put("Pet", object(props("name", string(null))));
        c.put("Choice", choice);
        c.put("Holder", object(props("a", ref("Choice"), "b", ref("Pet")), "a", "b"));
        ObjectModel h = objectAt(ModelResolver.resolve(c), "Holder");
        assertEquals(Presence.REQUIRED_NULLABLE, field(h, "a").presence());
        assertEquals(Presence.REQUIRED, field(h, "b").presence());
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

    @Test
    void binaryAndAddressStringsHaveTheirOwnKindsAndByteStaysBytes() {
        assertEquals(TypeNode.ScalarKind.BINARY, ModelResolver.scalarOf(string("binary")).kind());
        assertEquals(TypeNode.ScalarKind.BYTES, ModelResolver.scalarOf(string("byte")).kind());
        assertEquals(TypeNode.ScalarKind.IPV4, ModelResolver.scalarOf(string("ipv4")).kind());
        assertEquals(TypeNode.ScalarKind.IPV6, ModelResolver.scalarOf(string("ipv6")).kind());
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
    void aReferenceNarrowedByAnInlineEnumInAnAllOfResolvesToTheReferencedEnum() {
        Map<String, Schema<?>> c = components();
        c.put("Kind", enumOf("letter", "parcel"));
        c.put("Dossier", object(props("kind", ModelFixtures.allOf(ref("Kind"), enumOf("letter")))));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(new TypeNode.Ref(ModelId.of("Kind")), field(objectAt(g, "Dossier"), "kind").type());
        assertFalse(g.models().containsKey(ModelId.of("Dossier#kind")));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aReferenceExcludedFromSomeValuesOrRestatedAsAListResolvesToTheReference() {
        Schema<Object> excluding = new Schema<>();
        excluding.setNot(enumOf("end_user"));
        Schema<Object> restated = new Schema<>();
        restated.setType("array");
        restated.setItems(string(null));
        Map<String, Schema<?>> c = components();
        c.put("Kind", enumOf("self_hosted", "end_user"));
        c.put("Names", array(string(null)));
        c.put("Holder", object(props("kind", ModelFixtures.allOf(ref("Kind"), excluding),
                "names", ModelFixtures.allOf(ref("Names"), restated))));
        ObjectModel holder = objectAt(ModelResolver.resolve(c), "Holder");
        assertEquals(new TypeNode.Ref(ModelId.of("Kind")), field(holder, "kind").type());
        assertInstanceOf(TypeNode.ListOf.class, field(holder, "names").type());
    }

    @Test
    void aNumberWithNoFormatRecordsThatItHadNone() {
        assertEquals(TypeNode.Origin.UNFORMATTED_NUMBER, ModelResolver.scalarOf(primitive("number", null)).origin());
        assertEquals(TypeNode.Origin.DECLARED, ModelResolver.scalarOf(primitive("number", "double")).origin());
    }

    @Test
    void aComponentThatOnlyWrapsAReferenceToAScalarIsAnAliasOfThatScalar() {
        Map<String, Schema<?>> c = components();
        c.put("Code", string(null));
        Schema<?> wrapper = new Schema<>();
        wrapper.setAllOf(java.util.List.of(ref("Code")));
        wrapper.setTitle("Titled code");
        c.put("TitledCode", wrapper);
        c.put("Holder", object(props("code", ref("TitledCode")), "code"));
        ModelGraph g = ModelResolver.resolve(c);
        assertFalse(g.models().containsKey(ModelId.of("TitledCode")));
        assertEquals(TypeNode.ScalarKind.STRING, ((TypeNode.Scalar) field(objectAt(g, "Holder"), "code").type()).kind());
    }

    @Test
    void aComponentThatWrapsAReferenceToAModelStaysAModel() {
        Map<String, Schema<?>> c = components();
        c.put("Base", object(props("a", string(null))));
        Schema<?> wrapper = new Schema<>();
        wrapper.setAllOf(java.util.List.of(ref("Base")));
        c.put("Derived", wrapper);
        assertTrue(ModelResolver.resolve(c).models().containsKey(ModelId.of("Derived")));
    }

    @Test
    void aUniqueListOfDecimalsStaysAListOnlyWhereTheDescriptorSaysItsDecimalHasNoValueEquality() {
        Schema<?> decimals = array(primitive("number", "decimal"));
        decimals.setUniqueItems(true);
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("fees", decimals)));
        io.github.mridang.codegen.generators.model.ModelDescriptor listing = io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder()
                .uniqueDecimalsAreList(true).build();
        assertFalse(((TypeNode.ListOf) field(objectAt(ModelResolver.resolve(c, listing), "Pet"), "fees").type())
                .unique());
        assertTrue(((TypeNode.ListOf) field(objectAt(ModelResolver.resolve(c,
                io.github.mridang.codegen.generators.helpers.ModelFixtures.java()), "Pet"), "fees").type())
                .unique());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void anAllOfThatOnlyWrapsAnAnyOfIsAnInclusiveUnion() {
        Schema<Object> union = new Schema<>();
        union.setAnyOf(new java.util.ArrayList<Schema>(Arrays.asList((Schema) ref("A"), (Schema) ref("B"))));
        Schema<Object> wrapper = new Schema<>();
        wrapper.setAllOf(new java.util.ArrayList<Schema>(java.util.Collections.singletonList((Schema) union)));
        Map<String, Schema<?>> c = components();
        c.put("A", object(props("a", string(null))));
        c.put("B", object(props("b", string(null))));
        c.put("Event", wrapper);
        UnionModel event = assertInstanceOf(UnionModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Event")));
        assertTrue(event.inclusive());
        assertEquals(2, event.variants().size());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void anAnyOfNextToPropertiesInAnAllOfContributesEveryAlternativesPropertiesAsOptionalUnlessAllRequireThem() {
        Schema<Object> union = new Schema<>();
        union.setAnyOf(new java.util.ArrayList<Schema>(Arrays.asList((Schema) ref("A"), (Schema) ref("B"))));
        Schema<Object> wrapper = new Schema<>();
        wrapper.setAllOf(new java.util.ArrayList<Schema>(Arrays.asList(
                (Schema) union, (Schema) object(props("lane", string(null))))));
        Map<String, Schema<?>> c = components();
        c.put("A", object(props("type", string(null), "a", string(null)), "type", "a"));
        c.put("B", object(props("type", string(null), "b", string(null)), "type"));
        c.put("Event", wrapper);
        ObjectModel event = objectAt(ModelResolver.resolve(c), "Event");
        assertEquals(Presence.REQUIRED, field(event, "type").presence());
        assertEquals(Presence.OPTIONAL, field(event, "a").presence());
        assertEquals(Presence.OPTIONAL, field(event, "b").presence());
        assertEquals(Presence.OPTIONAL, field(event, "lane").presence());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aConstAndAnInlineEnumOfOneValueEachFixTheDefaultOfTheirField() {
        Schema<Object> constant = new Schema<>();
        constant.setType("string");
        constant.setConst("thread_item");
        Schema<Object> single = new Schema<>();
        single.setType("string");
        single.setEnum(new java.util.ArrayList<Object>(java.util.List.of("only")));
        Schema<Object> several = new Schema<>();
        several.setType("string");
        several.setEnum(new java.util.ArrayList<Object>(java.util.List.of("a", "b")));
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("kind", constant, "mode", single, "tier", several)));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals(Literal.of(Literal.Kind.STRING, "thread_item"), field(pet, "kind").defaultValue());
        assertEquals(Literal.of(Literal.Kind.STRING, "only"), field(pet, "mode").defaultValue());
        assertNull(field(pet, "tier").defaultValue());
    }

    @Test
    void aListItemAndAMapValueRecordWhetherTheyMayBeNull() {
        Map<String, Schema<?>> c = components();
        c.put("Box", object(props("some", array(nullable(string(null))), "none", array(string(null)),
                "by_name", map(nullable(string(null))))));
        ObjectModel box = objectAt(ModelResolver.resolve(c), "Box");

        assertTrue(assertInstanceOf(TypeNode.ListOf.class, field(box, "some").type()).nullableItem());
        assertFalse(assertInstanceOf(TypeNode.ListOf.class, field(box, "none").type()).nullableItem());
        assertTrue(assertInstanceOf(TypeNode.MapOf.class, field(box, "by_name").type()).nullableValue());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aDiscriminatorMappingNamesItsModelByReferenceOrByBareName() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("kind", string(null))));
        c.put("Cat", object(props("kind", string(null))));
        Discriminator kind = new Discriminator().propertyName("kind");
        kind.mapping("hound", "#/components/schemas/Dog");
        kind.mapping("tom", "Cat");
        Schema pet = oneOf("kind", ref("Dog"), ref("Cat"));
        pet.setDiscriminator(kind);
        c.put("Pet", pet);

        UnionModel union = assertInstanceOf(UnionModel.class,
                ModelResolver.resolve(c).models().get(ModelId.of("Pet")));

        Map<String, ModelId> expected = new LinkedHashMap<>();
        expected.put("hound", ModelId.of("Dog"));
        expected.put("tom", ModelId.of("Cat"));
        assertEquals(expected, union.discriminatorMapping());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    @Test
    void aDiscriminatorMappingEntryOutsideTheUnionIsDropped() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("kind", string(null))));
        c.put("Cat", object(props("kind", string(null))));
        c.put("Fish", object(props("kind", string(null))));
        Discriminator kind = new Discriminator().propertyName("kind");
        kind.mapping("hound", "#/components/schemas/Dog");
        kind.mapping("gill", "#/components/schemas/Fish");
        Schema pet = oneOf("kind", ref("Dog"), ref("Cat"));
        pet.setDiscriminator(kind);
        c.put("Pet", pet);

        UnionModel union = assertInstanceOf(UnionModel.class,
                ModelResolver.resolve(c).models().get(ModelId.of("Pet")));

        Map<String, ModelId> expected = new LinkedHashMap<>();
        expected.put("hound", ModelId.of("Dog"));
        assertEquals(expected, union.discriminatorMapping());
    }

    @Test
    void anObjectThatForbidsUnevaluatedPropertiesIsClosed() {
        Map<String, Schema<?>> c = components();
        Schema<?> closed = object(props("a", string(null)));
        Schema<?> forbidden = new io.swagger.v3.oas.models.media.JsonSchema();
        forbidden.setBooleanSchemaValue(false);
        closed.setUnevaluatedProperties(forbidden);
        c.put("Closed", closed);
        c.put("Open", object(props("a", string(null))));
        ModelGraph g = ModelResolver.resolve(c);
        assertTrue(objectAt(g, "Closed").closed());
        assertFalse(objectAt(g, "Open").closed());
    }

    @Test
    void anAllOfOfOneReferenceThatTypesItsExtrasIsAModelOfItsOwn() {
        Map<String, Schema<?>> c = components();
        c.put("Base", object(props("a", string(null))));
        Schema<Object> typed = new Schema<>();
        typed.setAllOf(new java.util.ArrayList<>(java.util.List.of(new Schema<>().$ref("#/components/schemas/Base"))));
        typed.setAdditionalProperties(string(null));
        Schema<Object> bare = new Schema<>();
        bare.setAllOf(new java.util.ArrayList<>(java.util.List.of(new Schema<>().$ref("#/components/schemas/Base"))));
        c.put("Holder", object(props("typed", typed, "bare", bare)));
        ObjectModel holder = objectAt(ModelResolver.resolve(c), "Holder");
        assertEquals(new TypeNode.Ref(ModelId.of("Base")), field(holder, "bare").type());
        assertFalse(field(holder, "typed").type().equals(field(holder, "bare").type()));
    }

    @Test
    void aPropertyIsDeprecatedWhenItsOnlyRealUnionMemberIs() {
        Schema<?> member = string(null);
        member.setDeprecated(true);
        Schema<Object> union = new Schema<>();
        union.setAnyOf(Arrays.asList(member, primitive("null", null)));
        Map<String, Schema<?>> c = components();
        c.put("Holder", object(props("value", union)));
        assertTrue(objectAt(ModelResolver.resolve(c, FOLLOWS), "Holder").fields().get(0).deprecated());
    }

    @Test
    void aPropertyIsDeprecatedWhenTheComponentItReferencesIs() {
        Schema<?> lifted = object(props("a", string(null)));
        lifted.setDeprecated(true);
        Map<String, Schema<?>> c = components();
        c.put("Lifted", lifted);
        c.put("Holder", object(props("value", ref("Lifted"))));
        assertTrue(objectAt(ModelResolver.resolve(c, FOLLOWS), "Holder").fields().get(0).deprecated());
    }

    @Test
    void aPropertyOfAnUndeprecatedUnionIsNotDeprecated() {
        Map<String, Schema<?>> c = components();
        c.put("Holder", object(props("value", nullable(string(null)))));
        assertFalse(objectAt(ModelResolver.resolve(c, FOLLOWS), "Holder").fields().get(0).deprecated());
    }

    private static final io.github.mridang.codegen.generators.model.ModelDescriptor FOLLOWS =
            io.github.mridang.codegen.generators.helpers.ModelFixtures.javaBuilder().deprecatedByReference(true).build();

    @Test
    void aReferenceIsNotReadForDeprecationUnlessTheLanguageAsks() {
        Schema<?> lifted = object(props("a", string(null)));
        lifted.setDeprecated(true);
        Map<String, Schema<?>> c = components();
        c.put("Lifted", lifted);
        c.put("Holder", object(props("value", ref("Lifted"))));
        assertFalse(objectAt(ModelResolver.resolve(c), "Holder").fields().get(0).deprecated());
    }

    @Test
    void aNumberEnumDefaultNamesTheMemberOfTheSameAmount() {
        Schema<?> weight = new Schema<Object>().type("number");
        @SuppressWarnings("unchecked")
        Schema<Object> open = (Schema<Object>) weight;
        open.setEnum(java.util.Arrays.asList(new java.math.BigDecimal("0.5"), new java.math.BigDecimal("1.0")));
        open.setDefault(1);
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("weight", weight)));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals("1.0", field(pet, "weight").defaultValue().value());
    }

    @Test
    void aDefaultThatIsTheOneLegalValueIsMarkedConstant() {
        Schema<?> kind = new Schema<Object>().type("string");
        kind.setConst("cat");
        Schema<?> age = withDefault(primitive("integer", "int32"), 4);
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("kind", kind, "age", age), "kind", "age"));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        assertTrue(field(pet, "kind").constant());
        assertFalse(field(pet, "age").constant());
    }

    @Test
    void aFreeFormComponentStaysAMapWhereTheDescriptorSaysSo() {
        Map<String, io.swagger.v3.oas.models.media.Schema<?>> components = new java.util.LinkedHashMap<>();
        components.put("Bag", new io.swagger.v3.oas.models.media.ObjectSchema());
        io.swagger.v3.oas.models.media.ObjectSchema holder = new io.swagger.v3.oas.models.media.ObjectSchema();
        holder.addProperty("named", new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/Bag"));
        holder.addProperty("inline", new io.swagger.v3.oas.models.media.ObjectSchema());
        components.put("Holder", holder);
        ModelDescriptor kotlin = io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor.DESCRIPTOR;

        ObjectModel resolved = (ObjectModel) ModelResolver.resolve(components, kotlin).models()
                .get(ModelId.of("Holder"));

        org.junit.jupiter.api.Assertions.assertTrue(resolved.fields().get(0).type() instanceof TypeNode.MapOf);
        org.junit.jupiter.api.Assertions.assertTrue(resolved.fields().get(1).type() instanceof TypeNode.Scalar);
    }

    @Test
    void aTitledVariantWithoutAMappingKeepsTheSchemaNameAsItsDiscriminatorValue() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("kind", string(null))));
        Schema<?> titled = ref("Dog");
        titled.setTitle("Content");
        Schema<?> pet = oneOf(null, titled);
        pet.setDiscriminator(new Discriminator().propertyName("kind"));
        c.put("Pet", pet);
        UnionModel u = assertInstanceOf(UnionModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Pet")));
        assertEquals("Dog", u.variants().get(0).discriminatorValue());
    }

    @Test
    void anArrayOfAnInlineEnumInAUnionIsAnArrayOfTheScalarInEveryLanguageThatNestsEnums() {
        for (ModelDescriptor descriptor : new ModelDescriptor[] {
            io.github.mridang.codegen.generators.csharp.CSharpModelDescriptor.DESCRIPTOR,
            io.github.mridang.codegen.generators.kotlin.KotlinModelDescriptor.DESCRIPTOR,
            io.github.mridang.codegen.generators.ruby.RubyModelDescriptor.DESCRIPTOR,
            io.github.mridang.codegen.generators.java.JavaModelDescriptor.DESCRIPTOR}) {
            Map<String, Schema<?>> c = components();
            Schema<Object> items = new Schema<>();
            items.setType("string");
            items.setEnum(new java.util.ArrayList<>(Arrays.asList((Object) "card", "link")));
            Schema<Object> array = new Schema<>();
            array.setType("array");
            array.setItems(items);
            c.put("Methods", oneOf(null, array, primitive("integer", "int32")));
            ModelGraph g = ModelResolver.resolve(c, descriptor);
            UnionModel u = assertInstanceOf(UnionModel.class, g.models().get(ModelId.of("Methods")));
            TypeNode item = assertInstanceOf(TypeNode.ListOf.class, u.variants().get(0).type()).item();
            assertEquals(TypeNode.ScalarKind.STRING, assertInstanceOf(TypeNode.Scalar.class, item).kind());
            assertFalse(g.models().keySet().stream().anyMatch(id -> id.key().contains("#")),
                    "no enum is left behind that nothing declares");
        }
    }

    @Test
    void aUnionWithANullMemberIsNullable() {
        Map<String, Schema<?>> c = components();
        c.put("Dog", object(props("name", string(null))));
        Schema<?> nothing = new io.swagger.v3.oas.models.media.Schema<>().type("null");
        c.put("Pet", oneOf(null, ref("Dog"), nothing));
        c.put("Other", oneOf(null, ref("Dog")));
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(true, assertInstanceOf(UnionModel.class, g.models().get(ModelId.of("Pet"))).nullable());
        assertEquals(false, assertInstanceOf(UnionModel.class, g.models().get(ModelId.of("Other"))).nullable());
    }

    @Test
    void aPasswordFormatIsAPasswordKindOnlyWhereTheLanguageDeclaresATextForIt() {
        Schema<?> password = string("password");
        Map<String, Schema<?>> c = components();
        c.put("Account", object(props("secret", password), "secret"));

        Model.Field plain = field(objectAt(ModelResolver.resolve(c), "Account"), "secret");
        Model.Field held = field(objectAt(ModelResolver.resolve(c,
                io.github.mridang.codegen.generators.java.JavaModelDescriptor.DESCRIPTOR), "Account"), "secret");

        assertEquals(TypeNode.ScalarKind.STRING, ((TypeNode.Scalar) plain.type()).kind());
        assertEquals(TypeNode.ScalarKind.PASSWORD, ((TypeNode.Scalar) held.type()).kind());
        assertTrue(held.secret());
    }

    @Test
    void aVariantTakesTheMappedValueOfABareSchemaName() {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Cat", io.github.mridang.codegen.generators.helpers.ModelFixtures.object(
                Map.of("kind", io.github.mridang.codegen.generators.helpers.ModelFixtures.string(null)), "kind"));
        final Schema<?> pet = io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf("kind",
                io.github.mridang.codegen.generators.helpers.ModelFixtures.ref("Cat"));
        pet.getDiscriminator().mapping("kitty", "Cat");
        components.put("Pet", pet);
        assertEquals("kitty", java.util.Objects.requireNonNull(SharedModelGenerator.generate(components,
                io.github.mridang.codegen.generators.helpers.ModelFixtures.java()).models().get(ModelId.of("Pet")))
                .variants().get(0).discriminatorValue());
    }
}
