package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BinaryContentRuleTest extends BaseRuleTest<BinaryContentRule> {

    private OpenAPI run(String version, String document) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: " + version + "\ninfo: {title: t, version: '1'}\n" + document, null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    /** The content of the 200 response of one operation, after the rule. */
    private Content response(String version, String content) {
        return Objects.requireNonNull(operation(run(version, "paths: {/a: {get: {responses: {'200':"
                + " {description: ok, content: " + content + "}}}}}\n")).getResponses().get("200")).getContent();
    }

    private static Operation operation(OpenAPI api) {
        return Objects.requireNonNull(api.getPaths().get("/a")).readOperations().get(0);
    }

    @Nullable
    private static String form(@Nullable Schema<?> schema) {
        return schema == null ? null : schema.getTypes() + " " + schema.getFormat();
    }

    private static final String BINARY = "[string] binary";

    @Test
    @DisplayName("a binary media type without a schema is a file, a JSON one any value, and text stays as it is")
    void mediaTypesWithoutASchema() {
        final Content content = response("3.1.0", "{application/octet-stream: {}, image/png: {}, application/json: {},"
                + " application/problem+json: {}, text/csv: {}, application/xml: {}, application/jsonl: {},"
                + " application/vnd.acme+jsonl: {}, text/event-stream: {}, application/x-www-form-urlencoded: {}, multipart/mixed: {}}");
        assertEquals(BINARY, form(Objects.requireNonNull(content.get("application/octet-stream")).getSchema()));
        assertEquals(BINARY, form(Objects.requireNonNull(content.get("image/png")).getSchema()));
        assertEquals("null null", form(Objects.requireNonNull(content.get("application/json")).getSchema()));
        assertEquals("null null", form(Objects.requireNonNull(content.get("application/problem+json")).getSchema()));
        for (String other : List.of("text/csv", "application/xml", "application/jsonl",
                "application/vnd.acme+jsonl", "text/event-stream", "application/x-www-form-urlencoded", "multipart/mixed")) {
            assertNull(Objects.requireNonNull(content.get(other)).getSchema(), other);
        }
    }

    @Test
    @DisplayName("a 3.0 document and an error response keep a media type without a schema")
    void otherDocumentsAndErrorsAreUntouched() {
        assertNull(Objects.requireNonNull(response("3.0.3", "{image/png: {}}").get("image/png")).getSchema());
        final Operation operation = operation(run("3.1.0", "paths: {/a: {get: {responses: {'404':"
                + " {description: no, content: {image/png: {}}}}}}}\n"));
        assertNull(Objects.requireNonNull(Objects.requireNonNull(operation.getResponses().get("404"))
                .getContent().get("image/png")).getSchema());
    }

    @Test
    @DisplayName("a JSON body without a schema is any value, except on a GET, where it only carries examples")
    void jsonBodies() {
        for (String method : List.of("get", "post")) {
            final Operation operation = operation(run("3.1.0", "paths: {/a: {" + method
                    + ": {requestBody: {content: {application/json: {example: 1}}}, responses: {}}}}\n"));
            final Schema<?> schema = Objects.requireNonNull(
                    operation.getRequestBody().getContent().get("application/json")).getSchema();
            if ("get".equals(method)) {
                assertNull(schema);
            } else {
                assertNotNull(schema);
            }
        }
    }

    @Test
    @DisplayName("a contentMediaType without a type is binary unless it is text, JSON or encoded")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void contentMediaTypes() {
        final Map<String, Schema> schemas = run("3.1.0", """
                paths: {}
                components:
                  schemas:
                    Png: {contentMediaType: image/png}
                    Json: {contentMediaType: application/json}
                    Html: {contentMediaType: text/html}
                    Encoded: {contentMediaType: image/png, contentEncoding: base64}
                    Typed: {type: string, contentMediaType: image/png}
                """).getComponents().getSchemas();
        assertEquals(BINARY, form(schemas.get("Png")));
        for (String other : List.of("Json", "Html", "Encoded", "Typed")) {
            assertNull(Objects.requireNonNull(schemas.get(other)).getFormat(), other);
        }
    }

    private static final String MULTIPART = """
            paths:
              /a:
                post:
                  requestBody:
                    content:
                      multipart/form-data:
                        schema: {$ref: '#/components/schemas/Form'}
                        encoding: {note: {contentType: application/json}, icon: {contentType: 'image/png, image/gif'}}
                  responses: RESPONSES
            components:
              schemas:
                Form:
                  type: object
                  properties: {file: {}, files: {type: array, items: {}}, note: {}, icon: {}, id: {type: string}}
            """;

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Schema> parts(String responses) {
        return Objects.requireNonNull(run("3.1.0", MULTIPART.replace("RESPONSES", responses))
                .getComponents().getSchemas().get("Form")).getProperties();
    }

    @Test
    @DisplayName("an empty multipart part is a file unless its encoding says JSON")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void emptyParts() {
        final Map<String, Schema> parts = parts("{}");
        assertEquals(BINARY, form(parts.get("file")));
        assertEquals(BINARY, form(Objects.requireNonNull(parts.get("files")).getItems()));
        assertEquals(BINARY, form(parts.get("icon")));
        assertEquals("null null", form(parts.get("note")));
        assertEquals("[string] null", form(parts.get("id")));
    }

    @Test
    @DisplayName("a form schema that a JSON response also uses keeps its empty properties")
    void aSharedFormIsUntouched() {
        assertEquals("null null", form(parts("{'200': {description: ok, content: {application/json:"
                + " {schema: {$ref: '#/components/schemas/Form'}}}}}").get("file")));
    }
}
