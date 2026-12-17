package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class DecidedOperationViewTest {

    private final CodegenOperation operation = new CodegenOperation();
    private final Map<String, Object> decided = new HashMap<>();
    private final DecidedOperationView view = new DecidedOperationView(operation, decided::get);

    @Test
    void anAccessorReadsItsDecisionWhenItIsAsked() throws ReflectiveOperationException {
        List<Map.Entry<String, String>> rows = List.of(
            Map.entry("opHasMultipleConsumes", "hasMultipleConsumes"),
            Map.entry("opOptionsParamRequired", "optionsParamRequired"),
            Map.entry("opOptionsArgOptional", "optionsArgOptional"),
            Map.entry("opHasOptionsParam", "hasOptionsParam"),
            Map.entry("opRequiredMultipartBody", "requiredMultipartBody"),
            Map.entry("opUploadsBodySource", "uploadsBodySource"),
            Map.entry("opStreamOnly", "streamOnly"),
            Map.entry("opStreamTyped", "streamTyped"),
            Map.entry("opStreamsSse", "streamsSse"),
            Map.entry("opStreamsBinary", "streamsBinary"),
            Map.entry("opStreamsJsonLines", "streamsJsonLines"),
            Map.entry("opStreamRecordSeparated", "streamRecordSeparated"),
            Map.entry("opStreamIsModel", "streamIsModel"),
            Map.entry("opHasPagesMethod", "hasPagesMethod"),
            Map.entry("opHasScopeSummary", "hasScopeSummary"),
            Map.entry("opSecurityNone", "securityNone"),
            Map.entry("opHasSecuritySchemes", "hasSecuritySchemes"),
            Map.entry("opHasMultiple2xx", "hasMultiple2xx"),
            Map.entry("opHasAllOfGroup", "hasAllOfGroup"),
            Map.entry("opHasContentTypeSelector", "hasContentTypeSelector"),
            Map.entry("opHasErrorSchemaResponses", "hasErrorSchemaResponses"),
            Map.entry("opHasErrorResponses", "hasErrorResponses"),
            Map.entry("opHasMediaRangeConsumes", "hasMediaRangeConsumes"),
            Map.entry("opHasOperationExamples", "hasOperationExamples"),
            Map.entry("opHasExposedExtensions", "hasExposedExtensions"),
            Map.entry("opSignatureArgs", "signatureArgs"),
            Map.entry("opSignatureArgsNoServer", "signatureArgsNoServer"),
            Map.entry("opSignatureArgsRequired", "signatureArgsRequired"),
            Map.entry("opResponseSummaries", "responseSummaries"),
            Map.entry("opOperationExamples", "operationExamples"),
            Map.entry("opExposedExtensions", "exposedExtensions"),
            Map.entry("opErrorResponses", "errorResponses"),
            Map.entry("opErrorSchemaResponses", "errorSchemaResponses"),
            Map.entry("opSuccessResponses", "successResponses"),
            Map.entry("opMediaRangePrefixes", "mediaRangePrefixes"),
            Map.entry("opSecurityAlternatives", "securityAlternatives"),
            Map.entry("opSecuritySchemeOrder", "securitySchemeOrder"),
            Map.entry("opRequestWrapperFields", "requestWrapperFields"),
            Map.entry("opContentTypeOptions", "contentTypeOptions"));
        for (Map.Entry<String, String> row : rows) {
            String accessor = row.getKey();
            String key = row.getValue();
            decided.clear();
            assertNull(read(accessor));

            Object value = new Object();
            decided.put(key, value);

            assertSame(value, read(accessor));
        }
    }

    @Test
    void aPagingAccessorReadsItsAnswerFromThePaging() throws ReflectiveOperationException {
        List<Map.Entry<String, String>> rows = List.of(
            Map.entry("pagingHasHasMore", "hasHasMore"),
            Map.entry("pagingUrlPaged", "isUrlPaged"),
            Map.entry("pagingToken", "isToken"),
            Map.entry("pagingBody", "isBody"),
            Map.entry("pagingId", "isId"),
            Map.entry("pagingLink", "isLink"),
            Map.entry("pagingOffset", "isOffset"),
            Map.entry("pagingPage", "isPage"),
            Map.entry("pagingItemsFromBody", "itemsFromBody"));
        for (Map.Entry<String, String> row : rows) {
            String accessor = row.getKey();
            String key = row.getValue();
            decided.clear();
            assertNull(read(accessor));

            Object value = new Object();
            Map<String, Object> pagination = Map.of(key, value);
            decided.put("pagination", pagination);

            assertSame(value, read(accessor));
            assertSame(pagination, view.pagingOf());
        }
    }

    @Test
    void readsTheFlagsOfTheOperation() {
        assertFalse(view.opDeprecated());
        assertFalse(view.opFormFields());
        assertFalse(view.opAuthMethods());

        operation.isDeprecated = true;
        operation.formParams.add(new CodegenParameter());
        operation.hasAuthMethods = true;

        assertTrue(view.opDeprecated());
        assertTrue(view.opFormFields());
        assertTrue(view.opAuthMethods());
    }

    @Test
    void readsTheValuesOfTheOperation() {
        assertNull(view.opReturns());
        assertNull(view.opBodyParameter());
        assertNull(view.opIdAsWritten());

        operation.returnType = "Widget";
        operation.bodyParam = new CodegenParameter();
        operation.operationIdOriginal = "get-widget";

        assertEquals("Widget", view.opReturns());
        assertSame(operation.bodyParam, view.opBodyParameter());
        assertEquals("get-widget", view.opIdAsWritten());
    }

    @Test
    void writesDocumentationTheWayTheLanguageSpellsIt() {
        view.withDocSpelling(text -> "p:" + text, text -> "b:" + text);
        operation.summary = "Get";
        decided.put("scopesNote", "read");
        decided.put("responseSummaries", List.of("200 ok", "404 gone"));

        assertEquals("p:Get", view.opSummaryDoc());
        assertEquals("b:read", view.opScopesNoteDoc());
        assertEquals(List.of("p:200 ok", "p:404 gone"), view.opResponseSummaryDocs());
    }

    @Test
    void writesThePathTemplateTheWayTheLanguageSpellsIt() {
        operation.path = "/pets/{id}";

        assertEquals("<</pets/{id}>>", view.withCodeSpelling(path -> "<<" + path + ">>").opUrlTemplate());
    }

    @Test
    void tellsAMultipartBody() {
        assertFalse(view.opMultipart());
        operation.isMultipart = true;
        assertTrue(view.opMultipart());
    }

    private Object read(String accessor) throws ReflectiveOperationException {
        return DecidedOperationView.class.getMethod(accessor).invoke(view);
    }
}
