package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.BinarySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ResponseMediaVariantsTest {

    private final OpenAPI openAPI = new OpenAPI().components(new Components());

    private static Schema<?> ref(String name) {
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    private static Operation declaring(Content content) {
        return new Operation().operationId("getPhoto").responses(new ApiResponses()
                .addApiResponse("200", new ApiResponse().description("ok").content(content))
                .addApiResponse("404", new ApiResponse().description("missing")));
    }

    private static Content photo() {
        Content content = new Content();
        content.addMediaType("image/jpeg", new MediaType().schema(new BinarySchema()));
        content.addMediaType("image/png", new MediaType().schema(new BinarySchema()));
        content.addMediaType("application/json", new MediaType().schema(ref("Photo")));
        return content;
    }

    private List<ResponseMediaVariants.Variant> variants(Operation operation) {
        return ResponseMediaVariants.of(openAPI, operation);
    }

    @Test
    void everyTypeWhoseSchemaDiffersFromThePrimaryOneGetsAMethodNamedAfterIt() {
        List<ResponseMediaVariants.Variant> variants = variants(declaring(photo()));
        assertEquals(List.of("getPhoto_jpeg", "getPhoto_png"),
                variants.stream().map(v -> v.operation().getOperationId()).collect(Collectors.toList()));
        assertEquals(List.of("image/jpeg", "image/png"),
                variants.stream().map(ResponseMediaVariants.Variant::mediaType).collect(Collectors.toList()));
    }

    @Test
    void aVariantDeclaresOnlyItsTypeAndKeepsTheErrorResponses() {
        Operation jpeg = variants(declaring(photo())).get(0).operation();
        assertEquals(Set.of("image/jpeg"),
                Objects.requireNonNull(jpeg.getResponses().get("200")).getContent().keySet());
        assertTrue(jpeg.getResponses().containsKey("404"));
    }

    @Test
    void mediaTypesThatShareOneSchemaGetNoMethod() {
        Content content = new Content();
        content.addMediaType("application/json", new MediaType().schema(ref("Passport")));
        content.addMediaType("application/vnd.petstore.passport+json", new MediaType().schema(ref("Passport")));
        assertTrue(variants(declaring(content)).isEmpty());
    }

    @Test
    void aSingleTypeGetsNoMethod() {
        Content content = new Content();
        content.addMediaType("application/json", new MediaType().schema(new ObjectSchema()));
        assertTrue(variants(declaring(content)).isEmpty());
    }

    @Test
    void aTypeNoSdkDecodesGetsNoMethod() {
        Content content = new Content();
        content.addMediaType("application/json", new MediaType().schema(ref("Photo")));
        content.addMediaType("application/xml", new MediaType().schema(ref("Other")));
        assertTrue(variants(declaring(content)).isEmpty());
    }

    @Test
    void theOriginalOperationIsLeftAsDeclared() {
        Operation operation = declaring(photo());
        variants(operation);
        assertEquals(3, Objects.requireNonNull(operation.getResponses().get("200")).getContent().size());
        assertEquals("getPhoto", operation.getOperationId());
    }
}
