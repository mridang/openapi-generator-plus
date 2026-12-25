package io.github.mridang.codegen.generators.operation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.generators.MediaTypeVariants;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Encoding;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * Decides how the fields of a form or multipart request body are written, from the Encoding Objects of the body.
 * The decisions are stamped on the fields under the names the templates read.
 */
public final class FormFieldEncoding {
    private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");
    private static final Pattern MEDIA_TYPE = Pattern.compile("[a-z0-9!#$&^_.+*-]+/[a-z0-9!#$&^_.+*-]+");

    private FormFieldEncoding() {
    }

    /**
     * Decides the encoding of each field of a request body.
     *
     * <p>A field of an {@code application/x-www-form-urlencoded} body whose Encoding Object declares
     * {@code allowReserved: true} keeps its reserved characters literal (D164); the specification gives
     * {@code allowReserved} no effect in a multipart body. A declared {@code style} or {@code explode} writes the
     * field with the query rules (D165), and a declared JSON {@code contentType} writes it as one JSON text (D39).
     * A part of a multipart body carries its declared Content-Type and fixed part headers (D166).
     *
     * @param openAPI the document, which references of the body and of part headers resolve against
     * @param requestBody the request body as declared, possibly a reference
     * @param fields the form fields of the body
     */
    public static void decide(OpenAPI openAPI, RequestBody requestBody, List<CodegenParameter> fields) {
        RequestBody body = ModelUtils.getReferencedRequestBody(openAPI, requestBody);
        if (body == null || body.getContent() == null) {
            return;
        }
        MediaType multipart = multipartMediaType(body);
        if (multipart != null && multipart.getEncoding() != null) {
            decideParts(openAPI, multipart.getEncoding(), fields);
        }
        MediaType form = body.getContent().get("application/x-www-form-urlencoded");
        if (form == null || form.getEncoding() == null) {
            return;
        }
        for (CodegenParameter field : fields) {
            Encoding encoding = form.getEncoding().get(field.baseName);
            if (encoding != null) {
                decideUrlencodedField(field, encoding, multipart != null);
            }
        }
    }

    /**
     * {@code deepObject} is not applied (the field keeps the default form style), and a body that may also be sent
     * as multipart keeps the plain value, which the multipart encoder needs. The parser fills a missing style with
     * form, which with no explode is the default form encoding, so only a different style or an explicit explode
     * changes the field.
     */
    private static void decideUrlencodedField(CodegenParameter field, Encoding encoding, boolean alsoMultipart) {
        if (field.vendorExtensions == null) {
            field.vendorExtensions = new HashMap<>();
        }
        if (Boolean.TRUE.equals(encoding.getAllowReserved())) {
            field.vendorExtensions.put("allowReserved", true);
        }
        boolean styled = encoding.getExplode() != null
                || (encoding.getStyle() != null && encoding.getStyle() != Encoding.StyleEnum.FORM);
        if (!styled && !alsoMultipart && !Boolean.TRUE.equals(encoding.getAllowReserved())) {
            decideJsonField(field, encoding);
        }
        if (!styled || alsoMultipart) {
            return;
        }
        String style = encoding.getStyle() == null ? "form" : encoding.getStyle().toString();
        if (!"deepObject".equals(style)) {
            field.style = style;
            field.isExplode = encoding.getExplode() != null ? encoding.getExplode() : "form".equals(style);
            field.vendorExtensions.put("formStyled", true);
        }
    }

    /**
     * A single JSON {@code contentType} makes the whole value of a form-urlencoded field one JSON text. The field
     * travels in the same wrapper as an encoded part, which the form encoder of every SDK reads for the type. The
     * specification gives {@code contentType} no effect beside {@code style}, {@code explode} or
     * {@code allowReserved}, and any other type leaves the default encoding.
     */
    private static void decideJsonField(CodegenParameter field, Encoding encoding) {
        String declared = encoding.getContentType() == null ? "" : encoding.getContentType().trim();
        if (!declared.contains(",") && !declared.contains("*") && isHeaderValue(declared)
                && MediaTypeVariants.isJson(declared)) {
            field.vendorExtensions.put("partEncoded", true);
            field.vendorExtensions.put("partContentType", declared);
            field.vendorExtensions.put("partHeaders", new ArrayList<Map<String, Object>>());
        }
    }

    /** The first {@code multipart/*} media type of a request body, or null. */
    @Nullable
    private static MediaType multipartMediaType(RequestBody body) {
        for (Map.Entry<String, MediaType> entry : body.getContent().entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).startsWith("multipart/")) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * A single concrete {@code contentType} (no list, no wildcard) becomes the part's Content-Type
     * ({@code partContentType}), and each declared part header with a value the document fixes (its schema's
     * {@code default}, {@code const} or single {@code enum} value) is sent with that value ({@code partHeaders}).
     * Content-Type and Content-Disposition in {@code headers} are ignored (the specification describes them
     * elsewhere), and a header without a fixed value, or with a name or value that cannot be written as a header,
     * is not sent.
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "HTTP header and identifier names are ASCII")
    private static void decideParts(OpenAPI openAPI, Map<String, Encoding> encodings, List<CodegenParameter> parts) {
        for (CodegenParameter part : parts) {
            Encoding encoding = encodings.get(part.baseName);
            if (encoding == null) {
                continue;
            }
            String contentType = null;
            List<String> choices = new ArrayList<>();
            if (encoding.getContentType() != null) {
                String declared = encoding.getContentType().trim();
                if (!declared.isEmpty() && !declared.contains(",") && !declared.contains("*")
                        && isHeaderValue(declared)) {
                    contentType = declared;
                } else if (declared.contains(",") || declared.contains("*")) {
                    choices = typeChoices(declared);
                }
            }
            List<Map<String, Object>> headers = new ArrayList<>();
            List<Map<String, Object>> variable = new ArrayList<>();
            if (encoding.getHeaders() != null) {
                for (Map.Entry<String, Header> entry : encoding.getHeaders().entrySet()) {
                    String name = entry.getKey();
                    if ("content-type".equalsIgnoreCase(name)
                            || "content-disposition".equalsIgnoreCase(name)
                            || !HEADER_NAME.matcher(name).matches()) {
                        continue;
                    }
                    String value = fixedHeaderValue(openAPI, entry.getValue());
                    if (value == null) {
                        Map<String, Object> open = new LinkedHashMap<>();
                        open.put("name", name);
                        variable.add(open);
                        continue;
                    }
                    if (!isHeaderValue(value)) {
                        continue;
                    }
                    Map<String, Object> header = new LinkedHashMap<>();
                    header.put("name", name);
                    header.put("value", value);
                    headers.add(header);
                }
            }
            final Map<String, Object> carried = new HashMap<>();
            if (encoding.getExtensions() != null) {
                carried.putAll(encoding.getExtensions());
            }
            if (contentType != null) {
                carried.put("contentType", contentType);
            }
            final Map<String, Object> nested = PositionalParts.nestedOf(carried);
            if (contentType == null && headers.isEmpty() && nested == null && choices.isEmpty()
                    && variable.isEmpty()) {
                continue;
            }
            if (part.vendorExtensions == null) {
                part.vendorExtensions = new HashMap<>();
            }
            part.vendorExtensions.put("partEncoded", true);
            if (contentType != null) {
                part.vendorExtensions.put("partContentType", contentType);
            }
            part.vendorExtensions.put("partHeaders", headers);
            if (!choices.isEmpty()) {
                part.vendorExtensions.put("partChoices", choices);
            }
            if (!variable.isEmpty()) {
                part.vendorExtensions.put("partVariableHeaders", variable);
            }
            if (nested != null) {
                part.vendorExtensions.put(PositionalParts.NESTED, nested);
            }
        }
    }

    /**
     * The media types a caller may choose between when the Encoding Object lists several types or a range
     * ({@code image/png, image/jpeg} or {@code image/*}, D297): each one lower-cased and trimmed. Empty when
     * an entry cannot be written as a header value or is not a type, so the part keeps its default.
     */
    static List<String> typeChoices(String declared) {
        List<String> choices = new ArrayList<>();
        for (String entry : declared.split(",", -1)) {
            String type = entry.trim().toLowerCase(Locale.ROOT);
            if (!MEDIA_TYPE.matcher(type).matches() || !isHeaderValue(type)) {
                return new ArrayList<>();
            }
            choices.add(type);
        }
        return choices;
    }

    /** The value a header's schema fixes: its default, const or single enum value. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static String fixedHeaderValue(OpenAPI openAPI, Header header) {
        Header resolved = header.get$ref() == null ? header : ModelUtils.getReferencedHeader(openAPI, header);
        if (resolved == null || resolved.getSchema() == null) {
            return null;
        }
        Schema schema = ModelUtils.getReferencedSchema(openAPI, resolved.getSchema());
        if (schema == null) {
            return null;
        }
        Object value = schema.getDefault();
        if (value == null) {
            value = schema.getConst();
        }
        if (value == null && schema.getEnum() != null && schema.getEnum().size() == 1) {
            value = schema.getEnum().getFirst();
        }
        if (value == null || value instanceof Map || value instanceof List) {
            return null;
        }
        return String.valueOf(value);
    }

    /**
     * Whether a string can be written as a header value and as a string literal of every SDK: visible ASCII,
     * space and tab, without a quote, backslash, dollar, hash, backtick or brace (which start an escape or an
     * interpolation in one of the twelve languages).
     */
    static boolean isHeaderValue(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\t' && (c < 0x20 || c > 0x7e)) {
                return false;
            }
            if ("\"'\\$#`{}".indexOf(c) >= 0) {
                return false;
            }
        }
        return true;
    }
}
