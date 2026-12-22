package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.generators.MediaTypeVariants;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * Decides how the properties of an OpenAPI 3.2 querystring parameter are written, from the Encoding Objects of its
 * form content (D161, D165). The whole query is the form body of the value: an array property gives one pair per item
 * and a scalar one pair, unless its Encoding Object says otherwise.
 */
public final class QueryStringEncoding {

    /** The vendor extension that holds the decision: a map with the lists {@code forms} and {@code reserved}. */
    public static final String QUERY_STRING = "queryString";

    /** The form of a property that is written as one JSON text, in place of the delimiter of its items. */
    public static final String JSON = "json";

    private static final Map<String, String> DELIMITERS =
            Map.of("form", ",", "spaceDelimited", " ", "pipeDelimited", "|");

    private QueryStringEncoding() {
    }

    /**
     * Puts the decision on a querystring parameter whose schema is an object. Any other parameter, a querystring of a
     * scalar or an array included, is left to the query styles.
     *
     * @param parameter the parameter as the generator models it
     * @param declared the parameter as declared, or null
     * @param openAPI the document, which references resolve against
     * @param literal writes a property name as the body of a string literal of the language
     */
    public static void decide(CodegenParameter parameter, @Nullable Parameter declared, @Nullable OpenAPI openAPI,
            UnaryOperator<String> literal) {
        if (declared == null || declared.getExtensions() == null
                || declared.getExtensions().get(OpenApi32ParserExtension.PARAMETER_IN) == null
                || !isObject(openAPI, declared.getSchema())) {
            return;
        }
        List<Map<String, Object>> forms = new ArrayList<>();
        List<Map<String, Object>> reserved = new ArrayList<>();
        Object encodings = declared.getExtensions().get(OpenApi32ParserExtension.QUERY_ENCODING);
        if (encodings instanceof Map) {
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) encodings).entrySet()) {
                if (!(entry.getValue() instanceof Map)) {
                    continue;
                }
                Map<?, ?> encoding = (Map<?, ?>) entry.getValue();
                String name = literal.apply(String.valueOf(entry.getKey()));
                String form = formOf(encoding);
                if (form != null) {
                    add(forms, name, form);
                }
                if (Boolean.TRUE.equals(encoding.get("allowReserved"))) {
                    add(reserved, name, "");
                }
            }
        }
        parameter.vendorExtensions.put(QUERY_STRING, Map.of("forms", forms, "reserved", reserved));
    }

    private static void add(List<Map<String, Object>> rows, String name, String form) {
        if (!rows.isEmpty()) {
            rows.get(rows.size() - 1).put("separator", ", ");
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("name", name);
        row.put("form", form);
        row.put("separator", "");
        rows.add(row);
    }

    /**
     * The delimiter that joins the items of an array property, {@link #JSON} for a property written as one JSON text,
     * or null for the default of one pair per item. A {@code deepObject} style has no form here, as in a body, and a
     * {@code contentType} counts only without {@code style}, {@code explode} and {@code allowReserved}.
     */
    @Nullable
    static String formOf(Map<?, ?> encoding) {
        Object style = encoding.get("style");
        Object explode = encoding.get("explode");
        if (style == null && explode == null) {
            Object type = encoding.get("contentType");
            return type instanceof String && encoding.get("allowReserved") == null
                    && !((String) type).contains(",") && !((String) type).contains("*")
                    && MediaTypeVariants.isJson((String) type) ? JSON : null;
        }
        String name = style == null ? "form" : String.valueOf(style);
        boolean repeats = explode == null ? "form".equals(name) : Boolean.TRUE.equals(explode);
        return repeats ? null : DELIMITERS.get(name);
    }

    private static boolean isObject(@Nullable OpenAPI openAPI, @Nullable Schema<?> schema) {
        Schema<?> resolved = openAPI == null || schema == null
                ? schema : ModelUtils.getReferencedSchema(openAPI, schema);
        return resolved != null && !ModelUtils.isArraySchema(resolved)
                && (resolved.getType() == null || "object".equals(resolved.getType()));
    }
}
