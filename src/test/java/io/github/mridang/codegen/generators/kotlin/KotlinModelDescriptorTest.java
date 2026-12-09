package io.github.mridang.codegen.generators.kotlin;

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

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelDescriptor;
import io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class KotlinModelDescriptorTest {

    private static final ModelDescriptor KOTLIN = KotlinModelDescriptor.DESCRIPTOR;

    private static Map<ModelId, DecidedModel> generate() {
        Map<String, Schema<?>> pet = new LinkedHashMap<>();
        pet.put("id", primitive("integer", "int64"));
        pet.put("name", string(null));
        pet.put("nick", nullable(string(null)));
        pet.put("tags", array(string(null)));
        pet.put("labels", map(primitive("integer", "int32")));
        pet.put("born", string("date"));
        pet.put("error", ref("Error"));
        pet.put("status", ref("Status"));
        Map<String, Schema<?>> error = new LinkedHashMap<>();
        error.put("message", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", object(pet, "name", "nick"));
        components.put("Error", object(error));
        components.put("Status", enumOf("try", "available"));
        return SharedModelGenerator.generate(components, KOTLIN).models();
    }

    @Test
    void fieldsPrintKotlinTypesWithTheNullableMark() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals("Long?", pet.fields().get(0).typeText());
        assertEquals("String", pet.fields().get(1).typeText());
        assertEquals("String?", pet.fields().get(2).typeText());
        assertEquals("List<String>?", pet.fields().get(3).typeText());
        assertEquals("Map<String, Int>?", pet.fields().get(4).typeText());
        assertEquals("LocalDate?", pet.fields().get(5).typeText());
    }

    @Test
    void aModelNamedLikeAStandardLibraryTypeTakesTheModelPrefix() {
        Map<ModelId, DecidedModel> models = generate();
        assertEquals("ModelError", models.get(ModelId.of("Error")).typeName());
        assertEquals("ModelError?", models.get(ModelId.of("Pet")).fields().get(6).typeText());
    }

    @Test
    void anEnumEntryNamedLikeAKeywordIsNotEscaped() {
        DecidedModel status = generate().get(ModelId.of("Status"));
        assertEquals("TRY", status.members().get(0).name());
        assertEquals("\"try\"", status.members().get(0).literal());
        assertFalse(KOTLIN.escapes(CasingKind.ENUM_MEMBER));
    }

    @Test
    void aFieldNamedLikeAKeywordTakesTheLeadingUnderscore() {
        assertTrue(KOTLIN.escapes(CasingKind.FIELD));
        assertTrue(KOTLIN.reserved().contains("val"));
        assertEquals("_val", io.github.mridang.codegen.generators.model.NamePipeline.apply(
                "val", CasingKind.FIELD, KOTLIN, "Pet#val"));
    }

    @Test
    void importsAreTheKotlinPackagesOfThePrintedTypes() {
        DecidedModel pet = generate().get(ModelId.of("Pet"));
        assertEquals(new TreeSet<>(Arrays.asList("java.time.LocalDate", "kotlin.collections.List",
                "kotlin.collections.Map")), pet.imports());
    }

    @Test
    void theModelFileIsTheKotlinSourceOfItsName() {
        assertEquals("src/main/kotlin/{package}/Pet.kt", generate().get(ModelId.of("Pet")).path());
    }

    @Test
    void floatAndDoubleDefaultsAreLiteralsOfTheFieldTypeWithADecimalPoint() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("ratio", withDefault(primitive("number", "float"), 2));
        props.put("scale", withDefault(primitive("number", "double"), 3));
        props.put("half", withDefault(primitive("number", "float"), 0.5));
        props.put("big", withDefault(primitive("number", "double"), 1e300));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Sizes", object(props));
        DecidedModel sizes = SharedModelGenerator.generate(components, KOTLIN).models().get(ModelId.of("Sizes"));
        assertEquals("2.0f", sizes.fields().get(0).defaultText());
        assertEquals("3.0", sizes.fields().get(1).defaultText());
        assertEquals("0.5f", sizes.fields().get(2).defaultText());
        assertEquals("1.0E300", sizes.fields().get(3).defaultText());
    }

    private static DecidedModel.Equality equalityOf(Schema<?> property, boolean required) {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", property);
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", required ? object(props, "a") : object(props));
        components.put("Mode", enumOf("1.5", "2.5"));
        return SharedModelGenerator.generate(components, KOTLIN).models().get(ModelId.of("Holder"))
                .fields().get(0).equality();
    }

    /* A data class compares a ByteArray by identity, so a byte field, a list and a map of them are
     * compared by content, and any deeper container by an expression written level by level. */
    @Test
    void byteArraysAreComparedByContentAtEveryDepth() {
        assertEquals(DecidedModel.Equality.Mode.CONTENT, equalityOf(string("byte"), true).mode());
        assertEquals(DecidedModel.Equality.Mode.LIST_CONTENT, equalityOf(array(string("binary")), true).mode());
        assertEquals(DecidedModel.Equality.Mode.MAP_CONTENT, equalityOf(map(string("byte")), true).mode());
        DecidedModel.Equality nested = equalityOf(array(array(string("byte"))), true);
        assertEquals(DecidedModel.Equality.Mode.DEEP, nested.mode());
        assertEquals("a.size == other.a.size && a.zip(other.a).all { (x1, y1) -> x1.size == y1.size"
                + " && x1.zip(y1).all { (x2, y2) -> x2.contentEquals(y2) } }", nested.deepEquals());
        assertEquals("a.fold(0) { acc1, e1 -> 31 * acc1 + e1.fold(0) { acc2, e2 -> 31 * acc2"
                + " + e2.contentHashCode() } }", nested.deepHash());
        assertEquals("it.fold(0) { acc1, e1 -> 31 * acc1 + e1.fold(0) { acc2, e2 -> 31 * acc2"
                + " + e2.contentHashCode() } }", nested.deepHashIt());
        DecidedModel.Equality byKey = equalityOf(map(array(string("byte"))), true);
        assertEquals("a.keys == other.a.keys && a.all { (k1, v1) -> v1.size == other.a[k1]!!.size"
                + " && v1.zip(other.a[k1]!!).all { (x2, y2) -> x2.contentEquals(y2) } }", byKey.deepEquals());
        assertEquals("a.entries.fold(0) { acc1, (k1, v1) -> acc1 + (31 * k1.hashCode() + v1.fold(0)"
                + " { acc2, e2 -> 31 * acc2 + e2.contentHashCode() }) }", byKey.deepHash());
        assertTrue(byKey.custom());
    }

    /* A set of byte arrays is compared as a whole, as the data class does. */
    @Test
    void aSetOfByteArraysIsComparedAsAWhole() {
        Schema<?> set = array(string("byte"));
        set.setUniqueItems(true);
        DecidedModel.Equality equality = equalityOf(set, true);
        assertEquals(DecidedModel.Equality.Mode.DEEP, equality.mode());
        assertEquals("a == other.a", equality.deepEquals());
        assertEquals("a.hashCode()", equality.deepHash());
    }

    /* BigDecimal.equals depends on the scale, so a decimal field is compared by numeric value; a
     * number without a format is a BigDecimal too, and a numeric enum is compared as an enum. */
    @Test
    void decimalsAreComparedByNumericValue() {
        assertEquals(DecidedModel.Equality.Mode.NUMERIC, equalityOf(primitive("number", null), true).mode());
        assertEquals(DecidedModel.Equality.Mode.NUMERIC, equalityOf(primitive("number", "decimal"), false).mode());
        assertEquals(DecidedModel.Equality.Mode.NUMERIC, equalityOf(string("decimal"), false).mode());
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, equalityOf(primitive("number", "double"), true).mode());
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, equalityOf(ref("Mode"), true).mode());
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, equalityOf(array(primitive("number", null)), true).mode());
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, equalityOf(array(string(null)), true).mode());
    }

    /* Kotlin 2.2 flags == on a nullable value-based java.time type, so a time field that may be null
     * is compared with a null check and equals() (#124); a required one keeps the data class's ==. */
    @Test
    void nullableTimeFieldsAreComparedWithoutAnIdentitySensitiveOperation() {
        assertEquals(DecidedModel.Equality.Mode.VALUE_BASED, equalityOf(string("date-time"), false).mode());
        assertEquals(DecidedModel.Equality.Mode.VALUE_BASED, equalityOf(nullable(string("duration")), true).mode());
        assertEquals(DecidedModel.Equality.Mode.VALUE_BASED, equalityOf(string("time"), false).mode());
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, equalityOf(string("date"), true).mode());
        assertEquals(DecidedModel.Equality.Mode.DEFAULT, equalityOf(string(null), false).mode());
        assertFalse(equalityOf(string("date"), false).custom());
    }

    @Test
    void timeAndDurationPrintTheirJavaTimeTypes() {
        assertEquals("LocalTime?", SharedModelGenerator.generate(Map.of("Holder",
                object(new LinkedHashMap<>(Map.of("a", string("time"))))), KOTLIN).models()
                .get(ModelId.of("Holder")).fields().get(0).typeText());
        assertEquals("Duration", KOTLIN.scalarText(io.github.mridang.codegen.generators.model.TypeNode
                .ScalarKind.DURATION));
    }

    /* kotlinx.serialization reaches java.time, Uuid, URI and BigDecimal through the contextual
     * serializer, so such a field carries @Contextual; a decimal written as a string has its own
     * serializer, and a placeholder in the descriptor's line is filled from the generation context. */
    @Test
    void scalarsWithoutABuiltInSerializerAreContextual() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("at", string("date-time"));
        props.put("wait", string("duration"));
        props.put("price", primitive("number", null));
        props.put("ledger", string("decimal"));
        props.put("name", string(null));
        props.put("tags", array(string("date")));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        java.util.List<DecidedModel.Field> fields = SharedModelGenerator.generate(components, KOTLIN).models()
                .get(ModelId.of("Holder")).fields();
        assertEquals(java.util.List.of("@Contextual"), fields.get(0).annotationLines());
        assertEquals(java.util.List.of("@Contextual"), fields.get(1).annotationLines());
        assertEquals(java.util.List.of("@Contextual"), fields.get(2).annotationLines());
        assertEquals(java.util.List.of("@Serializable(with = {invokerPackage}.StringDecimalSerializer::class)"),
                fields.get(3).annotationLines());
        assertTrue(fields.get(4).annotationLines().isEmpty());
        assertTrue(fields.get(5).annotationLines().isEmpty());
    }

    /* The Kotlin codegen's dataType: a Set for unique items, @Contextual on a contextual type inside a
     * container and on Any everywhere (a model named Duration included), an inline enum as its raw type. */
    @Test
    void fieldTypesPrintAsTheKotlinCodegenTypesThem() {
        Map<String, Schema<?>> span = new LinkedHashMap<>();
        span.put("secs", primitive("integer", "int64"));
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        Schema<?> unique = array(string(null));
        unique.setUniqueItems(true);
        props.put("tags", unique);
        props.put("stamps", array(string("date-time")));
        props.put("prices", map(array(primitive("number", null))));
        props.put("meta", new io.swagger.v3.oas.models.media.ObjectSchema());
        props.put("blobs", array(new Schema<>()));
        props.put("spans", array(ref("Duration")));
        props.put("status", enumOf("on", "off"));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Duration", object(span));
        components.put("Holder", object(props, "tags", "stamps", "prices", "meta", "blobs", "spans", "status"));
        java.util.List<DecidedModel.Field> fields = SharedModelGenerator.generate(components, KOTLIN).models()
                .get(ModelId.of("Holder")).fields();
        assertEquals("Set<String>", fields.get(0).typeText());
        assertEquals("List<@Contextual OffsetDateTime>", fields.get(1).typeText());
        assertEquals("Map<String, List<@Contextual BigDecimal>>", fields.get(2).typeText());
        assertEquals("@Contextual Any", fields.get(3).typeText());
        assertEquals("List<@Contextual Any>", fields.get(4).typeText());
        assertEquals("List<@Contextual Duration>", fields.get(5).typeText());
        assertEquals("String", fields.get(6).typeText());
    }

    /* The codegen names a variant from its type: a list is ListOfString, and two variants of one type
     * are numbered from 2. The model generator reproduces it and a type name that shadows a built-in
     * (String) is fine, since the name is an accessor's and not a type's. */
    @Test
    void unionVariantsAreNamedFromTheirKotlinTypeText() {
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", string(null));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", object(props));
        components.put("Choice", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(null,
                string(null), array(string(null)), string(null), map(primitive("integer", "int32")),
                ref("Holder")));
        DecidedModel choice = SharedModelGenerator.generate(components, KOTLIN).models().get(ModelId.of("Choice"));
        java.util.List<String> names = new java.util.ArrayList<>();
        for (DecidedModel.Variant v : choice.variants()) {
            names.add(v.name());
        }
        assertEquals(java.util.List.of("String", "ListOfString", "String2", "MapOfStringInt", "Holder"), names);
    }

    /* A password string is printed as stars in toString, and a subtype of a discriminated base overrides
     * the base's fields; both are decided by the model generator, not by the Kotlin codegen. */
    @Test
    void passwordFieldsAreRedactedAndSubtypesOverrideTheirBase() {
        Map<String, Schema<?>> base = new LinkedHashMap<>();
        base.put("kind", string(null));
        base.put("secret", string("password"));
        Schema<?> animal = object(base, "kind");
        animal.setDiscriminator(new io.swagger.v3.oas.models.media.Discriminator().propertyName("kind"));
        Schema<?> dog = new Schema<>();
        Map<String, Schema<?>> own = new LinkedHashMap<>();
        own.put("bark", string(null));
        dog.setAllOf(java.util.Arrays.asList(ref("Animal"), object(own)));
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Animal", animal);
        components.put("Dog", dog);
        Map<ModelId, DecidedModel> models = SharedModelGenerator.generate(components, KOTLIN).models();
        assertTrue(models.get(ModelId.of("Animal")).discriminatedBase());
        assertTrue(models.get(ModelId.of("Animal")).fields().get(1).redacted());
        assertFalse(models.get(ModelId.of("Animal")).fields().get(0).redacted());
        DecidedModel d = models.get(ModelId.of("Dog"));
        assertEquals("Animal", d.parent());
        assertTrue(d.fields().get(0).overridesBase());
        assertEquals("bark", d.fields().get(2).wireName());
        assertFalse(d.fields().get(2).overridesBase());
    }
}
