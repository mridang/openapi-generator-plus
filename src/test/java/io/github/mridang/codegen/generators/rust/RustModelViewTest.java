package io.github.mridang.codegen.generators.rust;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.map;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.withDefault;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.PipelineInput;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

@SuppressWarnings({"NullAway", "rawtypes", "unchecked"})
class RustModelViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenModel model = new CodegenModel();

    private RustModelView view(Schema<?> schema) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", schema);
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        components.put("Left", object(props, "name"));
        components.put("Right", object(props));
        model.vendorExtensions.put("decided", SharedModelGenerator
                .generate(components, RustModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Holder")));
        return new RustModelView(model, new DocText(RustModelDescriptor.DESCRIPTOR));
    }

    private static Schema<?> struct(Schema<?> property) {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("value", property);
        return object(props);
    }

    @Test
    void aModelWithoutDecisionsHasNoContext() {
        assertEquals(List.of(), new RustModelView(model, new DocText(RustModelDescriptor.DESCRIPTOR)).decided());
    }

    @Test
    void anObjectIsAStruct() {
        final RustModelView view = view(struct(string(null)));
        assertEquals(true, view.struct());
        assertEquals(NO, view.when().getOrDefault("positional", List.of()));
        assertEquals(false, view.exclusiveUnionShape());
        assertEquals(false, view.baseUnion());
        assertEquals(false, view.inclusiveUnionShape());
        assertEquals(List.of(), view.enumerations());
        assertEquals(1, view.decided().size());
    }

    @Test
    void anEnumIsAnEnumeration() {
        final RustModelView view = view(enumOf("on", "off"));
        assertEquals(1, view.enumerations().size());
        assertEquals(false, view.struct());
    }

    @Test
    void anInlineEnumIsNested() {
        assertEquals(1, view(struct(enumOf("on", "off"))).nestedEnums().size());
    }

    @Test
    void aOneOfWithoutADiscriminatorIsAPlainUnion() {
        final ComposedSchema union = new ComposedSchema();
        union.setOneOf((List) List.of(ref("Left"), string(null)));
        final RustModelView view = view(union);
        assertEquals(true, view.exclusiveUnionShape());
        assertEquals(true, view.plainUnion());
        assertEquals(false, view.mappedUnion());
        assertEquals(NO, view.when().getOrDefault("discriminatorDefault", List.of()));
        assertEquals(List.of(), view.defaultVariants());
        assertEquals(2, view.decodedVariants().size());
        assertEquals(YES, view.decodedVariants().get(1).get("plain"));
    }

    @Test
    void anAnyOfIsAnInclusiveUnion() {
        final ComposedSchema union = new ComposedSchema();
        union.setAnyOf((List) List.of(ref("Left"), ref("Right")));
        assertEquals(true, view(union).inclusiveUnionShape());
    }

    @Test
    void theImportsAreOptional() {
        final RustModelView view = view(struct(string(null)));
        assertEquals(NO, view.when().getOrDefault("importsFlag", java.util.List.of()));
        model.vendorExtensions.put("hasModelImportLines", true);
        assertEquals(YES, view.when().getOrDefault("importsFlag", java.util.List.of()));
    }

    @Test
    void theTupleItemsAreSeparated() {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("a", string(null));
        props.put("b", string(null));
        final List<Map<String, Object>> items = view(object(props)).tupleItems();
        assertEquals(", ", items.get(0).get("separator"));
        assertEquals("", items.get(1).get("separator"));
    }

    @Test
    void theModelTextIsOptional() {
        final RustModelView view = view(struct(string(null)));
        model.classname = "Pet";
        assertEquals("Pet is a model class generated from the OpenAPI schema.", view.docLine());
        assertEquals(List.of(), view.externalDocs());
        model.description = "one\ntwo";
        model.externalDocumentation = new ExternalDocumentation().url("https://example.com").description("Docs");
        assertEquals("Pet one\n/// two", view.docLine());
        assertEquals(List.of(Map.of("url", "https://example.com", "descriptionLine", "Docs")), view.externalDocs());
    }

    @Test
    void theDeriveListsFollowTheFlags() {
        final RustModelView view = view(struct(string(null)));
        assertEquals("Eq, Hash, ", view.hashDerives());
        assertEquals(
                "Debug, Clone, PartialEq, Eq, Hash, Default, serde::Serialize, serde::Deserialize",
                view.modelDerives());
        assertEquals(false, view(struct(primitive("string", "password"))).modelDerives().contains("Debug"));
    }

    @Test
    void aStructWithoutDefaultsDerivesDefault() {
        final RustModelView view = view(struct(string(null)));
        assertEquals(YES, view.when().getOrDefault("defaultDerive", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("writtenDefault", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("hasFields", List.of()));
        assertEquals(1, view.declaredFields().size());
        assertEquals(YES, view.when().getOrDefault("hashable", List.of()));
        assertEquals(false, view.deprecations());
    }

    @Test
    void aSchemaDefaultWritesTheDefaultImpl() {
        final RustModelView view = view(struct(withDefault(primitive("boolean", null), true)));
        assertEquals(NO, view.when().getOrDefault("defaultDerive", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("writtenDefault", java.util.List.of()));
    }

    @Test
    void aClosedObjectDeniesUnknownFields() {
        final Schema<?> closed = struct(string(null));
        closed.setAdditionalProperties(false);
        closed.setUnevaluatedProperties(new Schema<>().booleanSchemaValue(false));
        assertEquals(view(closed).when().getOrDefault("closed", List.of()), view(closed).when().getOrDefault("closed", List.of()));
        assertEquals(NO, view(struct(string(null))).when().getOrDefault("closed", List.of()));
    }

    @Test
    void anOpenBytesAdditionalPropertyIsDecodedFromBase64() {
        final Schema<?> open = struct(string(null));
        open.setAdditionalProperties(primitive("string", "byte"));
        assertEquals(", deserialize_with = \"crate::object_serializer::extras::deserialize_base64\"", view(open).additionalPropertiesDeserializer());
        final Schema<?> plain = struct(string(null));
        plain.setAdditionalProperties(string(null));
        assertEquals(", deserialize_with = \"crate::object_serializer::extras::deserialize\"", view(plain).additionalPropertiesDeserializer());
        final Schema<?> anyJson = struct(string(null));
        anyJson.setAdditionalProperties(true);
        assertEquals("", view(anyJson).additionalPropertiesDeserializer());
    }

    @Test
    void additionalPropertiesOpenTheStruct() {
        final Schema<?> open = struct(string(null));
        open.setAdditionalProperties(primitive("string", "byte"));
        final RustModelView view = view(open);
        assertEquals(YES, view.when().getOrDefault("openProperties", List.of()));
        assertEquals(YES, view.when().getOrDefault("additionalBytesAttribute", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("openBytes", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("openPlain", java.util.List.of()));
        final Schema<?> plain = struct(string(null));
        plain.setAdditionalProperties(string(null));
        assertEquals(YES, view(plain).when().getOrDefault("openPlain", java.util.List.of()));
    }

    @Test
    void aPasswordIsMaskedInDebug() {
        final RustModelView view = view(struct(primitive("string", "password")));
        assertEquals(YES, view.when().getOrDefault("hasSecrets", List.of()));
        assertEquals(YES, view.when().getOrDefault("hasSecrets", List.of()));
        final String name = view.declaredFields().get(0).name();
        assertEquals(
                view.declaredFields().get(0).typeText().startsWith("Option<")
                        ? "&self." + name + ".as_ref().map(|_| \"***\")"
                        : "&\"***\"",
                view.debugFields().get(0).get("value"));
        assertEquals(NO, view(struct(string(null))).when().getOrDefault("hasSecrets", List.of()));
        final Map<String, Object> shown = view(struct(string(null))).debugFields().get(0);
        assertEquals("&self." + shown.get("label"), shown.get("value"));
    }

    @Test
    void aMapSchemaValueIsNotAUnion() {
        assertEquals(false, view(struct(map(string(null)))).exclusiveUnionShape());
    }

    @Test
    void aSecretFieldIsShownAsMaskedAndAPlainOneByName() {
        final RustModelView plain = view(struct(string(null)));
        assertEquals("&self." + plain.declaredFields().get(0).name(), plain.debugFields().get(0).get("value"));
    }

    @Test
    void theLabelOfAFieldNamedByAKeywordHasNoRawIdentifierMark() throws java.io.IOException {
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("secret", primitive("string", "password"));
        props.put("type", string(null));
        final RustModelView view = view(object(props));
        view.model().spellNames(new BetterRustCodegen()::bareIdentifier, text -> text, text -> text);
        assertEquals("secret", view.debugFields().get(0).get("label"));
        assertEquals("type", view.debugFields().get(1).get("label"));
        assertEquals("&self.r#type", view.debugFields().get(1).get("value"));
    }

    @Test
    void aDeprecatedSchemaIsMarkedDeprecated() {
        final RustModelView view = view(struct(string(null)));
        view.model().note(true, List.of());
        assertEquals(List.of("#[deprecated(note = \"This schema is deprecated.\")]"), view.schemaDeprecationLines());
    }

    @Test
    void aSchemaThatIsNotDeprecatedHasNoDeprecationAttribute() {
        assertEquals(List.of(), view(struct(string(null))).schemaDeprecationLines());
    }

    @Test
    void anOpenSchemaWithPlainValuesIsWrittenThroughTheSerializer() {
        final Schema<?> open = struct(string(null));
        open.setAdditionalProperties(string(null));
        assertEquals(List.of("crate::object_serializer::serialize_extras(value, DECLARED, serializer)"),
                view(open).openPlainLines());
    }

    @Test
    void aClosedSchemaIsNotWrittenThroughThePlainSerializer() {
        final Schema<?> closed = struct(string(null));
        closed.setAdditionalProperties(false);
        assertEquals(List.of(), view(closed).openPlainLines());
    }

    @Test
    void anOpenSchemaWithBytesIsNotWrittenThroughThePlainSerializer() {
        final Schema<?> open = struct(string(null));
        open.setAdditionalProperties(primitive("string", "byte"));
        assertEquals(List.of(), view(open).openPlainLines());
    }

    @Test
    void anOpenSchemaPrintsItsAdditionalPropertiesInTheDebugImpl() {
        final Schema<?> open = struct(string(null));
        open.setAdditionalProperties(string(null));
        assertEquals(List.of(".field(\"additional_properties\", &self.additional_properties)"),
                view(open).additionalPropertiesDebugLines());
    }

    @Test
    void aClosedSchemaPrintsNoAdditionalPropertiesInTheDebugImpl() {
        final Schema<?> closed = struct(string(null));
        closed.setAdditionalProperties(false);
        assertEquals(List.of(), view(closed).additionalPropertiesDebugLines());
    }

    @Test
    void anOpenSchemaStartsItsAdditionalPropertiesEmpty() {
        final Schema<?> open = struct(string(null));
        open.setAdditionalProperties(string(null));
        assertEquals(List.of("additional_properties: std::collections::HashMap::new(),"),
                view(open).additionalPropertiesInitLines());
    }

    @Test
    void aClosedSchemaHasNoAdditionalPropertiesToStart() {
        final Schema<?> closed = struct(string(null));
        closed.setAdditionalProperties(false);
        assertEquals(List.of(), view(closed).additionalPropertiesInitLines());
    }

    @Test
    void aSchemaWithoutADiscriminatorDefaultHasTheErrorArms() {
        assertEquals(YES, view(struct(string(null))).discriminatorErrorBlock());
    }

    @Test
    void aSchemaWithADiscriminatorDefaultHasNoErrorArms() {
        final ComposedSchema union = new ComposedSchema();
        union.setOneOf((List) List.of(ref("Left"), ref("Right")));
        union.setDiscriminator(new Discriminator().propertyName("kind"));
        final Map<String, Schema<?>> leftProps = new LinkedHashMap<>();
        leftProps.put("kind", string(null));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Holder", union);
        components.put("Left", object(leftProps, "kind"));
        components.put("Right", object(leftProps, "kind"));
        final PipelineInput input = new PipelineInput(UnaryOperator.identity(), Map.of(), Set.of(), Map.of(),
                UnaryOperator.identity(), Map.of("Holder", "Left"));
        model.vendorExtensions.put("decided", SharedModelGenerator
                .generate(components, RustModelDescriptor.DESCRIPTOR, input)
                .models()
                .get(ModelId.of("Holder")));
        assertEquals(NO, new RustModelView(model, new DocText(RustModelDescriptor.DESCRIPTOR))
                .discriminatorErrorBlock());
    }

    @Test
    void aUnionHasOneMatchCasePerVariantAndAnObjectHasNone() {
        final List<Map<String, Object>> matches =
                view(io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(null, string(null), io.github.mridang.codegen.generators.helpers.ModelFixtures.array(string(null)))).matches();
        assertEquals(1, matches.size());
        final List<Map<String, Object>> cases = (List<Map<String, Object>>) matches.getFirst().get("matchCases");
        assertEquals(List.of("String", "Vec<String>"), cases.stream().map(row -> row.get("typeText")).toList());
        assertEquals(List.of("on_string", "on_vec_string"), cases.stream().map(row -> row.get("handler")).toList());
        assertEquals(List.of(), view(struct(string(null))).matches());
    }

    @Test
    void theClosureOfABoxedVariantIsGivenTheValueInsideTheBox() {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Tree", io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf(null, string(null), ref("Node")));
        components.put("Node", struct(ref("Tree")));
        model.vendorExtensions.put("decided", SharedModelGenerator
                .generate(components, RustModelDescriptor.DESCRIPTOR)
                .models()
                .get(ModelId.of("Tree")));
        final RustModelView view = new RustModelView(model, new DocText(RustModelDescriptor.DESCRIPTOR));
        assertEquals("Box<Node>", view.decodedVariants().get(1).get("typeText"));
        final List<Map<String, Object>> cases = (List<Map<String, Object>>) view.matches().getFirst().get("matchCases");
        assertEquals(List.of("String", "Node"), cases.stream().map(row -> row.get("typeText")).toList());
    }
}
