package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizeUnionMemberRefRuleTest extends BaseRuleTest<NormalizeUnionMemberRefRule> {

    private static final String TARGETS =
            """
                A: {type: object, properties: {a: {type: string}}}
                B: {type: object, properties: {b: {type: string}}}
            """;

    @Test
    @DisplayName("a oneOf member that is a reference with a title becomes the bare reference")
    void aTitledReferenceBecomesBare() {
        final OpenAPI api = parse(TARGETS + "    U:\n      oneOf:\n"
                + "        - $ref: '#/components/schemas/A'\n          title: Content\n"
                + "        - $ref: '#/components/schemas/B'\n");
        rule.apply(api, Map.of(), logger);

        final Schema<?> member = member(api, true);
        assertEquals("#/components/schemas/A", member.get$ref());
        assertNull(member.getTitle());
    }

    @Test
    @DisplayName("an anyOf member that is an allOf of one reference becomes the bare reference")
    void anAllOfOfOneReferenceBecomesBare() {
        final OpenAPI api = parse(TARGETS + "    U:\n      anyOf:\n"
                + "        - title: Content\n          allOf:\n            - $ref: '#/components/schemas/A'\n"
                + "        - $ref: '#/components/schemas/B'\n");
        rule.apply(api, Map.of(), logger);

        final Schema<?> member = member(api, false);
        assertEquals("#/components/schemas/A", member.get$ref());
        assertNull(member.getAllOf());
    }

    @Test
    @DisplayName("an allOf member that adds properties is left as it is")
    void anAllOfWithPropertiesIsKept() {
        final OpenAPI api = parse(TARGETS + "    U:\n      oneOf:\n"
                + "        - allOf:\n            - $ref: '#/components/schemas/A'\n"
                + "          properties: {extra: {type: string}}\n"
                + "        - $ref: '#/components/schemas/B'\n");
        rule.apply(api, Map.of(), logger);

        assertNull(member(api, true).get$ref());
    }

    @Test
    @DisplayName("a member naming a component that only decorates another reference names the target")
    void aDecoratedAliasMemberNamesTheTarget() {
        final OpenAPI api =
                parse(
                        """
                                      Num: {type: integer}
                                      Alias:
                                        $ref: '#/components/schemas/Num'
                                        description: d
                                      U:
                                        oneOf:
                                          - $ref: '#/components/schemas/Alias'
                                          - type: string
                                  """);
        rule.apply(api, Map.of(), logger);

        assertEquals("#/components/schemas/Num", member(api, true).get$ref());
    }

    private static Schema<?> member(OpenAPI api, boolean oneOf) {
        final Schema<?> union = nn(api.getComponents().getSchemas().get("U"));
        final java.util.List<?> members = oneOf ? union.getOneOf() : union.getAnyOf();
        return (Schema<?>) members.get(0);
    }

    private static OpenAPI parse(String schemas) {
        return new OpenAPIV3Parser()
                .readContents(
                        "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                + "components:\n  schemas:\n"
                                + schemas,
                        null,
                        null)
                .getOpenAPI();
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
