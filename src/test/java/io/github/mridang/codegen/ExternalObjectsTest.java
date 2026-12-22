package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.swagger.v3.core.util.Yaml;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExternalObjectsTest {

    private static final String OTHER = String.join("\n",
            "components:",
            "  responses:",
            "    Ok: {description: Original, content: {application/json: {schema: {$ref: '#/components/schemas/Cat'}}}}",
            "    Chain: {$ref: '#/components/responses/Ok'}",
            "    Loop: {$ref: '#/components/responses/Loop'}",
            "    Back: {description: b, headers: {H: {$ref: 'openapi.yaml#/components/headers/H'}}}",
            "  schemas:",
            "    Cat: {type: object}");

    private static ObjectNode tree(final String... lines) throws IOException {
        return (ObjectNode) Yaml.mapper().readTree(String.join("\n", lines));
    }

    /** The document with one response that refers to the given target, after the copy. */
    private static JsonNode response(final String response) throws IOException {
        final ObjectNode root = tree("paths:", "  /a:", "    get:", "      responses:", "        '200': " + response);
        new ExternalObjects(Map.of("/specs/other.yaml", OTHER)::get, "/specs/openapi.yaml").inline(root);
        return root.at("/paths/~1a/get/responses/200");
    }

    @Test
    @DisplayName("an object of another document is copied, its own references absolute, and a chain is followed")
    void anObjectIsCopied() throws IOException {
        for (final String name : List.of("Ok", "Chain")) {
            final JsonNode copy = response("{$ref: '/specs/other.yaml#/components/responses/" + name + "'}");
            assertEquals("/specs/other.yaml#/components/schemas/Cat",
                    copy.at("/content/application~1json/schema/$ref").asText());
        }
    }

    @Test
    @DisplayName("a description beside the reference replaces the one of the object")
    void aSiblingOverrides() throws IOException {
        assertEquals("Mine",
                response("{$ref: '/specs/other.yaml#/components/responses/Ok', description: Mine}")
                        .get("description").asText());
    }

    @Test
    @DisplayName("a reference back into the document itself is local again")
    void aReferenceBackIsLocal() throws IOException {
        assertEquals("#/components/headers/H",
                response("{$ref: '/specs/other.yaml#/components/responses/Back'}").at("/headers/H/$ref").asText());
    }

    @Test
    @DisplayName("a reference that loops, or whose document or object is missing, stays")
    void anUnreadableReferenceStays() throws IOException {
        for (final String ref : List.of("/specs/other.yaml#/components/responses/Loop",
                "/specs/other.yaml#/components/responses/None", "/specs/none.yaml#/components/responses/Ok")) {
            assertEquals(ref, response("{$ref: '" + ref + "'}").get("$ref").asText());
        }
    }

    @Test
    @DisplayName("a schema and the data of an example are not followed, and each document is read once")
    void schemasAndDataAreLeft() throws IOException {
        final List<String> read = new ArrayList<>();
        final ObjectNode root = tree(
                "components:",
                "  schemas: {A: {$ref: '/specs/other.yaml#/components/schemas/Cat'}}",
                "  examples: {E: {value: {$ref: '/specs/other.yaml#/components/schemas/Cat'}}}",
                "  responses:",
                "    One: {$ref: '/specs/other.yaml#/components/responses/Ok'}",
                "    Two: {$ref: '/specs/other.yaml#/components/responses/Ok'}");
        new ExternalObjects(location -> {
            read.add(location);
            return OTHER;
        }, null).inline(root);
        assertAll(
                () -> assertTrue(root.at("/components/schemas/A").has("$ref")),
                () -> assertTrue(root.at("/components/examples/E/value").has("$ref")),
                () -> assertFalse(root.at("/components/responses/Two").has("$ref")),
                () -> assertEquals(List.of("/specs/other.yaml"), read));
    }

    @Test
    @DisplayName("target follows local and external references to the object at the end")
    void targetFollowsTheChain() throws IOException {
        final ObjectNode root = tree("a: {$ref: '#/b'}", "b: {$ref: '/specs/other.yaml#/components/schemas/Cat'}");
        final ExternalObjects externals = new ExternalObjects(location -> OTHER, null);
        assertEquals("object", externals.target(root, root.get("a")).get("type").asText());
        assertEquals("x", externals.target(root, tree("type: x")).get("type").asText());
    }

    @Test
    @DisplayName("a pointer may be percent-encoded, and one that names nothing gives null")
    void aPointerIsDecoded() throws IOException {
        final ObjectNode root = tree("paths: {'/a/{id}': {x: 1}}");
        assertEquals(1, java.util.Objects.requireNonNull(
                ExternalObjects.at(root, "/paths/~1a~1%7Bid%7D/x")).asInt());
        assertNull(ExternalObjects.at(root, "/paths/none"));
        assertNull(ExternalObjects.at(root, "no-pointer"));
    }
}
