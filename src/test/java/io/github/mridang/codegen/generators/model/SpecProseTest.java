package io.github.mridang.codegen.generators.model;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import org.junit.jupiter.api.Test;

class SpecProseTest {

    @Test
    void entitiesAreReadAsCharacters() {
        assertEquals("a < b", SpecProse.unescape("a &lt; b"));
    }

    @Test
    void anOperationWithoutProseTakesThatOfItsPathItem() {
        Operation operation = new Operation();
        PathItem item = new PathItem().summary("A &amp; B").get(operation);
        OpenAPI openAPI = new OpenAPI().info(new Info().title("T &amp; U"))
                .paths(new Paths().addPathItem("/items", item));
        SpecProse.unescape(openAPI);
        assertEquals("T & U", openAPI.getInfo().getTitle());
        assertEquals("A & B", operation.getSummary());
    }
}
