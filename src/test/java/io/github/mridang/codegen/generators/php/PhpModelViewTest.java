package io.github.mridang.codegen.generators.php;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class PhpModelViewTest {

    private static final DocText TEXT = new DocText(PhpModelDescriptor.DESCRIPTOR);

    private static DecidedModel decided(Schema<?> schema) {
        Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Pet", schema);
        components.put("Tag", object(props("label", string(null))));
        return SharedModelGenerator.generate(components, PhpModelDescriptor.DESCRIPTOR).models().get(ModelId.of("Pet"));
    }

    private static Map<String, Schema<?>> props(Object... named) {
        Map<String, Schema<?>> out = new LinkedHashMap<>();
        for (int i = 0; i < named.length; i += 2) {
            out.put((String) named[i], (Schema<?>) named[i + 1]);
        }
        return out;
    }

    private static CodegenModel model(DecidedModel view) {
        CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        model.vendorExtensions.put("decided", view);
        return model;
    }

    private static Map<?, ?> view(CodegenModel model) {
        PhpModelView.attach(model, TEXT, "Acme");
        return (Map<?, ?>) model.vendorExtensions.get("phpModel");
    }

    private static Map<?, ?> first(Map<?, ?> in, String key) {
        return (Map<?, ?>) ((List<?>) in.get(key)).get(0);
    }

    private static Map<?, ?> classView(CodegenModel model) {
        return first(first(view(model), "classes"), "objects");
    }

    private static CodegenModel plain() {
        return model(decided(object(props("name", string(null)), "name")));
    }

    @Test
    void aModelWithoutADecidedViewGetsNothing() {
        CodegenModel model = new CodegenModel();
        PhpModelView.attach(model, TEXT, "Acme");
        assertEquals(null, model.vendorExtensions.get("phpModel"));
    }

    @Test
    void anObjectIsAClassAndNeitherAnEnumNorATuple() {
        Map<?, ?> view = view(plain());
        assertEquals(List.of(List.of(), List.of()), List.of(view.get("enumerations"), view.get("tuples")));
    }

    @Test
    void anObjectIsNoUnion() {
        assertEquals(List.of(), first(view(plain()), "classes").get("exclusiveUnions"));
    }

    @Test
    void anEnumSaysWhatItIsWithoutADescription() {
        Map<?, ?> declared = first(view(model(decided(enumOf("a", "b")))), "enumerations");
        assertEquals("Pet is an enumeration of allowed values.", declared.get("enumDoc"));
    }

    @Test
    void anEnumIsDocumentedByItsDescription() {
        CodegenModel model = model(decided(enumOf("a")));
        model.description = "Kinds.";
        assertEquals("Kinds.", first(view(model), "enumerations").get("enumDoc"));
    }

    @Test
    void aStringEnumIsBackedAndHasNoLookups() {
        Map<?, ?> declared = first(view(model(decided(enumOf("a")))), "enumerations");
        assertEquals(List.of("string"), declared.get("backings"));
        assertEquals(List.of(), declared.get("unbacked"));
    }

    @Test
    void aMemberOfABackedEnumStatesItsValue() {
        Map<?, ?> member = first(first(view(model(decided(enumOf("a")))), "enumerations"), "members");
        assertEquals(List.of("'a'"), member.get("values"));
    }

    @Test
    void anEnumThatCannotBeBackedMatchesItsValues() {
        Schema<?> schema = primitive("number", "double");
        @SuppressWarnings("unchecked")
        Schema<Object> raw = (Schema<Object>) schema;
        raw.setEnum(List.of(1.5));
        Map<?, ?> declared = first(view(model(decided(schema))), "enumerations");
        assertEquals(List.of(), declared.get("backings"));
        assertEquals(1, ((List<?>) first(declared, "unbacked").get("matches")).size());
    }

    @Test
    void aModelWithoutDocumentationHasNoClassDoc() {
        assertEquals(List.of(), classView(plain()).get("classDocs"));
    }

    @Test
    void aDescribedModelIsSummarisedByItsDescription() {
        CodegenModel model = plain();
        model.description = "A pet.";
        assertEquals(List.of("A pet."), first(classView(model), "classDocs").get("summaries"));
    }

    @Test
    void aModelWithOnlyExternalDocumentationLinksToIt() {
        CodegenModel model = plain();
        model.externalDocumentation = new ExternalDocumentation().url("https://example.com/pet").description("More");
        assertEquals(List.of(Map.of("url", "https://example.com/pet", "about", "More")),
                first(classView(model), "classDocs").get("sees"));
    }

    @Test
    void theDescriptionOfAnExternallyDocumentedModelLendsTheLinkItsText() {
        CodegenModel model = plain();
        model.description = "A pet.";
        model.externalDocumentation = new ExternalDocumentation().url("https://example.com/pet");
        Map<?, ?> doc = first(classView(model), "classDocs");
        assertEquals("A pet.", first(doc, "sees").get("about"));
        assertEquals(List.of("A pet."), doc.get("paragraphs"));
    }

    @Test
    void aDeprecatedModelPutsItsDescriptionInAParagraph() {
        DecidedModel view = decided(object(props("name", string(null))));
        view.note(true, List.of());
        CodegenModel model = model(view);
        model.description = "A pet.";
        Map<?, ?> doc = first(classView(model), "classDocs");
        assertEquals(List.of("A pet."), doc.get("paragraphs"));
        assertEquals(1, ((List<?>) doc.get("deprecations")).size());
    }

    @Test
    void aUnionOfModelsResolvesAmongItsCandidates() {
        Map<?, ?> union = first(first(view(model(decided(oneOf(null, ref("Tag"), string(null))))), "classes"),
                "exclusiveUnions");
        assertEquals(1, ((List<?>) union.get("resolvedBuilds")).size());
        assertEquals(List.of(), union.get("mappingTables"));
    }

    @Test
    void aListVariantIsAListCandidate() {
        Map<?, ?> union = first(first(view(model(decided(oneOf(null, array(string(null)), ref("Tag"))))), "classes"),
                "exclusiveUnions");
        List<?> candidates = (List<?>) first(union, "candidateSets").get("candidates");
        assertEquals(1, ((List<?>) ((Map<?, ?>) candidates.get(0)).get("lists")).size());
        assertEquals(1, ((List<?>) ((Map<?, ?>) candidates.get(1)).get("plains")).size());
    }

    @Test
    void aByteVariantIsListedAndDecodedAsBytes() {
        Map<?, ?> union = first(first(view(model(decided(oneOf(null, string("byte"), array(string("byte")))))), "classes"),
                "exclusiveUnions");
        Map<?, ?> set = first(union, "candidateSets");
        assertEquals(List.of("scalar", "list"), first(set, "byteVariants").get("kinds"));
        List<?> candidates = (List<?>) set.get("candidates");
        assertEquals(1, ((List<?>) ((Map<?, ?>) candidates.get(0)).get("byteScalars")).size());
        assertEquals(1, ((List<?>) ((Map<?, ?>) candidates.get(1)).get("byteLists")).size());
    }

    @Test
    void anAnyOfTellsListCandidatesFromTheOthers() {
        Schema<Object> schema = new Schema<>();
        schema.setAnyOf(List.of(array(string(null)), ref("Tag")));
        Map<?, ?> union = first(first(view(model(decided(schema))), "classes"), "inclusiveUnions");
        List<?> candidates = (List<?>) union.get("candidates");
        assertEquals(1, ((List<?>) ((Map<?, ?>) candidates.get(0)).get("lists")).size());
        assertEquals(1, ((List<?>) ((Map<?, ?>) candidates.get(1)).get("plains")).size());
    }

    @Test
    void aPositionalModelIsATuple() {
        Schema<?> schema = object(props("item0", string(null), "item1", primitive("integer", null)), "item0", "item1");
        schema.addExtension(io.github.mridang.codegen.rules.NormalizePrefixItemsRule.X_TUPLE, true);
        DecidedModel view = decided(schema);
        assertEquals(view.arity(), first(view(model(view)), "tuples").get("arity"));
    }

    @Test
    void aClassWithoutAParentExtendsNothing() {
        assertEquals(List.of(), classView(plain()).get("parents"));
    }

    @Test
    void theTablesOfAPlainClassAreEmpty() {
        Map<?, ?> view = classView(plain());
        assertEquals(List.of(List.of(), List.of(), List.of(), List.of(), List.of()),
                List.of(view.get("byteTables"), view.get("int32Tables"), view.get("dateTables"),
                        view.get("dateTimeItemTables"), view.get("writtenNullTables")));
    }

    @Test
    void eachTableListsTheFieldsOfItsKind() {
        Map<?, ?> view = classView(model(decided(object(props("raw", string("byte"),
                "count", primitive("integer", "int32"), "day", string("date"),
                "times", array(string("date-time"))), "raw", "count", "day", "times"))));
        assertEquals(List.of(Map.of("name", "raw", "kind", "scalar")),
                first(view, "byteTables").get("byteFields"));
        assertEquals(List.of("count"), first(view, "int32Tables").get("wires"));
        assertEquals(List.of("day"), first(view, "dateTables").get("wires"));
        assertEquals(List.of("times"), first(view, "dateTimeItemTables").get("wires"));
    }

    private static Map<?, ?> declaration(CodegenProperty property, Schema<?> schema) {
        DecidedModel view = decided(object(props("value", schema), "value"));
        CodegenModel model = model(view);
        property.vendorExtensions.put("decided", view.fields().get(0));
        model.vars.add(property);
        return first((Map<?, ?>) ((List<?>) classView(model).get("properties")).get(0), "declarations");
    }

    @Test
    void aDescribedPropertyHasAFullDocComment() {
        CodegenProperty property = new CodegenProperty();
        property.description = "The value.";
        assertEquals(List.of("The value."),
                first(declaration(property, string(null)), "docs").get("descriptions"));
    }

    @Test
    void aBytePropertyIsDocumentedAsRawBytes() {
        Map<?, ?> doc = first(declaration(new CodegenProperty(), string("byte")), "docs");
        assertEquals(1, ((List<?>) doc.get("rawBytes")).size());
    }

    @Test
    void anUndescribedCollectionHasAVarTag() {
        Map<?, ?> docs = (Map<?, ?>) declaration(new CodegenProperty(), array(string(null))).get("shortDocs");
        assertEquals(1, ((List<?>) docs.get("collections")).size());
    }

    @Test
    void anUndescribedScalarShowsItsExample() {
        CodegenProperty property = new CodegenProperty();
        property.example = "rex";
        Map<?, ?> docs = (Map<?, ?>) declaration(property, string(null)).get("shortDocs");
        assertEquals(List.of(TEXT.tagValue("rex")), docs.get("examples"));
    }

    @Test
    void namedExamplesJoinTheValueAndItsSummary() {
        CodegenProperty property = new CodegenProperty();
        property.vendorExtensions.put("pluralExamples", List.of(Map.of("value", "rex", "summary", "a dog")));
        Map<?, ?> docs = (Map<?, ?>) declaration(property, string(null)).get("shortDocs");
        assertEquals(List.of("rex a dog"), docs.get("namedExamples"));
    }

    @Test
    void aWireFormatIsNamed() {
        assertEquals(List.of("ipv4"), declaration(new CodegenProperty(), string("ipv4")).get("formats"));
    }

    @Test
    void propertiesAreSeparatedByAGapExceptAfterTheLast() {
        CodegenModel model = plain();
        model.vars.add(new CodegenProperty());
        model.vars.add(new CodegenProperty());
        List<?> properties = (List<?>) classView(model).get("properties");
        assertEquals(1, ((List<?>) ((Map<?, ?>) properties.get(0)).get("gaps")).size());
        assertEquals(0, ((List<?>) ((Map<?, ?>) properties.get(1)).get("gaps")).size());
    }

    @Test
    void aRequiredParameterHasNoDefault() {
        assertEquals(List.of(), first(classView(plain()), "parameters").get("defaults"));
    }

    @Test
    void anOptionalParameterDefaultsToNull() {
        assertEquals(List.of("null"),
                first(classView(model(decided(object(props("name", string(null)))))), "parameters").get("defaults"));
    }

    @Test
    void aCollectionParameterIsDocumented() {
        assertEquals(1, ((List<?>) classView(model(decided(object(props("names", array(string(null))), "names"))))
                .get("parameterDocs")).size());
    }

    @Test
    void aFieldWithoutADeferredDefaultIsAssignedDirectly() {
        assertEquals(List.of(), first(classView(plain()), "assignments").get("deferred"));
    }

    @Test
    void eachFieldHasACopyMethod() {
        assertEquals("name", first(classView(plain()), "copies").get("name"));
    }

    @Test
    void theCopiesShareOneListOfTheArguments() {
        final Map<?, ?> view = classView(plain());
        assertEquals("name", first(view, "values").get("argName"));
        assertEquals(List.of(true), view.get("valuesBlock"));
        assertEquals(false, first(view, "copies").containsKey("copyArguments"));
    }

    @Test
    void aClassWithAPasswordMasksIt() {
        Map<?, ?> view = classView(model(decided(object(props("pw", string("password")), "pw"))));
        assertEquals(List.of("pw"), first(view, "maskings").get("secrets"));
        assertEquals(List.of(), view.get("unmasked"));
    }

    @Test
    void aClosedClassListsItsDeclaredKeys() {
        Schema<?> schema = object(props("a", string(null), "b", string(null)));
        Schema<Object> never = new Schema<>();
        never.setBooleanSchemaValue(false);
        schema.setUnevaluatedProperties(never);
        DecidedModel view = decided(schema);
        assertEquals(List.of(Map.of("literal", "a", "separator", ", "), Map.of("literal", "b", "separator", "")),
                first(classView(model(view)), "closures").get("declared"));
    }

    @Test
    void aTypedAdditionalPropertyNamesItsType() {
        Schema<?> schema = object(props("a", string(null)));
        schema.setAdditionalProperties(string("byte"));
        DecidedModel view = decided(schema);
        assertEquals("byte", first(classView(model(view)), "additionalTypes").get("type"));
    }

    private static Map<?, ?> exclusive(Schema<?>... variants) {
        return first(first(view(model(decided(oneOf(null, variants)))), "classes"), "exclusiveUnions");
    }

    @Test
    void aSecondVariantOfOneTypeIsNumberedFromTwo() {
        List<?> accessors = (List<?>) exclusive(string(null), string("ipv4")).get("accessors");
        assertEquals(List.of("String", "String2"),
                accessors.stream().map(row -> ((Map<?, ?>) row).get("label")).toList());
        assertEquals("String", ((Map<?, ?>) accessors.get(1)).get("kind"));
    }

    @Test
    void aUnionNamesTheTypesOfItsVariantsOnce() {
        assertEquals("['string']", exclusive(string(null), string("ipv4")).get("variantTypes"));
        assertEquals("[\\Ds\\Vector::class, \\Ds\\Set::class, 'string']",
                exclusive(array(string(null)), string(null)).get("variantTypes"));
    }

    @Test
    void aUnionWithAVariantNoTypeTellsApartNamesNone() {
        assertEquals("null", exclusive(string(null), new Schema<>().type("object")).get("variantTypes"));
    }

    @Test
    void aUnionWithAPasswordVariantHidesTheStringItHolds() {
        assertEquals(", true", exclusive(string("password"), primitive("integer", null)).get("secretArgument"));
        assertEquals("", exclusive(string(null), primitive("integer", null)).get("secretArgument"));
    }
}
