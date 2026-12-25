package io.github.mridang.codegen.generators.model;

import static io.github.mridang.codegen.generators.helpers.ModelFixtures.array;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.enumOf;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.go;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.java;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.object;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.ref;
import static io.github.mridang.codegen.generators.helpers.ModelFixtures.string;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

@SuppressWarnings("NullAway")
class SharedModelGeneratorTest {

    private static Map<String, Schema<?>> petComponents() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("name", string(null));
        props.put("status", ref("Status"));
        props.put("owner", object(Collections.<String, Schema<?>>singletonMap("email", string(null))));
        props.put("tags", array(string(null)));
        c.put("Pet", object(props, "name"));
        c.put("Status", enumOf("active", "closed"));
        return c;
    }

    private static List<String> summary(SharedModelGenerator.Result r) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<ModelId, DecidedModel> e : r.models().entrySet()) {
            out.add(e.getKey() + "|" + e.getValue().typeName() + "|" + e.getValue().path());
        }
        return out;
    }

    @Test
    void generatesOneDecidedModelPerDeclaredModel() {
        SharedModelGenerator.Result r = SharedModelGenerator.generate(petComponents(), java());
        assertEquals(3, r.models().size());
        assertNotNull(r.models().get(ModelId.of("Pet#owner")));
    }

    @Test
    void theResultHasNoDiagnosticsForAValidDocument() {
        assertTrue(SharedModelGenerator.generate(petComponents(), java()).diagnostics().isEmpty());
    }

    @Test
    void twoRunsGiveTheSameOutput() {
        assertEquals(summary(SharedModelGenerator.generate(petComponents(), go())),
                summary(SharedModelGenerator.generate(petComponents(), go())));
    }

    @Test
    void aModelIsNamedWithoutBeingRendered() {
        Map<String, Schema<?>> c = petComponents();
        SharedModelGenerator.Result resolved = SharedModelGenerator.resolve(c, java(), PipelineInput.DEFAULT);
        assertEquals("Pet", resolved.typeName(ModelId.of("Pet")));
        assertNull(resolved.typeName(ModelId.of("Missing")));
        resolved.models().forEach((id, model) -> assertEquals(model.typeName(), resolved.typeName(id)));
    }

    @Test
    void aModelIsFoundByTheNameOfItsType() {
        SharedModelGenerator.Result r = SharedModelGenerator.resolve(petComponents(), java(), PipelineInput.DEFAULT);
        assertEquals(r.models().size(), r.modelsByTypeName().size());
        r.models().values().forEach(model -> assertSame(model, r.modelsByTypeName().get(model.typeName())));
        assertSame(r.modelsByTypeName(), r.modelsByTypeName());
    }

    @Test
    void aDocumentThatChangesAfterItWasResolvedLeavesTheResultAsItWas() {
        Map<String, Schema<?>> c = petComponents();
        List<String> expected = summary(SharedModelGenerator.generate(petComponents(), java()));
        SharedModelGenerator.Result resolved = SharedModelGenerator.resolve(c, java(), PipelineInput.DEFAULT);
        c.get("Pet").getProperties().clear();
        c.remove("Status");
        assertEquals(expected, summary(resolved));
    }

    @Test
    void aRecursiveDocumentGeneratesUnderTheBoxingLanguage() {
        Map<String, Schema<?>> c = new LinkedHashMap<>();
        c.put("Node", object(Collections.<String, Schema<?>>singletonMap("child", ref("Node"))));
        SharedModelGenerator.Result r = SharedModelGenerator.generate(c, go());
        assertEquals("*Node", r.models().get(ModelId.of("Node")).fields().get(0).typeText());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Map<String, Schema<?>> petstoreComponents() {
        OpenAPI api = new OpenAPIV3Parser().read("src/spec/resources/specs/petstore/openapi.yaml");
        Map<String, Schema<?>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Schema> e : api.getComponents().getSchemas().entrySet()) {
            out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    @Test
    void petstoreGeneratesTheDeclaredModelsAndPassesTheInvariants() {
        SharedModelGenerator.Result r = SharedModelGenerator.generate(petstoreComponents(), java());
        assertNotNull(r.models().get(ModelId.of("Pet")));
        assertNull(r.models().get(ModelId.of("GeoPoint")));
    }

    @Test
    void petstoreResolvesToTheSameOutputTwice() {
        Map<String, Schema<?>> components = petstoreComponents();
        assertEquals(summary(SharedModelGenerator.generate(components, go())),
                summary(SharedModelGenerator.generate(components, go())));
    }

    private static Map<String, DecidedModel.Field> partialFields(java.util.Set<String> partialSchemas) {
        final Schema<?> cleared = string(null);
        cleared.setNullable(true);
        cleared.setDefault("x");
        final Schema<?> plain = string(null);
        plain.setDefault("y");
        final Schema<?> demanded = string(null);
        demanded.setNullable(true);
        final Map<String, Schema<?>> props = new LinkedHashMap<>();
        props.put("cleared", cleared);
        props.put("plain", plain);
        props.put("demanded", demanded);
        final PipelineInput input = new PipelineInput(java.util.function.UnaryOperator.identity(), Map.of(),
                java.util.Set.of(), Map.of(), java.util.function.UnaryOperator.identity(), Map.of(), partialSchemas);
        final DecidedModel model = java.util.Objects.requireNonNull(SharedModelGenerator.generate(
                Map.of("PetPatch", object(props, "demanded")), java(), input).models().get(ModelId.of("PetPatch")));
        final Map<String, DecidedModel.Field> fields = new LinkedHashMap<>();
        model.fields().forEach(field -> fields.put(field.wireName(), field));
        return fields;
    }

    private static DecidedModel.Field named(Map<String, DecidedModel.Field> fields, String name) {
        return java.util.Objects.requireNonNull(fields.get(name));
    }

    @Test
    void anOptionalNullableFieldOfAPartialSchemaHoldsThreeStatesAndTakesNoDefault() {
        final Map<String, DecidedModel.Field> fields = partialFields(java.util.Set.of("PetPatch"));
        assertTrue(named(fields, "cleared").threeState());
        assertNull(named(fields, "cleared").defaultText());
        assertFalse(named(fields, "plain").threeState());
        assertNull(named(fields, "plain").defaultText());
        assertFalse(named(fields, "demanded").threeState());
        assertTrue(named(fields, "demanded").writesNull());
    }

    @Test
    void aFieldOfAnyOtherSchemaKeepsItsDefaultAndItsTwoStates() {
        final Map<String, DecidedModel.Field> fields = partialFields(java.util.Set.of("Other"));
        assertFalse(named(fields, "cleared").threeState());
        assertNotNull(named(fields, "cleared").defaultText());
        assertNotNull(named(fields, "plain").defaultText());
    }
}
