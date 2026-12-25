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

    /** Writes a text in quotes and no text as {@code null}. */
    private static String literal(@Nullable String text) {
        return text == null ? "null" : "'" + text + "'";
    }

    private final DecidedErrors errors =
            new DecidedErrors(stem -> stem + "Exception", name -> "file_of_" + name, "OpenAPIException", DecidedErrorsTest::literal);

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
    void aResponseWithASchemaOrADescriptionHasABuilder() {
        CodegenResponse described = response("409", null);
        described.vendorExtensions.put(ErrorMessages.DESCRIPTION, "It is taken");
        Map<String, Object> entries = add("/a", response("404", "Missing"), described, response("500", null));
        Object builders = entries.get("errorBuilders");
        assertEquals(true, entries.get("hasErrorBuilders"));
        assertEquals(List.of("404", "409"), column(builders, "status"));
        assertEquals(List.of("MissingException", "ApiException"), column(builders, "builderClassName"));
        assertEquals(List.of("null", "'It is taken'"), column(builders, "descriptionLiteral"));
        assertEquals(List.of(",", ""), column(builders, "comma"));
    }

    @Test
    void aDescriptionIsTheTextItIsWithoutAWriterOfLiterals() {
        CodegenOperation op = new CodegenOperation();
        op.httpMethod = "GET";
        op.path = "/a";
        CodegenResponse described = response("409", null);
        described.vendorExtensions.put(ErrorMessages.DESCRIPTION, "It is taken");
        op.responses.add(described);
        DecidedErrors plain =
                new DecidedErrors(stem -> stem + "Exception", name -> "file_of_" + name, "OpenAPIException");
        assertEquals(List.of("It is taken"), column(plain.add(op).get("errorBuilders"), "descriptionLiteral"));
    }

    @Test
    void theMarkedPropertyOfASchemaIsOnItsRow() {
        CodegenResponse marked = response("404", "Missing");
        marked.vendorExtensions.put(ErrorMessages.MARKED_FIELD, "reason");
        add("/a", marked, response("409", "Clash"));
        assertEquals(List.of("'reason'", "null"), column(errors.schemas(), "messageFieldLiteral"));
        assertEquals(List.of("reason"), column(errors.markedSchemas(), "messageField"));
        assertEquals(List.of("MissingException"), column(errors.markedSchemas(), "className"));
    }

    @Test
    void aMarkedPropertyThatIsReadAnywayNeedsNoTestOfItsOwn() {
        CodegenResponse marked = response("404", "Missing");
        marked.vendorExtensions.put(ErrorMessages.MARKED_FIELD, "detail");
        add("/a", marked);
        assertTrue(errors.markedSchemas().isEmpty());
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

    @Test
    void anOperationWhoseErrorSchemasAreKnownLeavesTheSchemaListAsItIs() {
        java.util.concurrent.atomic.AtomicInteger named = new java.util.concurrent.atomic.AtomicInteger();
        DecidedErrors counted = new DecidedErrors(
                stem -> stem + "Exception",
                name -> {
                    named.incrementAndGet();
                    return "file_of_" + name;
                },
                "OpenAPIException",
                DecidedErrorsTest::literal);
        List<Map<String, Object>> first = null;
        for (int i = 0; i < 50; i++) {
            CodegenOperation op = new CodegenOperation();
            op.httpMethod = "GET";
            op.path = "/p" + i;
            op.responses.add(response("404", "Missing"));
            counted.add(op);
            if (first == null) {
                first = counted.schemas();
            }
        }
        assertEquals(1, named.get());
        assertTrue(first == counted.schemas());
    }

    @Test
    void aNewStatusOfAKnownSchemaRebuildsTheSchemaList() {
        add("/a", response("409", "Problem"));
        assertEquals(List.of(false), column(errors.schemas(), "hasMultipleStatuses"));
        add("/b", response("423", "Problem"));
        assertEquals(List.of(true), column(errors.schemas(), "hasMultipleStatuses"));
        assertEquals(List.of("Client"), column(errors.schemas(), "parentStem"));
    }

    @Test
    void anOperationAddedAgainReplacesItsRowsInTheSchemaList() {
        add("/a", response("404", "Missing"));
        add("/b", response("409", "Clash"));
        add("/a", response("404", "Gone"));
        assertEquals(List.of("Gone", "Clash"), column(errors.schemas(), "schemaName"));
        assertEquals(List.of(true, false), column(errors.schemas(), "isFirst"));
    }

    @Test
    void anOperationAddedAgainAsItWasLeavesTheSchemaListAsItIs() {
        add("/a", response("404", "Missing"));
        add("/b", response("409", "Clash"));
        List<Map<String, Object>> before = errors.schemas();
        add("/a", response("404", "Missing"));
        assertTrue(before == errors.schemas());
        add("/a", response("410", "Missing"));
        assertEquals(List.of("Missing", "Clash"), column(errors.schemas(), "schemaName"));
        assertEquals(List.of(false, false), column(errors.schemas(), "hasMultipleStatuses"));
    }

    @Test
    void aListGrownByOneOperationAtATimeIsTheListOfAllOfThemAtOnce() {
        final String[][] declared = {
            {"404", "Missing"}, {"409", "Clash"}, {"423", "Missing"}, {"500", "Broken"}, {"404", "Clash"},
            {"default", "Problem"}, {"4XX", "Broken"}, {"409", "Missing"},
        };
        for (int i = 0; i < declared.length; i++) {
            add("/p" + i, response(declared[i][0], declared[i][1]), response("410", "Also" + i % 3));
        }
        final DecidedErrors rebuilt =
                new DecidedErrors(stem -> stem + "Exception", name -> "file_of_" + name, "OpenAPIException", DecidedErrorsTest::literal);
        final CodegenOperation first = new CodegenOperation();
        first.httpMethod = "GET";
        first.path = "/p0";
        first.responses.add(response("400", "Replaced"));
        rebuilt.add(first);
        // Adding an operation again with other schemas builds the whole list anew.
        for (int i = 0; i < declared.length; i++) {
            final CodegenOperation op = new CodegenOperation();
            op.httpMethod = "GET";
            op.path = "/p" + i;
            op.responses.add(response(declared[i][0], declared[i][1]));
            op.responses.add(response("410", "Also" + i % 3));
            rebuilt.add(op);
        }
        assertEquals(rebuilt.schemas(), errors.schemas());
        assertEquals(1, column(errors.schemas(), "isLast").stream().filter(Boolean.TRUE::equals).count());
    }

    @Test
    void aListThatWasHandedOutKeepsItsLastEntryLast() {
        add("/a", response("404", "Missing"));
        final List<Map<String, Object>> handedOut = errors.schemas();
        add("/b", response("409", "Clash"));
        assertEquals(List.of(true), column(handedOut, "isLast"));
        assertEquals(List.of(false, true), column(errors.schemas(), "isLast"));
    }
}
