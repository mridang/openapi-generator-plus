package io.github.mridang.codegen.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class NormalizeConstRuleTest extends BaseRuleTest<NormalizeConstRule> {

    private OpenAPI run(String schemas) {
        final OpenAPI api =
                new OpenAPIV3Parser()
                        .readContents(
                                "openapi: 3.1.0\ninfo: {title: t, version: '1'}\npaths: {}\n"
                                        + "components:\n  schemas:\n"
                                        + schemas,
                                null,
                                null)
                        .getOpenAPI();
        rule.apply(api, Map.of(), logger);
        return api;
    }

    @Test
    @SuppressWarnings("rawtypes")
    @DisplayName("a const with no type takes the type of its value")
    void aTypelessConstTakesTheTypeOfItsValue() {
        final OpenAPI api = run("    A: {const: 3}\n    B: {const: abc}\n    C: {const: true}\n");
        final Map<String, Schema> schemas = api.getComponents().getSchemas();

        assertEquals("integer", nn(schemas.get("A")).getType());
        assertEquals("string", nn(schemas.get("B")).getType());
        assertEquals("boolean", nn(schemas.get("C")).getType());
    }

    @Test
    @DisplayName("a oneOf of constants becomes one enum")
    void aOneOfOfConstantsBecomesAnEnum() {
        final OpenAPI api =
                run(
                        """
                        Colour:
                          oneOf:
                            - {const: red, title: Red}
                            - {const: green}
                    """);
        final Schema<?> colour = nn(api.getComponents().getSchemas().get("Colour"));

        assertNull(colour.getOneOf());
        assertEquals("string", colour.getType());
        assertEquals(List.of("red", "green"), colour.getEnum());
    }

    @Test
    @DisplayName("the descriptions of the constants document the members, and a string enum keeps its derived names")
    void theDescriptionsOfTheConstantsAreKept() {
        final OpenAPI api =
                run(
                        """
                        Colour:
                          oneOf:
                            - {const: red, title: Red, description: The colour of a stop sign.}
                            - {const: green, title: Green}
                    """);
        final Schema<?> colour = nn(api.getComponents().getSchemas().get("Colour"));

        assertEquals(List.of("The colour of a stop sign.", ""), nn(colour.getExtensions()).get("x-enum-descriptions"));
        assertNull(colour.getExtensions().get("x-enum-varnames"));
    }

    @Test
    @DisplayName("the titles of integer constants name the members")
    void theTitlesOfIntegerConstantsNameTheMembers() {
        final OpenAPI api =
                run(
                        """
                        State:
                          oneOf:
                            - {const: 1, title: Active}
                            - {const: 2, title: Suspended}
                        Level:
                          oneOf:
                            - {const: 1, title: Low}
                            - {const: 2}
                    """);
        final Schema<?> state = nn(api.getComponents().getSchemas().get("State"));
        final Schema<?> level = nn(api.getComponents().getSchemas().get("Level"));

        assertEquals("integer", state.getType());
        assertEquals(List.of("Active", "Suspended"), nn(state.getExtensions()).get("x-enum-varnames"));
        assertTrue(level.getExtensions() == null || !level.getExtensions().containsKey("x-enum-varnames"));
    }

    @Test
    @DisplayName("names and descriptions an author wrote are not replaced")
    void theKeysOfTheAuthorWin() {
        final OpenAPI api =
                run(
                        """
                        State:
                          x-enumNames: [On, Off]
                          x-enum-descriptions: [Running, Stopped]
                          oneOf:
                            - {const: 1, title: Active, description: Signed in}
                            - {const: 2, title: Suspended, description: Blocked}
                    """);
        final Schema<?> state = nn(api.getComponents().getSchemas().get("State"));
        final Map<String, Object> extensions = nn(state.getExtensions());

        assertEquals(List.of("On", "Off"), extensions.get("x-enumNames"));
        assertNull(extensions.get("x-enum-varnames"));
        assertEquals(List.of("Running", "Stopped"), extensions.get("x-enum-descriptions"));
    }

    @Test
    @DisplayName("a member of the null type makes the enum nullable")
    void aNullMemberMakesTheEnumNullable() {
        final OpenAPI api =
                run(
                        """
                        Colour:
                          oneOf:
                            - {const: red}
                            - {const: green}
                            - {type: 'null'}
                        Nothing:
                          oneOf:
                            - {type: 'null'}
                    """);
        final Schema<?> colour = nn(api.getComponents().getSchemas().get("Colour"));

        assertNull(colour.getOneOf());
        assertEquals("string", colour.getType());
        assertEquals(List.of("red", "green"), colour.getEnum());
        assertEquals(Boolean.TRUE, colour.getNullable());
        final Schema<?> nothing = nn(api.getComponents().getSchemas().get("Nothing"));
        assertEquals(1, nn(nothing.getOneOf()).size());
    }

    @Test
    @DisplayName("a oneOf with a member that is not a constant is untouched")
    void aMixedOneOfIsUntouched() {
        final OpenAPI api =
                run("    Mixed:\n      oneOf:\n        - {const: red}\n        - {type: string}\n");

        assertEquals(2, nn(api.getComponents().getSchemas().get("Mixed")).getOneOf().size());
    }

    private static <T> T nn(@Nullable T value) {
        return Objects.requireNonNull(value);
    }
}
