package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class AuthenticatorCallTest {

    private static final AuthenticatorCall CALL = new AuthenticatorCall(
            "one(%s%s)", "all(%s%s)", ", asks: {%s}", "%s=[%s]", id -> "<" + id + ">", "'");

    private final Map<String, Object> decided = new HashMap<>();

    private String text() {
        return CALL.of(new DecidedOperationView(new CodegenOperation(), decided::get));
    }

    private static List<Map<String, Object>> ids(final String... ids) {
        return java.util.Arrays.stream(ids).map(id -> Map.<String, Object>of("schemeId", id)).toList();
    }

    private void askForScopes() {
        decided.put("scopedCalls", List.of(Map.of("schemes", List.of(
                Map.of("schemeLiteral", "a", "scopes", List.of(Map.of("literal", "r"), Map.of("literal", "w"))),
                Map.of("schemeLiteral", "b", "scopes", List.of(Map.of("literal", "x")))))));
    }

    @Test
    void anySchemeOfTheOrderAuthorisesTheCall() {
        decided.put("securitySchemeOrder", ids("a", "b"));
        assertEquals("one(<a>, <b>)", text());
    }

    @Test
    void aCombinedRequirementIsAGroup() {
        decided.put("hasAllOfGroup", true);
        decided.put("securityAlternatives", List.of(Map.of("schemeIds", ids("a", "b")), Map.of("schemeIds", ids("c"))));
        assertEquals("all([<a>, <b>], [<c>])", text());
    }

    @Test
    void theScopesFollowTheSchemesOfEitherLookup() {
        askForScopes();
        decided.put("securitySchemeOrder", ids("a"));
        assertEquals("one(<a>, asks: {'a'=['r', 'w'], 'b'=['x']})", text());
        decided.put("hasAllOfGroup", true);
        decided.put("securityAlternatives", List.of(Map.of("schemeIds", ids("a", "b"))));
        assertEquals("all([<a>, <b>], asks: {'a'=['r', 'w'], 'b'=['x']})", text());
    }

    @Test
    void aPercentSignOfAnIdIsText() {
        decided.put("securitySchemeOrder", ids("50%s"));
        assertEquals("one(<50%s>)", text());
    }
}
