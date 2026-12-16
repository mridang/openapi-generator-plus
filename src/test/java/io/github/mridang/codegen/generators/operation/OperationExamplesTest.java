package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OperationExamplesTest {

    @Test
    void anOperationWithoutExamplesHasNoRows() {
        assertEquals(List.of(), examples(new OpenAPI(), new Operation()));
    }

    @Test
    void theSingleExampleOfTheRequestBodyIsARow() {
        Operation operation = new Operation()
                .requestBody(new RequestBody().content(json(new MediaType().example("Rex"))));

        assertEquals(
                List.of(Map.of("heading", "Request body", "summary", "Example", "description", "",
                        "hasDescription", false, "value", "Rex")),
                examples(new OpenAPI(), operation));
    }

    @Test
    void onlySuccessResponsesGiveRows() {
        Operation operation = new Operation().responses(new ApiResponses()
                .addApiResponse("200", new ApiResponse().content(json(new MediaType().example("ok"))))
                .addApiResponse("404", new ApiResponse().content(json(new MediaType().example("no")))));

        List<Map<String, Object>> rows = examples(new OpenAPI(), operation);

        assertEquals(1, rows.size());
        assertEquals("Response 200", rows.get(0).get("heading"));
    }

    @Test
    void aNamedExampleResolvesItsReference() {
        OpenAPI document = new OpenAPI().components(
                new Components().addExamples("rex", new Example().description("a dog").value("Rex")));
        Operation operation = new Operation().requestBody(new RequestBody().content(json(
                new MediaType().addExamples("dog", new Example().$ref("#/components/examples/rex")))));

        List<Map<String, Object>> rows = examples(document, operation);

        assertEquals("Rex", rows.get(0).get("value"));
        assertEquals(true, rows.get(0).get("hasDescription"));
    }

    @Test
    void anExampleWithoutAValueIsLeftOut() {
        Operation operation = new Operation()
                .requestBody(new RequestBody().content(json(new MediaType().example(""))));

        assertEquals(List.of(), examples(new OpenAPI(), operation));
    }

    private static List<Map<String, Object>> examples(OpenAPI document, Operation operation) {
        return new OperationExamples(document, OperationExamplesTest::named, String::valueOf).of(operation);
    }

    private static List<Map<String, Object>> named(Map<String, Object> examples) {
        List<Map<String, Object>> rows = new ArrayList<>();
        examples.forEach((name, raw) -> {
            Example example = (Example) raw;
            Map<String, Object> row = new HashMap<>();
            row.put("summary", name);
            row.put("description", example.getDescription());
            row.put("value", String.valueOf(example.getValue()));
            rows.add(row);
        });
        return rows;
    }

    private static Content json(MediaType media) {
        return new Content().addMediaType("application/json", media);
    }
}
