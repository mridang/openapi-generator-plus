package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.oas.models.media.MediaType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PositionalEncodingTest {

    private static <T> T nn(@Nullable final T value) {
        return Objects.requireNonNull(value);
    }

    private static Map<String, Object> encoding(final String contentType) {
        final Map<String, Object> encoding = new LinkedHashMap<>();
        encoding.put("contentType", contentType);
        return encoding;
    }

    private static MediaType media(@Nullable final List<Object> prefix, @Nullable final Object item) {
        final MediaType media = new MediaType();
        final Map<String, Object> extensions = new LinkedHashMap<>();
        if (prefix != null) {
            extensions.put(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER, prefix);
        }
        if (item != null) {
            extensions.put(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER, item);
        }
        media.setExtensions(extensions);
        return media;
    }

    @Test
    @DisplayName("a leading part takes its own prefixEncoding entry, by position")
    void aPrefixEntryAppliesAtItsPosition() {
        final MediaType media = media(List.of(encoding("text/plain"), encoding("image/png")), null);

        assertEquals("text/plain", nn(PositionalEncoding.encodingAt(media, 0)).get("contentType"));
        assertEquals("image/png", nn(PositionalEncoding.encodingAt(media, 1)).get("contentType"));
    }

    @Test
    @DisplayName("a part past the prefixEncoding takes itemEncoding, which applies to every remaining part")
    void itemEncodingAppliesAfterThePrefix() {
        final MediaType media = media(List.of(encoding("text/plain")), encoding("application/json"));

        assertEquals("application/json", nn(PositionalEncoding.encodingAt(media, 1)).get("contentType"));
        assertEquals("application/json", nn(PositionalEncoding.encodingAt(media, 7)).get("contentType"));
    }

    @Test
    @DisplayName("a part with no positional encoding that applies has none")
    void noApplicableEncodingIsNull() {
        assertNull(PositionalEncoding.encodingAt(media(List.of(encoding("text/plain")), null), 1));
        assertNull(PositionalEncoding.encodingAt(new MediaType(), 0));
        assertNull(PositionalEncoding.encodingAt(null, 0));
        assertNull(PositionalEncoding.encodingAt(media(null, encoding("text/plain")), -1));
    }
}
