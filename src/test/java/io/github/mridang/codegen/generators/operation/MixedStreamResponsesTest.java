package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.BinarySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MixedStreamResponsesTest {

    private final OpenAPI openAPI = new OpenAPI().components(new Components());

    private static ApiResponse declaring(String... mediaTypes) {
        Content content = new Content();
        for (String mediaType : mediaTypes) {
            content.addMediaType(mediaType, new MediaType().schema(new StringSchema()));
        }
        return new ApiResponse().description("ok").content(content);
    }

    private static Operation responding(ApiResponses responses) {
        return new Operation().operationId("follow").responses(responses);
    }

    private MixedStreamResponses split(Operation operation) {
        return Objects.requireNonNull(MixedStreamResponses.of(openAPI, operation));
    }

    private static Set<String> types(Operation operation, String code) {
        return Objects.requireNonNull(operation.getResponses().get(code)).getContent().keySet();
    }

    @Test
    void eachStreamingTypeBesideJsonIsSplitOff() {
        for (String streaming : List.of("text/event-stream", "application/x-ndjson", "application/jsonl",
                "application/jsonlines", "application/json-seq", "application/geo+json-seq")) {
            MixedStreamResponses split = split(responding(new ApiResponses()
                    .addApiResponse("200", declaring(streaming, "application/json"))));
            assertEquals(Set.of("application/json"), types(split.buffered(), "200"), streaming);
            assertEquals(Set.of(streaming), types(split.streamed(), "200"), streaming);
        }
    }

    @Test
    void bothMethodsKeepTheOperationId() {
        MixedStreamResponses split = split(responding(new ApiResponses()
                .addApiResponse("200", declaring("text/event-stream", "application/json"))));
        assertEquals("follow", split.buffered().getOperationId());
        assertEquals("follow", split.streamed().getOperationId());
    }

    @Test
    void aBinaryTypeMixesToo() {
        ApiResponse response = declaring("text/event-stream");
        response.getContent().addMediaType("image/png", new MediaType().schema(new BinarySchema()));
        MixedStreamResponses split = split(responding(new ApiResponses().addApiResponse("200", response)));
        assertEquals(Set.of("image/png"), types(split.buffered(), "200"));
    }

    @Test
    void aSuccessResponseLeftWithoutATypeIsLeftOut() {
        MixedStreamResponses split = split(responding(new ApiResponses()
                .addApiResponse("200", declaring("text/event-stream"))
                .addApiResponse("201", declaring("application/json"))
                .addApiResponse("204", new ApiResponse().description("none"))));
        assertEquals(Set.of("201", "204"), split.buffered().getResponses().keySet());
        assertEquals(Set.of("200"), split.streamed().getResponses().keySet());
    }

    @Test
    void errorResponsesStayOnBothMethods() {
        ApiResponse missing = declaring("application/json");
        MixedStreamResponses split = split(responding(new ApiResponses()
                .addApiResponse("200", declaring("text/event-stream", "application/json"))
                .addApiResponse("404", missing)));
        assertSame(missing, split.buffered().getResponses().get("404"));
        assertSame(missing, split.streamed().getResponses().get("404"));
    }

    @Test
    void aReferencedResponseIsResolvedAndLeftUnchanged() {
        openAPI.getComponents().addResponses("Feed", declaring("text/event-stream", "application/json"));
        MixedStreamResponses split = split(responding(new ApiResponses()
                .addApiResponse("200", new ApiResponse().$ref("#/components/responses/Feed"))));
        assertEquals(Set.of("text/event-stream"), types(split.streamed(), "200"));
        assertEquals(2, Objects.requireNonNull(openAPI.getComponents().getResponses().get("Feed")).getContent().size());
    }

    @Test
    void anOperationThatDoesNotMixIsNotSplit() {
        for (ApiResponse response : List.of(declaring("text/event-stream"), declaring("application/json"),
                declaring("text/event-stream", "text/plain"), new ApiResponse().description("none"))) {
            assertNull(MixedStreamResponses.of(openAPI, responding(new ApiResponses()
                    .addApiResponse("200", response))));
        }
        assertNull(MixedStreamResponses.of(openAPI, new Operation()));
    }

    @Test
    void anErrorResponseThatStreamsDoesNotMix() {
        assertNull(MixedStreamResponses.of(openAPI, responding(new ApiResponses()
                .addApiResponse("200", declaring("application/json"))
                .addApiResponse("400", declaring("text/event-stream")))));
    }
}
