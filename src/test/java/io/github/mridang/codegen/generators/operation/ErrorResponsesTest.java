package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.model.CodeNames;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;

/** Covers how declared error responses map to status classes and schema classes. */
class ErrorResponsesTest {

    private static ErrorResponses.Declared d(String status, @Nullable String model) {
        return new ErrorResponses.Declared(status, model);
    }

    @Test
    void everyKnownStatusHasItsOwnStem() {
        assertEquals("NotFound", ErrorResponses.statusStem("404"));
        assertEquals("PaymentRequired", ErrorResponses.statusStem("402"));
        assertEquals("MethodNotAllowed", ErrorResponses.statusStem("405"));
        assertEquals("RequestTimeout", ErrorResponses.statusStem("408"));
        assertEquals("Gone", ErrorResponses.statusStem("410"));
        assertEquals("PayloadTooLarge", ErrorResponses.statusStem("413"));
        assertEquals("UnsupportedMediaType", ErrorResponses.statusStem("415"));
        assertEquals("Locked", ErrorResponses.statusStem("423"));
        assertEquals("NotImplemented", ErrorResponses.statusStem("501"));
        assertEquals("BadGateway", ErrorResponses.statusStem("502"));
        assertEquals("ServiceUnavailable", ErrorResponses.statusStem("503"));
        assertEquals("GatewayTimeout", ErrorResponses.statusStem("504"));
    }

    @Test
    void unknownStatusesAndRangesFallBackToTheFamily() {
        assertEquals("Client", ErrorResponses.statusStem("418"));
        assertEquals("Client", ErrorResponses.statusStem("4XX"));
        assertEquals("Client", ErrorResponses.statusStem("4xx"));
        assertEquals("Server", ErrorResponses.statusStem("599"));
        assertEquals("Server", ErrorResponses.statusStem("5XX"));
        assertEquals("Api", ErrorResponses.statusStem("default"));
        assertEquals("Api", ErrorResponses.statusStem("0"));
    }

    @Test
    void parentsFollowTheFamilies() {
        assertEquals("Client", ErrorResponses.parentStem("NotFound"));
        assertEquals("Client", ErrorResponses.parentStem("Locked"));
        assertEquals("Server", ErrorResponses.parentStem("BadGateway"));
        assertEquals("Server", ErrorResponses.parentStem("InternalServerError"));
        assertEquals("Api", ErrorResponses.parentStem("Client"));
        assertEquals("Api", ErrorResponses.parentStem("Server"));
        assertEquals("Api", ErrorResponses.parentStem("Api"));
    }

    @Test
    void commonStemIsTheLowestSharedAncestor() {
        assertEquals("Conflict", ErrorResponses.commonStem(List.of("Conflict", "Conflict")));
        assertEquals("Client", ErrorResponses.commonStem(List.of("Conflict", "Locked")));
        assertEquals("Client", ErrorResponses.commonStem(List.of("NotFound", "Client")));
        assertEquals("Api", ErrorResponses.commonStem(List.of("NotFound", "BadGateway")));
        assertEquals("Api", ErrorResponses.commonStem(List.of("Client", "Api")));
        assertEquals("Api", ErrorResponses.commonStem(List.of()));
    }

    @Test
    void classNamesCarryTheLanguageSuffix() {
        assertEquals("NotFoundException", CodeNames.defaultStatusClassName("NotFound", "Exception"));
        assertEquals(
                "InternalServerErrorException",
                CodeNames.defaultStatusClassName("InternalServerError", "Exception"));
        assertEquals("ApiException", CodeNames.defaultStatusClassName("Api", CodeNames.ERROR_SUFFIX));
        assertEquals(
                "ProjectNotFoundException",
                CodeNames.schemaErrorClassName(
                        "ProjectNotFound", "Exception", ErrorResponses.sdkErrorClassNames("Exception")));
        for (String model : List.of("NotImplemented", "TooManyRequests", "Network", "Serialization", "Stream")) {
            assertEquals(
                    model + "ModelException",
                    CodeNames.schemaErrorClassName(model, "Exception", ErrorResponses.sdkErrorClassNames("Exception")));
        }
    }

    @Test
    void aResponseWithASchemaRaisesTheSchemaClassAndHasOneSchemaBody() {
        Map<String, Object> row = ErrorResponses.operationRows(
                        List.of(new ErrorResponses.Declared("404", "Problem")),
                        "Error",
                        stem -> stem + "Error")
                .get(0);
        assertEquals("ProblemError", row.get("raisedClassName"));
        assertEquals(List.of("Problem"), row.get("schemaBodies"));
    }

    @Test
    void aResponseWithoutASchemaRaisesTheStatusClassAndHasNoSchemaBody() {
        Map<String, Object> row = ErrorResponses.operationRows(
                        List.of(new ErrorResponses.Declared("404", null)),
                        "Error",
                        stem -> stem + "Error")
                .get(0);
        assertEquals("NotFoundError", row.get("raisedClassName"));
        assertEquals(List.of(), row.get("schemaBodies"));
    }

    @Test
    void aSchemaListsItsStatusesAndSaysWhetherItsParentIsImportedOrAFamily() {
        final List<Map<String, Object>> schemas = ErrorResponses.distinctSchemas(
                List.of(ErrorResponses.operationRows(
                        List.of(d("409", "Clash"), d("423", "Clash"), d("404", "Missing"), d("default", "Fallback")),
                        "Error",
                        stem -> stem + "Error")),
                "Error",
                stem -> stem + "Error");
        assertEquals("409, 423", schemas.get(0).get("statusList"));
        assertEquals(List.of(true), schemas.get(0).get("parentImportBlocks"));
        assertEquals(List.of(true), schemas.get(0).get("familyParents"));
        assertEquals(List.of(), schemas.get(1).get("familyParents"));
        assertEquals(List.of(), schemas.get(2).get("parentImportBlocks"));
    }

    @Test
    void successAndRedirectResponsesAreNotErrors() {
        assertFalse(ErrorResponses.isErrorStatus("200"));
        assertFalse(ErrorResponses.isErrorStatus("2XX"));
        assertFalse(ErrorResponses.isErrorStatus("302"));
        assertTrue(ErrorResponses.isErrorStatus("404"));
        assertTrue(ErrorResponses.isErrorStatus("5XX"));
        assertTrue(ErrorResponses.isErrorStatus("default"));
        assertTrue(ErrorResponses.isErrorStatus("0"));
    }

    @Test
    void operationRowsKeepDeclaredOrderWithTheDefaultLast() {
        final List<Map<String, Object>> rows =
                ErrorResponses.operationRows(
                        List.of(
                                d("default", "Fallback"),
                                d("200", "Ok"),
                                d("404", "Missing"),
                                d("4XX", null),
                                d("404", "Ignored")),
                        "Exception");
        assertEquals(3, rows.size());
        assertEquals("404", rows.get(0).get("status"));
        assertEquals("Missing", rows.get(0).get("schemaName"));
        assertEquals("MissingException", rows.get(0).get("schemaClassName"));
        assertEquals("NotFoundException", rows.get(0).get("statusClassName"));
        assertEquals(true, rows.get(0).get("isFirst"));
        assertEquals("4XX", rows.get(1).get("status"));
        assertEquals(true, rows.get(1).get("isRange"));
        assertEquals(false, rows.get(1).get("hasSchema"));
        assertNull(rows.get(1).get("schemaName"));
        assertEquals("ClientException", rows.get(1).get("statusClassName"));
        assertEquals("default", rows.get(2).get("status"));
        assertEquals(true, rows.get(2).get("isDefault"));
        assertEquals("ApiException", rows.get(2).get("statusClassName"));
        assertEquals(true, rows.get(2).get("isLast"));
    }

    @Test
    void anOperationWithoutErrorsHasNoRows() {
        assertTrue(ErrorResponses.operationRows(List.of(d("200", "Ok")), CodeNames.ERROR_SUFFIX).isEmpty());
    }

    @Test
    void distinctSchemasMergeStatusesAndPickTheCommonParent() {
        final List<Map<String, Object>> first =
                ErrorResponses.operationRows(
                        List.of(d("404", "ProjectGone"), d("409", "State"), d("423", "State")),
                        "Exception");
        final List<Map<String, Object>> second =
                ErrorResponses.operationRows(
                        List.of(d("404", "MemberGone"), d("default", "Other")), "Exception");
        final List<Map<String, Object>> schemas =
                ErrorResponses.distinctSchemas(List.of(first, second), "Exception");
        assertEquals(4, schemas.size());
        assertEquals("ProjectGone", schemas.get(0).get("schemaName"));
        assertEquals("ProjectGoneException", schemas.get(0).get("className"));
        assertEquals("NotFoundException", schemas.get(0).get("parentClassName"));
        assertEquals("State", schemas.get(1).get("schemaName"));
        assertEquals(List.of("409", "423"), schemas.get(1).get("statuses"));
        assertEquals("409, 423", schemas.get(1).get("statusList"));
        assertEquals(true, schemas.get(1).get("hasMultipleStatuses"));
        assertEquals("ClientException", schemas.get(1).get("parentClassName"));
        assertEquals("NotFoundException", schemas.get(2).get("parentClassName"));
        assertEquals("ApiException", schemas.get(3).get("parentClassName"));
        assertEquals(true, schemas.get(3).get("isLast"));
    }

    @Test
    void aSchemaSharedByTwoOperationsAppearsOnce() {
        final List<Map<String, Object>> a =
                ErrorResponses.operationRows(List.of(d("404", "Shared")), CodeNames.ERROR_SUFFIX);
        final List<Map<String, Object>> b =
                ErrorResponses.operationRows(List.of(d("404", "Shared")), CodeNames.ERROR_SUFFIX);
        assertEquals(1, ErrorResponses.distinctSchemas(List.of(a, b), CodeNames.ERROR_SUFFIX).size());
    }

    @Test
    void sampleStatusIsAConcreteStatusForEveryKey() {
        assertEquals(404, ErrorResponses.sampleStatus("404"));
        assertEquals(400, ErrorResponses.sampleStatus("4XX"));
        assertEquals(500, ErrorResponses.sampleStatus("5XX"));
        assertEquals(400, ErrorResponses.sampleStatus("default"));
    }

    @Test
    void aSchemaDeclaredUnderAFamilyOrSeveralStatusesTakesAStatusArgument() {
        final List<Map<String, Object>> schemas =
                ErrorResponses.distinctSchemas(
                        List.of(
                                ErrorResponses.operationRows(
                                        List.of(d("404", "Gone"), d("4XX", "Wide"), d("default", "Other")),
                                        CodeNames.ERROR_SUFFIX)),
                        CodeNames.ERROR_SUFFIX);
        assertEquals(false, schemas.get(0).get("parentIsFamily"));
        assertEquals(true, schemas.get(1).get("parentIsFamily"));
        assertEquals(List.of(), schemas.get(0).get("familyParents"));
        assertEquals(List.of(true), schemas.get(1).get("familyParents"));
        assertEquals(true, schemas.get(2).get("parentIsFamily"));
        assertEquals(404, schemas.get(0).get("sampleStatus"));
    }

    @Test
    void aSchemaListsTheTypesAboveItUpToTheBaseType() {
        final List<Map<String, Object>> schemas =
                ErrorResponses.distinctSchemas(
                        List.of(
                                ErrorResponses.operationRows(
                                        List.of(d("404", "Gone"), d("5XX", "Down"), d("default", "Other")),
                                        CodeNames.ERROR_SUFFIX)),
                        CodeNames.ERROR_SUFFIX);
        assertEquals(List.of("NotFoundException", "ClientException", "ApiException"), schemas.get(0).get("ancestorClassNames"));
        assertEquals(List.of("ServerException", "ApiException"), schemas.get(1).get("ancestorClassNames"));
        assertEquals(List.of("ApiException"), schemas.get(2).get("ancestorClassNames"));
    }

    @Test
    void aSchemaSaysWhichFamilyItsParentStatusClassBelongsTo() {
        final List<Map<String, Object>> schemas =
                ErrorResponses.distinctSchemas(
                        List.of(
                                ErrorResponses.operationRows(
                                        List.of(
                                                d("404", "Gone"),
                                                d("503", "Down"),
                                                d("4XX", "Wide"),
                                                d("5XX", "Broken"),
                                                d("default", "Other")),
                                        CodeNames.ERROR_SUFFIX)),
                        CodeNames.ERROR_SUFFIX);
        assertEquals(true, schemas.get(0).get("parentUnderClient"));
        assertEquals(false, schemas.get(0).get("parentUnderServer"));
        assertEquals(true, schemas.get(1).get("parentUnderServer"));
        assertEquals(true, schemas.get(2).get("parentIsClient"));
        assertEquals(true, schemas.get(3).get("parentIsServer"));
        assertEquals(true, schemas.get(4).get("parentIsApi"));
        assertEquals(false, schemas.get(4).get("parentUnderClient"));
    }
}
