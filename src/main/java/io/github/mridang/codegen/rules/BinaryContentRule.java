package io.github.mridang.codegen.rules;

import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Encoding;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Gives raw binary content written the OpenAPI 3.1 way its 3.0 form, {@code type: string, format:
 * binary}, which is the one the generators know (#595). OpenAPI 3.1 and 3.2 give
 * {@code format: binary} no meaning and describe a file by leaving something out:
 *
 * <ul>
 *   <li>a request body or a success response whose media type has no {@code schema}. A binary media
 *       type is a file; a JSON one is any JSON value, the empty schema. A text, XML, form or
 *       sequential media type stays as it is;
 *   <li>a schema with no {@code type} and a {@code contentMediaType} that is not JSON or text, and
 *       no {@code contentEncoding}, which would make it text;
 *   <li>a part of a {@code multipart} body whose schema is empty, since the content type of such a
 *       part defaults to {@code application/octet-stream}, or a list of such parts.
 * </ul>
 *
 * <p>A JSON body with no schema on a GET, HEAD or DELETE stays without one: such documents declare
 * the media type only to carry examples (#391).
 */
public class BinaryContentRule extends SchemaWalkingRule {

    private static final String PREFIX = "#/components/schemas/";

    /** The methods whose request body has no meaning in HTTP. */
    private static final Set<PathItem.HttpMethod> BODILESS =
            Set.of(PathItem.HttpMethod.GET, PathItem.HttpMethod.HEAD, PathItem.HttpMethod.DELETE);

    /** Media types outside {@code text/} and the JSON and XML suffixes that carry text or a sequence. */
    private static final Set<String> TEXTUAL = Set.of("application/x-www-form-urlencoded", "application/jsonl",
            "application/jsonlines", "application/x-ndjson", "application/xml", "application/javascript",
            "application/yaml", "application/x-yaml", "application/graphql");

    /** How often the document refers to each component schema, counted on first use. */
    @Nullable private Map<String, Integer> references;

    @Override
    protected void visitRequestBody(RequestBody body, @Nullable PathItem.HttpMethod method) {
        if (!applies() || body.getContent() == null) {
            return;
        }
        completeContent(body.getContent(), method == null || !BODILESS.contains(method));
        for (Map.Entry<String, MediaType> entry : body.getContent().entrySet()) {
            if (entry.getValue() != null && base(entry.getKey()).startsWith("multipart/")) {
                completeParts(entry.getValue());
            }
        }
    }

    @Override
    protected void visitResponse(ApiResponse response, @Nullable String code) {
        if (applies() && response.getContent() != null && (code == null || code.startsWith("2"))) {
            completeContent(response.getContent(), true);
        }
    }

    @Override
    protected void visit(Schema<?> schema, Logger logger) {
        final String mediaType = schema.getContentMediaType();
        if (applies() && mediaType != null && schema.getContentEncoding() == null && isUntyped(schema)
                && isBinary(mediaType)) {
            makeBinary(schema);
        }
    }

    private boolean applies() {
        return document != null && isJsonSchemaDocument(document);
    }

    /** Gives each media type that has no schema the one it stands for. */
    private static void completeContent(Content content, boolean anyJson) {
        for (Map.Entry<String, MediaType> entry : content.entrySet()) {
            final MediaType mediaType = entry.getValue();
            if (mediaType != null && mediaType.getSchema() == null) {
                if (isBinary(entry.getKey())) {
                    final Schema<?> schema = new JsonSchema();
                    makeBinary(schema);
                    mediaType.setSchema(schema);
                } else if (anyJson && isJson(entry.getKey())) {
                    mediaType.setSchema(new JsonSchema());
                }
            }
        }
    }

    /** Gives the empty parts of a multipart body the binary form. */
    @SuppressWarnings("rawtypes")
    private void completeParts(MediaType multipart) {
        final Schema<?> body = partsOf(multipart.getSchema());
        if (body == null || body.getProperties() == null) {
            return;
        }
        for (Map.Entry<String, Schema> part : body.getProperties().entrySet()) {
            final Encoding encoding = multipart.getEncoding() == null ? null
                    : multipart.getEncoding().get(part.getKey());
            final String contentType = encoding == null ? null : encoding.getContentType();
            if (contentType != null && !isBinary(contentType.split(",", 2)[0])) {
                continue;
            }
            final Schema<?> schema = part.getValue();
            if (isEmpty(schema)) {
                makeBinary(schema);
            } else if (schema != null && isEmpty(schema.getItems())) {
                makeBinary(schema.getItems());
            }
        }
    }

    /**
     * The schema that declares the parts. A component that something else refers to as well keeps
     * its empty properties, since they are any JSON value there.
     */
    @Nullable
    private Schema<?> partsOf(@Nullable Schema<?> schema) {
        if (schema == null || schema.get$ref() == null) {
            return schema;
        }
        final String ref = schema.get$ref();
        final OpenAPI api = document;
        if (api == null || api.getComponents() == null || api.getComponents().getSchemas() == null
                || !ref.startsWith(PREFIX) || references(api).getOrDefault(ref, 0) > 1) {
            return null;
        }
        return api.getComponents().getSchemas()
                .get(ref.substring(PREFIX.length()).replace("~1", "/").replace("~0", "~"));
    }

    private Map<String, Integer> references(OpenAPI api) {
        Map<String, Integer> counted = references;
        if (counted == null) {
            counted = new HashMap<>();
            for (String ref : Json31.mapper().valueToTree(api).findValuesAsText("$ref")) {
                counted.merge(ref, 1, Integer::sum);
            }
            references = counted;
        }
        return counted;
    }

    private static void makeBinary(Schema<?> schema) {
        schema.setSpecVersion(SpecVersion.V31);
        schema.setTypes(new java.util.LinkedHashSet<>(List.of("string")));
        schema.setFormat("binary");
    }

    /** Whether a schema says nothing about the value but, perhaps, its media type. */
    private static boolean isUntyped(Schema<?> s) {
        return s.get$ref() == null && s.getType() == null && (s.getTypes() == null || s.getTypes().isEmpty())
                && s.getFormat() == null && s.getBooleanSchemaValue() == null && s.getProperties() == null
                && s.getItems() == null && s.getEnum() == null && s.getConst() == null && s.getAllOf() == null
                && s.getAnyOf() == null && s.getOneOf() == null && s.getAdditionalProperties() == null
                && s.getPrefixItems() == null;
    }

    private static boolean isEmpty(@Nullable Schema<?> schema) {
        return schema != null && isUntyped(schema) && schema.getContentMediaType() == null
                && schema.getContentEncoding() == null;
    }

    private static String base(String mediaType) {
        return mediaType.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
    }

    private static boolean isJson(String mediaType) {
        final String base = base(mediaType);
        return "application/json".equals(base) || base.endsWith("+json");
    }

    private static boolean isBinary(String mediaType) {
        final String base = base(mediaType);
        return !isJson(base) && !base.startsWith("text/") && !base.startsWith("multipart/")
                && !base.endsWith("+xml") && !base.endsWith("+yaml") && !base.endsWith("+json-seq")
                && !"application/json-seq".equals(base) && !StreamedMediaTypeRule.isJsonLines(base)
                && !TEXTUAL.contains(base);
    }
}
