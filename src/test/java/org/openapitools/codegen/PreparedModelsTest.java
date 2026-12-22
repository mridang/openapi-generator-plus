package org.openapitools.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@SuppressWarnings("rawtypes")
class PreparedModelsTest {

    /** A generator that remembers the models it built, and can fail for one of them. */
    private static final class Remembering extends DefaultCodegen {

        private final Set<String> built = ConcurrentHashMap.newKeySet();

        private final String failing;

        Remembering(String failing) {
            this.failing = failing;
            PropertyCache.keepPerThread(this);
        }

        @Override
        public CodegenModel fromModel(String name, Schema schema) {
            built.add(name);
            if (failing.equals(name)) {
                throw new IllegalStateException("cannot build " + failing);
            }
            // Our languages share no cached property between two models either.
            PropertyCache.clear(this);
            return super.fromModel(name, schema);
        }
    }

    /**
     * Two models compose a third one, which has an alias as a property: the first is listed before the third, the
     * second after it. The example of the alias prints as JSON in the one and as Java text in the other.
     */
    private static String document() {
        final StringBuilder text = new StringBuilder("""
                openapi: 3.0.3
                info: {title: Models, version: 1.0.0}
                paths: {}
                components:
                  schemas:
                    Grants: {type: array, items: {type: string}, example: [code]}
                    Free: {type: object, additionalProperties: true}
                    List: {type: array, items: {$ref: '#/components/schemas/Plain0'}}
                """);
        for (int i = 0; i < 150; i++) {
            text.append("""
                        Before%1$d: {allOf: [{$ref: '#/components/schemas/Common%1$d'}, {type: object, properties: {a: {type: string}}}]}
                        Common%1$d: {type: object, properties: {grants: {$ref: '#/components/schemas/Grants'}, id: {type: string}}}
                        Later%1$d: {allOf: [{$ref: '#/components/schemas/Common%1$d'}, {type: object, properties: {b: {type: string}}}]}
                        Plain%1$d: {type: object, properties: {grants: {$ref: '#/components/schemas/Grants'}, next: {$ref: '#/components/schemas/Later%1$d'}}}
                    """.formatted(i));
        }
        return text.toString();
    }

    private static List<String> models(Remembering codegen, boolean prepared, List<String> unused) {
        final OpenAPI openAPI = new OpenAPIV3Parser().readContents(document()).getOpenAPI();
        codegen.setOpenAPI(openAPI);
        final CodegenConfig config = prepared ? new PreparedModels(codegen, openAPI, unused).asConfig() : codegen;
        final List<String> texts = new ArrayList<>();
        openAPI.getComponents().getSchemas().forEach((name, schema) -> {
            if (name.matches("(Before|Common|Later|Plain)\\d+") && !unused.contains(name)) {
                texts.add(name + " " + config.fromModel(name, schema));
            }
        });
        return texts;
    }

    @Test
    @DisplayName("two threads give the models one thread gives, also where the order of two models matters")
    void givesWhatASerialRunGives() {
        final List<String> expected = models(new Remembering(""), false, List.of());
        assertEquals(600, expected.size());
        assertTrue(expected.stream().anyMatch(text -> text.contains("[\"code\"]")));
        assertTrue(expected.stream().anyMatch(text -> text.contains("[code]")));
        for (int run = 0; run < 10; run++) {
            assertSame(expected, models(new Remembering(""), true, List.of()));
        }
    }

    /** The text of a model is long, so a failure shows the place of the first difference only. */
    private static void assertSame(List<String> expected, List<String> actual) {
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            final int at = Arrays.mismatch(expected.get(i).toCharArray(), actual.get(i).toCharArray());
            if (at >= 0) {
                final String name = expected.get(i).substring(0, expected.get(i).indexOf(' '));
                assertEquals(around(expected.get(i), at), around(actual.get(i), at), name);
            }
        }
    }

    private static String around(String text, int at) {
        return text.substring(Math.max(0, at - 160), Math.min(text.length(), at + 80));
    }

    @Test
    @DisplayName("no model is built for a schema upstream builds none for")
    void leavesOutWhatUpstreamLeavesOut() {
        final Remembering codegen = new Remembering("");
        final OpenAPI openAPI = new OpenAPIV3Parser().readContents(document()).getOpenAPI();
        codegen.setOpenAPI(openAPI);
        codegen.schemaMapping().put("Plain1", "Mapped");
        new PreparedModels(codegen, openAPI, List.of("Plain2")).asConfig();
        for (final String name : List.of("Free", "List", "Plain1", "Plain2")) {
            assertTrue(!codegen.built.contains(name), name);
        }
        assertTrue(codegen.built.containsAll(List.of("Plain0", "Before0", "Common149", "Later149")));
    }

    @Test
    @DisplayName("a model that cannot be built fails when upstream asks for it, with the failure of a serial run")
    void failsWhereUpstreamFails() {
        for (final String failing : List.of("Plain7", "Common7")) {
            final String serial = String.valueOf(assertThrows(IllegalStateException.class,
                    () -> models(new Remembering(failing), false, List.of())).getMessage());
            assertEquals(serial, assertThrows(IllegalStateException.class,
                    () -> models(new Remembering(failing), true, List.of())).getMessage());
        }
    }
}
