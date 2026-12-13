package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CollapseSingleBranchOneOfRuleTest extends BaseRuleTest<CollapseSingleBranchOneOfRule> {

    private static OpenAPI parse(String version, String schemas) {
        return new OpenAPIV3Parser()
                .readContents(
                        "openapi: " + version + "\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                + "components:\n  schemas:\n"
                                + schemas,
                        null,
                        null)
                .getOpenAPI();
    }

    private static Schema<?> component(OpenAPI api, String name) {
        return nn(nn(api.getComponents().getSchemas()).get(name));
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }

    @Test
    @DisplayName("a nullable oneOf of one reference becomes that reference, nullable")
    void nullableSingleReferenceBecomesTheReference() {
        final OpenAPI api = parse("3.0.3",
                "    Status:\n      type: string\n      enum: [placed, shipped]\n"
                        + "    MaybeStatus:\n      nullable: true\n      oneOf:\n"
                        + "        - $ref: '#/components/schemas/Status'\n");
        rule.apply(api, Map.of(), logger);

        final Schema<?> collapsed = component(api, "MaybeStatus");
        assertEquals("#/components/schemas/Status", collapsed.get$ref());
        assertTrue(collapsed.getNullable());
        assertNull(collapsed.getAllOf());
    }

    @Test
    @DisplayName("a oneOf of one reference and a null branch becomes that reference, nullable")
    void referenceWithNullBranchBecomesNullableReference() {
        final OpenAPI api = parse("3.1.0",
                "    Status:\n      type: string\n      enum: [placed, shipped]\n"
                        + "    MaybeStatus:\n      oneOf:\n"
                        + "        - $ref: '#/components/schemas/Status'\n"
                        + "        - type: 'null'\n");
        rule.apply(api, Map.of(), logger);

        final Schema<?> collapsed = component(api, "MaybeStatus");
        assertEquals("#/components/schemas/Status", collapsed.get$ref());
        assertTrue(collapsed.getNullable());
        assertNull(collapsed.getOneOf());
    }

    @Test
    @DisplayName("a oneOf of two reference branches keeps its union")
    void twoReferenceBranchesAreKept() {
        final OpenAPI api = parse("3.1.0",
                "    Status:\n      type: string\n      enum: [placed, shipped]\n"
                        + "    Note:\n      type: string\n"
                        + "    Either:\n      oneOf:\n"
                        + "        - $ref: '#/components/schemas/Status'\n"
                        + "        - $ref: '#/components/schemas/Note'\n");
        rule.apply(api, Map.of(), logger);

        final Schema<?> either = component(api, "Either");
        assertEquals(2, either.getOneOf().size());
        assertNull(either.get$ref());
    }

    @Test
    @DisplayName("a oneOf on a schema with its own type keeps its structure")
    void aTypedCompositeIsKept() {
        final OpenAPI api = parse("3.1.0",
                "    Status:\n      type: string\n      enum: [placed, shipped]\n"
                        + "    Typed:\n      type: object\n      oneOf:\n"
                        + "        - $ref: '#/components/schemas/Status'\n");
        rule.apply(api, Map.of(), logger);

        final Schema<?> typed = component(api, "Typed");
        assertNull(typed.get$ref());
        assertEquals(1, typed.getOneOf().size());
    }
}
