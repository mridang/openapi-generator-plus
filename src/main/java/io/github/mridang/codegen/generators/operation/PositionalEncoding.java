package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.oas.models.media.MediaType;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * Chooses the Encoding Object of each unnamed, ordered part of a multipart body (OpenAPI 3.2 {@code prefixEncoding}
 * and {@code itemEncoding}, #69). The loader carries both keywords to their carriers. Part {@code i} takes the
 * {@code i}th entry of {@code prefixEncoding} when there is one, otherwise {@code itemEncoding}, as the
 * specification's Encoding By Position section says; a part with neither has no encoding.
 */
public final class PositionalEncoding {

    private PositionalEncoding() {
    }

    /**
     * The Encoding Object that applies to a part at a position.
     *
     * @param media the multipart media type, possibly carrying positional encodings
     * @param index the zero-based position of the part
     * @return the encoding as the loader carried it (a map), or null when no encoding applies
     */
    @Nullable
    public static Map<String, Object> encodingAt(@Nullable final MediaType media, final int index) {
        if (media == null || media.getExtensions() == null || index < 0) {
            return null;
        }
        final Object prefix = media.getExtensions().get(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER);
        if (prefix instanceof List && index < ((List<?>) prefix).size()) {
            final Object entry = ((List<?>) prefix).get(index);
            if (entry instanceof Map) {
                return asEncoding(entry);
            }
        }
        final Object item = media.getExtensions().get(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER);
        return item instanceof Map ? asEncoding(item) : null;
    }

    /** The carried Encoding Object as the map it was read as, with its keys as strings. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> asEncoding(final Object value) {
        return (Map<String, Object>) value;
    }
}
