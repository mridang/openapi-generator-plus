package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;

import javax.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Gives an operation that declares two or more 2xx responses with different
 * schemas a single result type: a synthesised {@code oneOf} component named
 * {@code <OperationId>Response} whose variants are exactly those schemas.
 *
 * <p>Upstream picks the lowest 2xx response and decodes every success body with
 * it. This rule instead rewrites every 2xx response of such an operation to
 * point at the union (so {@code returnType} is the union in every language's
 * existing {@code oneOf} machinery) and records the original status-to-schema
 * mapping on the operation as {@link #X_SUCCESS_RESPONSES}, so templates can
 * decode the body by the actual status code.
 *
 * <p>A binary success body beside a JSON one is a variant too (D413, D1067): it becomes a {@code format: byte}
 * string, the type every language already reads from the base64 text in which the transport carries bytes.
 *
 * <p>Operations with a single 2xx schema, several 2xx codes sharing one schema,
 * or no-content 2xx responses next to one schema are left untouched.
 */
public class MultipleSuccessResponsesRule implements CustomNormalizationRule {

    /**
     * Operation extension holding the ordered list of
     * {@code {status, ref}} maps (one per 2xx status code) that were folded
     * into the union.
     */
    public static final String X_SUCCESS_RESPONSES = "x-success-responses";

    /** Operation extension holding the name of the synthesised union component. */
    public static final String X_SUCCESS_UNION = "x-success-union";

    /** Set on an operation whose success union has a member that holds the bytes of a binary body. */
    public static final String X_SUCCESS_BYTES = "x-success-bytes";

    private static final Pattern SUCCESS_CODE = Pattern.compile("2\\d\\d|2XX", Pattern.CASE_INSENSITIVE);
    private static final Pattern NON_IDENTIFIER = Pattern.compile("[^A-Za-z0-9]");
    private static final String REF_PREFIX = "#/components/schemas/";

    @Override
    public void apply(OpenAPI openAPI, Map<String, String> ruleConfig, Logger logger) {
        if (openAPI.getPaths() == null) {
            return;
        }
        final Set<String> taken = new HashSet<>();
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            for (final String existing : openAPI.getComponents().getSchemas().keySet()) {
                taken.add(identifierKey(existing));
            }
        }
        for (final PathItem pathItem : openAPI.getPaths().values()) {
            for (final Operation operation : pathItem.readOperations()) {
                apply(openAPI, operation, taken, logger);
            }
        }
    }

    private void apply(OpenAPI openAPI, Operation operation, Set<String> taken, Logger logger) {
        if (operation.getOperationId() == null || operation.getResponses() == null) {
            return;
        }
        // Numeric codes in ascending order; a 2XX range sorts after every explicit code.
        final TreeMap<Integer, String> codes = new TreeMap<>();
        for (final String code : operation.getResponses().keySet()) {
            if (SUCCESS_CODE.matcher(code).matches()) {
                codes.put(Character.isDigit(code.charAt(1)) && Character.isDigit(code.charAt(2))
                        ? Integer.parseInt(code) : Integer.MAX_VALUE, code);
            }
        }
        final Set<String> binaryCodes = new HashSet<>();
        boolean json = false;
        for (final String code : codes.values()) {
            final ApiResponse response = resolve(openAPI, operation.getResponses().get(code));
            if (isBinary(openAPI, response)) {
                binaryCodes.add(code);
            } else {
                json |= hasJson(response);
            }
        }
        if (!json) {
            binaryCodes.clear();
        }
        final Map<String, Schema<?>> byCode = new LinkedHashMap<>();
        for (final String code : codes.values()) {
            final Schema<?> schema = binaryCodes.contains(code)
                    ? new Schema<>().type("string").format("byte")
                    : schemaOf(resolve(openAPI, operation.getResponses().get(code)));
            if (schema != null) {
                byCode.put(code, schema);
            }
        }
        final List<Schema<?>> distinct = new ArrayList<>();
        for (final Schema<?> schema : byCode.values()) {
            if (!distinct.contains(schema)) {
                distinct.add(schema);
            }
        }
        if (distinct.size() < 2) {
            return;
        }

        if (openAPI.getComponents() == null) {
            openAPI.setComponents(new Components());
        }
        final Components components = openAPI.getComponents();
        // A slash or a tilde in the key would make every reference to the component a broken JSON pointer.
        final String id = operation.getOperationId().replace('/', '_').replace('~', '_');
        final String base = Character.toUpperCase(id.charAt(0)) + id.substring(1);

        final List<String> refs = new ArrayList<>(java.util.Collections.nCopies(distinct.size(), (String) null));
        final List<Map<String, String>> mapping = new ArrayList<>();
        final List<Schema<?>> variantRefs = new ArrayList<>();
        for (final Map.Entry<String, Schema<?>> entry : byCode.entrySet()) {
            final Schema<?> schema = entry.getValue();
            final int index = distinct.indexOf(schema);
            String ref = refs.get(index);
            if (ref == null) {
                if (schema.get$ref() != null) {
                    ref = schema.get$ref();
                } else {
                    final String name = freeName(taken, base + "Response" + (index + 1));
                    components.addSchemas(name, schema);
                    ref = REF_PREFIX + name;
                }
                refs.set(index, ref);
            }
            final Schema<?> variant = new Schema<>().$ref(ref);
            if (!variantRefs.contains(variant)) {
                variantRefs.add(variant);
            }
            final Map<String, String> row = new LinkedHashMap<>();
            row.put("status", entry.getKey().toUpperCase(Locale.ROOT));
            row.put("ref", ref);
            mapping.add(row);
        }
        final String unionName = freeName(taken, base + "Response");
        final Schema<Object> union = new Schema<>();
        union.setOneOf(new ArrayList<>(variantRefs));
        union.setDescription("One of the success responses of " + operation.getOperationId() + ".");
        components.addSchemas(unionName, union);

        for (final String code : byCode.keySet()) {
            final ApiResponse response = resolve(openAPI, operation.getResponses().get(code));
            if (response == null || response.getContent() == null) {
                continue;
            }
            operation.getResponses().addApiResponse(
                    code, withSchema(response, REF_PREFIX + unionName, binaryCodes.contains(code)));
        }
        operation.addExtension(X_SUCCESS_RESPONSES, mapping);
        operation.addExtension(X_SUCCESS_UNION, unionName);
        if (!binaryCodes.isEmpty()) {
            operation.addExtension(X_SUCCESS_BYTES, true);
        }
        logger.info("Operation '{}' has {} distinct 2xx schemas; synthesised union '{}'.",
                operation.getOperationId(), variantRefs.size(), unionName);
    }

    /**
     * A copy of a response whose media types with a schema point at {@code ref}. A response declared through
     * {@code #/components/responses} is one object shared by every operation that references it, so it is
     * never rewritten in place: the next operation would read this operation's union as its own schema.
     */
    private static ApiResponse withSchema(ApiResponse response, String ref, boolean everyMediaType) {
        final Content content = new Content();
        for (final Map.Entry<String, MediaType> entry : response.getContent().entrySet()) {
            final MediaType original = entry.getValue();
            if (original.getSchema() == null && !everyMediaType) {
                content.addMediaType(entry.getKey(), original);
                continue;
            }
            final MediaType mediaType = new MediaType()
                    .schema(new Schema<>().$ref(ref))
                    .examples(original.getExamples())
                    .encoding(original.getEncoding());
            if (original.getExampleSetFlag()) {
                mediaType.example(original.getExample());
            }
            mediaType.setExtensions(original.getExtensions());
            content.addMediaType(entry.getKey(), mediaType);
        }
        final ApiResponse copy = new ApiResponse()
                .description(response.getDescription())
                .headers(response.getHeaders())
                .content(content)
                .links(response.getLinks())
                .$ref(response.get$ref());
        copy.setExtensions(response.getExtensions());
        return copy;
    }

    private static final String OCTET_STREAM = "application/octet-stream";

    /** Whether the one body of a response is binary: an octet stream, or a string of format binary. */
    private static boolean isBinary(OpenAPI openAPI, @Nullable ApiResponse response) {
        if (response == null || response.getContent() == null || response.getContent().isEmpty()) {
            return false;
        }
        for (final Map.Entry<String, MediaType> entry : response.getContent().entrySet()) {
            final Schema<?> schema = entry.getValue() == null
                    ? null : ModelUtils.getReferencedSchema(openAPI, entry.getValue().getSchema());
            final boolean octets = entry.getKey().regionMatches(true, 0, OCTET_STREAM, 0, OCTET_STREAM.length());
            if (!octets && (schema == null || !"binary".equals(schema.getFormat()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasJson(@Nullable ApiResponse response) {
        return response != null && response.getContent() != null
                && response.getContent().keySet().stream()
                        .anyMatch(mediaType -> mediaType.toLowerCase(Locale.ROOT).contains("json"));
    }

    /**
     * The response a reference to {@code #/components/responses} names (#817). The reader of a 3.1
     * document leaves such a reference in place, and the response it names holds the content.
     */
    @Nullable
    private static ApiResponse resolve(OpenAPI openAPI, @Nullable ApiResponse response) {
        return response == null ? null : ModelUtils.getReferencedApiResponse(openAPI, response);
    }

    @Nullable
    private static Schema<?> schemaOf(@Nullable ApiResponse response) {
        if (response == null || response.getContent() == null || response.getContent().isEmpty()) {
            return null;
        }
        final MediaType json = response.getContent().get("application/json");
        final MediaType chosen = json != null ? json : response.getContent().values().iterator().next();
        return chosen.getSchema();
    }

    /**
     * Returns a component name that no existing component already claims. Two names claim the
     * same identifier when they differ only in case or separators, since every language maps
     * {@code Guild_searchResponse} and {@code GuildSearchResponse} to one type.
     */
    private static String freeName(Set<String> taken, String wanted) {
        String name = wanted;
        int n = 2;
        while (taken.contains(identifierKey(name))) {
            name = wanted + n++;
        }
        taken.add(identifierKey(name));
        return name;
    }

    private static String identifierKey(String name) {
        return NON_IDENTIFIER.matcher(name).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
