package io.github.mridang.codegen.rules;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.github.mridang.codegen.rules.SpecAssertions.HttpMethod;
import static io.github.mridang.codegen.rules.SpecAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNull;

class OnlyAllowJsonRuleTest extends BaseRuleTest<OnlyAllowJsonRule> {

    @Test
    @DisplayName("Should remove non-JSON content types from RequestBody")
    void shouldRemoveNonJsonFromRequestBody() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().post(new Operation()
            .requestBody(new RequestBody().content(new Content()
                .addMediaType("application/json", new MediaType())
                .addMediaType("application/xml", new MediaType())))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.POST, "/test")
            .hasRequestBody(body -> body.hasContentTypes("application/json"));
    }

    @Test
    @DisplayName("Should remove RequestBody if it becomes empty after filtering")
    void shouldRemoveRequestBodyIfEmpty() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().post(new Operation()
            .requestBody(new RequestBody().content(new Content()
                .addMediaType("application/xml", new MediaType())))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.POST, "/test")
            .hasRequestBody(SpecAssertions.RequestBodyAsserter::isNull);
    }

    @Test
    @DisplayName("Should remove non-JSON content types from ApiResponses")
    void shouldRemoveNonJsonFromResponses() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().post(new Operation()
            .responses(new ApiResponses().addApiResponse("200", new ApiResponse()
                .content(new Content()
                    .addMediaType("application/json", new MediaType())
                    .addMediaType("application/xml", new MediaType()))))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.POST, "/test")
            .hasResponses(responses -> responses
                .code("200", response -> response.hasContentTypes("application/json"))
            );
    }

    @Test
    @DisplayName("Should preserve text/plain content type in RequestBody")
    void shouldPreserveTextPlainInRequestBody() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().post(new Operation()
            .requestBody(new RequestBody().content(new Content()
                .addMediaType("text/plain", new MediaType())
                .addMediaType("application/xml", new MediaType())))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.POST, "/test")
            .hasRequestBody(body -> body.hasContentTypes("text/plain"));
    }

    @Test
    @DisplayName("Should preserve application/x-www-form-urlencoded content type in RequestBody")
    void shouldPreserveFormUrlencodedInRequestBody() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().post(new Operation()
            .requestBody(new RequestBody().content(new Content()
                .addMediaType("application/x-www-form-urlencoded", new MediaType())
                .addMediaType("application/xml", new MediaType())))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.POST, "/test")
            .hasRequestBody(body -> body.hasContentTypes("application/x-www-form-urlencoded"));
    }

    @Test
    @DisplayName("Should preserve +json variant content types")
    void shouldPreservePlusJsonVariants() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().post(new Operation()
            .responses(new ApiResponses().addApiResponse("200", new ApiResponse()
                .content(new Content()
                    .addMediaType("application/vnd.api+json", new MediaType())
                    .addMediaType("application/xml", new MediaType()))))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.POST, "/test")
            .hasResponses(responses -> responses
                .code("200", response -> response.hasContentTypes("application/vnd.api+json"))
            );
    }

    @Test
    @DisplayName("Should keep JSON text sequence and structured json-seq content types")
    void shouldKeepJsonSeqAndStructuredJsonSeqContentTypes() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().get(new Operation()
            .responses(new ApiResponses().addApiResponse("200", new ApiResponse()
                .content(new Content()
                    .addMediaType("application/json-seq", new MediaType())
                    .addMediaType("application/geo+json-seq", new MediaType())
                    .addMediaType("application/xml", new MediaType()))))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.GET, "/test")
            .hasResponses(responses -> responses
                .code("200", response -> response.hasContentTypes("application/json-seq", "application/geo+json-seq"))
            );
    }

    @Test
    @DisplayName("Should keep structured +json-seq content types and keep a plain +json type too")
    void shouldKeepStructuredJsonSeqAndNotTreatPlainGeoJsonAsASequence() {
        OpenAPI openAPI = new OpenAPI().path("/test", new PathItem().get(new Operation()
            .responses(new ApiResponses().addApiResponse("200", new ApiResponse()
                .content(new Content()
                    .addMediaType("application/geo+json-seq", new MediaType())
                    .addMediaType("application/vnd.example+json-seq", new MediaType())
                    .addMediaType("application/geo+json", new MediaType()))))));

        rule.apply(openAPI, Map.of(), logger);

        assertThat(openAPI)
            .forOperation(HttpMethod.GET, "/test")
            .hasResponses(responses -> responses
                .code("200", response -> response.hasContentTypes(
                    "application/geo+json-seq", "application/vnd.example+json-seq", "application/geo+json")));
    }

    @Test
    @DisplayName("Should leave a document with empty paths as it is, without failing")
    void shouldLeaveEmptyPathsAlone() {
        OpenAPI openAPI = new OpenAPI().paths(new io.swagger.v3.oas.models.Paths());

        assertDoesNotThrow(() -> rule.apply(openAPI, Map.of(), logger));

        assertThat(openAPI).hasPaths();
    }

    @Test
    @DisplayName("Should leave a document with no paths object as it is, without failing")
    void shouldLeaveAbsentPathsAlone() {
        OpenAPI openAPI = new OpenAPI();

        assertDoesNotThrow(() -> rule.apply(openAPI, Map.of(), logger));

        assertNull(openAPI.getPaths());
    }
}
