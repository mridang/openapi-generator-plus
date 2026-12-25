package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.github.mridang.codegen.rules.SpecAssertions.assertThat;
import io.swagger.v3.oas.models.Paths;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;

class FilterPathsRuleTest extends BaseRuleTest<FilterPathsRule> {

    @Test
    @DisplayName("Should keep only paths that match a single regex")
    void shouldKeepMatchingPaths() {
        OpenAPI openAPI = new OpenAPI()
            .path("/api/v1/users", new PathItem())
            .path("/api/v1/products", new PathItem())
            .path("/internal/status", new PathItem())
            .path("/api/v2/users/{id}", new PathItem());

        Map<String, String> config = Map.of(FilterPathsRule.RULE_VALUE_KEY, "/api/v1/.*");
        rule.apply(openAPI, config, logger);

        assertThat(openAPI).hasPaths("/api/v1/users", "/api/v1/products");
    }

    @Test
    @DisplayName("Should keep paths that match any of multiple regexes")
    void shouldHandleMultipleRegex() {
        OpenAPI openAPI = new OpenAPI()
            .path("/api/v1/users", new PathItem())
            .path("/api/v1/products", new PathItem())
            .path("/internal/status", new PathItem())
            .path("/api/v2/users/{id}", new PathItem());
        String regex = ".*/users.*,/internal/status";

        Map<String, String> config = Map.of(FilterPathsRule.RULE_VALUE_KEY, regex);
        rule.apply(openAPI, config, logger);

        assertThat(openAPI).hasPaths("/api/v1/users", "/api/v2/users/{id}", "/internal/status");
    }

    @Test
    @DisplayName("Should result in empty paths if no path matches")
    void shouldResultInEmptyPathsOnNoMatch() {
        OpenAPI openAPI = new OpenAPI()
            .path("/api/v1/users", new PathItem())
            .path("/api/v1/products", new PathItem())
            .path("/internal/status", new PathItem())
            .path("/api/v2/users/{id}", new PathItem());

        Map<String, String> config = Map.of(FilterPathsRule.RULE_VALUE_KEY, "/nonexistent/.*");
        rule.apply(openAPI, config, logger);

        assertThat(openAPI).hasPaths();
    }

    @Test
    @DisplayName("Should leave a document with empty paths as it is, without failing")
    void shouldLeaveEmptyPathsAlone() {
        OpenAPI openAPI = new OpenAPI().paths(new Paths());

        assertDoesNotThrow(() -> rule.apply(openAPI, Map.of(FilterPathsRule.RULE_VALUE_KEY, "/api/.*"), logger));

        assertThat(openAPI).hasPaths();
    }

    @Test
    @DisplayName("Should leave a document with no paths object as it is, without failing")
    void shouldLeaveAbsentPathsAlone() {
        OpenAPI openAPI = new OpenAPI();

        assertDoesNotThrow(() -> rule.apply(openAPI, Map.of(FilterPathsRule.RULE_VALUE_KEY, "/api/.*"), logger));

        assertNull(openAPI.getPaths());
    }

    @Test
    @DisplayName("Should match the path of a QUERY or custom-method operation without its method")
    void shouldMatchTheResourcePathOfARelocatedOperation() {
        OpenAPI openAPI = new OpenAPI()
            .path("/search", new PathItem())
            .path("/search QUERY", new PathItem())
            .path("/other LINK", new PathItem());

        rule.apply(openAPI, Map.of(FilterPathsRule.RULE_VALUE_KEY, "^/search$"), logger);

        assertThat(openAPI).hasPaths("/search", "/search QUERY");
    }
}
