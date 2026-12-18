package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.oas.models.media.MediaType;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PositionalPartsTest {

    private static Map<String, Object> map(final Object... pairs) {
        final Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static Map<String, Object> fixedHeader(final Object fixed) {
        return map("schema", map("default", fixed));
    }

    @Test
    @DisplayName("a concrete contentType becomes the part's Content-Type")
    void aConcreteContentTypeIsKept() {
        final PositionalParts.Part part = PositionalParts.toPart(map("contentType", "image/png"));

        assertEquals("image/png", part.contentType());
        assertTrue(part.headers().isEmpty());
        assertTrue(!part.isPlain());
    }

    @Test
    @DisplayName("a list or wildcard contentType gives the part no Content-Type")
    void aListOrWildcardContentTypeIsDropped() {
        assertNull(PositionalParts.toPart(map("contentType", "image/png, image/jpeg")).contentType());
        assertNull(PositionalParts.toPart(map("contentType", "image/*")).contentType());
        assertTrue(PositionalParts.toPart(map("contentType", "image/*")).isPlain());
    }

    @Test
    @DisplayName("Content-Type and Content-Disposition headers are ignored, and a fixed header is sent")
    void onlyOtherFixedHeadersAreSent() {
        final PositionalParts.Part part = PositionalParts.toPart(map("headers", map(
                "Content-Type", fixedHeader("text/plain"),
                "content-disposition", fixedHeader("inline"),
                "X-Caption-Format", fixedHeader("commonmark"))));

        assertNull(part.contentType());
        assertEquals(List.of(map("name", "X-Caption-Format", "value", "commonmark")), part.headers());
    }

    @Test
    @DisplayName("a header without a fixed value, or with a value that cannot be written, is dropped")
    void unfixedHeadersAreDropped() {
        final PositionalParts.Part part = PositionalParts.toPart(map("headers", map(
                "X-Free", map("schema", map("type", "string")),
                "X-Quoted", fixedHeader("a\"b"),
                "X-Single", map("schema", map("enum", List.of("only"))))));

        assertEquals(List.of(map("name", "X-Single", "value", "only")), part.headers());
    }

    @Test
    @DisplayName("a header whose name cannot be written is dropped")
    void unsendableHeaderNamesAreDropped() {
        final PositionalParts.Part part = PositionalParts.toPart(map("headers", map(
                "Bad Name", fixedHeader("x"))));

        assertTrue(part.headers().isEmpty());
    }

    @Test
    @DisplayName("a position with no encoding applies is a plain part")
    void aMissingEncodingIsPlain() {
        assertTrue(PositionalParts.toPart(null).isPlain());
        assertTrue(PositionalParts.partAt(new MediaType(), 0).isPlain());
    }

    @Test
    @DisplayName("partAt takes the prefix entry for its position and the item encoding after it")
    void partAtFollowsPositionalEncoding() {
        final MediaType media = new MediaType();
        final Map<String, Object> extensions = new LinkedHashMap<>();
        extensions.put(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER,
                List.of(map("contentType", "text/plain")));
        extensions.put(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER,
                map("contentType", "application/json"));
        media.setExtensions(extensions);

        assertEquals("text/plain", PositionalParts.partAt(media, 0).contentType());
        assertEquals("application/json", PositionalParts.partAt(media, 3).contentType());
    }
}
