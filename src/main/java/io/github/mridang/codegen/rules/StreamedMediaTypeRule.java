package io.github.mridang.codegen.rules;

import com.fasterxml.jackson.core.type.TypeReference;
import io.github.mridang.codegen.SpecWarnings;
import io.swagger.v3.core.util.Json31;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.BinarySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.JsonSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;

/**
 * Reads the schema of a streamed response (D120, streaming.md section 4.1.1) and makes the
 * schema of a server-sent events response the schema of its {@code data} payload.
 *
 * <p>A streamed media type is JSON Lines, JSON text sequences, {@code multipart/mixed} (one item per part, marked with {@link #SEQUENTIAL_EXTENSION} when it declares an item schema) or {@code text/event-stream}. Its
 * item schema is {@code itemSchema} in OpenAPI 3.2, which the 3.2 loader already moves onto
 * {@code schema}; in 3.0 and 3.1 documents the same schema is carried as the
 * {@code x-oai-itemSchema} extension. Where a streamed media type declares both, the item schema
 * wins and the {@code schema} is ignored with a warning.
 *
 * <p>For {@code text/event-stream} the schema is the event envelope only when it has a {@code data}
 * property (the {@code data}, {@code event}, {@code id} and {@code retry} fields). Then the events
 * carry the decoded value of the {@code contentSchema} of {@code data} when that is JSON, and a
 * string otherwise, and the rule rewrites the media type's schema to that payload schema. A schema
 * with no {@code data} property is the event data itself, so the stream is typed by that schema
 * and the rule leaves it alone. The {@code data} property is found through {@code $ref} and
 * {@code allOf}, and a {@code oneOf} or {@code anyOf} of envelopes is an envelope.
 *
 * <p>Without an item schema, an array is the complete content of a JSON Lines or JSON text sequence
 * body, and its {@code items} is the schema of each item.
 *
 * <p>A response that declares server-sent events and a JSON Lines or JSON text sequence type keeps
 * the framing it declares first, because one stream method reads one of them.
 *
 * <p>A request body is not streamed: a JSON Lines or JSON text sequence request body is bytes the
 * caller supplies, whatever schema or item schema it declares, and the rule says so in a warning.
 */
public final class StreamedMediaTypeRule implements CustomNormalizationRule {

    /** The extension that carries {@code itemSchema} in a 3.0 or 3.1 document (the x- name). */
    public static final String ITEM_SCHEMA_EXTENSION = "x-oai-itemSchema";

    /**
     * The generator-owned marker on a media type whose item schema was declared: it tells a sequential
     * {@code multipart/mixed} body from an ordinary multipart object once the item schema is the schema.
     */
    public static final String SEQUENTIAL_EXTENSION = "x-oas32-sequential";

    private static final Set<String> JSON_LINES =
            Set.of("application/x-ndjson", "application/jsonl", "application/jsonlines");

    /** The structured suffixes of a vendor type whose body is JSON Lines. */
    private static final List<String> JSON_LINES_SUFFIXES = List.of("+x-ndjson", "+jsonl", "+jsonlines");

    private static final String SSE = "text/event-stream";

    private static final String MULTIPART_MIXED = "multipart/mixed";

    private static final TypeReference<Schema<?>> SCHEMA_TYPE = new TypeReference<Schema<?>>() { };

    /** Warnings of the last {@link #check} run, for the strict mode. */
    private final List<String> found = new ArrayList<>();

    /**
     * Applies the rule; the strict flag is read from the system property.
     *
     * @param openAPI the document, rewritten in place
     * @param logger the logger of the generator
     */
    public static void check(OpenAPI openAPI, Logger logger) {
        check(openAPI, Boolean.getBoolean(SpecWarnings.STRICT_PROPERTY), logger);
    }

    /**
     * Applies the rule, and fails the run when {@code strict} is set and a streamed media type
     * declares both {@code schema} and an item schema.
     *
     * @param openAPI the document, rewritten in place
     * @param strict whether a warning fails the run
     * @param logger the logger of the generator
     */
    public static void check(OpenAPI openAPI, boolean strict, Logger logger) {
        final StreamedMediaTypeRule rule = new StreamedMediaTypeRule();
        rule.apply(openAPI, Collections.emptyMap(), logger);
        if (strict && !rule.found.isEmpty()) {
            throw new IllegalStateException("The specification uses " + rule.found.size()
                    + " streamed media type(s) that declare both schema and itemSchema, and "
                    + SpecWarnings.STRICT_PROPERTY + " is set: " + String.join(", ", rule.found));
        }
    }

    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        // A path that refers to a reusable path item is replaced by a copy of it only after this rule
        // ran, so the reusable path items are read here too (#714).
        final List<PathItem> items = new ArrayList<>();
        if (openAPI.getPaths() != null) {
            items.addAll(openAPI.getPaths().values());
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getPathItems() != null) {
            items.addAll(openAPI.getComponents().getPathItems().values());
        }
        for (PathItem item : items) {
            if (item == null) {
                continue;
            }
            for (Operation operation : item.readOperations()) {
                rewriteRequest(openAPI, operation.getRequestBody(), logger);
                if (operation.getResponses() == null) {
                    continue;
                }
                for (Map.Entry<String, ApiResponse> response : operation.getResponses().entrySet()) {
                    if (response.getValue() != null) {
                        rewriteContent(openAPI, response.getValue().getContent(), logger);
                    }
                }
            }
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getResponses() != null) {
            for (ApiResponse response : openAPI.getComponents().getResponses().values()) {
                if (response != null) {
                    rewriteContent(openAPI, response.getContent(), logger);
                }
            }
        }
        if (openAPI.getComponents() != null && openAPI.getComponents().getRequestBodies() != null) {
            for (RequestBody body : openAPI.getComponents().getRequestBodies().values()) {
                rewriteRequest(openAPI, body, logger);
            }
        }
    }

    /**
     * Makes the JSON Lines and JSON text sequence media types of a request body binary (#677). No
     * SDK writes a sequence of items, so the caller serialises them and passes the bytes; typed as
     * its schema, the body would be written as one JSON document under a content type that
     * promises one value per line or record.
     */
    private static void rewriteRequest(OpenAPI openAPI, @Nullable RequestBody body, Logger logger) {
        if (body == null || body.getContent() == null) {
            return;
        }
        for (Map.Entry<String, MediaType> entry : body.getContent().entrySet()) {
            final MediaType media = entry.getValue();
            final String base = baseType(entry.getKey());
            if (media == null || (!isJsonLines(base) && !isJsonSeq(base))) {
                continue;
            }
            if (media.getExtensions() != null) {
                media.getExtensions().remove(ITEM_SCHEMA_EXTENSION);
                media.getExtensions().remove(SEQUENTIAL_EXTENSION);
            }
            final Schema<?> declared = media.getSchema();
            if (declared != null && "binary".equals(declared.getFormat())) {
                continue;
            }
            media.setSchema(binary(openAPI));
            logger.warn("Spec warning: the request body {} is a sequence of items, which no SDK writes;"
                    + " the body is bytes that the caller supplies.", entry.getKey());
        }
    }

    /** The schema of a binary body, in the form the version of the document reads. */
    private static Schema<?> binary(OpenAPI openAPI) {
        final String version = openAPI.getOpenapi();
        if (version == null || version.startsWith("3.0")) {
            return new BinarySchema();
        }
        final Schema<?> schema = new JsonSchema();
        schema.setSpecVersion(SpecVersion.V31);
        schema.setTypes(new java.util.LinkedHashSet<>(List.of("string")));
        schema.setFormat("binary");
        return schema;
    }

    private void rewriteContent(OpenAPI openAPI, @Nullable Content content, Logger logger) {
        if (content == null) {
            return;
        }
        keepOneFraming(content, logger);
        for (Map.Entry<String, MediaType> entry : content.entrySet()) {
            if (entry.getValue() != null) {
                rewriteMediaType(openAPI, entry.getKey(), entry.getValue(), logger);
            }
        }
    }

    /**
     * Leaves a response one way to frame its stream (#766). A stream method reads server-sent events
     * or a sequence of JSON values, not both, and asks for every media type its response declares, so
     * a response that declares both keeps the one it declares first.
     */
    private static void keepOneFraming(Content content, Logger logger) {
        String first = null;
        final List<String> dropped = new ArrayList<>();
        for (String mediaType : content.keySet()) {
            final String base = baseType(mediaType);
            final boolean sse = SSE.equals(base);
            if (!sse && !isJsonLines(base) && !isJsonSeq(base)) {
                continue;
            }
            final String framing = sse ? "events" : "values";
            if (first == null) {
                first = framing;
            } else if (!first.equals(framing)) {
                dropped.add(mediaType);
            }
        }
        for (String mediaType : dropped) {
            content.remove(mediaType);
            logger.warn("Spec warning: a response offers server-sent events and a sequence of JSON values;"
                    + " the stream is read in the framing declared first, and {} is not requested.", mediaType);
        }
    }

    private void rewriteMediaType(OpenAPI openAPI, String mediaType, MediaType media, Logger logger) {
        final String base = baseType(mediaType);
        final boolean sse = SSE.equals(base);
        final boolean parts = MULTIPART_MIXED.equals(base);
        if (!sse && !parts && !isJsonLines(base) && !isJsonSeq(base)) {
            return;
        }
        final Object raw = media.getExtensions() == null
                ? null : media.getExtensions().remove(ITEM_SCHEMA_EXTENSION);
        if (raw != null) {
            final Schema<?> item = Json31.mapper().convertValue(raw, SCHEMA_TYPE);
            if (media.getSchema() != null) {
                found.add(mediaType);
                logger.warn("Spec warning: {} declares both schema and itemSchema; the schema is"
                        + " ignored for streaming and the itemSchema is used.", mediaType);
            }
            media.setSchema(item);
            if (parts) {
                media.addExtension(SEQUENTIAL_EXTENSION, true);
            }
        } else if (!sse && !parts && (media.getExtensions() == null
                || !media.getExtensions().containsKey(SEQUENTIAL_EXTENSION))) {
            // The schema describes the complete content, read as an array, so its items are the lines.
            final Schema<?> whole = resolve(openAPI, media.getSchema());
            if (whole != null && whole.getItems() != null) {
                media.setSchema(whole.getItems());
            }
        }
        if (sse && media.getSchema() != null) {
            final Schema<?> payload = eventDataSchema(openAPI, media.getSchema(), new HashSet<>());
            if (payload != null) {
                media.setSchema(payload);
            }
        }
    }

    /**
     * The schema of the data of one event when the schema is an envelope with a {@code data}
     * property: the {@code contentSchema} of {@code data} when that is a JSON media type,
     * otherwise a string. The property may be declared by a member of {@code allOf}, where a member
     * with a JSON payload wins over one that only says {@code data} is text. A union is an envelope
     * when every variant is one; its payload is the one all variants share, or a string. Returns
     * null when the schema has no {@code data} property, so the schema is the event data itself.
     */
    @Nullable
    private static Schema<?> eventDataSchema(OpenAPI openAPI, Schema<?> envelope, Set<Schema<?>> open) {
        final Schema<?> resolved = resolve(openAPI, envelope);
        if (resolved == null || open.contains(resolved)) {
            return null;
        }
        final Set<Schema<?>> inside = new HashSet<>(open);
        inside.add(resolved);
        Schema<?> payload = null;
        if (resolved.getAllOf() != null) {
            for (Schema<?> member : resolved.getAllOf()) {
                payload = narrower(payload, eventDataSchema(openAPI, member, inside));
            }
        }
        if (resolved.getProperties() != null && resolved.getProperties().containsKey("data")) {
            payload = narrower(payload, payloadOf(openAPI, resolved.getProperties().get("data")));
        }
        if (payload != null) {
            return payload;
        }
        final List<Schema<?>> variants = new ArrayList<>();
        if (resolved.getOneOf() != null) {
            resolved.getOneOf().forEach(variants::add);
        }
        if (resolved.getAnyOf() != null) {
            resolved.getAnyOf().forEach(variants::add);
        }
        final Set<Schema<?>> payloads = new HashSet<>();
        for (Schema<?> variant : variants) {
            payloads.add(eventDataSchema(openAPI, variant, inside));
        }
        if (payloads.isEmpty() || payloads.contains(null)) {
            return null;
        }
        return payloads.size() == 1 ? payloads.iterator().next() : new StringSchema();
    }

    /** The payload of an envelope that two members of an {@code allOf} describe: a text one never replaces another. */
    @Nullable
    private static Schema<?> narrower(@Nullable Schema<?> known, @Nullable Schema<?> next) {
        return next == null || (known != null && next.equals(new StringSchema())) ? known : next;
    }

    /** The schema of what a {@code data} property holds: its JSON {@code contentSchema}, or a string. */
    private static Schema<?> payloadOf(OpenAPI openAPI, @Nullable Schema<?> property) {
        final Schema<?> data = resolve(openAPI, property);
        if (data != null && data.getContentSchema() != null && isJson(data.getContentMediaType())) {
            return data.getContentSchema();
        }
        return new StringSchema();
    }

    @Nullable
    private static Schema<?> resolve(OpenAPI openAPI, @Nullable Schema<?> schema) {
        if (schema == null || schema.get$ref() == null || openAPI.getComponents() == null
                || openAPI.getComponents().getSchemas() == null) {
            return schema;
        }
        final String ref = schema.get$ref();
        final String prefix = "#/components/schemas/";
        if (!ref.startsWith(prefix)) {
            return schema;
        }
        final Schema<?> target = openAPI.getComponents().getSchemas().get(ref.substring(prefix.length()));
        return target == null ? schema : target;
    }

    private static boolean isJson(@Nullable String contentMediaType) {
        if (contentMediaType == null) {
            return false;
        }
        final String base = baseType(contentMediaType);
        return "application/json".equals(base) || base.endsWith("+json");
    }

    /**
     * Whether a media type is JSON Lines: one of its three names or a vendor type with such a suffix.
     *
     * @param base the media type in lower case, without parameters
     * @return whether each line of the body is one JSON value
     */
    public static boolean isJsonLines(String base) {
        return JSON_LINES.contains(base) || JSON_LINES_SUFFIXES.stream().anyMatch(base::endsWith);
    }

    /**
     * Whether a media type is a JSON text sequence (RFC 7464), read in records instead of lines.
     *
     * @param base the media type in lower case, without parameters
     * @return whether each record of the body is one JSON value
     */
    public static boolean isJsonSeq(String base) {
        return "application/json-seq".equals(base) || base.endsWith("+json-seq");
    }

    private static String baseType(String mediaType) {
        return mediaType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
    }
}
