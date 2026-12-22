package io.github.mridang.codegen.generators.operation;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.github.mridang.codegen.OpenApi32ParserExtension;
import java.util.regex.Pattern;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.utils.ModelUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * The part encoding of an unnamed, ordered multipart part (OpenAPI 3.2, #69, D287). A carried Encoding Object gives
 * the part's Content-Type when it declares one concrete type, and its fixed headers by the rules a named part uses
 * (D166): Content-Type and Content-Disposition are ignored, a header with no fixed value or an unsendable name or
 * value is dropped, and a reference to a component header is not followed here, so it is dropped too.
 */
public final class PositionalParts {
    private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");

    /** Part headers an encoding may not set: the generator writes these itself. */
    private static final Set<String> RESERVED_PART_HEADERS = Set.of("content-type", "content-disposition");

    private PositionalParts() {
    }

    /** The vendor extension that marks a request body as an ordered multipart body (true when set). */
    public static final String POSITIONAL = "positional";

    /** The vendor extension holding the encodings of the leading positions, one map per position. */
    public static final String POSITIONAL_PREFIX = "positionalPrefix";

    /** The vendor extension holding the encoding of every later position, when the document declares one. */
    public static final String POSITIONAL_ITEM = "positionalItem";

    /**
     * Whether a request body is an ordered multipart body, which is one list argument and not form fields: its first
     * media type is multipart and its schema is an array with unnamed parts (D287).
     *
     * @param requestBody the request body as declared, possibly a reference
     * @param openAPI the document, which references resolve against
     * @return whether the body is a list of unnamed parts
     */
    public static boolean isOrderedBody(@Nullable final RequestBody requestBody, final OpenAPI openAPI) {
        return requestBody != null && orderedMedia(ModelUtils.getReferencedRequestBody(openAPI, requestBody), openAPI)
                != null;
    }

    /** The media type of an ordered multipart body, or null when the body is another one. */
    @Nullable
    private static MediaType orderedMedia(@Nullable final RequestBody body, final OpenAPI openAPI) {
        if (body == null || body.getContent() == null || body.getContent().isEmpty()) {
            return null;
        }
        final Map.Entry<String, MediaType> first = body.getContent().entrySet().iterator().next();
        final MediaType media = first.getValue();
        return first.getKey().toLowerCase(Locale.ROOT).startsWith("multipart/") && media != null
                && isArray(openAPI, media) && declaresPositions(media) ? media : null;
    }

    /**
     * Marks a request body that is an ordered multipart body ({@link #isOrderedBody}): its multipart media type
     * declares {@code prefixEncoding} or {@code itemEncoding}, or the 3.2 loader found its parts to be ordered, and
     * its schema is an array (D287). The body parameter gets the
     * {@link #POSITIONAL} flag, its encoding per leading position ({@link #POSITIONAL_PREFIX}, each a map with
     * {@code contentType} when one is declared and {@code headers} as name and value maps) and the encoding of the
     * later positions ({@link #POSITIONAL_ITEM}). A body that is not ordered is left alone.
     *
     * @param body the request body parameter, possibly null
     * @param requestBody the request body as declared, possibly a reference
     * @param openAPI the document, which references resolve against
     */
    public static void stampBody(@Nullable final CodegenParameter body, @Nullable final RequestBody requestBody,
            final OpenAPI openAPI) {
        if (body == null || requestBody == null) {
            return;
        }
        final MediaType media = orderedMedia(ModelUtils.getReferencedRequestBody(openAPI, requestBody), openAPI);
        if (media == null) {
            return;
        }
        if (body.vendorExtensions == null) {
            body.vendorExtensions = new HashMap<>();
        }
        final List<Map<String, Object>> prefix = new ArrayList<>();
        final Object carried = media.getExtensions().get(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER);
        if (carried instanceof List) {
            for (final Object entry : (List<?>) carried) {
                if (entry instanceof Map) {
                    prefix.add(describeEntry(asMap(entry)));
                }
            }
        }
        body.vendorExtensions.put(POSITIONAL, true);
        body.vendorExtensions.put(POSITIONAL_PREFIX, prefix);
        final Object item = media.getExtensions().get(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER);
        if (item instanceof Map) {
            body.vendorExtensions.put(POSITIONAL_ITEM, describeEntry(asMap(item)));
        }
    }

    /** The key of a described part's nested encoding (#69), see {@link #nestedOf}. */
    public static final String NESTED = "nested";

    /** The key of a nested encoding keyed by property name. */
    public static final String NESTED_NAMED = "named";

    /** The key of a nested encoding for the leading positions of a nested positional body. */
    public static final String NESTED_PREFIX = "prefix";

    /** The key of a nested encoding for the later positions of a nested positional body. */
    public static final String NESTED_ITEM = "item";

    /** Whether a body parameter is an ordered multipart body (see {@link #stampBody}). */
    public static boolean isOrdered(@Nullable final CodegenParameter body) {
        return body != null && body.vendorExtensions != null
                && Boolean.TRUE.equals(body.vendorExtensions.get(POSITIONAL));
    }

    /**
     * The one row of an ordered multipart body that a prelude prints: the argument name, the text of the leading
     * positions' encodings joined with commas, and the text of the later positions' encoding.
     *
     * @param body the ordered body parameter
     * @param expression writes one described part encoding in the target language
     * @param itemPrefix the text before the later positions' expression (such as {@code &} in Go)
     * @param none the text when no later positions' encoding is declared
     * @return the row with {@code argName}, {@code prefixText} and {@code itemText}
     */
    public static Map<String, Object> orderedRow(final CodegenParameter body,
            final java.util.function.Function<Map<String, Object>, String> expression, final String itemPrefix,
            final String none) {
        final List<String> leading = new ArrayList<>();
        for (Map<String, Object> described : prefixOf(body)) {
            leading.add(expression.apply(described));
        }
        final Map<String, Object> later = itemOf(body);
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("argName", body.paramName);
        row.put("prefixText", String.join(", ", leading));
        row.put("itemText", later == null ? none : itemPrefix + expression.apply(later));
        return row;
    }

    /** The described encodings of the leading positions of an ordered body, in order (empty when none). */
    public static List<Map<String, Object>> prefixOf(final CodegenParameter body) {
        final Object prefix = body.vendorExtensions == null ? null : body.vendorExtensions.get(POSITIONAL_PREFIX);
        final List<Map<String, Object>> out = new ArrayList<>();
        if (prefix instanceof List) {
            for (final Object entry : (List<?>) prefix) {
                out.add(asMap(entry));
            }
        }
        return out;
    }

    /** The described encoding of the later positions of an ordered body, or null when none is declared. */
    @Nullable
    public static Map<String, Object> itemOf(final CodegenParameter body) {
        final Object item = body.vendorExtensions == null ? null : body.vendorExtensions.get(POSITIONAL_ITEM);
        return item == null ? null : asMap(item);
    }

    private static boolean isArray(final OpenAPI openAPI, final MediaType media) {
        final Schema<?> schema = media.getSchema() == null
                ? null : ModelUtils.getReferencedSchema(openAPI, media.getSchema());
        return schema != null && ModelUtils.isArraySchema(schema);
    }

    private static boolean declaresPositions(final MediaType media) {
        return media.getExtensions() != null
                && (media.getExtensions().containsKey(OpenApi32ParserExtension.ORDERED_BODY)
                || media.getExtensions().containsKey(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER)
                || media.getExtensions().containsKey(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(final Object value) {
        return (Map<String, Object>) value;
    }

    /** The part encoding as the templates read it: its content type (when it has one) and its headers. */
    private static Map<String, Object> describe(final Part part) {
        final Map<String, Object> out = new LinkedHashMap<>();
        if (part.contentType() != null) {
            out.put("contentType", part.contentType());
        }
        out.put("headers", part.headers());
        return out;
    }

    /**
     * The described encoding of one carried Encoding Object, with its nested encoding when it declares one (#69).
     *
     * @param encoding the carried Encoding Object, possibly holding the nested carriers
     * @return the described part, with a {@code nested} entry when {@link #nestedOf} applies
     */
    private static Map<String, Object> describeEntry(final Map<String, Object> encoding) {
        final Map<String, Object> out = describe(toPart(encoding));
        final Map<String, Object> nested = nestedOf(encoding);
        if (nested != null) {
            out.put(NESTED, nested);
        }
        return out;
    }

    /**
     * The nested encoding of a part whose own body is multipart (#69, one level). Each property of the nested body is
     * keyed by its name in {@code named}; a nested positional body carries {@code prefix} and {@code item} instead, as
     * the outer body does. Only a multipart Content-Type applies, so a part with any other type gets none.
     *
     * @param encoding the carried Encoding Object, holding the nested carriers next to its own keys
     * @return the nested encoding, or null when the part declares none that applies
     */
    @Nullable
    public static Map<String, Object> nestedOf(final Map<String, Object> encoding) {
        final Part part = toPart(encoding);
        final String contentType = part.contentType();
        if (contentType == null || !contentType.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/")) {
            return null;
        }
        final Map<String, Object> out = new LinkedHashMap<>();
        final Object named = encoding.get(OpenApi32ParserExtension.NESTED_ENCODING_CARRIER);
        if (named instanceof Map) {
            final Map<String, Object> byName = new LinkedHashMap<>();
            for (final Map.Entry<?, ?> entry : ((Map<?, ?>) named).entrySet()) {
                if (entry.getValue() instanceof Map) {
                    byName.put(String.valueOf(entry.getKey()), describe(toPart(asMap(entry.getValue()))));
                }
            }
            out.put(NESTED_NAMED, byName);
        }
        final Object prefix = encoding.get(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER);
        if (prefix instanceof List) {
            final List<Map<String, Object>> positions = new ArrayList<>();
            for (final Object entry : (List<?>) prefix) {
                if (entry instanceof Map) {
                    positions.add(describe(toPart(asMap(entry))));
                }
            }
            out.put(NESTED_PREFIX, positions);
        }
        final Object item = encoding.get(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER);
        if (item instanceof Map) {
            out.put(NESTED_ITEM, describe(toPart(asMap(item))));
        }
        return out.isEmpty() ? null : out;
    }

    /** The encoding of one part: its Content-Type (null when it has none) and its fixed headers. */
    public static final class Part {

        @Nullable private final String contentType;
        private final List<Map<String, Object>> headers;

        Part(@Nullable final String contentType, final List<Map<String, Object>> headers) {
            this.contentType = contentType;
            this.headers = Collections.unmodifiableList(headers);
        }

        /** The part's Content-Type, or null when it has none. */
        @Nullable public String contentType() {
            return contentType;
        }

        /** The fixed part headers in declaration order, each a map with {@code name} and {@code value}. */
        public List<Map<String, Object>> headers() {
            return headers;
        }

        /** Whether the part carries nothing beyond its position: no type and no header. */
        public boolean isPlain() {
            return contentType == null && headers.isEmpty();
        }
    }

    /**
     * The encoding of the part at a position, from {@link PositionalEncoding#encodingAt}.
     *
     * @param media the multipart media type
     * @param index the zero-based position
     * @return the part encoding, or a plain part when no encoding applies to that position
     */
    public static Part partAt(@Nullable final MediaType media, final int index) {
        return toPart(PositionalEncoding.encodingAt(media, index));
    }

    /**
     * Converts a carried Encoding Object to the part encoding a multipart part takes.
     *
     * @param encoding the carried encoding, or null
     * @return the part encoding; a plain part when the encoding is null or declares nothing sendable
     */
    @SuppressWarnings("unchecked")
    public static Part toPart(@Nullable final Map<String, Object> encoding) {
        if (encoding == null) {
            return new Part(null, Collections.emptyList());
        }
        String contentType = null;
        final Object declared = encoding.get("contentType");
        if (declared instanceof String) {
            final String type = ((String) declared).trim();
            if (!type.isEmpty() && !type.contains(",") && !type.contains("*")
                    && FormFieldEncoding.isHeaderValue(type)) {
                contentType = type;
            }
        }
        final List<Map<String, Object>> headers = new ArrayList<>();
        final Object declaredHeaders = encoding.get("headers");
        if (declaredHeaders instanceof Map) {
            for (final Map.Entry<String, Object> entry : ((Map<String, Object>) declaredHeaders).entrySet()) {
                final String name = entry.getKey();
                if (!RESERVED_PART_HEADERS.contains(name.toLowerCase(Locale.ROOT))
                        && HEADER_NAME.matcher(name).matches()
                        && entry.getValue() instanceof Map) {
                    final String value = fixedValue((Map<String, Object>) entry.getValue());
                    if (value != null && FormFieldEncoding.isHeaderValue(value)) {
                        final Map<String, Object> header = new LinkedHashMap<>();
                        header.put("name", name);
                        header.put("value", value);
                        headers.add(header);
                    }
                }
            }
        }
        return new Part(contentType, headers);
    }

    /** The value a header's schema fixes: its default, const or single enum value, or null. */
    @Nullable
    @SuppressWarnings("unchecked")
    private static String fixedValue(final Map<String, Object> header) {
        final Object schemaObject = header.get("schema");
        if (!(schemaObject instanceof Map)) {
            return null;
        }
        final Map<String, Object> schema = (Map<String, Object>) schemaObject;
        Object value = schema.get("default");
        if (value == null) {
            value = schema.get("const");
        }
        if (value == null && schema.get("enum") instanceof List && ((List<?>) schema.get("enum")).size() == 1) {
            value = ((List<?>) schema.get("enum")).get(0);
        }
        if (value == null || value instanceof Map || value instanceof List) {
            return null;
        }
        return String.valueOf(value);
    }
}
