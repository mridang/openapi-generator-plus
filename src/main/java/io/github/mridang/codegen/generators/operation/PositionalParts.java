package io.github.mridang.codegen.generators.operation;

import io.swagger.v3.oas.models.media.MediaType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * The part encoding of an unnamed, ordered multipart part (OpenAPI 3.2, #69, D287). A carried Encoding Object gives
 * the part's Content-Type when it declares one concrete type, and its fixed headers by the rules a named part uses
 * (D166): Content-Type and Content-Disposition are ignored, a header with no fixed value or an unsendable name or
 * value is dropped, and a reference to a component header is not followed here, so it is dropped too.
 */
public final class PositionalParts {

    private PositionalParts() {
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
                if (!"content-type".equalsIgnoreCase(name) && !"content-disposition".equalsIgnoreCase(name)
                        && name.matches("[!#$%&'*+.^_`|~0-9A-Za-z-]+")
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
