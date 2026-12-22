package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ComposeReferenceSiblingsRuleTest extends BaseRuleTest<ComposeReferenceSiblingsRule> {

    private static final String PET = "#/components/schemas/Pet";

    /** Runs the rule on a document whose component {@code U} is the schema given. */
    private Schema<?> run(String version, String schema) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: " + version + "\ninfo: {title: t, version: '1'}\npaths: {}\n"
                        + "components:\n  schemas:\n"
                        + "    Pet: {type: object, properties: {name: {type: string}}}\n"
                        + "    Shade: {type: [string, 'null'], enum: [red, green]}\n"
                        + "    Alias: {$ref: '#/components/schemas/Shade'}\n"
                        + "    Tags: {type: array, uniqueItems: true, items: {type: string}}\n"
                        + "    U: " + schema + "\n", null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return Objects.requireNonNull(api.getComponents().getSchemas().get("U"));
    }

    private static List<String> references(Schema<?> schema) {
        final List<String> references = new java.util.ArrayList<>();
        for (Object member : schema.getAllOf()) {
            references.add(String.valueOf(((Schema<?>) member).get$ref()));
        }
        return references;
    }

    @Test
    @DisplayName("each keyword that shapes the value turns the reference into an allOf member")
    void everyShapingKeywordComposes() {
        for (String keyword : List.of("properties: {bark: {type: string}}", "required: [name]",
                "additionalProperties: {type: string}", "patternProperties: {'^x': {type: string}}",
                "unevaluatedProperties: false", "oneOf: [{required: [name]}]", "anyOf: [{required: [name]}]")) {
            final Schema<?> schema = run("3.1.0", "{$ref: '" + PET + "', " + keyword + "}");
            assertNull(schema.get$ref(), keyword);
            assertEquals(List.of(PET), references(schema), keyword);
        }
    }

    @Test
    @DisplayName("an allOf beside the reference keeps its members after it")
    void anAllOfKeepsItsMembers() {
        assertEquals(List.of(PET, "#/components/schemas/Tags"),
                references(run("3.1.0", "{$ref: '" + PET + "', allOf: [{$ref: '#/components/schemas/Tags'}]}")));
    }

    @Test
    @DisplayName("a member of an allOf with keywords beside its reference becomes two members")
    void anAllOfMemberIsSplit() {
        final Schema<?> schema = run("3.1.0",
                "{allOf: [{$ref: '" + PET + "', properties: {bark: {type: string}}}, {type: object}]}");
        assertEquals(List.of(PET, "null", "null"), references(schema));
        assertEquals(Set.of("bark"), schema.getAllOf().get(1).getProperties().keySet());
    }

    @Test
    @DisplayName("an enum beside a reference to a scalar, also through an alias, is an enum of that type")
    void anEnumTakesTheTypeOfTheTarget() {
        for (String target : List.of("Shade", "Alias")) {
            final Schema<?> schema = run("3.1.0", "{$ref: '#/components/schemas/" + target + "', enum: [red]}");
            assertNull(schema.get$ref());
            assertNull(schema.getAllOf());
            assertEquals(Set.of("string", "null"), schema.getTypes());
            assertEquals(List.of("red"), schema.getEnum());
        }
    }

    @Test
    @DisplayName("items beside a reference to a list replace the items and keep the rest of the list")
    void itemsRestrictAList() {
        final Schema<?> schema = run("3.1.0", "{$ref: '#/components/schemas/Tags', items: {type: string, enum: [a]}}");
        assertEquals(Set.of("array"), schema.getTypes());
        assertEquals(List.of("a"), schema.getItems().getEnum());
        assertEquals(true, schema.getUniqueItems());
    }

    @Test
    @DisplayName("a bare reference and one with an annotation are left alone")
    void annotationsAreLeftToTheNormaliser() {
        assertEquals(PET, run("3.1.0", "{$ref: '" + PET + "'}").get$ref());
        assertEquals(PET, run("3.1.0", "{$ref: '" + PET + "', description: A pet}").get$ref());
    }

    @Test
    @DisplayName("a 3.0 document ignores what is beside a reference")
    void aThreeZeroDocumentIsUntouched() {
        final Schema<?> schema = new Schema<>();
        schema.set$ref(PET);
        schema.addProperty("bark", new Schema<>());
        final OpenAPI api = new OpenAPI();
        api.setOpenapi("3.0.3");
        api.setComponents(new io.swagger.v3.oas.models.Components().addSchemas("U", schema));
        rule.apply(api, Map.of(), logger);
        assertEquals(PET, schema.get$ref());
    }
}
