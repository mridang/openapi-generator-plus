package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenResponse;

class DecidedErrorsTest {

    private final DecidedErrors errors =
            new DecidedErrors(stem -> stem + "Exception", name -> "file_of_" + name, "OpenAPIException");

    private static CodegenResponse response(String code, @Nullable String model) {
        CodegenResponse response = new CodegenResponse();
        response.code = code;
        response.isModel = model != null;
        response.dataType = model;
        return response;
    }

    private Map<String, Object> add(String path, CodegenResponse... responses) {
        CodegenOperation op = new CodegenOperation();
        op.httpMethod = "GET";
        op.path = path;
        op.responses.addAll(List.of(responses));
        return errors.add(op);
    }

    private static List<?> column(@Nullable Object rows, String key) {
        return ((List<?>) Objects.requireNonNull(rows)).stream().map(row -> ((Map<?, ?>) row).get(key)).collect(Collectors.toList());
    }

    @Test
    void aQualifiedTypeNamesItsClass() {
        assertEquals("ProjectNotFound", DecidedErrors.modelName("\\Pkg\\Models\\ProjectNotFound"));
        assertEquals("ProjectNotFound", DecidedErrors.modelName("ProjectNotFound"));
    }

    @Test
    void anOperationGetsARowPerDeclaredErrorStatus() {
        Map<String, Object> entries =
                add("/a", response("200", "Item"), response("404", "Missing"), response("409", null));
        assertEquals(List.of("404", "409"), column(entries.get("errorResponses"), "status"));
        assertEquals(true, entries.get("hasErrorResponses"));
        assertEquals(List.of("404"), column(entries.get("errorSchemaResponses"), "status"));
        assertEquals(List.of(true), column(entries.get("errorSchemaResponses"), "isLast"));
        assertEquals(true, entries.get("hasErrorSchemaResponses"));
    }

    @Test
    void anOperationWithoutErrorResponsesHasNoRows() {
        Map<String, Object> entries = add("/a", response("200", "Item"));
        assertEquals(false, entries.get("hasErrorResponses"));
        assertEquals(false, entries.get("hasErrorSchemaResponses"));
        assertTrue(errors.schemas().isEmpty());
    }

    @Test
    void theSchemaListCoversEveryOperationAddedSoFar() {
        add("/a", response("404", "Missing"));
        assertEquals(List.of("Missing"), column(errors.schemas(), "schemaName"));
        add("/b", response("409", "Clash"));
        assertEquals(List.of("Missing", "Clash"), column(errors.schemas(), "schemaName"));
    }

    @Test
    void aSchemaUsedUnderTwoStatusesDerivesFromTheirFamily() {
        add("/a", response("404", "Problem"));
        add("/b", response("409", "Problem"));
        assertEquals(List.of(true), column(errors.schemas(), "parentIsClient"));
    }

    @Test
    void aSchemaNamedLikeAStatusHasOneRenamedClassInTheRowAndTheFile() {
        Map<String, Object> entries = add("/a", response("501", "NotImplemented"));
        assertEquals(List.of("NotImplementedModelException"), column(entries.get("errorResponses"), "schemaClassName"));
        assertEquals(List.of("NotImplementedModelException"), column(errors.schemas(), "className"));
        assertEquals(List.of("not_implemented_model_exception"), column(errors.schemas(), "classFilename"));
        assertEquals(List.of("NotImplemented"), column(errors.schemas(), "schemaName"));
    }

    @Test
    void aSchemaNamedLikeTheRootErrorIsRenamed() {
        add("/a", response("400", "OpenAPI"));
        assertEquals(List.of("OpenAPIModelException"), column(errors.schemas(), "className"));
    }

    @Test
    void aSchemaCarriesTheFileNamesTheTemplatesImport() {
        add("/a", response("404", "ProjectMissing"));
        assertEquals(List.of("file_of_ProjectMissing"), column(errors.schemas(), "schemaFilename"));
        assertEquals(List.of("project_missing_exception"), column(errors.schemas(), "classFilename"));
        assertEquals(List.of("project-missing-exception"), column(errors.schemas(), "classKebabFilename"));
        assertEquals(List.of("not_found_exception"), column(errors.schemas(), "parentFilename"));
        assertEquals(List.of("not-found-exception"), column(errors.schemas(), "parentKebabFilename"));
    }
}
