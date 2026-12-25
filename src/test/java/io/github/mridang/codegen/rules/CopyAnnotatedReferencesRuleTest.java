package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CopyAnnotatedReferencesRuleTest extends BaseRuleTest<CopyAnnotatedReferencesRule> {

    private static final String SPEC =
            """
                                       openapi: 3.1.0
                                       info: {title: t, version: '1'}
                                       paths: {}
                                       components:
                                         schemas:
                                           Colour: {type: string, description: A colour, enum: [red, blue]}
                                           Shade: {$ref: '#/components/schemas/Colour', description: The shade}
                                           Tint: {$ref: '#/components/schemas/Shade', description: The tint}
                                           Hue: {$ref: '#/components/schemas/Colour'}
                                           Wrapped: {allOf: [{$ref: '#/components/schemas/Colour'}], description: The wrapped}
                                           Bare: {allOf: [{$ref: '#/components/schemas/Shade'}]}
                                           Name: {type: string}
                                           Label: {$ref: '#/components/schemas/Name', description: The label}
                                           Anything: {type: object, additionalProperties: true}
                                           Loose: {$ref: '#/components/schemas/Anything', description: The loose}
                                           Names: {type: array, items: {type: string}}
                                           Listed: {allOf: [{$ref: '#/components/schemas/Names'}]}
                                           Pet: {type: object, properties: {name: {type: string}}}
                                           Companion: {allOf: [{$ref: '#/components/schemas/Pet'}]}
                                       """;

    private Schema<?> run(final String name) {
        final OpenAPI api = Objects.requireNonNull(
                new OpenAPIV3Parser().readContents(SPEC, null, null).getOpenAPI());
        rule.apply(api, Map.of(), logger);
        return Objects.requireNonNull((Schema<?>) api.getComponents().getSchemas().get(name));
    }

    @Test
    @DisplayName("a described reference to an enum becomes the enum with its own description")
    void describedEnumReferenceIsCopied() {
        final Schema<?> shade = run("Shade");
        assertAll(
                () -> assertNull(shade.get$ref()),
                () -> assertEquals(List.of("red", "blue"), shade.getEnum()),
                () -> assertEquals("The shade", shade.getDescription()));
    }

    @Test
    @DisplayName("a described reference to a described reference reaches the enum")
    void chainedReferenceReachesTheEnum() {
        assertEquals(List.of("red", "blue"), run("Tint").getEnum());
    }

    @Test
    @DisplayName("a described allOf of one enum reference, as the normaliser writes it, is copied")
    void describedWrapperIsCopied() {
        assertEquals(List.of("red", "blue"), run("Wrapped").getEnum());
    }

    @Test
    @DisplayName("an allOf of one reference to a copied enum is copied too")
    void wrapperWithoutTextIsCopied() {
        assertEquals(List.of("red", "blue"), run("Bare").getEnum());
    }

    @Test
    @DisplayName("a reference without text stays a reference")
    void plainReferenceIsKept() {
        assertNotNull(run("Hue").get$ref());
    }

    @Test
    @DisplayName("a described reference to a scalar stays a reference")
    void scalarReferenceIsKept() {
        assertNotNull(run("Label").get$ref());
    }

    @Test
    @DisplayName("a described reference to a free-form object becomes a free-form object")
    void freeFormReferenceIsCopied() {
        final Schema<?> loose = run("Loose");
        assertAll(
                () -> assertNull(loose.get$ref()),
                () -> assertEquals(true, loose.getAdditionalProperties()),
                () -> assertEquals("The loose", loose.getDescription()));
    }

    @Test
    @DisplayName("an allOf of one reference to a list becomes the list")
    void listWrapperIsCopied() {
        final Schema<?> listed = run("Listed");
        assertAll(
                () -> assertNull(listed.getAllOf()),
                () -> assertNotNull(listed.getItems()));
    }

    @Test
    @DisplayName("a reference to an object with properties is left alone")
    void objectReferenceIsKept() {
        assertNotNull(run("Companion").getAllOf());
    }
}
