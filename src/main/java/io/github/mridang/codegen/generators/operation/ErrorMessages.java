package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.SensitiveValues;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenResponse;
import org.openapitools.codegen.utils.ModelUtils;

/**
 * The one decision of where the message of an API error comes from (D1120), the same in all twelve
 * SDKs. An SDK reads the property the document marks with {@link #MARKER}, then the members of
 * {@link #BODY_FIELDS} in their order, then a short plain text body. When the server sent none of
 * them, the message is the description of the declared error response, and then the default text.
 */
public final class ErrorMessages {

    /** The extension that marks the property of an error schema that holds the message. */
    public static final String MARKER = "x-ms-primary-error-message";

    /** The members of a JSON error body that hold a message, in the order they are read. */
    public static final List<String> BODY_FIELDS =
            List.of("message", "error_description", "error", "detail", "title");

    /** The most UTF-8 bytes of a message; a longer one is cut and ends in three dots. */
    public static final int MAX_BYTES = 512;

    /** Where {@link #describe} keeps the description of a response. */
    static final String DESCRIPTION = "errorDescription";

    /** Where {@link #describe} keeps the marked property of a response. */
    static final String MARKED_FIELD = "errorMessageField";

    /** The control characters and spaces that become one space in a message. */
    private static final Pattern BLANKS = Pattern.compile("[\\x00-\\x20\\x7f]+");

    private ErrorMessages() {}

    /**
     * The values the error templates of every language read.
     *
     * @return {@code errorMessageFields}, rows with {@code name} and the separators {@code comma} and
     *     {@code space}, both empty on the final row, and {@code errorMessageMaxBytes}
     */
    public static Map<String, Object> templateValues() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final String name : BODY_FIELDS) {
            final boolean last = rows.size() == BODY_FIELDS.size() - 1;
            rows.add(Map.of("name", name, "comma", last ? "" : ", ", "space", last ? "" : " "));
        }
        return Map.of("errorMessageFields", rows, "errorMessageMaxBytes", MAX_BYTES);
    }

    /**
     * Keeps the words the document has for each error response of an operation: its description and
     * the property its schema marks as the message.
     *
     * @param op the operation the templates print
     * @param operation the operation as the document declares it
     * @param openAPI the document, for references
     */
    public static void describe(CodegenOperation op, Operation operation, OpenAPI openAPI) {
        if (op.responses == null || operation.getResponses() == null) {
            return;
        }
        final Map<String, ApiResponse> declared = new HashMap<>();
        operation.getResponses().forEach(
                (status, response) -> declared.put(ErrorResponses.normaliseStatus(status), response));
        for (final CodegenResponse response : op.responses) {
            if (response.code == null || !ErrorResponses.isErrorStatus(response.code)) {
                continue;
            }
            final ApiResponse source = ModelUtils.getReferencedApiResponse(
                    openAPI, declared.get(ErrorResponses.normaliseStatus(response.code)));
            if (source == null) {
                continue;
            }
            response.vendorExtensions.put(DESCRIPTION, text(source.getDescription()));
            response.vendorExtensions.put(
                    MARKED_FIELD, markedField(openAPI, ModelUtils.getSchemaFromResponse(openAPI, source)));
        }
    }

    /**
     * The description of an error response as a message: every run of spaces and control characters is
     * one space, and a text over {@link #MAX_BYTES} is cut, the rule the SDKs apply to the server's words.
     *
     * @param description the description as the document writes it
     * @return the text, or null when it says nothing
     */
    @Nullable
    public static String text(@Nullable String description) {
        if (description == null) {
            return null;
        }
        final String line = BLANKS.matcher(description).replaceAll(" ").trim();
        if (line.isEmpty()) {
            return null;
        }
        final byte[] bytes = line.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_BYTES) {
            return line;
        }
        int end = MAX_BYTES;
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8) + "...";
    }

    /**
     * The property an error schema marks as the message, its own or one of an {@code allOf} part. A
     * property that holds a secret is never a message.
     *
     * @param openAPI the document, for references
     * @param schema the schema of the error response
     * @return the name on the wire, or null when the schema marks none
     */
    @Nullable
    public static String markedField(OpenAPI openAPI, @Nullable Schema<?> schema) {
        return markedField(openAPI, schema, new IdentityHashMap<>());
    }

    @Nullable
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static String markedField(
            OpenAPI openAPI, @Nullable Schema<?> schema, IdentityHashMap<Schema<?>, Boolean> seen) {
        final Schema<?> resolved = schema == null ? null : ModelUtils.getReferencedSchema(openAPI, schema);
        if (resolved == null || seen.put(resolved, true) != null) {
            return null;
        }
        if (resolved.getProperties() != null) {
            for (final Map.Entry<String, Schema> property : resolved.getProperties().entrySet()) {
                final Schema<?> value = property.getValue();
                if (value != null && value.getExtensions() != null
                        && Boolean.TRUE.equals(value.getExtensions().get(MARKER))
                        && !SensitiveValues.isSecretFormat(value.getFormat())) {
                    return property.getKey();
                }
            }
        }
        if (resolved.getAllOf() != null) {
            for (final Schema part : resolved.getAllOf()) {
                final String found = markedField(openAPI, part, seen);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
