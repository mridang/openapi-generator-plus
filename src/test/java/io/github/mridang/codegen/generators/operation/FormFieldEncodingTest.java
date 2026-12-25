package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.Encoding;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class FormFieldEncodingTest {

    private static final String FORM = "application/x-www-form-urlencoded";
    private static final String MULTIPART = "multipart/form-data";

    private final OpenAPI openAPI = new OpenAPI().components(new Components());

    private static CodegenParameter field() {
        CodegenParameter field = new CodegenParameter();
        field.baseName = "f";
        return field;
    }

    private CodegenParameter decided(String mediaType, Encoding encoding) {
        CodegenParameter field = field();
        RequestBody body = new RequestBody().content(new Content()
                .addMediaType(mediaType, new MediaType().encoding(Map.of("f", encoding))));
        FormFieldEncoding.decide(openAPI, body, List.of(field));
        return field;
    }

    @Test
    void aBodyWithoutContentDecidesNothing() {
        CodegenParameter field = field();
        FormFieldEncoding.decide(openAPI, new RequestBody(), List.of(field));
        assertTrue(field.vendorExtensions.isEmpty());
    }

    @Test
    void allowReservedIsStampedOnAUrlencodedField() {
        assertEquals(true, decided(FORM, new Encoding().allowReserved(true)).vendorExtensions.get("allowReserved"));
    }

    @Test
    void allowReservedHasNoEffectInAMultipartBody() {
        assertNull(decided(MULTIPART, new Encoding().allowReserved(true)).vendorExtensions.get("allowReserved"));
    }

    @Test
    void aDeclaredStyleWritesTheFieldWithTheQueryRules() {
        CodegenParameter field = decided(FORM, new Encoding().style(Encoding.StyleEnum.PIPE_DELIMITED));
        assertEquals("pipeDelimited", field.style);
        assertFalse(field.isExplode);
        assertEquals(true, field.vendorExtensions.get("formStyled"));
    }

    @Test
    void anExplicitExplodeKeepsTheFormStyle() {
        CodegenParameter field = decided(FORM, new Encoding().explode(true));
        assertEquals("form", field.style);
        assertTrue(field.isExplode);
    }

    @Test
    void deepObjectIsNotApplied() {
        assertNull(decided(FORM, new Encoding().style(Encoding.StyleEnum.DEEP_OBJECT)).vendorExtensions
                .get("formStyled"));
    }

    @Test
    void aBodyThatMayAlsoBeMultipartKeepsThePlainValue() {
        CodegenParameter field = field();
        RequestBody body = new RequestBody().content(new Content()
                .addMediaType(FORM, new MediaType()
                        .encoding(Map.of("f", new Encoding().style(Encoding.StyleEnum.PIPE_DELIMITED))))
                .addMediaType(MULTIPART, new MediaType()));
        FormFieldEncoding.decide(openAPI, body, List.of(field));
        assertNull(field.vendorExtensions.get("formStyled"));
    }

    @Test
    void aListOrRangeOfContentTypesIsKeptAsTheCallersChoices() {
        CodegenParameter list = decided(MULTIPART, new Encoding().contentType("Image/PNG, image/jpeg"));
        assertEquals(List.of("image/png", "image/jpeg"), list.vendorExtensions.get("partChoices"));
        assertNull(list.vendorExtensions.get("partContentType"));
        assertEquals(List.of("image/*"),
                decided(MULTIPART, new Encoding().contentType("image/*")).vendorExtensions.get("partChoices"));
    }

    @Test
    void aSingleContentTypeIsNotAChoice() {
        assertNull(decided(MULTIPART, new Encoding().contentType("image/png")).vendorExtensions.get("partChoices"));
    }

    @Test
    void aPartHeaderWithoutAFixedValueIsLeftToTheCaller() {
        CodegenParameter part = decided(MULTIPART, new Encoding().headers(Map.of("X-Note-Id",
                new Header().schema(new StringSchema()))));
        assertEquals(List.of(Map.of("name", "X-Note-Id")), part.vendorExtensions.get("partVariableHeaders"));
        assertEquals(List.of(), part.vendorExtensions.get("partHeaders"));
    }

    @Test
    void aJsonContentTypeMakesAUrlencodedFieldOneJsonText() {
        for (String contentType : List.of("application/json", "application/vnd.example+json")) {
            CodegenParameter field = decided(FORM, new Encoding().contentType(contentType));
            assertEquals(true, field.vendorExtensions.get("partEncoded"));
            assertEquals(contentType, field.vendorExtensions.get("partContentType"));
            assertEquals(List.of(), field.vendorExtensions.get("partHeaders"));
        }
    }

    @Test
    void anyOtherContentTypeLeavesAUrlencodedFieldAlone() {
        for (String contentType : List.of("text/plain", "application/json, text/plain", "application/*", "  ")) {
            assertNull(decided(FORM, new Encoding().contentType(contentType)).vendorExtensions.get("partEncoded"));
        }
    }

    @Test
    void aContentTypeHasNoEffectBesideStyleExplodeOrAllowReserved() {
        for (Encoding encoding : List.of(
                new Encoding().style(Encoding.StyleEnum.PIPE_DELIMITED),
                new Encoding().explode(true),
                new Encoding().allowReserved(true))) {
            encoding.setContentType("application/json");
            assertNull(decided(FORM, encoding).vendorExtensions.get("partEncoded"));
        }
    }

    @Test
    void aPartTakesItsDeclaredContentType() {
        CodegenParameter part = decided(MULTIPART, new Encoding().contentType("image/png"));
        assertEquals(true, part.vendorExtensions.get("partEncoded"));
        assertEquals("image/png", part.vendorExtensions.get("partContentType"));
    }

    @Test
    void aListARangeOrAnUnwritableContentTypeIsNotTakenAsTheContentType() {
        for (String contentType : List.of("image/png, image/jpeg", "image/*", "  ", "a\"b")) {
            assertNull(decided(MULTIPART, new Encoding().contentType(contentType)).vendorExtensions
                    .get("partContentType"));
        }
        for (String contentType : List.of("  ", "a\"b")) {
            assertNull(decided(MULTIPART, new Encoding().contentType(contentType)).vendorExtensions.get("partEncoded"));
        }
    }

    @Test
    void aPartHeaderWithAFixedValueIsSent() {
        StringSchema schema = new StringSchema();
        schema.setDefault("v1");
        CodegenParameter part = decided(MULTIPART,
                new Encoding().headers(Map.of("X-Version", new Header().schema(schema))));
        assertEquals(List.of(Map.of("name", "X-Version", "value", "v1")), part.vendorExtensions.get("partHeaders"));
    }

    @Test
    void aReferencedHeaderWithASingleEnumValueIsSent() {
        StringSchema schema = new StringSchema();
        schema.addEnumItem("only");
        openAPI.getComponents().addHeaders("H", new Header().schema(schema));
        CodegenParameter part = decided(MULTIPART,
                new Encoding().headers(Map.of("X-One", new Header().$ref("#/components/headers/H"))));
        assertEquals(List.of(Map.of("name", "X-One", "value", "only")), part.vendorExtensions.get("partHeaders"));
    }

    @Test
    void aReservedOrIllegalHeaderNameIsNotSent() {
        for (String name : List.of("Content-Type", "Content-Disposition", "bad name")) {
            StringSchema schema = new StringSchema();
            schema.setDefault("v1");
            assertNull(decided(MULTIPART, new Encoding().headers(Map.of(name, new Header().schema(schema))))
                    .vendorExtensions.get("partEncoded"));
        }
    }

    @Test
    void aHeaderWithoutAFixedValueIsNotSentByTheDocument() {
        assertEquals(List.of(), decided(MULTIPART,
                new Encoding().headers(Map.of("X-Free", new Header().schema(new StringSchema()))))
                .vendorExtensions.get("partHeaders"));
    }

    @Test
    void aValueThatStartsAnEscapeInSomeLanguageIsNotAHeaderValue() {
        for (String value : List.of("a\"b", "a'b", "a\\b", "a$b", "a#b", "a`b", "a{b", "a}b", "a\nb", "café")) {
            assertFalse(FormFieldEncoding.isHeaderValue(value));
        }
    }

    @Test
    void visibleTextWithSpacesAndTabsIsAHeaderValue() {
        assertTrue(FormFieldEncoding.isHeaderValue("gzip, br\tq=1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void aNestedEncodingIsStampedOnAMultipartPart() {
        Encoding encoding = new Encoding().contentType("multipart/mixed");
        encoding.addExtension(OpenApi32ParserExtension.NESTED_ENCODING_CARRIER,
                Map.of("b", Map.of("contentType", "text/plain")));
        CodegenParameter field = decided(MULTIPART, encoding);

        Map<String, Object> nested = (Map<String, Object>) Objects.requireNonNull(
                field.vendorExtensions.get(PositionalParts.NESTED));
        Map<String, Object> named = (Map<String, Object>) Objects.requireNonNull(
                nested.get(PositionalParts.NESTED_NAMED));
        Map<String, Object> b = (Map<String, Object>) Objects.requireNonNull(named.get("b"));
        assertEquals("text/plain", b.get("contentType"));
    }

    @Test
    void aNestedEncodingOnAPartThatIsNotMultipartIsNotStamped() {
        Encoding encoding = new Encoding().contentType("application/json");
        encoding.addExtension(OpenApi32ParserExtension.NESTED_ENCODING_CARRIER,
                Map.of("b", Map.of("contentType", "text/plain")));

        assertNull(decided(MULTIPART, encoding).vendorExtensions.get(PositionalParts.NESTED));
    }
}
