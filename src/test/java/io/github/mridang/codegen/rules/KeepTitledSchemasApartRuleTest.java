package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.InlineModelResolver;
import org.slf4j.LoggerFactory;

@DisplayName("KeepTitledSchemasApartRule Tests")
class KeepTitledSchemasApartRuleTest {

    private static final org.slf4j.Logger LOGGER =
            LoggerFactory.getLogger(KeepTitledSchemasApartRuleTest.class);

    /** Runs the stock inline model resolver between the two halves of the rule, as a generation does. */
    private static OpenAPI resolve(String schemas) throws ReflectiveOperationException {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                "openapi: 3.0.3\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                        + "components:\n  schemas:\n"
                                        + schemas,
                                null,
                                null)
                        .getOpenAPI();
        KeepTitledSchemasApartRule.mark(api, LOGGER);
        // The generator is the only public way to the resolver, so its entry point is called directly.
        final Method flatten = InlineModelResolver.class.getDeclaredMethod("flatten", OpenAPI.class);
        flatten.setAccessible(true);
        flatten.invoke(new InlineModelResolver(), api);
        KeepTitledSchemasApartRule.clear(api, LOGGER);
        return api;
    }

    @Test
    @DisplayName("two components with one title that differ in description stay two components")
    void componentsWithOneTitleStayApart() throws ReflectiveOperationException {
        final OpenAPI api =
                resolve(
                        """
                            UserId: {title: Id, type: string, description: Of a user}
                            OrderId: {title: Id, type: string, description: Of an order}
                        """);

        assertEquals(Set.of("UserId", "OrderId"), api.getComponents().getSchemas().keySet());
    }

    @Test
    @DisplayName("equal inline schemas are still one model and carry no marker")
    void equalInlineSchemasAreOneModel() throws ReflectiveOperationException {
        final String inline =
                "{title: Address, type: object, properties: {city: {type: string}}}";
        final OpenAPI api =
                resolve(
                        "    Person:\n      type: object\n      properties:\n"
                                + "        home: " + inline + "\n"
                                + "        work: " + inline + "\n");

        assertEquals(Set.of("Person", "Address"), api.getComponents().getSchemas().keySet());
        for (final Schema<?> schema : api.getComponents().getSchemas().values()) {
            assertNull(schema.getExtensions());
        }
        final Schema<?> person =
                Objects.requireNonNull(api.getComponents().getSchemas().get("Person"));
        for (final Schema<?> property : person.getProperties().values()) {
            assertEquals("#/components/schemas/Address", property.get$ref());
            assertNull(property.getExtensions());
        }
    }
}
