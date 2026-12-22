package io.github.mridang.codegen.generators.ruby;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.javaWithoutCapabilities;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class RubyModelValuesTest {

    private static final DocText DOC = new DocText(RubyModelDescriptor.DESCRIPTOR);
    private static final RubyModelValues VALUES = new RubyModelValues(DOC);
    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static DecidedModel decided(final Schema<?> schema) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", schema);
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Pet"));
    }

    private static Map<?, ?> view(final DecidedModel decided, final String description) {
        final CodegenModel model = new CodegenModel();
        model.description = description;
        model.vendorExtensions.put("decided", decided);
        model.vars = new ArrayList<>();
        for (final DecidedModel.Field field : decided.fields()) {
            final CodegenProperty property = new CodegenProperty();
            property.vendorExtensions.put("decided", field);
            model.vars.add(property);
        }
        VALUES.put(model);
        return (Map<?, ?>) model.vendorExtensions.get("rubyM");
    }

    private static Schema<?> pet(final String... required) {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        props.put("id", string("uuid"));
        return object(props, required);
    }

    @Test
    void aModelWithoutADecidedViewGetsNoValues() {
        final CodegenModel model = new CodegenModel();
        VALUES.put(model);
        assertEquals(false, model.vendorExtensions.containsKey("rubyM"));
    }

    @Test
    void aDescriptionReplacesTheStockSentence() {
        assertEquals(List.of(DOC.comment("A pet")), view(decided(pet()), "A pet").get("descriptions"));
        assertEquals(NO, view(decided(pet()), "A pet").get("undescribed"));
        assertEquals(YES, view(decided(pet()), null).get("undescribed"));
    }

    @Test
    void anEnumerationDocLineIsItsDescriptionOrAStockSentence() {
        final Map<?, ?> described = (Map<?, ?>) ((List<?>) view(decided(enumOf("open")), "States").get("enumerations")).get(0);
        assertEquals(DOC.comment("States"), described.get("docLine"));
        final Map<?, ?> stock = (Map<?, ?>) ((List<?>) view(decided(enumOf("open")), null).get("enumerations")).get(0);
        assertTrue(((String) stock.get("docLine")).startsWith("Enumeration of allowed values for "));
    }

    @Test
    void anEnumerationOpensItsBlockWithItsMembers() {
        final Map<?, ?> view = view(decided(enumOf("open", "closed")), null);
        final Map<?, ?> enumeration = (Map<?, ?>) ((List<?>) view.get("enumerations")).get(0);
        final List<?> members = (List<?>) enumeration.get("members");
        assertEquals(2, members.size());
        assertEquals(", ", ((Map<?, ?>) members.get(0)).get("separator"));
        assertEquals("", ((Map<?, ?>) members.get(1)).get("separator"));
        assertEquals(NO, view.get("classes"));
    }

    @Test
    void anObjectWithFieldsOpensTheClassBlock() {
        final Map<?, ?> view = view(decided(pet()), null);
        assertEquals(YES, view.get("classes"));
        assertEquals(YES, view.get("signatureClasses"));
        assertEquals(NO, view.get("emptyClasses"));
        assertEquals(2, ((List<?>) view.get("attributes")).size());
    }

    @Test
    void anObjectWithoutFieldsOpensTheEmptyClassBlock() {
        final Map<?, ?> view = view(decided(pet()).withFields(List.of()), null);
        assertEquals(NO, view.get("classes"));
    }

    @Test
    void aUuidFieldGetsItsFormat() {
        final List<?> formats = (List<?>) view(decided(pet()), null).get("formats");
        assertEquals(1, formats.size());
        assertEquals("id", ((Map<?, ?>) formats.get(0)).get("name"));
        assertEquals("uuid", ((Map<?, ?>) formats.get(0)).get("spelling"));
    }

    @Test
    void theFormatsOfAFieldFollowItsShape() {
        final DecidedModel.Field id = decided(pet()).fields().get(1);
        assertEquals(List.of(RubyModelValues.Format.UUID), RubyModelValues.formats(id, id.shape()));
        final DecidedModel.Field name = decided(pet()).fields().get(0);
        assertEquals(List.of(), RubyModelValues.formats(name, name.shape()));
    }

    @Test
    void anInt32KeepsItsFormatInAListAndInAMap() {
        final Schema<?> count = primitive("integer", "int32");
        final DecidedModel.Field list = decided(object(Map.of("counts", array(count)))).fields().get(0);
        assertEquals(List.of(RubyModelValues.Format.LIST_INT32), RubyModelValues.formats(list, list.shape()));
        final DecidedModel.Field map = decided(object(Map.of("counts", map(count)))).fields().get(0);
        assertEquals(List.of(RubyModelValues.Format.MAP_INT32), RubyModelValues.formats(map, map.shape()));
    }

    private static DecidedModel named(final String name, final Map<String, Schema<?>> components) {
        return SharedModelGenerator.generate(components, java()).models().get(ModelId.of(name));
    }

    private static Map<String, Schema<?>> union(final boolean discriminated) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Cat", object(new LinkedHashMap<>(Map.of("kind", string(null)))));
        components.put("Dog", object(new LinkedHashMap<>(Map.of("kind", string(null)))));
        final ComposedSchema pet = new ComposedSchema();
        pet.addOneOfItem(new Schema<>().$ref("#/components/schemas/Cat"));
        pet.addOneOfItem(new Schema<>().$ref("#/components/schemas/Dog"));
        if (discriminated) {
            pet.setDiscriminator(new Discriminator().propertyName("kind")
                    .mapping("cat", "#/components/schemas/Cat").mapping("dog", "#/components/schemas/Dog"));
        }
        components.put("Pet", pet);
        return components;
    }

    @Test
    void aUnionListsItsVariantsAndTheClassesAmongThem() {
        final Map<?, ?> view = view(named("Pet", union(false)), null);
        final List<?> variants = (List<?>) view.get("variants");
        assertEquals(2, variants.size());
        assertEquals(YES, ((Map<?, ?>) variants.get(0)).get("named"));
        assertEquals(NO, ((Map<?, ?>) variants.get(0)).get("byteScalars"));
        assertEquals(NO, ((Map<?, ?>) variants.get(0)).get("byteLists"));
        assertEquals(2, ((List<?>) view.get("classVariants")).size());
        assertNotEquals("Object", ((Map<?, ?>) variants.get(0)).get("typeText"));
        assertNotEquals("AnyType", ((Map<?, ?>) variants.get(0)).get("typeText"));
    }

    @Test
    void aFreeFormVariantIsAnObjectAndAnUntypedOneIsAnyType() {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        final Schema<Object> freeForm = new Schema<>();
        freeForm.setType("object");
        final ComposedSchema holder = new ComposedSchema();
        holder.addOneOfItem(freeForm);
        holder.addOneOfItem(new Schema<>());
        components.put("Holder", holder);
        final List<?> variants = (List<?>) view(named("Holder", components), null).get("variants");
        assertEquals("Object", ((Map<?, ?>) variants.get(0)).get("typeText"));
        assertEquals("AnyType", ((Map<?, ?>) variants.get(1)).get("typeText"));
    }

    @Test
    void aUnionWithoutADiscriminatorIsBuiltByTrial() {
        final Map<?, ?> view = view(named("Pet", union(false)), null);
        assertEquals(YES, view.get("trialBuilds"));
        assertEquals(NO, view.get("strictBuilds"));
        assertEquals(NO, view.get("defaultedBuilds"));
        assertEquals(NO, view.get("discriminators"));
    }

    @Test
    void aMappedUnionIsBuiltStrictly() {
        final Map<?, ?> view = view(named("Pet", union(true)), null);
        assertEquals(YES, view.get("strictBuilds"));
        assertEquals(NO, view.get("trialBuilds"));
        assertEquals(YES, view.get("mappingBlocks"));
        assertEquals(2, ((List<?>) view.get("mappingRows")).size());
        assertEquals(YES, view.get("baseStrict"));
        assertEquals(NO, view.get("baseDefaults"));
    }

    @Test
    void aTupleListsItsElementsAndTheirFormats() {
        final Map<String, Schema<?>> items = new LinkedHashMap<>();
        items.put("id", string("uuid"));
        items.put("name", string(null));
        final Schema<?> tuple = object(items, "id", "name");
        tuple.addExtension(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE, true);
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", tuple);
        final Map<?, ?> view = view(SharedModelGenerator.generate(components, javaWithoutCapabilities())
                .models().get(ModelId.of("Pet")), null);
        assertEquals(YES, view.get("tuples"));
        assertEquals(YES, view.get("signatureTuples"));
        assertEquals(2, ((List<?>) view.get("tupleFields")).size());
        assertEquals(1, ((List<?>) view.get("tupleFormats")).size());
    }

    @Test
    void aTupleElementIsDeclaredNilableOnlyWhenItIsNullable() {
        final Map<String, Schema<?>> items = new LinkedHashMap<>();
        items.put("id", string("uuid"));
        final Schema<?> name = string(null);
        name.setNullable(true);
        items.put("name", name);
        final Schema<?> tuple = object(items, "id", "name");
        tuple.addExtension(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE, true);
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", tuple);
        final DecidedModel decided = SharedModelGenerator.generate(components, javaWithoutCapabilities())
                .models().get(ModelId.of("Pet"));
        final Map<?, ?> view = view(decided, null);
        final List<?> fields = (List<?>) view.get("tupleFields");
        final Map<?, ?> id = (Map<?, ?>) fields.get(0);
        final Map<?, ?> nilable = (Map<?, ?>) fields.get(1);
        assertEquals(decided.fields().get(0).storedSignatureType(), id.get("readerType"));
        assertEquals(decided.fields().get(1).storedSignatureType() + "?", nilable.get("readerType"));
    }

    private static Map<?, ?> additional(final Object declared) {
        final Schema<?> schema = pet();
        schema.setAdditionalProperties(declared);
        final List<?> open = (List<?>) view(decided(schema), null).get("additionals");
        return (Map<?, ?>) open.get(0);
    }

    @Test
    void typedAdditionalPropertiesDeclareTheirType() {
        final Map<?, ?> open = additional(string("uuid"));
        final Map<?, ?> type = (Map<?, ?>) ((List<?>) open.get("types")).get(0);
        assertEquals(YES, type.get("uuidBlocks"));
        assertEquals(NO, type.get("byteBlocks"));
        assertEquals(NO, type.get("nullableBlocks"));
        assertEquals("UUID", open.get("valueType"));
    }

    @Test
    void additionalPropertiesWithoutADecidedTypeDeclareNoTypeConstant() {
        final Map<?, ?> open = additional(new Schema<>());
        assertEquals(NO, open.get("types"));
        assertEquals("untyped", open.get("valueType"));
    }

    @Test
    void aNullableAdditionalTypeIsMarkedOptionalInItsSignature() {
        final Schema<?> nullable = string("uuid");
        nullable.setNullable(true);
        final Map<?, ?> open = additional(nullable);
        assertEquals(YES, ((Map<?, ?>) ((List<?>) open.get("types")).get(0)).get("nullableBlocks"));
        assertTrue(((String) open.get("valueType")).endsWith("UUID?"));
    }

    @Test
    void aModelListsTheEnumsItDeclares() {
        final DecidedModel model = decided(pet()).withNestedEnums(List.of(decided(enumOf("open"))));
        assertEquals(1, ((List<?>) view(model, null).get("nestedEnums")).size());
        assertEquals(NO, view(decided(pet()), null).get("closedBlocks"));
    }

    @Test
    void externalDocumentationBecomesALink() {
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put("decided", decided(pet()));
        model.vars = new ArrayList<>();
        model.externalDocumentation = new ExternalDocumentation().url("https://x").description("More");
        VALUES.put(model);
        assertEquals(List.of(Map.of("url", "https://x", "explanation", DOC.line("More"))),
                ((Map<?, ?>) model.vendorExtensions.get("rubyM")).get("links"));
    }

    @Test
    void aModelWithoutAParentIsAPlainStruct() {
        assertEquals("Dry::Struct", view(decided(pet()), null).get("superclass"));
    }

    @Test
    void aModelWithAParentExtendsIt() {
        final io.github.mridang.codegen.generators.model.TypeNode text = io.github.mridang.codegen.generators.model.TypeNode.Scalar.of(
                io.github.mridang.codegen.generators.model.TypeNode.ScalarKind.STRING,
                io.github.mridang.codegen.generators.model.TypeNode.Wire.JSON_STRING);
        final io.github.mridang.codegen.generators.model.Model.Field kind = new io.github.mridang.codegen.generators.model.Model.Field(
                "kind", text, io.github.mridang.codegen.generators.model.Presence.REQUIRED, null, false, false, null);
        final io.github.mridang.codegen.generators.model.ObjectModel base =
                new io.github.mridang.codegen.generators.model.ObjectModel(ModelId.of("BaseThing"), "", List.of(kind),
                        null, null, "kind");
        final io.github.mridang.codegen.generators.model.ObjectModel child =
                new io.github.mridang.codegen.generators.model.ObjectModel(ModelId.of("Child"), "", List.of(kind),
                        null, ModelId.of("BaseThing"), null);
        final io.github.mridang.codegen.generators.model.ModelGraph graph = io.github.mridang.codegen.generators.model.ModelGraph.of(
                List.of(base, child), List.<String>of());
        final DecidedModel decided = io.github.mridang.codegen.generators.model.ModelRenderer.render(graph,
                io.github.mridang.codegen.generators.model.ModelDecisions.decide(graph, RubyModelDescriptor.DESCRIPTOR),
                RubyModelDescriptor.DESCRIPTOR).get(ModelId.of("Child"));
        assertEquals("BaseThing", decided.parent());
        assertEquals("BaseThing", view(decided, null).get("superclass"));
    }

    @Test
    void aRequiredFieldIsDeclaredRequired() {
        final Map<String, Object> row = RubyModelValues.field(decided(pet("name")).fields().get(0));
        assertEquals("Types::Required", row.get("attributeTail"));
        assertEquals(row.get("storedSignatureType"), row.get("readerType"));
    }

    @Test
    void anOptionalFieldIsOmittable() {
        final Map<String, Object> row = RubyModelValues.field(decided(pet()).fields().get(0));
        assertEquals("Types::Any.optional.meta(omittable: true)", row.get("attributeTail"));
        assertEquals(row.get("storedSignatureType") + "?", row.get("readerType"));
    }

    @Test
    void theKnownKeysAddTheAdditionalPropertiesOnlyWhenTheModelHasThem() {
        assertEquals("", view(decided(pet()), null).get("knownSuffix"));
        final Schema<?> schema = pet();
        schema.setAdditionalProperties(string("uuid"));
        assertEquals(" + [:additional_properties]", view(decided(schema), null).get("knownSuffix"));
    }

    @Test
    void theAttributeTypeTailFollowsTheFieldFlags() {
        final DecidedModel.Field field = decided(pet()).fields().get(0);
        assertEquals("Types::Required", RubyModelValues.field(decided(pet("name")).fields().get(0))
                .get("attributeTail"));
        assertEquals("Types::Any.optional.meta(omittable: true)", RubyModelValues.field(field).get("attributeTail"));
        assertEquals("Types::Any.optional.meta(omittable: true).default('x')",
                RubyModelValues.field(field.withDefault("'x'")).get("attributeTail"));
        final Map<String, Object> stored = RubyModelValues.field(field.withDefault("[]").emptyDefault(true));
        assertEquals("Types::Any.optional.meta(omittable: true).default(" + stored.get("name") + "_default.freeze)",
                stored.get("attributeTail"));
    }

    @Test
    void aDeclaredDefaultIsWrittenAsItIsAndAnEmptyOneFromItsVariable() {
        final DecidedModel.Field field = decided(pet()).fields().get(0);
        assertEquals("Types::Any.optional.meta(omittable: true).default('x')",
                RubyModelValues.field(field.withDefault("'x'")).get("attributeTail"));
        final Map<String, Object> empty = RubyModelValues.field(field.withDefault("[]").emptyDefault(true));
        assertEquals("Types::Any.optional.meta(omittable: true).default(" + empty.get("name") + "_default.freeze)",
                empty.get("attributeTail"));
    }

    @Test
    void aSymbolIsQuotedWhenItsNameIsNotOneWord() {
        assertEquals(":kind", RubyModelValues.symbol("kind"));
        assertEquals(":'pet-type'", RubyModelValues.symbol("pet-type"));
        assertEquals(":'@o\\'k'", RubyModelValues.symbol("@o'k"));
    }
}
