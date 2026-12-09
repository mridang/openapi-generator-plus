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
    void enumComponentIsAnEnumWithRawKindFromItsMembers() {
        Map<String, Schema<?>> c = components();
        c.put("Flag", enumOf("true", "false"));
        EnumModel flag = assertInstanceOf(EnumModel.class, ModelResolver.resolve(c).models().get(ModelId.of("Flag")));
        assertEquals(Literal.Kind.BOOL, flag.rawKind());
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
    void integerWithAnUnknownFormatIsTheDefaultIntegerKind() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("wait", primitive("integer", "uint16"), "size", primitive("integer", "uint64"))));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        for (String name : new String[] {"wait", "size"}) {
            TypeNode.Scalar t = assertInstanceOf(TypeNode.Scalar.class, field(pet, name).type());
            assertEquals(TypeNode.ScalarKind.INT32, t.kind());
            assertEquals(TypeNode.Origin.DECLARED, t.origin());
        }
    }

    @Test
    void integerWithoutFormatIsUnformattedWithoutTheNormalizer() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("count", primitive("integer", null))));
        TypeNode.Scalar count = assertInstanceOf(TypeNode.Scalar.class, field(objectAt(ModelResolver.resolve(c), "Pet"), "count").type());
        assertEquals(TypeNode.Origin.UNFORMATTED_INTEGER, count.origin());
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

    @Test
    void anObjectWithoutPropertiesOrAdditionalPropertiesIsAnyValue() {
        Map<String, Schema<?>> c = components();
        Schema<?> open = new io.swagger.v3.oas.models.media.ObjectSchema();
        Schema<?> mapped = new io.swagger.v3.oas.models.media.ObjectSchema();
        mapped.setAdditionalProperties(true);
        c.put("Pet", object(props("meta", open, "extra", mapped)));
        ObjectModel pet = objectAt(ModelResolver.resolve(c), "Pet");
        TypeNode.Scalar meta = assertInstanceOf(TypeNode.Scalar.class, field(pet, "meta").type());
        assertEquals(TypeNode.ScalarKind.ANY, meta.kind());
        assertInstanceOf(TypeNode.MapOf.class, field(pet, "extra").type());
    }

    @Test
    void anAllOfOfOneReferenceIsTheReferencedComponentEvenWithANarrowingEnum() {
        Map<String, Schema<?>> c = components();
        c.put("Kind", enumOf("a", "b"));
        Schema<Object> narrowed = new Schema<>();
        narrowed.setType("string");
        narrowed.setEnum(Arrays.asList((Object) "a"));
        narrowed.setAllOf(Arrays.asList(ref("Kind")));
        c.put("Pet", object(props("kind", narrowed)));
        TypeNode.Ref kind = assertInstanceOf(TypeNode.Ref.class,
                field(objectAt(ModelResolver.resolve(c), "Pet"), "kind").type());
        assertEquals(ModelId.of("Kind"), kind.target());
    }

    @Test
    void aPropertyRedeclaredByALaterAllOfMemberKeepsItsPlaceAndTakesTheLaterSchema() {
        Map<String, Schema<?>> c = components();
        Schema<?> pet = new Schema<>();
        pet.setAllOf(Arrays.asList(object(props("id", string(null), "name", string(null))),
                object(props("id", primitive("integer", "int32")))));
        c.put("Pet", pet);
        ObjectModel model = objectAt(ModelResolver.resolve(c), "Pet");
        assertEquals("id", model.fields().get(0).wireName());
        TypeNode.Scalar id = assertInstanceOf(TypeNode.Scalar.class, model.fields().get(0).type());
        assertEquals(TypeNode.ScalarKind.INT32, id.kind());
    }

    @Test
    void anInlineEnumRecordsTheScalarItsSchemaDeclares() {
        Map<String, Schema<?>> c = components();
        Schema<Object> grade = new Schema<>();
        grade.setType("integer");
        grade.setFormat("int32");
        grade.setEnum(Arrays.asList((Object) 1, 2));
        c.put("Pet", object(props("grade", grade)));
        ModelGraph g = ModelResolver.resolve(c);
        EnumModel e = (EnumModel) g.models().get(ModelId.inline(ModelId.of("Pet"), "grade"));
        assertEquals(TypeNode.ScalarKind.INT32, e.base().kind());
    }

    @Test
    void anAllOfOfADiscriminatedBaseHasThatBaseAsItsParent() {
        Map<String, Schema<?>> c = components();
        Schema<?> base = object(props("kind", string(null)));
        base.setDiscriminator(new Discriminator().propertyName("kind"));
        Schema<?> plain = object(props("id", string(null)));
        Schema<?> dog = new Schema<>();
        dog.setAllOf(Arrays.asList(ref("Animal"), object(props("bark", string(null)))));
        Schema<?> cat = new Schema<>();
        cat.setAllOf(Arrays.asList(ref("Plain"), object(props("purr", string(null)))));
        c.put("Animal", base);
        c.put("Plain", plain);
        c.put("Dog", dog);
        c.put("Cat", cat);
        ModelGraph g = ModelResolver.resolve(c);
        assertEquals(ModelId.of("Animal"), objectAt(g, "Dog").parent());
        assertEquals(2, objectAt(g, "Dog").fields().size());
        assertNull(objectAt(g, "Cat").parent());
        assertNull(objectAt(g, "Animal").parent());
    }

    @Test
    void anAllOfThatOnlyWrapsAUnionIsThatUnion() {
        Map<String, Schema<?>> c = components();
        c.put("Pet", object(props("a", string(null))));
        c.put("Choice", oneOf(null, ref("Pet"), string(null)));
        Schema<?> wrapper = new Schema<>();
        wrapper.setAllOf(Arrays.asList(ref("Choice")));
        c.put("Wrapper", wrapper);
        ModelGraph g = ModelResolver.resolve(c);
        UnionModel u = assertInstanceOf(UnionModel.class, g.models().get(ModelId.of("Wrapper")));
        assertEquals(2, u.variants().size());
    }

    @Test
    void aDiscriminatedAllOfOverAUnionIsAnObjectWithTheVariantProperties() {
        Map<String, Schema<?>> c = components();
        Schema<?> alpha = object(props("a", string(null)), "a");
        Schema<?> beta = object(props("b", string(null)));
        c.put("Alpha", alpha);
        c.put("Beta", beta);
        c.put("Choice", oneOf(null, ref("Alpha"), ref("Beta")));
        Schema<?> wrapper = new Schema<>();
        wrapper.setAllOf(Arrays.asList(ref("Choice")));
        wrapper.setDiscriminator(new Discriminator().propertyName("type"));
        c.put("Wrapper", wrapper);
        ObjectModel w = objectAt(ModelResolver.resolve(c), "Wrapper");
        assertEquals(Presence.REQUIRED, field(w, "a").presence());
        assertEquals(Presence.OPTIONAL, field(w, "b").presence());
    }

    @Test
    void aSchemaWithNoTypeAcceptsNull() {
        Map<String, Schema<?>> c = components();
        c.put("Holder", object(props("any", new Schema<>(), "s", string(null)), "any", "s"));
        ObjectModel holder = objectAt(ModelResolver.resolve(c), "Holder");
        assertEquals(Presence.REQUIRED_NULLABLE, field(holder, "any").presence());
        assertEquals(Presence.REQUIRED, field(holder, "s").presence());
    }

    @Test
    void aPasswordFormatFieldIsASecret() {
        Map<String, Schema<?>> c = components();
        c.put("Login", object(props("pass", string("password"), "user", string(null))));
        ObjectModel login = objectAt(ModelResolver.resolve(c), "Login");
        assertTrue(field(login, "pass").secret());
        assertFalse(field(login, "user").secret());
    }

    @Test
    void aReferenceToANullableSchemaIsNullable() {
        Map<String, Schema<?>> c = components();
        Schema<?> maybe = object(props("a", string(null)));
        maybe.setNullable(true);
        c.put("Maybe", maybe);
        c.put("Holder", object(props("m", ref("Maybe"), "s", string(null)), "m", "s"));
        ObjectModel holder = objectAt(ModelResolver.resolve(c), "Holder");
        assertEquals(Presence.REQUIRED_NULLABLE, field(holder, "m").presence());
        assertEquals(Presence.REQUIRED, field(holder, "s").presence());
    }

    @Test
    void anIpFormatIsItsOwnKindAndFallsBackToAString() {
        Map<String, Schema<?>> c = components();
        c.put("Host", object(props("v4", string("ipv4"), "v6", string("ipv6"))));
        ObjectModel host = objectAt(ModelResolver.resolve(c), "Host");
        assertEquals(TypeNode.ScalarKind.IPV4, ((TypeNode.Scalar) field(host, "v4").type()).kind());
        assertEquals(TypeNode.ScalarKind.IPV6, ((TypeNode.Scalar) field(host, "v6").type()).kind());
        assertEquals(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.IPV4.fallback());
        assertEquals(TypeNode.ScalarKind.STRING, TypeNode.ScalarKind.IPV6.fallback());
    }
}
