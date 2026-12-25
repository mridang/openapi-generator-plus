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
        final DecidedModel holder = SharedModelGenerator
                .generate(components, RustModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Holder"));
        holder.spellPresence(new BetterRustCodegen().fieldSyntax());
        property.vendorExtensions.put("decided", holder.fields().get(0));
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
        assertEquals(NO, view.when().getOrDefault("writesNull", List.of()));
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
        assertEquals("String", view(string(null), true).discriminatorTypeText());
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
    void aFloatFieldIsReadWithTheFiniteCheckAndADoubleIsNot() {
        final String finite = ", deserialize_with = \"crate::object_serializer::finite_float::deserialize\"";
        assertEquals(finite, view(primitive("number", "float"), true).requiredValueSerdeTail());
        assertEquals(SKIP + coded("serdeOptional") + ", default" + finite,
                view(primitive("number", "float"), false).optionalSerdeTail());
        assertEquals(finite + coded("serdeNullable"),
                view(nullable(primitive("number", "float")), true).requiredNullableSerdeTail());
        assertEquals(SKIP + coded("serdeOptional"),
                view(primitive("number", "double"), false).optionalSerdeTail());
    }

    private static final String SORTED_SET_OPTION =
            ", serialize_with = \"crate::object_serializer::sorted_set::option\"";
    private static final String SORTED_SET_SERIALIZE =
            ", serialize_with = \"crate::object_serializer::sorted_set::serialize\"";
    private static final String SORTED_MAP_OPTION =
            ", serialize_with = \"crate::object_serializer::sorted_map::option\"";
    private static final String SORTED_MAP_SERIALIZE =
            ", serialize_with = \"crate::object_serializer::sorted_map::serialize\"";
    private static final String UUID_OPTION =
            ", deserialize_with = \"crate::object_serializer::canonical_uuid::option\"";
    private static final String REQUIRED_NULLABLE_DESERIALIZE =
            ", deserialize_with = \"crate::object_serializer::required_nullable::deserialize\"";
    private static final String SKIP = ", skip_serializing_if = \"Option::is_none\"";
    private static final String NAMED_DEFAULT = ", default = \"default_value\"";

    private static Schema<?> uniqueSet() {
        final Schema<?> set = array(string(null));
        set.setUniqueItems(true);
        return set;
    }

    private static Schema<?> uniqueListSet() {
        final Schema<?> set = array(primitive("number", "double"));
        set.setUniqueItems(true);
        return set;
    }

    private static Schema<?> namedMap() {
        return map(string(null));
    }

    @Test
    void anOptionalFieldWithoutADefaultEndsWithItsCodec() {
        final RustFieldView view = view(string(null), false);
        assertEquals(SKIP + coded("serdeOptional"), view.optionalSerdeTail());
    }

    @Test
    void anOptionalFieldWithADefaultNamesItAndEndsWithTheSeededCodec() {
        final RustFieldView view = view(withDefault(string(null), "x"), false);
        assertEquals(NAMED_DEFAULT + SKIP + coded("serdeSeeded"), view.optionalSerdeTail());
    }

    @Test
    void anOptionalNullableFieldWithADefaultWritesItsNull() {
        final RustFieldView view = view(withDefault(nullable(string(null)), "x"), false);
        assertEquals(NAMED_DEFAULT + coded("serdeSeeded"), view.optionalSerdeTail());
    }

    @Test
    void anOptionalSortedSetAddsItsAdapterAfterTheCodec() {
        final RustFieldView view = view(uniqueSet(), false);
        assertEquals(SKIP + coded("serdeOptional") + SORTED_SET_OPTION, view.optionalSerdeTail());
    }

    @Test
    void anOptionalSortedListSetAddsTheSetAdapter() {
        final RustFieldView view = view(uniqueListSet(), false);
        assertEquals(SKIP + coded("serdeOptional") + SORTED_SET_OPTION, view.optionalSerdeTail());
    }

    @Test
    void anOptionalSortedMapAddsItsAdapter() {
        final RustFieldView view = view(namedMap(), false);
        assertEquals(SKIP + coded("serdeOptional") + SORTED_MAP_OPTION, view.optionalSerdeTail());
    }

    @Test
    void anOptionalUuidWithoutADefaultIsDefaultedAndReadCanonically() {
        final RustFieldView view = view(primitive("string", "uuid"), false);
        assertEquals(SKIP + coded("serdeOptional") + ", default" + UUID_OPTION, view.optionalSerdeTail());
    }

    @Test
    void anOptionalUuidWithADefaultIsOnlyReadCanonically() {
        final RustFieldView view = view(withDefault(primitive("string", "uuid"), "123e4567-e89b-12d3-a456-426614174000"), false);
        assertEquals(NAMED_DEFAULT + SKIP + coded("serdeSeeded") + UUID_OPTION, view.optionalSerdeTail());
    }

    @Test
    void aRequiredSortedSetAddsItsSerializeAdapter() {
        final RustFieldView view = view(uniqueSet(), true);
        assertEquals(coded("serde") + SORTED_SET_SERIALIZE, view.requiredValueSerdeTail());
    }

    @Test
    void aRequiredSortedListSetAddsTheSetSerializeAdapter() {
        final RustFieldView view = view(uniqueListSet(), true);
        assertEquals(coded("serde") + SORTED_SET_SERIALIZE, view.requiredValueSerdeTail());
    }

    @Test
    void aRequiredSortedMapAddsItsSerializeAdapter() {
        final RustFieldView view = view(namedMap(), true);
        assertEquals(coded("serde") + SORTED_MAP_SERIALIZE, view.requiredValueSerdeTail());
    }

    @Test
    void aRequiredNullableSortedSetAddsItsOptionAdapter() {
        final RustFieldView view = view(nullable(uniqueSet()), true);
        assertEquals(REQUIRED_NULLABLE_DESERIALIZE + coded("serdeNullable") + SORTED_SET_OPTION,
                view.requiredNullableSerdeTail());
    }

    @Test
    void aRequiredNullableSortedListSetAddsTheSetOptionAdapter() {
        final RustFieldView view = view(nullable(uniqueListSet()), true);
        assertEquals(REQUIRED_NULLABLE_DESERIALIZE + coded("serdeNullable") + SORTED_SET_OPTION,
                view.requiredNullableSerdeTail());
    }

    @Test
    void aRequiredNullableSortedMapAddsItsOptionAdapter() {
        final RustFieldView view = view(nullable(namedMap()), true);
        assertEquals(REQUIRED_NULLABLE_DESERIALIZE + coded("serdeNullable") + SORTED_MAP_OPTION,
                view.requiredNullableSerdeTail());
    }

    @Test
    void theDiscriminatorTypeTextIsTheValueTypeOfAValue() {
        final RustFieldView view = view(string(null), true);
        assertEquals(
                RustTexts.text(((DecidedModel.Field) property.vendorExtensions.get("decided")).valueTypeText()),
                view.discriminatorTypeText());
    }

    @Test
    void aRequiredNonNullableFieldIsRenamedToItsWireNameInItsSerdeAttribute() {
        final RustFieldView view = view(string(null), true);
        assertEquals(List.of("#[serde(rename = \"value\"" + view.requiredValueSerdeTail() + ")]"),
                view.requiredValueSerdeLines());
    }

    @Test
    void aRequiredNullableFieldHasNoRenameAttribute() {
        assertEquals(List.of(), view(nullable(string(null)), true).requiredValueSerdeLines());
    }

    @Test
    void aDeprecatedFieldIsMarkedDeprecated() {
        final Schema<?> deprecated = string(null);
        deprecated.setDeprecated(true);
        assertEquals(List.of("#[deprecated(note = \"This property is deprecated.\")]"),
                view(deprecated, true).deprecationLines());
    }

    @Test
    void anOrdinaryFieldHasNoDeprecationAttribute() {
        assertEquals(List.of(), view(string(null), true).deprecationLines());
    }

    private RustFieldView discriminatorView() {
        final RustFieldView view = view(withDefault(string(null), "x"), false);
        property.vendorExtensions.put("decided",
                ((DecidedModel.Field) property.vendorExtensions.get("decided")).asDiscriminator());
        return view;
    }

    @Test
    void aPlainFieldIsAParameterOfTheConstructor() {
        assertEquals(List.of("value: String, "), view(string(null), true).plainParameters());
    }

    @Test
    void aDiscriminatorFieldIsNotAPlainParameter() {
        assertEquals(List.of(), discriminatorView().plainParameters());
    }

    @Test
    void aRequiredPlainFieldIsSetByTheStructDefault() {
        assertEquals(List.of("value"), view(string(null), true).requiredPlainNames());
    }

    @Test
    void anOptionalFieldIsNotSetByTheStructDefault() {
        assertEquals(List.of(), view(string(null), false).requiredPlainNames());
    }

    @Test
    void anOptionalFieldWithADefaultIsSeededWithIt() {
        final RustFieldView view = view(withDefault(string(null), "x"), false);
        final DecidedModel.Field field = view.decided().get(0);
        assertEquals(List.of("value: " + field.fieldOptionalDefault() + ","), view.seededFieldLines());
    }

    @Test
    void anOptionalFieldWithoutADefaultIsNotSeeded() {
        assertEquals(List.of(), view(string(null), false).seededFieldLines());
    }

    @Test
    void anOptionalFieldWithoutADefaultStartsEmptyInTheBlock() {
        assertEquals(List.of("value: None,"), view(string(null), false).emptyFieldLines());
    }

    @Test
    void aRequiredFieldDoesNotStartEmpty() {
        assertEquals(List.of(), view(string(null), true).emptyFieldLines());
    }
}
