package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.ShapeMatrixGenerator;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.utils.ModelUtils;

class FormSchemasTest {

    private static final String FORMS = String.join("\n",
            "openapi: 3.0.3",
            "info: {title: Forms, version: 1.0.0}",
            "paths:",
            "  /upload:",
            "    parameters:",
            "      - {name: trace, in: header, schema: {$ref: '#/components/schemas/Trace'}}",
            "    post:",
            "      requestBody: {$ref: '#/components/requestBodies/Upload'}",
            "      responses:",
            "        '200':",
            "          description: ok",
            "          headers:",
            "            Limit: {schema: {$ref: '#/components/schemas/Limit'}}",
            "          content: {application/json: {schema: {$ref: '#/components/schemas/Shared'}}}",
            "      callbacks:",
            "        done:",
            "          '{$request.body#/url}':",
            "            post:",
            "              requestBody:",
            "                content:",
            "                  application/x-www-form-urlencoded: {schema: {$ref: '#/components/schemas/Done'}}",
            "              responses: {'204': {description: ok}}",
            "components:",
            "  requestBodies:",
            "    Upload:",
            "      content: {multipart/form-data: {schema: {$ref: '#/components/schemas/UploadForm'}}}",
            "  schemas:",
            "    UploadForm:",
            "      allOf:",
            "        - {$ref: '#/components/schemas/Shared'}",
            "        - {$ref: '#/components/schemas/OnlyForm'}",
            "        - {type: object, properties: {nested: {$ref: '#/components/schemas/Nested'}}}",
            "    OnlyForm: {type: object, additionalProperties: {$ref: '#/components/schemas/OnlyForm'}}",
            "    Shared: {type: array, items: {$ref: '#/components/schemas/Nested'}}",
            "    Nested: {type: object, properties: {again: {$ref: '#/components/schemas/UploadForm'}}}",
            "    Done: {type: object}",
            "    Trace: {type: string}",
            "    Limit: {type: integer}",
            "");

    private static void assertSameAsUpstream(OpenAPI openAPI) {
        assertEquals(ModelUtils.getSchemasUsedOnlyInFormParam(openAPI), FormSchemas.usedOnlyInForms(openAPI));
    }

    @Test
    @DisplayName("a component is named when a form body reaches it and nothing else does")
    void namesTheSchemasOfForms() {
        final OpenAPI openAPI = new OpenAPIV3Parser().readContents(FORMS).getOpenAPI();
        assertEquals(List.of("OnlyForm", "OnlyForm", "Done"), FormSchemas.usedOnlyInForms(openAPI));
        assertSameAsUpstream(openAPI);
    }

    @Test
    @DisplayName("the answer is the upstream one for the petstore, the matrix and an empty document")
    void answersAsUpstream(@TempDir Path dir) throws IOException {
        final Path matrix = dir.resolve("matrix.json");
        ShapeMatrixGenerator.main(new String[] {"3.1", matrix.toString()});
        assertSameAsUpstream(new OpenAPIV3Parser().read(matrix.toString()));
        assertSameAsUpstream(new OpenAPIV3Parser().read("src/spec/resources/specs/petstore/openapi.yaml"));
        assertEquals(List.of(), FormSchemas.usedOnlyInForms(new OpenAPI()));
    }
}
