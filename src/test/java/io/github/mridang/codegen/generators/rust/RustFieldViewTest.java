package io.github.mridang.codegen.generators.rust;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.nullable;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class RustFieldViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenProperty property = new CodegenProperty();

    private RustFieldView view(Schema<?> schema, boolean required) {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", schema);
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", required ? object(props, "value") : object(props));
        property.vendorExtensions.put("decided", SharedModelGenerator
                .generate(components, RustModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Holder"))
                .fields()
                .get(0));
        return new RustFieldView(property, new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    @Test
    void theDecisionsAreTheOneContext() {
        final RustFieldView view = view(string(null), true);
        assertEquals(List.of(property.vendorExtensions.get("decided")), view.decided());
    }

    @Test
    void anOrdinaryFieldIsPlain() {
        final RustFieldView view = view(string(null), true);
        assertEquals(true, view.plain());
        assertEquals(NO, view.when().getOrDefault("holdsDiscriminator", List.of()));
        assertEquals(NO, view.when().getOrDefault("requiredDiscriminator", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalDiscriminator", java.util.List.of()));
    }

    @Test
    void aRequiredFieldIsAConstructorArgument() {
        final RustFieldView view = view(string(null), true);
        assertEquals(YES, view.when().getOrDefault("requiredPlain", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("requiredValue", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("requiredNullableFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalEmpty", java.util.List.of()));
    }

    @Test
    void aRequiredNullableFieldKeepsItsKey() {
        final RustFieldView view = view(nullable(string(null)), true);
        assertEquals(YES, view.when().getOrDefault("requiredNullableFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("requiredValue", java.util.List.of()));
        assertEquals(true, view.nullableDeserializer());
    }

    @Test
    void aNullableUriHasNoNullableDeserializer() {
        assertEquals(false, view(nullable(primitive("string", "uri")), true).nullableDeserializer());
    }

    @Test
    void anOptionalFieldWithoutADefaultStartsEmpty() {
        final RustFieldView view = view(string(null), false);
        assertEquals(YES, view.when().getOrDefault("optionalFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("optionalEmpty", java.util.List.of()));
        assertEquals(true, view.withoutDefault());
        assertEquals(YES, view.unless().getOrDefault("writesNull", List.of()));
        assertEquals(NO, view.when().getOrDefault("namedDefault", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalSeeded", java.util.List.of()));
    }

    @Test
    void anOptionalFieldWithADefaultIsSeeded() {
        final RustFieldView view = view(withDefault(primitive("boolean", null), true), false);
        assertEquals(YES, view.when().getOrDefault("optionalSeeded", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("valueSerdeDefault", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("enumSerdeDefault", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalSeededEnum", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("namedDefault", java.util.List.of()));
    }

    @Test
    void aWitherTakesTheValueOfAnOptionalField() {
        assertEquals("String", view(string(null), false).witherType());
        assertEquals("String", view(string(null), true).witherType());
    }

    @Test
    void theDiscriminatorTypeOfAStringIsTheValueType() {
        assertEquals(YES, view(string(null), true).when().getOrDefault("valueShape", java.util.List.of()));
        assertEquals(NO, view(string(null), true).when().getOrDefault("enumShape", java.util.List.of()));
    }

    @Test
    void aMapIsWrittenSorted() {
        final RustFieldView view = view(map(primitive("integer", "int32")), true);
        assertEquals(YES, view.when().getOrDefault("sortedMap", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("sortedSet", java.util.List.of()));
    }

    @Test
    void aUniqueListIsWrittenSorted() {
        final Schema<?> unique = array(string(null));
        unique.setUniqueItems(true);
        final RustFieldView view = view(unique, true);
        assertEquals(YES, List.of(view.when().getOrDefault("sortedSet", java.util.List.of()), view.when().getOrDefault("sortedListSet", java.util.List.of())).stream()
                .filter(list -> !list.isEmpty())
                .findFirst()
                .orElse(NO));
    }

    @Test
    void aUuidIsReadCanonically() {
        final RustFieldView view = view(primitive("string", "uuid"), false);
        assertEquals(YES, view.when().getOrDefault("uuid", List.of()));
        assertEquals(YES, view.when().getOrDefault("uuidWithoutDefault", java.util.List.of()));
    }

    @Test
    void theDocumentationOfThePropertyIsOptional() {
        final RustFieldView view = view(string(null), true);
        assertEquals(List.of(), view.descriptions());
        assertEquals(List.of(), view.examples());
        property.description = "one\ntwo";
        property.example = "x";
        assertEquals(List.of("one\n/// two"), view.descriptions());
        assertEquals(List.of("x"), view.examples());
    }

    @Test
    void theAccessNotesFollowTheSchema() {
        final Schema<?> readOnly = string(null);
        readOnly.setReadOnly(true);
        assertEquals(NO, view(string(null), true).when().getOrDefault("readOnly", List.of()));
        assertEquals(NO, view(string(null), true).when().getOrDefault("writeOnly", List.of()));
        assertEquals(false, view(string(null), true).deprecations());
    }

    @Test
    void theNamedExamplesAreDocumented() {
        final RustFieldView view = view(string(null), true);
        assertEquals(List.of(), view.namedExamples());
        property.vendorExtensions.put("pluralExamples", List.of(Map.of("description", "first")));
        assertEquals(List.of(Map.of("description", "first", "descriptionDoc", "first")), view.namedExamples());
    }

    private String coded(String set) {
        return RustTexts.text(((DecidedModel.Field) property.vendorExtensions.get("decided")).coded().get(set));
    }

    @Test
    void aRequiredNullableFieldReadsAndWritesItsCodec() {
        final RustFieldView view = view(nullable(string(null)), true);
        assertEquals(
                ", deserialize_with = \"crate::object_serializer::required_nullable::deserialize\"" + coded("serdeNullable"),
                view.requiredNullableSerdeTail());
    }

    @Test
    void aRequiredFieldWritesItsCodecOnly() {
        final RustFieldView view = view(string(null), true);
        assertEquals(coded("serde"), view.requiredValueSerdeTail());
    }

    @Test
    void aRequiredUuidFieldIsReadCanonically() {
        final RustFieldView view = view(primitive("string", "uuid"), true);
        assertEquals(
                coded("serde") + ", deserialize_with = \"crate::object_serializer::canonical_uuid::deserialize\"",
                view.requiredValueSerdeTail());
    }

    @Test
    void anOptionalFieldWithoutADefaultEndsWithItsCodec() {
        final RustFieldView view = view(string(null), false);
        assertEquals(true, view.optionalSerdeTail().endsWith(coded("serdeOptional")));
    }

    @Test
    void theDiscriminatorTypeTextIsTheValueTypeOfAValue() {
        final RustFieldView view = view(string(null), true);
        assertEquals(
                RustTexts.text(((DecidedModel.Field) property.vendorExtensions.get("decided")).valueTypeText()),
                view.discriminatorTypeText());
    }

}
