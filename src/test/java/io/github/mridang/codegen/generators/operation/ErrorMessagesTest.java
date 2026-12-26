package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenResponse;

class ErrorMessagesTest {

    private final OpenAPI openAPI = new OpenAPI().openapi("3.0.3");

    private static Schema<?> marked(Schema<?> property) {
        property.addExtension(ErrorMessages.MARKER, true);
        return property;
    }

    @Test
    void theTemplatesGetTheMembersInTheirOrderAndTheLimit() {
        final Map<String, Object> values = ErrorMessages.templateValues();
        final List<?> rows = (List<?>) Objects.requireNonNull(values.get("errorMessageFields"));
        assertEquals(
                "message, error_description, error, detail, title",
                rows.stream()
                        .map(row -> ((Map<?, ?>) row).get("name") + "" + ((Map<?, ?>) row).get("comma"))
                        .collect(Collectors.joining()));
        assertEquals(512, values.get("errorMessageMaxBytes"));
    }

    @Test
    void aDescriptionIsOneLine() {
        assertEquals("The pet is gone", ErrorMessages.text("  The pet\n\tis gone\n"));
        assertNull(ErrorMessages.text(" \n "));
        assertNull(ErrorMessages.text(null));
    }

    @Test
    void aLongDescriptionIsCutBetweenCharacters() {
        assertEquals("a".repeat(512), ErrorMessages.text("a".repeat(512)));
        assertEquals("a".repeat(511) + "...", ErrorMessages.text("a".repeat(511) + "\u00e9"));
    }

    @Test
    void theMarkedPropertyIsFoundInTheSchemaAndInItsParts() {
        final Schema<?> own = new ObjectSchema()
                .addProperty("code", new StringSchema())
                .addProperty("reason", marked(new StringSchema()));
        assertEquals("reason", ErrorMessages.markedField(openAPI, own));
        final Schema<?> composed = new Schema<>();
        composed.setAllOf(List.of(new ObjectSchema().addProperty("code", new StringSchema()), own));
        assertEquals("reason", ErrorMessages.markedField(openAPI, composed));
    }

    @Test
    void aSchemaWithoutAMarkAndAMarkedSecretHaveNoMessageProperty() {
        assertNull(ErrorMessages.markedField(openAPI, null));
        assertNull(ErrorMessages.markedField(
                openAPI, new ObjectSchema().addProperty("reason", new StringSchema())));
        assertNull(ErrorMessages.markedField(
                openAPI, new ObjectSchema().addProperty("reason", marked(new StringSchema().format("password")))));
    }

    @Test
    void anErrorResponseKeepsItsDescriptionAndItsMarkedProperty() {
        final Schema<?> schema = new ObjectSchema().addProperty("reason", marked(new StringSchema()));
        final Operation operation = new Operation().responses(new ApiResponses()
                .addApiResponse("200", new ApiResponse().description("Fine"))
                .addApiResponse("404", new ApiResponse()
                        .description("It does\nnot exist")
                        .content(new Content().addMediaType("application/json", new MediaType().schema(schema))))
                .addApiResponse("default", new ApiResponse().description("Any other failure")));
        final CodegenOperation op = new CodegenOperation();
        for (final String code : List.of("200", "404", "0")) {
            final CodegenResponse response = new CodegenResponse();
            response.code = code;
            op.responses.add(response);
        }

        ErrorMessages.describe(op, operation, openAPI);

        assertEquals(Map.of(), op.responses.get(0).vendorExtensions);
        assertEquals("It does not exist", op.responses.get(1).vendorExtensions.get(ErrorMessages.DESCRIPTION));
        assertEquals("reason", op.responses.get(1).vendorExtensions.get(ErrorMessages.MARKED_FIELD));
        assertEquals("Any other failure", op.responses.get(2).vendorExtensions.get(ErrorMessages.DESCRIPTION));
    }
}
