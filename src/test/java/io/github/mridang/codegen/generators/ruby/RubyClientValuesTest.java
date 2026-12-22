package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class RubyClientValuesTest {

    private static Map<String, Object> decide(final Map<String, Object> properties) {
        final Map<String, Object> data = new HashMap<>();
        RubyClientValues.put(data, properties::get);
        return data;
    }

    @Test
    void digestAndDeviceBlocksFollowTheSchemes() {
        final Map<String, Object> data = decide(Map.of("hasDigestAuth", true));
        assertEquals(List.of(true), data.get("rubyDigestBlocks"));
        assertEquals(List.of(), data.get("rubyDeviceBlocks"));
    }

    @Test
    void apiKeyHeadersAreListedInLowerCase() {
        final Map<String, Object> data = decide(Map.of("apiKeyHeaderNames",
                List.of(Map.of("nameLowerLiteral", "x-a"), Map.of("nameLowerLiteral", "x\\'b&c"))));
        assertEquals(List.of("'x-a', 'x\\'b&c'"), data.get("rubyApiKeyHeaderList"));
        assertEquals(List.of(), data.get("rubyNoApiKeyHeaderBlocks"));
        assertEquals(List.of(), decide(Map.of()).get("rubyApiKeyHeaderList"));
    }

    @Test
    void onlyTheFirstErrorSchemaIsTested() {
        assertEquals(List.of("a"), decide(Map.of("errorSchemas", List.of("a", "b"))).get("rubyFirstErrorSchemas"));
        assertEquals(List.of(), decide(Map.of()).get("rubyFirstErrorSchemas"));
    }

    @Test
    void theExampleCallIsReturningSilentOrAbsent() {
        final CodegenOperation operation = new CodegenOperation();
        operation.operationId = "ping";
        final Map<String, Object> properties = new HashMap<>(Map.of("hasExampleOperation", true,
                "exampleOperation", operation, "exampleOperationGroup", Map.of("clientPropertyName", "health")));
        assertEquals(List.of(Map.of("exampleGroup", "health", "exampleMethod", "ping")),
                decide(properties).get("rubySilentExamples"));
        operation.returnType = "String";
        assertEquals(List.of(Map.of("exampleGroup", "health", "exampleMethod", "ping")),
                decide(properties).get("rubyReturningExamples"));
        assertEquals(List.of(true), decide(Map.of()).get("rubyNoExampleBlocks"));
    }

    @Test
    void aSchemeIsOAuthOrPlain() {
        final Map<String, Object> context = new HashMap<>(Map.of("isOAuth", true, "superArgs", List.of("a")));
        RubyClientValues.putScheme(context);
        assertEquals(List.of(true), context.get("rubyOAuthSchemes"));
        assertEquals(List.of(), context.get("rubyPlainSchemes"));
        assertEquals(List.of(), context.get("rubyResolutionBreaks"));
    }

    @Test
    void everyItemButTheLastIsFollowedByAComma() {
        assertEquals(List.of(Map.of("text", "a", "separator", ","), Map.of("text", "b", "separator", "")),
                RubyClientValues.separated(List.of("a", "b")));
    }
}
