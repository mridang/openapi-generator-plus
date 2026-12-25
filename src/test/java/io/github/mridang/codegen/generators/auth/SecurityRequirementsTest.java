package io.github.mridang.codegen.generators.auth;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class SecurityRequirementsTest {

    private final SecurityRequirements requirements =
            new SecurityRequirements(new SecuritySchemeSpecs(name -> null));

    private static io.swagger.v3.oas.models.OpenAPI securedSpec(
            @javax.annotation.Nullable final List<io.swagger.v3.oas.models.security.SecurityRequirement> global) {
        final io.swagger.v3.oas.models.Components components = new Components();
        components.addSecuritySchemes("zKey", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                .in(io.swagger.v3.oas.models.security.SecurityScheme.In.HEADER)
                .name("X-Key"));
        components.addSecuritySchemes("aBearer", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP)
                .scheme("bearer"));
        components.addSecuritySchemes("mTls", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.MUTUALTLS));
        final io.swagger.v3.oas.models.OpenAPI spec = new OpenAPI().components(components);
        spec.setSecurity(global);
        return spec;
    }

    private static io.swagger.v3.oas.models.security.SecurityRequirement requirement(
            final String... schemes) {
        final io.swagger.v3.oas.models.security.SecurityRequirement requirement =
                new io.swagger.v3.oas.models.security.SecurityRequirement();
        for (final String scheme : schemes) {
            requirement.addList(scheme);
        }
        return requirement;
    }

    private static List<String> schemeIds(final List<Map<String, Object>> order) {
        final List<String> ids = new ArrayList<>();
        for (final Map<String, Object> entry : order) {
            ids.add((String) entry.get("schemeId"));
        }
        return ids;
    }

    @Test
    @DisplayName("an operation whose security lists only empty requirements is anonymous, like an empty list")
    void onlyEmptyRequirementsAreAnonymous() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(List.of(requirement("aBearer")));
        final io.swagger.v3.oas.models.Operation none = new io.swagger.v3.oas.models.Operation();
        none.setSecurity(List.of());
        final io.swagger.v3.oas.models.Operation empty = new io.swagger.v3.oas.models.Operation();
        empty.setSecurity(List.of(requirement()));
        final io.swagger.v3.oas.models.Operation optional = new io.swagger.v3.oas.models.Operation();
        optional.setSecurity(List.of(requirement(), requirement("zKey")));
        final io.swagger.v3.oas.models.Operation inherited = new io.swagger.v3.oas.models.Operation();
        assertAll(
                () -> assertTrue(SecurityRequirements.isAnonymous(none, spec)),
                () -> assertTrue(SecurityRequirements.isAnonymous(empty, spec)),
                () -> assertFalse(SecurityRequirements.isAnonymous(optional, spec)),
                () -> assertFalse(SecurityRequirements.isAnonymous(inherited, spec)));
    }

    @Test
    @DisplayName("a document whose security lists only empty requirements makes its operations anonymous")
    void aDocumentOfEmptyRequirementsIsAnonymous() {
        final io.swagger.v3.oas.models.Operation inherited = new io.swagger.v3.oas.models.Operation();
        assertAll(
                () -> assertTrue(SecurityRequirements.isAnonymous(inherited, securedSpec(List.of(requirement())))),
                () -> assertTrue(SecurityRequirements.isAnonymous(inherited, securedSpec(List.of()))),
                () -> assertFalse(SecurityRequirements.isAnonymous(inherited, securedSpec(null))));
    }

    @Test
    @DisplayName("an operation's accepted schemes follow its own security order, not the components'")
    void securitySchemeOrderFollowsTheOperation() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(null);
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        operation.setSecurity(List.of(requirement("zKey"), requirement("aBearer")));
        final List<Map<String, Object>> order = requirements.securitySchemeOrder(operation, spec);
        assertAll(
                () -> assertEquals(List.of("zKey", "aBearer"), schemeIds(order)),
                () -> assertEquals("zKey", order.get(0).get("paramName")),
                () -> assertEquals("aBearer", order.get(1).get("paramName")));
    }

    @Test
    @DisplayName("each accepted scheme carries the OAuth scopes its security requirement declares")
    void securitySchemeOrderCarriesTheRequirementScopes() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(null);
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        final io.swagger.v3.oas.models.security.SecurityRequirement read = requirement("zKey");
        read.put("zKey", List.of("pets:read", "pets:write"));
        final io.swagger.v3.oas.models.security.SecurityRequirement bearer = requirement("aBearer");
        operation.setSecurity(List.of(read, bearer));
        final List<Map<String, Object>> order = requirements.securitySchemeOrder(operation, spec);
        assertAll(
                () -> assertEquals(List.of("pets:read", "pets:write"), order.get(0).get("scopes")),
                () -> assertEquals(List.of(), order.get(1).get("scopes")));
    }

    @Test
    @DisplayName("a scheme named by two requirements keeps the scopes of the first that names it")
    void securitySchemeOrderUsesTheFirstRequirementsScopes() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(null);
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        final io.swagger.v3.oas.models.security.SecurityRequirement first = requirement("zKey");
        first.put("zKey", List.of("pets:read"));
        final io.swagger.v3.oas.models.security.SecurityRequirement second = requirement("zKey");
        second.put("zKey", List.of("pets:write"));
        operation.setSecurity(List.of(first, second));
        final List<Map<String, Object>> order = requirements.securitySchemeOrder(operation, spec);
        assertEquals(List.of("pets:read"), order.get(0).get("scopes"));
    }

    @Test
    @DisplayName("the scope summary lists each accepted scheme's scopes once, in declaration order")
    void scopeSummaryListsEachSchemesScopes() {
        final Map<String, Object> read = Map.of("schemeId", "machineAuth",
                "scopes", List.of("pets:read", "pets:write"));
        final Map<String, Object> again = Map.of("schemeId", "machineAuth",
                "scopes", List.of("pets:write"));
        final Map<String, Object> bearer = Map.of("schemeId", "aBearer", "scopes", List.of());
        final List<Map<String, Object>> alternatives = List.of(
                Map.of("schemes", List.of(read)),
                Map.of("schemes", List.of(again)),
                Map.of("schemes", List.of(bearer)));
        assertEquals("`pets:read`, `pets:write` of `machineAuth`",
                SecurityRequirements.scopeSummary(alternatives));
    }

    @Test
    @DisplayName("an operation whose accepted schemes name no scope has an empty scope summary")
    void scopeSummaryIsEmptyWithoutScopes() {
        final Map<String, Object> key = Map.of("schemeId", "zKey", "scopes", List.of());
        assertEquals("", SecurityRequirements.scopeSummary(List.of(Map.of("schemes", List.of(key)))));
    }

    @Test
    @DisplayName("an operation that declares no security inherits the global order")
    void securitySchemeOrderFallsBackToGlobal() {
        final io.swagger.v3.oas.models.OpenAPI spec =
                securedSpec(List.of(requirement("zKey"), requirement("aBearer")));
        assertEquals(
                List.of("zKey", "aBearer"),
                schemeIds(requirements.securitySchemeOrder(new io.swagger.v3.oas.models.Operation(), spec)));
    }

    @Test
    @DisplayName("security: [] on the operation yields no scheme, even under a global requirement")
    void securitySchemeOrderIsEmptyForNoSecurity() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(List.of(requirement("zKey")));
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        operation.setSecurity(new ArrayList<>());
        final io.swagger.v3.oas.models.Operation inheriting = new io.swagger.v3.oas.models.Operation();
        assertAll(
                () -> assertTrue(requirements.securitySchemeOrder(operation, spec).isEmpty()),
                () -> assertTrue(requirements
                        .securitySchemeOrder(inheriting, securedSpec(new ArrayList<>())).isEmpty()),
                () -> assertTrue(requirements.securitySchemeOrder(inheriting, securedSpec(null)).isEmpty()));
    }

    @Test
    @DisplayName("a scheme named in several alternatives or an AND group is listed once, at its first position")
    void securitySchemeOrderListsEachSchemeOnce() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(null);
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        operation.setSecurity(List.of(
                requirement("zKey", "aBearer"), requirement("aBearer"), requirement("zKey")));
        assertEquals(
                List.of("zKey", "aBearer"),
                schemeIds(requirements.securitySchemeOrder(operation, spec)));
    }

    @Test
    @DisplayName("a scheme the client holds no credential for is left out of the order")
    void securitySchemeOrderSkipsUnheldSchemes() {
        final io.swagger.v3.oas.models.OpenAPI spec = securedSpec(null);
        final io.swagger.v3.oas.models.Operation operation = new io.swagger.v3.oas.models.Operation();
        operation.setSecurity(List.of(
                requirement("mTls"), requirement("missing"), requirement("aBearer")));
        assertEquals(
                List.of("aBearer"),
                schemeIds(requirements.securitySchemeOrder(operation, spec)));
    }

    @Test
    @DisplayName("the client takes one credential per supported scheme, in component order")
    void clientSchemesListsEachSupportedScheme() {
        final List<Map<String, Object>> schemes = requirements.schemeCredentials(securedSpec(null));
        assertAll(
                () -> assertEquals(List.of("zKey", "aBearer"), schemeIds(schemes)),
                () -> assertEquals("zKey", schemes.get(0).get("paramName")),
                () -> assertEquals("ZKeyAuthenticator", schemes.get(0).get("className")),
                () -> assertEquals("ABearerAuthenticator", schemes.get(1).get("className")));
    }

    @Test
    @DisplayName("scoped calls hold each scheme with scopes once, from the first alternative that names it")
    void scopedCallsHoldEachSchemeWithScopesOnce() {
        final List<Map<String, Object>> alternatives = List.of(
                alternativeOf("key", List.of()),
                alternativeOf("machine", List.of("write", "a\"b")),
                alternativeOf("machine", List.of("read")),
                alternativeOf("user", List.of("me")));
        final List<Map<String, Object>> expected = List.of(Map.of("schemes", List.of(
                Map.of("schemeLiteral", "<machine>", "separator", ", ", "scopes", List.of(
                        Map.of("literal", "<write>", "separator", ", "),
                        Map.of("literal", "<a\"b>", "separator", ""))),
                Map.of("schemeLiteral", "<user>", "separator", "", "scopes", List.of(
                        Map.of("literal", "<me>", "separator", ""))))));
        assertAll(
                () -> assertEquals(expected,
                        SecurityRequirements.scopedCalls(alternatives, name -> "<" + name + ">")),
                () -> assertEquals(List.of(), SecurityRequirements.unscopedCalls(alternatives)));
    }

    @Test
    @DisplayName("an operation whose schemes name no scope has no scoped call")
    void unscopedCallsCoverOperationsWithoutScopes() {
        final List<Map<String, Object>> alternatives = List.of(alternativeOf("key", List.of()));
        assertAll(
                () -> assertEquals(List.of(), SecurityRequirements.scopedCalls(alternatives, name -> name)),
                () -> assertEquals(List.of(Map.of()), SecurityRequirements.unscopedCalls(alternatives)));
    }

    private static Map<String, Object> alternativeOf(String schemeId, List<String> scopes) {
        return Map.of("schemes", List.of(Map.of("schemeId", schemeId, "scopes", scopes)));
    }

    @Test
    @DisplayName("only schemes that declare a description are listed, with the text decoded")
    void schemeDescriptionsListOnlyDescribedSchemes() {
        final Components components = new Components();
        components.addSecuritySchemes("zKey", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                .in(io.swagger.v3.oas.models.security.SecurityScheme.In.HEADER)
                .name("X-Key")
                .description("  Sent as &amp; header.  "));
        components.addSecuritySchemes("aBearer", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP)
                .scheme("bearer"));
        final OpenAPI spec = new OpenAPI().components(components);
        final List<Map<String, Object>> described = requirements.schemeDescriptions(spec);
        assertAll(
                () -> assertEquals(List.of("zKey"), schemeIds(described)),
                () -> assertEquals("Sent as & header.", described.get(0).get("description")),
                () -> assertEquals(
                        List.of(), requirements.schemeDescriptions(new OpenAPI())));
    }

    private static org.openapitools.codegen.CodegenSecurity method(String name) {
        org.openapitools.codegen.CodegenSecurity security = new org.openapitools.codegen.CodegenSecurity();
        security.name = name;
        return security;
    }

    @Test
    @DisplayName("auth methods follow the order the operation names its schemes, unnamed ones last")
    void authMethodsFollowTheOperationsSchemeOrder() {
        final List<org.openapitools.codegen.CodegenSecurity> listed =
                List.of(method("a"), method("other"), method("b"));
        final List<String> names = java.util.Objects.requireNonNull(SecurityRequirements
                .inSchemeOrder(listed, List.of(Map.of("schemeId", "b"), Map.of("schemeId", "a"))))
                .stream()
                .map(m -> m.name)
                .collect(java.util.stream.Collectors.toList());
        assertEquals(List.of("b", "a", "other"), names);
    }

    @Test
    @DisplayName("nothing to order leaves the auth methods as they are")
    void authMethodsWithoutAnOrderAreKept() {
        assertEquals(null, SecurityRequirements.inSchemeOrder(null, List.of()));
        final List<org.openapitools.codegen.CodegenSecurity> listed = List.of(method("a"));
        assertEquals(listed, SecurityRequirements.inSchemeOrder(listed, null));
    }

    @Test
    @DisplayName("the held schemes are decided once for a document, not for each operation")
    void theHeldSchemesAreDecidedOncePerDocument() {
        final java.util.concurrent.atomic.AtomicInteger lookups = new java.util.concurrent.atomic.AtomicInteger();
        final SecurityRequirements counting = new SecurityRequirements(new SecuritySchemeSpecs(name -> {
            lookups.incrementAndGet();
            return null;
        }));
        final OpenAPI spec = securedSpec(List.of(requirement("oauth")));
        spec.getComponents().addSecuritySchemes("oauth", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
                .flows(new io.swagger.v3.oas.models.security.OAuthFlows().clientCredentials(
                        new io.swagger.v3.oas.models.security.OAuthFlow().tokenUrl("https://example.test/token"))));
        counting.securitySchemeOrder(new io.swagger.v3.oas.models.Operation(), spec);
        final int afterFirst = lookups.get();
        for (int operation = 0; operation < 10; operation++) {
            counting.securitySchemeOrder(new io.swagger.v3.oas.models.Operation(), spec);
            counting.securityAlternatives(new io.swagger.v3.oas.models.Operation(), spec);
            counting.securityGroups(new io.swagger.v3.oas.models.Operation(), spec);
        }
        assertEquals(afterFirst, lookups.get());
        assertTrue(afterFirst > 0);
    }

    @Test
    @DisplayName("a document whose schemes change is decided again")
    void aChangedDocumentIsDecidedAgain() {
        final OpenAPI spec = securedSpec(List.of(requirement("zKey", "extra")));
        assertEquals(List.of("zKey"), schemeIds(requirements.securitySchemeOrder(new io.swagger.v3.oas.models.Operation(), spec)));
        spec.getComponents().addSecuritySchemes("extra", new io.swagger.v3.oas.models.security.SecurityScheme()
                .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.APIKEY)
                .in(io.swagger.v3.oas.models.security.SecurityScheme.In.QUERY)
                .name("k"));
        assertEquals(List.of("zKey", "extra"), schemeIds(requirements.securitySchemeOrder(new io.swagger.v3.oas.models.Operation(), spec)));
    }
}
