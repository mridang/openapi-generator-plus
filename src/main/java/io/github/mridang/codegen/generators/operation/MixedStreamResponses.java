package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.rules.StreamedMediaTypeRule;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The two methods of an operation whose success responses declare a server-sent event or JSON Lines media type
 * beside a JSON or binary one. The buffered method is built from a copy of the operation without the streaming
 * media types, so it decodes the other body and never asks for a stream that would not end; the stream method is
 * built from a copy whose success responses declare only the streaming media types. Both keep the operation id.
 */
public final class MixedStreamResponses {

    private final Operation buffered;
    private final Operation streamed;

    private MixedStreamResponses(Operation buffered, Operation streamed) {
        this.buffered = buffered;
        this.streamed = streamed;
    }

    /**
     * Splits an operation that mixes a streaming success media type with another one.
     *
     * @param openAPI the document, which referenced responses resolve against
     * @param operation the operation as declared, left unchanged
     * @return the two operations, or null when the operation does not mix
     */
    @Nullable
    public static MixedStreamResponses of(OpenAPI openAPI, Operation operation) {
        if (operation.getResponses() == null) {
            return null;
        }
        boolean events = false;
        boolean other = false;
        for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
            ApiResponse response = resolve(openAPI, entry.getValue());
            if (!isSuccess(entry.getKey()) || response == null || response.getContent() == null) {
                continue;
            }
            for (Map.Entry<String, MediaType> media : response.getContent().entrySet()) {
                if (isStreaming(media.getKey())) {
                    events = true;
                } else if (isJsonOrBinary(openAPI, media.getKey(), media.getValue())) {
                    other = true;
                }
            }
        }
        if (!events || !other) {
            return null;
        }
        return new MixedStreamResponses(keeping(openAPI, operation, false), keeping(openAPI, operation, true));
    }

    /** The operation the buffered method is built from. */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "a fresh copy made by this class, handed to the one caller")
    public Operation buffered() {
        return buffered;
    }

    /** The operation the stream method is built from. */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "a fresh copy made by this class, handed to the one caller")
    public Operation streamed() {
        return streamed;
    }

    /**
     * A copy of the operation whose success responses keep only their streaming media types, or only the others.
     * A success response that loses every media type it declared is left out; other responses are kept as they are.
     */
    private static Operation keeping(OpenAPI openAPI, Operation operation, boolean streaming) {
        ApiResponses responses = new ApiResponses();
        responses.setExtensions(operation.getResponses().getExtensions());
        for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
            ApiResponse response = resolve(openAPI, entry.getValue());
            if (!isSuccess(entry.getKey()) || response == null) {
                responses.addApiResponse(entry.getKey(), entry.getValue());
                continue;
            }
            if (response.getContent() == null || response.getContent().isEmpty()) {
                if (!streaming) {
                    responses.addApiResponse(entry.getKey(), entry.getValue());
                }
                continue;
            }
            Content content = new Content();
            for (Map.Entry<String, MediaType> media : response.getContent().entrySet()) {
                if (isStreaming(media.getKey()) == streaming) {
                    content.addMediaType(media.getKey(), media.getValue());
                }
            }
            if (content.isEmpty()) {
                continue;
            }
            responses.addApiResponse(entry.getKey(), new ApiResponse()
                    .description(response.getDescription())
                    .headers(response.getHeaders())
                    .links(response.getLinks())
                    .extensions(response.getExtensions())
                    .content(content));
        }
        Operation copy = new Operation();
        copy.setTags(operation.getTags());
        copy.setSummary(operation.getSummary());
        copy.setDescription(operation.getDescription());
        copy.setExternalDocs(operation.getExternalDocs());
        copy.setOperationId(operation.getOperationId());
        copy.setParameters(operation.getParameters());
        copy.setRequestBody(operation.getRequestBody());
        copy.setCallbacks(operation.getCallbacks());
        copy.setResponses(responses);
        copy.setDeprecated(operation.getDeprecated());
        copy.setSecurity(operation.getSecurity());
        copy.setServers(operation.getServers());
        copy.setExtensions(operation.getExtensions());
        return copy;
    }

    @Nullable
    private static ApiResponse resolve(OpenAPI openAPI, @Nullable ApiResponse response) {
        return response == null ? null : ModelUtils.getReferencedApiResponse(openAPI, response);
    }

    private static boolean isSuccess(String code) {
        return code.startsWith("2");
    }

    private static boolean isStreaming(String mediaType) {
        String bare = DecidedStream.baseMediaType(mediaType);
        return bare.equals("text/event-stream") || StreamedMediaTypeRule.isJsonLines(bare)
                || StreamedMediaTypeRule.isJsonSeq(bare);
    }

    /**
     * Whether every media type an operation succeeds with is a stream, so that it has a stream method only.
     *
     * @param openAPI the document
     * @param operation the operation
     * @return true when nothing but a stream is declared
     */
    public static boolean streamsOnly(OpenAPI openAPI, Operation operation) {
        List<String> types = new ArrayList<>();
        ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
        responses.forEach((code, declared) -> {
            ApiResponse response = isSuccess(code) ? resolve(openAPI, declared) : null;
            if (response != null && response.getContent() != null) {
                types.addAll(response.getContent().keySet());
            }
        });
        return !types.isEmpty() && types.stream().allMatch(MixedStreamResponses::isStreaming);
    }

    private static boolean isJsonOrBinary(OpenAPI openAPI, String mediaType, @Nullable MediaType media) {
        String bare = DecidedStream.baseMediaType(mediaType);
        if (bare.contains("json") || bare.equals("application/octet-stream")) {
            return true;
        }
        return media != null && media.getSchema() != null
                && "binary".equals(ModelUtils.getReferencedSchema(openAPI, media.getSchema()).getFormat());
    }
}
