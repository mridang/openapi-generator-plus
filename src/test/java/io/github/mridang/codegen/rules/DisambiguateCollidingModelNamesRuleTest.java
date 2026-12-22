package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

class DisambiguateCollidingModelNamesRuleTest {

    private static final Logger logger = LoggerFactory.getLogger(DisambiguateCollidingModelNamesRuleTest.class);

    /** The model name a key generates here: underscores dropped and each word capitalised. */
    private static String modelName(String key) {
        return Arrays.stream(key.split("_"))
                .filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining());
    }

    /**
     * Runs the rule over a document. {@code specKeys} are the components the document wrote; every
     * other component stands for one the inliner generated.
     */
    private static OpenAPI run(String schemas, Set<String> specKeys) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\n"
                        + "components:\n  schemas:\n" + schemas, null, null).getOpenAPI();
        new DisambiguateCollidingModelNamesRule(specKeys, DisambiguateCollidingModelNamesRuleTest::modelName)
                .apply(api, Map.of(), logger);
        return api;
    }

    private static final String BOX_SHAPE =
            """
                                                SlotChoice:
                                                  oneOf:
                                                    - {$ref: '#/components/schemas/TextChoice'}
                                                    - {$ref: '#/components/schemas/NumberChoice'}
                                                TextChoice: {type: object, properties: {text: {type: string}}}
                                                NumberChoice: {type: object, properties: {number: {type: integer}}}
                                                Slot:
                                                  type: object
                                                  properties:
                                                    choice:
                                                      $ref: '#/components/schemas/Slot_choice'
                                                Slot_choice:
                                                  anyOf:
                                                    - {$ref: '#/components/schemas/SlotChoice'}
                                                    - {type: 'null'}
                                            """;

    @Test
    @DisplayName("an inline component that camel-cases to a written component's name does not overwrite it")
    void theWrittenComponentKeepsItsShape() {
        final OpenAPI api = run(BOX_SHAPE, Set.of("SlotChoice", "TextChoice", "NumberChoice", "Slot"));
        @SuppressWarnings("rawtypes") final Map<String, Schema> schemas = api.getComponents().getSchemas();

        assertNotNull(nn(schemas.get("SlotChoice")).getOneOf());
        assertEquals(2, nn(schemas.get("SlotChoice")).getOneOf().size());
        assertNull(schemas.get("Slot_choice"));
        assertNotNull(nn(schemas.get("Slot_choice_2")).getAnyOf());
    }

    @Test
    @DisplayName("a property that referred to the inline component refers to its new name")
    void theReferenceFollowsTheRename() {
        final OpenAPI api = run(BOX_SHAPE, Set.of("SlotChoice", "TextChoice", "NumberChoice", "Slot"));
        @SuppressWarnings("rawtypes") final Map<String, Schema> schemas = api.getComponents().getSchemas();

        assertEquals("#/components/schemas/Slot_choice_2",
                nn((Schema<?>) nn(schemas.get("Slot")).getProperties().get("choice")).get$ref());
        assertEquals("#/components/schemas/SlotChoice",
                nn((Schema<?>) nn(schemas.get("Slot_choice_2")).getAnyOf().get(0)).get$ref());
    }

    @Test
    @DisplayName("a component whose model name no other component shares is left under its key")
    void aFreeNameIsKept() {
        final OpenAPI api = run("    Slot_choice:\n      anyOf:\n        - {type: string}\n        - {type: 'null'}\n",
                Set.of("Slot"));
        @SuppressWarnings("rawtypes") final Map<String, Schema> schemas = api.getComponents().getSchemas();

        assertNotNull(schemas.get("Slot_choice"));
        assertFalse(schemas.containsKey("Slot_choice_2"));
    }

    @Test
    @DisplayName("two components the document wrote are never renamed, even when their names collide")
    void twoWrittenComponentsAreLeftAlone() {
        final OpenAPI api = run("    Slot_choice: {type: string}\n    SlotChoice: {type: integer}\n",
                Set.of("Slot_choice", "SlotChoice"));
        @SuppressWarnings("rawtypes") final Map<String, Schema> schemas = api.getComponents().getSchemas();

        assertNotNull(schemas.get("Slot_choice"));
        assertNotNull(schemas.get("SlotChoice"));
        assertEquals(2, schemas.size());
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
