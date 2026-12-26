package io.github.mridang.codegen.generators.python;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.oneOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.primitive;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.ModelId;
import io.github.mridang.codegen.generators.model.SharedModelGenerator;
import io.swagger.v3.oas.models.ExternalDocumentation;
import io.swagger.v3.oas.models.media.ComposedSchema;
import io.swagger.v3.oas.models.media.Discriminator;
import io.swagger.v3.oas.models.media.Schema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;

@SuppressWarnings("NullAway")
class PythonModelViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static PythonModelView of(Schema<?> schema) {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Thing", schema);
        final DecidedModel decided = Objects.requireNonNull(
                SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Thing")));
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put("decided", decided);
        return view(model);
    }

    private static PythonModelView view(CodegenModel model) {
        return new PythonModelView(model, text -> "d:" + text, text -> "l:" + text, "pkg");
    }

    private static PythonModelView objectModel() {
        return of(object(Map.of("name", string(null))));
    }

    @Test
    void anEnumIsWrittenAsAnEnumFile() {
        final PythonModelView view = of(enumOf("open", "closed"));
        assertEquals(true, view.enumFiles());
        assertEquals(false, view.classFiles());
        assertEquals(false, view.tupleFiles());
        assertEquals(2, view.members().size());
        assertEquals(List.of(), view.members().get(0).get("pyDocs"));
    }

    @Test
    void anObjectIsWrittenAsAClass() {
        final PythonModelView view = objectModel();
        assertEquals(true, view.classFiles());
        assertEquals(true, view.objects());
        assertEquals(false, view.enumFiles());
        assertEquals(false, view.exclusiveUnions());
        assertEquals(false, view.inclusiveUnions());
        assertEquals(true, view.declaredProperties());
        assertEquals(false, view.openProperties());
        assertEquals(1, view.models().size());
        assertEquals(1, view.decidedModels().size());
        assertEquals(1, view.tupleSlots().size());
    }

    @Test
    void aOneOfIsWrittenAsAnExclusiveUnion() {
        final PythonModelView view = of(oneOf(null, string(null), primitive("integer", null)));
        assertEquals(true, view.exclusiveUnions());
        assertEquals(false, view.objects());
        assertEquals(2, view.variants().size());
        assertEquals(true, view.validatedUnions());
        assertEquals(false, view.mappedUnions());
        assertEquals(List.of(), view.discriminatorMapping());
        assertEquals(List.of(), view(new CodegenModel()).discriminatorMapping());
        assertEquals(List.of(), view.discriminatorValues());
        assertEquals(List.of(), view(new CodegenModel()).discriminatorValues());
    }

    @Test
    void slotsAreSeparatedByCommas() {
        assertEquals(
                List.of(Map.of("typeText", "a", "separator", ", "), Map.of("typeText", "b", "separator", "")),
                PythonModelView.slots(List.of("a", "b")));
    }

    @Test
    void aModelWithoutAParentExtendsTheSdkBase() {
        assertEquals(YES, objectModel().when().getOrDefault("noParent", java.util.List.of()));
        assertEquals(List.of(), objectModel().parents());
        assertEquals("ApiModel", objectModel().noParentText());
        assertEquals(YES, view(new CodegenModel()).when().getOrDefault("noParent", java.util.List.of()));
    }

    @Test
    void aModelWithoutADiscriminatorNamesNone() {
        assertEquals(List.of(), objectModel().discriminatorValues());
        assertEquals(List.of(), view(new CodegenModel()).discriminatorValues());
    }

    @Test
    void externalDocumentationIsAnOptionalLink() {
        final CodegenModel model = new CodegenModel();
        assertEquals(List.of(), view(model).seeAlso());
        model.externalDocumentation = new ExternalDocumentation().description("more").url("https://x");
        assertEquals(List.of(Map.of("description", "l:more", "url", "https://x")), view(model).seeAlso());
    }

    @Test
    void flagsThatAreNotSetPrintNothing() {
        final PythonModelView view = objectModel();
        assertEquals(false, view.deprecations());
        assertEquals(List.of(), view.discriminatorDefaults());
        assertEquals(false, view.nullableUnions());
        assertEquals(false, view.composedBases());
        assertEquals(false, view.discriminatedBases());
        assertEquals(false, view.nullWriters());
        assertEquals(false, view.closed());
        assertEquals(YES, view.when().getOrDefault("untypedAdditional", java.util.List.of()));
        assertEquals("Any", view.untypedAdditionalText());
    }

    @Test
    void aModelThatWasNotDecidedPrintsNothing() {
        final PythonModelView view = view(new CodegenModel());
        assertEquals(List.of(), view.decidedModels());
        assertEquals(List.of(), view.members());
        assertEquals(false, view.classFiles());
    }

    private static PythonModelView in(String name, Map<String, Schema<?>> components) {
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put(
                "decided",
                Objects.requireNonNull(
                        SharedModelGenerator.generate(components, java()).models().get(ModelId.of(name))));
        return view(model);
    }

    @Test
    void anAnyOfIsWrittenAsAnInclusiveUnion() {
        final ComposedSchema schema = new ComposedSchema();
        schema.setAnyOf(List.of(string(null), primitive("integer", null)));
        assertEquals(true, of(schema).inclusiveUnions());
    }

    @Test
    void aUnionWithADiscriminatorIsDecodedByItsMapping() {
        final Map<String, Schema<?>> properties = Map.of("kind", string(null));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Cat", object(properties, "kind"));
        components.put("Dog", object(properties, "kind"));
        final Schema<?> union = oneOf("kind", ref("Cat"), ref("Dog"));
        union.getDiscriminator().setMapping(Map.of("cat", "#/components/schemas/Cat"));
        components.put("Thing", union);
        final PythonModelView view = in("Thing", components);
        assertEquals(true, view.mappedUnions());
        assertEquals(false, view.validatedUnions());
        assertEquals(List.of("Dog", "cat"), view.discriminatorValues().stream()
                .map(DecidedModel.Mapping::valueLiteral).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void aSubtypeNamesItsParent() {
        final Map<String, Schema<?>> properties = Map.of("kind", string(null));
        final Schema<?> base = object(properties, "kind");
        base.setDiscriminator(new Discriminator().propertyName("kind"));
        final ComposedSchema child = new ComposedSchema();
        child.setAllOf(List.of(ref("Animal"), object(Map.of("legs", string(null)))));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Animal", base);
        components.put("Dog", child);
        assertEquals(true, in("Animal", components).discriminatedBases());
        assertEquals(List.of("Animal"), in("Dog", components).parents());
        assertEquals(NO, in("Dog", components).when().getOrDefault("noParent", java.util.List.of()));
        assertEquals("", in("Dog", components).noParentText());
    }

    @Test
    void typedAdditionalPropertiesOpenTheModel() {
        final Schema<?> schema = object(Map.of("name", string(null)));
        schema.setAdditionalProperties(string(null));
        final PythonModelView view = of(schema);
        assertEquals(true, view.openProperties());
        assertEquals(false, view.declaredProperties());
        assertEquals(List.of("String"), view.additionalTypes());
        assertEquals(NO, view.when().getOrDefault("untypedAdditional", java.util.List.of()));
        assertEquals("", view.untypedAdditionalText());
    }

    @Test
    void aSchemaThatForbidsAdditionalPropertiesIsClosed() {
        final Schema<?> schema = object(Map.of("name", string(null)));
        final Schema<?> forbidden = new io.swagger.v3.oas.models.media.JsonSchema();
        forbidden.setBooleanSchemaValue(false);
        schema.setUnevaluatedProperties(forbidden);
        assertEquals(true, of(schema).closed());
    }

    @Test
    void aDeprecatedModelPrintsItsNotice() {
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Thing", object(Map.of("name", string(null))));
        final DecidedModel decided = Objects.requireNonNull(
                SharedModelGenerator.generate(components, java()).models().get(ModelId.of("Thing")));
        decided.note(true, List.of());
        final CodegenModel model = new CodegenModel();
        model.vendorExtensions.put("decided", decided);
        assertEquals(true, view(model).deprecations());
    }

    @Test
    void aSubtypeWritesItsParentImportOnlyWhenItHasOne() {
        assertEquals(List.of(), objectModel().composedBaseLines());
        final Map<String, Schema<?>> properties = Map.of("kind", string(null));
        final Schema<?> base = object(properties, "kind");
        base.setDiscriminator(new Discriminator().propertyName("kind"));
        final ComposedSchema child = new ComposedSchema();
        child.setAllOf(List.of(ref("Animal"), object(Map.of("legs", string(null)))));
        final Map<String, Schema<?>> components = new LinkedHashMap<>();
        components.put("Animal", base);
        components.put("Dog", child);
        final List<String> lines = in("Dog", components).composedBaseLines();
        assertEquals(1, lines.size());
        assertEquals(true, lines.get(0).startsWith("from pkg."));
        assertEquals(true, lines.get(0).endsWith("import Animal"));
    }

    @Test
    void theDictFormAndItsNameAreOneItemOrNone() {
        final CodegenModel model = new CodegenModel();
        assertEquals(List.of(), view(model).dicts());
        assertEquals(List.of(), view(model).dictNames());

        model.vendorExtensions.put("dicts", Map.of());
        model.vendorExtensions.put("dictName", "ThingDict");

        assertEquals(List.of(Map.of()), view(model).dicts());
        assertEquals(List.of("ThingDict"), view(model).dictNames());
    }
}
