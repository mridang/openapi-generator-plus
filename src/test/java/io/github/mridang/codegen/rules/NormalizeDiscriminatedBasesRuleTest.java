package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.oas.models.OpenAPI;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizeDiscriminatedBasesRuleTest extends BaseRuleTest<NormalizeDiscriminatedBasesRule> {

    private static final String CHILD = "    Weekly:\n      allOf:\n"
            + "        - {$ref: '#/components/schemas/Restriction'}\n        - type: object\n"
            + "          required: [day, id, extra]\n          properties:\n            extra: {type: string}\n";

    @SuppressWarnings("rawtypes")
    private Map<String, Schema> run(String typeSchema, String discriminator) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.0.2\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                        + "    Restriction:\n      type: object\n      required: [type, id]\n      properties:\n"
                        + "        type: " + typeSchema + "\n        id: {type: string}\n        day: {type: integer}\n"
                        + discriminator + CHILD, null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api.getComponents().getSchemas();
    }

    @SuppressWarnings("rawtypes")
    private static Schema<?> get(Map<String, Schema> schemas, String name) {
        return Objects.requireNonNull(schemas.get(name));
    }

    @Test
    @DisplayName("a discriminator without a mapping on an enum property is dropped")
    void anUnmappedEnumDiscriminatorIsDropped() {
        assertNull(get(run("{type: string, enum: [daily, weekly]}",
                "      discriminator: {propertyName: type}\n"), "Restriction").getDiscriminator());
    }

    @Test
    @DisplayName("a discriminator without a mapping on a string property is kept")
    void anUnmappedStringDiscriminatorIsKept() {
        assertNotNull(get(run("{type: string}",
                "      discriminator: {propertyName: type}\n"), "Restriction").getDiscriminator());
    }

    @Test
    @DisplayName("a mapped discriminator on an enum property is kept")
    void aMappedEnumDiscriminatorIsKept() {
        assertNotNull(get(run("{type: string, enum: [weekly]}",
                "      discriminator:\n        propertyName: type\n        mapping:\n"
                        + "          weekly: '#/components/schemas/Weekly'\n"), "Restriction").getDiscriminator());
    }

    @Test
    @DisplayName("the discriminator property of a base is required, so no child narrows it")
    void theDiscriminatorPropertyIsRequired() {
        @SuppressWarnings("rawtypes")
        final Map<String, Schema> schemas = parse("    Base:\n      type: object\n      properties:\n"
                + "        kind: {type: string}\n      discriminator: {propertyName: kind}\n");

        assertEquals(List.of("kind"), get(schemas, "Base").getRequired());
    }

    @SuppressWarnings("rawtypes")
    private Map<String, Schema> parse(String schemas) {
        final OpenAPI api = new OpenAPIV3Parser().readContents(
                "openapi: 3.0.2\ninfo: {title: t, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n" + schemas,
                null, null).getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api.getComponents().getSchemas();
    }

    @Test
    @DisplayName("an inherited optional property stays optional in a child of a discriminated base")
    void anInheritedOptionalPropertyStaysOptional() {
        final Schema<?> child = get(run("{type: string}", "      discriminator: {propertyName: type}\n"), "Weekly");

        assertEquals(List.of("extra", "id"), ((Schema<?>) child.getAllOf().get(1)).getRequired());
    }

    @Test
    @DisplayName("a child of a base without a discriminator may require an inherited property")
    void aChildOfAPlainBaseKeepsItsRequiredList() {
        final Schema<?> child = get(run("{type: string}", ""), "Weekly");

        assertEquals(List.of("day", "extra", "id"), ((Schema<?>) child.getAllOf().get(1)).getRequired());
    }
}
