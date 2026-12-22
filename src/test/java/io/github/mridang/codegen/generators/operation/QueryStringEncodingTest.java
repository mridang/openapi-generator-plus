package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class QueryStringEncodingTest {

    @Nullable
    private static Object decide(@Nullable Schema<?> schema, @Nullable String in, @Nullable Object encoding) {
        final Parameter declared = new Parameter();
        declared.setSchema(schema);
        if (in != null) {
            declared.addExtension("x-oas32-in", in);
        }
        if (encoding != null) {
            declared.addExtension("x-oas32-queryEncoding", encoding);
        }
        final CodegenParameter parameter = new CodegenParameter();
        QueryStringEncoding.decide(parameter, declared, null, name -> "<" + name + ">");
        return parameter.vendorExtensions.get(QueryStringEncoding.QUERY_STRING);
    }

    @Test
    @DisplayName("only a querystring parameter whose schema is an object is decided")
    void onlyAnObjectQueryStringIsDecided() {
        assertEquals(Map.of("forms", List.of(), "reserved", List.of()),
                decide(new ObjectSchema(), "querystring", null));
        assertNull(decide(new ObjectSchema(), null, null));
        assertNull(decide(new StringSchema(), "querystring", null));
        assertNull(decide(new ArraySchema(), "querystring", null));
        final CodegenParameter undeclared = new CodegenParameter();
        QueryStringEncoding.decide(undeclared, null, null, name -> name);
        assertNull(undeclared.vendorExtensions.get(QueryStringEncoding.QUERY_STRING));
    }

    @Test
    @DisplayName("each encoding that changes a property gives a row, separated from the next")
    void encodingsBecomeRows() {
        final Map<String, Object> encoding = new LinkedHashMap<>();
        encoding.put("states", Map.of("style", "pipeDelimited", "explode", false));
        encoding.put("plain", Map.of("style", "form"));
        encoding.put("extra", Map.of("contentType", "application/json"));
        encoding.put("folder", Map.of("allowReserved", true));
        assertEquals(Map.of(
                        "forms", List.of(Map.of("name", "<states>", "form", "|", "separator", ", "),
                                Map.of("name", "<extra>", "form", "json", "separator", "")),
                        "reserved", List.of(Map.of("name", "<folder>", "form", "", "separator", ""))),
                decide(new ObjectSchema(), "querystring", encoding));
    }

    @Test
    @DisplayName("a style joins the items unless it explodes, and form explodes by default")
    void stylesGiveTheirDelimiter() {
        assertNull(QueryStringEncoding.formOf(Map.of("style", "form")));
        assertEquals(",", QueryStringEncoding.formOf(Map.of("explode", false)));
        assertEquals(" ", QueryStringEncoding.formOf(Map.of("style", "spaceDelimited")));
        assertNull(QueryStringEncoding.formOf(Map.of("style", "spaceDelimited", "explode", true)));
        assertNull(QueryStringEncoding.formOf(Map.of("style", "deepObject")));
        assertNull(QueryStringEncoding.formOf(Map.of("contentType", "text/plain")));
        assertNull(QueryStringEncoding.formOf(Map.of("contentType", "application/json", "allowReserved", true)));
    }
}
