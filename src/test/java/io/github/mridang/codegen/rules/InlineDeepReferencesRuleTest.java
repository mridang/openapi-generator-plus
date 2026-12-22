package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InlineDeepReferencesRuleTest extends BaseRuleTest<InlineDeepReferencesRule> {

    private OpenAPI run(String version, String components) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: " + version + "\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n" + components,
                null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema<?> property(OpenAPI api, String schema, String name) {
        final Map<String, Schema> properties = nn(api.getComponents().getSchemas().get(schema)).getProperties();
        return nn(properties.get(name));
    }

    @Test
    @DisplayName("a reference to a property of another schema becomes a copy of the property")
    void aPropertyReferenceIsCopied() {
        final OpenAPI api =
                run(
                        "3.0.2",
                        """
                                           schemas:
                                             List:
                                               type: object
                                               properties:
                                                 type: {type: string, enum: [allow]}
                                             Update:
                                               type: object
                                               properties:
                                                 type: {$ref: '#/components/schemas/List/properties/type'}
                                         """);

        final Schema<?> copy = property(api, "Update", "type");
        assertNull(copy.get$ref());
        assertEquals("string", copy.getType());
        assertEquals(List.of("allow"), copy.getEnum());
    }

    @Test
    @DisplayName("a reference to an allOf member that is itself a reference becomes that reference")
    void anAllOfMemberReferenceIsFollowed() {
        final OpenAPI api =
                run(
                        "3.0.2",
                        """
                                           schemas:
                                             Base:
                                               type: object
                                             Tag:
                                               allOf:
                                                 - {$ref: '#/components/schemas/Base'}
                                             Reference:
                                               allOf:
                                                 - {$ref: '#/components/schemas/Tag/allOf/0'}
                                                 - {type: object}
                                         """);

        final Schema<?> member = (Schema<?>) nn(api.getComponents().getSchemas().get("Reference")).getAllOf().get(0);
        assertEquals("#/components/schemas/Base", member.get$ref());
    }

    @Test
    @DisplayName("a reference into a response's content is resolved, with its escaped media type")
    void aResponseContentReferenceIsCopied() {
        final OpenAPI api =
                run(
                        "3.0.2",
                        """
                                           responses:
                                             Conflict:
                                               description: conflict
                                               content:
                                                 application/json:
                                                   schema:
                                                     type: object
                                                     properties:
                                                       error: {type: string}
                                             NotFound:
                                               description: not found
                                               content:
                                                 application/json:
                                                   schema:
                                                     $ref: '#/components/responses/Conflict/content/application~1json/schema'
                                         """);

        final Schema<?> schema = nn(nn(api.getComponents().getResponses().get("NotFound")).getContent()
                .get("application/json")).getSchema();
        assertNull(schema.get$ref());
        assertNotNull(schema.getProperties().get("error"));
    }

    @Test
    @DisplayName("references inside a copied target are resolved as well")
    void aChainOfReferencesIsResolved() {
        final OpenAPI api =
                run(
                        "3.0.2",
                        """
                                           schemas:
                                             A:
                                               type: object
                                               properties:
                                                 x: {type: integer}
                                             B:
                                               type: object
                                               properties:
                                                 y: {$ref: '#/components/schemas/A/properties/x'}
                                             C:
                                               type: object
                                               properties:
                                                 z: {$ref: '#/components/schemas/B/properties/y'}
                                         """);

        assertEquals("integer", property(api, "C", "z").getType());
    }

    @Test
    @DisplayName("a target that refers to itself becomes a component, and the references name it")
    void aSelfReferringTargetBecomesAComponent() {
        final OpenAPI api =
                run(
                        "3.0.2",
                        """
                                           schemas:
                                             Tree:
                                               type: object
                                               properties:
                                                 node:
                                                   type: object
                                                   properties:
                                                     next: {$ref: '#/components/schemas/Tree/properties/node'}
                                         """);

        final Schema<?> next = nn((Schema<?>) property(api, "Tree", "node").getProperties().get("next"));
        assertEquals("#/components/schemas/TreeNode", next.get$ref());
        assertEquals("#/components/schemas/TreeNode", property(api, "TreeNode", "next").get$ref());
    }

    @Test
    @DisplayName("a keyword beside the reference wins over the target's in OpenAPI 3.1")
    void aSiblingKeywordWins() {
        final OpenAPI api =
                run(
                        "3.1.0",
                        """
                                           schemas:
                                             A:
                                               type: object
                                               properties:
                                                 x: {type: string, description: theirs}
                                             B:
                                               type: object
                                               properties:
                                                 y: {$ref: '#/components/schemas/A/properties/x', description: ours}
                                         """);

        assertEquals("ours", property(api, "B", "y").getDescription());
    }

    @Test
    @DisplayName("a reference that names nothing is left as it is")
    void aDanglingReferenceIsLeftAlone() {
        final OpenAPI api =
                run(
                        "3.0.2",
                        """
                                           schemas:
                                             B:
                                               type: object
                                               properties:
                                                 y: {$ref: '#/components/schemas/Missing/properties/x'}
                                         """);

        assertEquals("#/components/schemas/Missing/properties/x", property(api, "B", "y").get$ref());
    }

    @Test
    @DisplayName("only a pointer below a component is deep")
    void onlyAPointerBelowAComponentIsDeep() {
        assertEquals(List.of(false, false, true),
                List.of("#/components/schemas/A", "#/paths/~1a/get", "#/components/schemas/A/properties/b").stream()
                        .map(InlineDeepReferencesRule::isDeep).collect(Collectors.toList()));
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
