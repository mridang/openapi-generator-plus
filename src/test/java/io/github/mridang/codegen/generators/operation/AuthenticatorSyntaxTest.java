package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class AuthenticatorSyntaxTest {

    private static final AuthenticatorSyntax SYNTAX = AuthenticatorSyntax.quoted("'")
            .unnamed("NONE", "null")
            .scheme("scheme([", "]")
            .requirement("requirement([", "]")
            .scopes(", scopes: { ", " => ", " }");

    private final Map<String, Object> decided = new HashMap<>();

    private String expression() {
        return new DecidedOperationView(new CodegenOperation(), decided::get)
                .withLiteralSpelling(text -> text.replace("'", "\\'"))
                .callAuthenticator(SYNTAX);
    }

    @Test
    void anOperationThatNamesNoSchemeHasAFixedValue() {
        assertEquals("null", expression());
        decided.put("securityNone", true);
        assertEquals("NONE", expression());
    }

    @Test
    void theSchemesOfOneAlternativeAreLookedUpInOrder() {
        decided.put("hasSecuritySchemes", true);
        decided.put("securitySchemeOrder", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b'c")));
        assertEquals("scheme(['a', 'b\\'c'])", expression());
    }

    @Test
    void severalAlternativesAreListsOfSchemesWithTheirScopes() {
        decided.put("hasSecuritySchemes", true);
        decided.put("hasAllOfGroup", true);
        decided.put("securityAlternatives", List.of(
                Map.of("schemeIds", List.of(Map.of("schemeId", "a"), Map.of("schemeId", "b"))),
                Map.of("schemeIds", List.of(Map.of("schemeId", "c")))));
        assertEquals("requirement([['a', 'b'], ['c']])", expression());
        decided.put("scopedCalls", List.of(Map.of("schemes", List.of(
                Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w"))),
                Map.of("schemeLiteral", "b", "scopes", List.of(Map.of("literal", "x")))))));
        assertEquals("requirement([['a', 'b'], ['c']], scopes: { 'a' => ['r', 'w'], 'b' => ['x'] })", expression());
    }
}
