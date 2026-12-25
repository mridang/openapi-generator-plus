package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import org.openapitools.codegen.CodegenParameter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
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

    private static RequestBody multipart(final Schema<?> schema, final Map<String, Object> extensions) {
        final MediaType media = new MediaType();
        media.setSchema(schema);
        media.setExtensions(extensions);
        final Content content = new Content();
        content.addMediaType("multipart/form-data", media);
        final RequestBody body = new RequestBody();
        body.setContent(content);
        return body;
    }

    @Test
    @DisplayName("an array multipart body with positional encoding is stamped with its table")
    void anOrderedBodyIsStamped() {
        final Map<String, Object> extensions = new LinkedHashMap<>();
        extensions.put(OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER,
                List.of(map("contentType", "text/plain", "headers", List.of())));
        extensions.put(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER,
                map("contentType", "image/png"));
        final CodegenParameter body = new CodegenParameter();

        PositionalParts.stampBody(body, multipart(new ArraySchema(), extensions), new OpenAPI());

        assertAll(
                () -> assertTrue(Boolean.TRUE.equals(body.vendorExtensions.get(PositionalParts.POSITIONAL))),
                () -> assertEquals(List.of(map("contentType", "text/plain", "headers", List.of())),
                        body.vendorExtensions.get(PositionalParts.POSITIONAL_PREFIX)),
                () -> assertEquals(map("contentType", "image/png", "headers", List.of()),
                        body.vendorExtensions.get(PositionalParts.POSITIONAL_ITEM)));
    }

    @Test
    @DisplayName("a multipart body whose schema is not an array is not stamped")
    void anObjectBodyIsNotStamped() {
        final Map<String, Object> extensions = new LinkedHashMap<>();
        extensions.put(OpenApi32ParserExtension.ITEM_ENCODING_CARRIER, map("contentType", "image/png"));
        final CodegenParameter body = new CodegenParameter();

        PositionalParts.stampBody(body, multipart(new ObjectSchema(), extensions), new OpenAPI());

        assertNull(body.vendorExtensions.get(PositionalParts.POSITIONAL));
    }

    @Test
    @DisplayName("an array multipart body without positional encoding is not stamped")
    void anArrayBodyWithoutPositionsIsNotStamped() {
        final CodegenParameter body = new CodegenParameter();

        PositionalParts.stampBody(body, multipart(new ArraySchema(), new LinkedHashMap<>()), new OpenAPI());

        assertNull(body.vendorExtensions.get(PositionalParts.POSITIONAL));
    }

    @Test
    @DisplayName("a nested encoding of a multipart part is keyed by property name")
    @SuppressWarnings("unchecked")
    void aNestedNamedEncodingIsKeyedByName() {
        Map<String, Object> encoding = map("contentType", "multipart/mixed",
                OpenApi32ParserExtension.NESTED_ENCODING_CARRIER, map("b", map("contentType", "text/plain")));

        Map<String, Object> nested = Objects.requireNonNull(PositionalParts.nestedOf(encoding));
        Map<String, Object> named = (Map<String, Object>) Objects.requireNonNull(
                nested.get(PositionalParts.NESTED_NAMED));
        Map<String, Object> b = (Map<String, Object>) Objects.requireNonNull(named.get("b"));
        assertEquals("text/plain", b.get("contentType"));
    }

    @Test
    @DisplayName("a nested positional encoding carries its leading and later positions")
    void aNestedPositionalEncodingCarriesItsPositions() {
        Map<String, Object> encoding = map("contentType", "multipart/mixed",
                OpenApi32ParserExtension.PREFIX_ENCODING_CARRIER, List.of(map("contentType", "image/png")),
                OpenApi32ParserExtension.ITEM_ENCODING_CARRIER, map("contentType", "text/plain"));

        Map<String, Object> nested = Objects.requireNonNull(PositionalParts.nestedOf(encoding));
        List<?> prefix = (List<?>) Objects.requireNonNull(nested.get(PositionalParts.NESTED_PREFIX));
        Map<?, ?> item = (Map<?, ?>) Objects.requireNonNull(nested.get(PositionalParts.NESTED_ITEM));
        assertAll(
                () -> assertEquals(1, prefix.size()),
                () -> assertEquals("text/plain", item.get("contentType")));
    }

    @Test
    @DisplayName("a nested encoding is not stamped on a part whose type is not multipart")
    void aNestedEncodingNeedsAMultipartType() {
        assertNull(PositionalParts.nestedOf(map("contentType", "application/json",
                OpenApi32ParserExtension.NESTED_ENCODING_CARRIER, map("b", map("contentType", "text/plain")))));
    }

    @Test
    @DisplayName("an array body the loader marked is ordered without an encoding, and only as the first media type")
    void aMarkedBodyIsOrdered() {
        final RequestBody marked = multipart(new ArraySchema(), map(OpenApi32ParserExtension.ORDERED_BODY, true));
        final RequestBody second = new RequestBody().content(new Content()
                .addMediaType("application/json", new MediaType().schema(new ObjectSchema())));
        second.getContent().putAll(marked.getContent());

        assertAll(
                () -> assertTrue(PositionalParts.isOrderedBody(marked, new OpenAPI())),
                () -> assertTrue(!PositionalParts.isOrderedBody(second, new OpenAPI())),
                () -> assertTrue(!PositionalParts.isOrderedBody(
                        multipart(new ArraySchema(), map()), new OpenAPI())),
                () -> assertTrue(!PositionalParts.isOrderedBody(null, new OpenAPI())));
    }
}
