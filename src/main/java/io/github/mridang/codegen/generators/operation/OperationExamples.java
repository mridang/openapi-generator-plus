package io.github.mridang.codegen.generators.operation;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * Decides the examples shown for an operation (D169): rows of {@code heading} ("Request body" or
 * "Response &lt;status&gt;"), {@code summary}, {@code description}, {@code hasDescription} and {@code value}.
 */
public final class OperationExamples {

    private final Function<Map<String, Object>, List<Map<String, Object>>> named;
    private final Function<Object, String> value;

    /**
     * @param named the rows of a map of named examples
     * @param value the text of an example value
     */
    public OperationExamples(
            Function<Map<String, Object>, List<Map<String, Object>>> named, Function<Object, String> value) {
        this.named = named;
        this.value = value;
    }

    /**
     * The examples of an operation, read from the first media type of the request body and of each 2xx
     * response, from its {@code examples} or else its {@code example}. An example without a value is left out.
     *
     * @param document the document the references of the operation resolve in
     * @param operation the operation
     * @return the rows, the request body first
     */
    public List<Map<String, Object>> of(@Nullable OpenAPI document, Operation operation) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (operation.getRequestBody() != null) {
            RequestBody body = ModelUtils.getReferencedRequestBody(document, operation.getRequestBody());
            if (body != null) {
                add(document, rows, "Request body", body.getContent());
            }
        }
        if (operation.getResponses() != null) {
            for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
                if (!entry.getKey().startsWith("2")) {
                    continue;
                }
                ApiResponse response = ModelUtils.getReferencedApiResponse(document, entry.getValue());
                if (response != null) {
                    add(document, rows, "Response " + entry.getKey(), response.getContent());
                }
            }
        }
        return rows;
    }

    private void add(@Nullable OpenAPI document, List<Map<String, Object>> rows, String heading,
            @Nullable Content content) {
        if (content == null || content.isEmpty()) {
            return;
        }
        MediaType media = content.values().iterator().next();
        if (media == null) {
            return;
        }
        for (Map<String, Object> entry : found(document, media)) {
            if (String.valueOf(entry.get("value")).isEmpty()) {
                continue;
            }
            entry.put("heading", heading);
            entry.put("hasDescription", !String.valueOf(entry.get("description")).isEmpty());
            rows.add(entry);
        }
    }

    private List<Map<String, Object>> found(@Nullable OpenAPI document, MediaType media) {
        List<Map<String, Object>> found = new ArrayList<>();
        if (media.getExamples() != null && !media.getExamples().isEmpty()) {
            Map<String, Object> resolved = new LinkedHashMap<>();
            for (Map.Entry<String, Example> entry : media.getExamples().entrySet()) {
                resolved.put(entry.getKey(), resolve(document, entry.getValue()));
            }
            return named.apply(resolved);
        }
        if (media.getExample() != null) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("summary", "Example");
            entry.put("description", "");
            entry.put("value", value.apply(media.getExample()));
            found.add(entry);
        }
        return found;
    }

    @Nullable
    private static Example resolve(@Nullable OpenAPI document, @Nullable Example example) {
        if (example == null || example.get$ref() == null || document == null
                || document.getComponents() == null || document.getComponents().getExamples() == null) {
            return example;
        }
        String ref = example.get$ref();
        Example target = document.getComponents().getExamples().get(ref.substring(ref.lastIndexOf('/') + 1));
        return target != null ? target : example;
    }
}
