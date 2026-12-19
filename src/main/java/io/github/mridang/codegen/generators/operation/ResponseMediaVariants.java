package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.MediaTypeVariants;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The extra methods of an operation whose success responses declare several media types with different schemas
 * (D294). The plain method keeps the primary media type and its return type, as D261 decided. Every other media
 * type whose schema differs from the primary one gets a method named after the operation and the type
 * ({@code getPetPhotoJpeg}), built from a copy of the operation whose success responses declare only that type, so
 * it asks for that type in {@code Accept} and decodes the body as that type's schema.
 */
public final class ResponseMediaVariants {

    private ResponseMediaVariants() {
    }

    /** One further method: its operation, built from the original, and the suffix of its media type. */
    public static final class Variant {
        private final Operation operation;
        private final String mediaType;

        Variant(Operation operation, String mediaType) {
            this.operation = operation;
            this.mediaType = mediaType;
        }

        /** The copy of the operation that declares only the media type. */
        @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "a fresh copy made by this class, handed to the one caller")
        public Operation operation() {
            return operation;
        }

        /** The media type the method asks for. */
        public String mediaType() {
            return mediaType;
        }
    }

    /**
     * Decides the variants of an operation.
     *
     * @param openAPI the document, which referenced responses and schemas resolve against
     * @param operation the operation as declared, left unchanged
     * @return the variants in declaration order, none when the success media types share one schema or only one is
     *         declared
     */
    public static List<Variant> of(OpenAPI openAPI, Operation operation) {
        if (operation.getResponses() == null) {
            return List.of();
        }
        Map<String, MediaType> declared = new LinkedHashMap<>();
        for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
            ApiResponse response = resolve(openAPI, entry.getValue());
            if (!entry.getKey().startsWith("2") || response == null || response.getContent() == null) {
                continue;
            }
            for (Map.Entry<String, MediaType> media : response.getContent().entrySet()) {
                declared.putIfAbsent(MediaTypeVariants.bareType(media.getKey()), media.getValue());
            }
        }
        if (declared.size() < 2) {
            return List.of();
        }
        List<String> types = new ArrayList<>(declared.keySet());
        int primary = MediaTypeVariants.primaryIndex(types);
        String primarySchema = schemaKey(declared.get(types.get(primary)));
        List<String> suffixes = MediaTypeVariants.suffixes(types);
        List<Variant> variants = new ArrayList<>();
        for (int i = 0; i < types.size(); i++) {
            String type = types.get(i);
            MediaType media = declared.get(type);
            if (i == primary || primarySchema.equals(schemaKey(media)) || !decodable(openAPI, type, media)) {
                continue;
            }
            variants.add(new Variant(restrict(openAPI, operation, type, MediaTypeVariants.rawSuffix(suffixes.get(i))),
                    type));
        }
        return variants;
    }

    /** The schema of a media type as text, so two media types with one schema compare equal. */
    private static String schemaKey(@Nullable MediaType media) {
        if (media == null || media.getSchema() == null) {
            return "";
        }
        return Json.pretty(media.getSchema());
    }

    /**
     * Whether a media type can be read by a method of its own: JSON, or a body that is a string or binary, which
     * the SDKs return as text or bytes. A structured body in another syntax (XML) is not decoded by any SDK.
     */
    private static boolean decodable(OpenAPI openAPI, String type, @Nullable MediaType media) {
        if (MediaTypeVariants.isJson(type)) {
            return true;
        }
        if (type.equals("text/event-stream") || type.startsWith("multipart/") || type.endsWith("xml")
                || type.endsWith("x-www-form-urlencoded")) {
            return false;
        }
        if (media == null || media.getSchema() == null) {
            return true;
        }
        @SuppressWarnings("rawtypes")
        Schema schema = ModelUtils.getReferencedSchema(openAPI, media.getSchema());
        return schema != null && "string".equals(schema.getType());
    }

    private static Operation restrict(OpenAPI openAPI, Operation operation, String bareType, String rawSuffix) {
        ApiResponses responses = new ApiResponses();
        responses.setExtensions(operation.getResponses().getExtensions());
        for (Map.Entry<String, ApiResponse> entry : operation.getResponses().entrySet()) {
            ApiResponse response = resolve(openAPI, entry.getValue());
            if (!entry.getKey().startsWith("2") || response == null) {
                responses.addApiResponse(entry.getKey(), entry.getValue());
                continue;
            }
            if (response.getContent() == null) {
                continue;
            }
            Content content = new Content();
            for (Map.Entry<String, MediaType> media : response.getContent().entrySet()) {
                if (MediaTypeVariants.bareType(media.getKey()).equals(bareType)) {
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
        copy.setOperationId(operation.getOperationId() + rawSuffix);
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
}
