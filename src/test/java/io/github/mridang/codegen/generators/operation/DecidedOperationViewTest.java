package io.github.mridang.codegen.generators.operation;

import com.samskivert.mustache.Mustache;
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

        operation.isDeprecated = true;
        operation.formParams.add(new CodegenParameter());

        assertTrue(view.opDeprecated());
        assertTrue(view.opFormFields());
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

        assertEquals("<</pets/{id}>>", view.withLiteralSpelling(path -> "<<" + path + ">>").opUrlTemplate());
    }

    private Object read(String accessor) throws ReflectiveOperationException {
        return DecidedOperationView.class.getMethod(accessor).invoke(view);
    }

  @Test
  void anOperationWithoutAReturnTypePrintsTheWordForNothing() {
    assertFalse(view.callReturns());
    assertEquals("void", view.callReturnOrVoid());
    assertEquals("Void", view.callReturnOrBoxedVoid());
    assertEquals("Unit", view.callReturnOrUnit());
    assertEquals("object?", view.callReturnOrObject());
    assertEquals("None", view.callReturnOrNone());
  }

  @Test
  void anOperationWithAReturnTypePrintsIt() {
    operation.returnType = "Item";
    assertTrue(view.callReturns());
    assertEquals("Item", view.callReturnOrVoid());
    assertEquals("Item", view.callReturnOrBoxedVoid());
    assertEquals("Item", view.callReturnOrUnit());
    assertEquals("Item", view.callReturnOrObject());
    assertEquals("Item", view.callReturnOrNone());
  }

  @Test
  void theContentTypeArgumentIsOneItemOnlyWhenTheCallerChoosesIt() {
    assertEquals(0, view.callContentTypeArguments().size());
    operation.vendorExtensions.put("hasMultipleConsumes", false);
    assertEquals(0, view.callContentTypeArguments().size());
    operation.vendorExtensions.put("hasMultipleConsumes", true);
    assertEquals(1, view.callContentTypeArguments().size());
  }

  @Test
  void theSpecOperationIdFallsBackToTheGeneratedOne() {
    operation.operationId = "listItems";
    assertEquals("listItems", view.callSpecOperationId());
    operation.operationIdOriginal = "";
    assertEquals("listItems", view.callSpecOperationId());
    operation.operationIdOriginal = "list_items";
    assertEquals("list_items", view.callSpecOperationId());
  }

  @Test
  void theOperationIdIsWrittenTheWayTheLanguageEscapesALiteral() {
    operation.operationId = "listItems";
    assertEquals("<listItems>", view.withLiteralSpelling(text -> "<" + text + ">").opIdLiteral());
    operation.operationIdOriginal = "list_items";
    assertEquals("<list_items>", view.opIdLiteral());
  }

  @Test
  void settingsArePassedWhetherTheOptionsAreOptionalOrRequired() {
    assertFalse(view.callPassesSettings());
    decided.put("optionsArgOptional", true);
    assertTrue(view.callPassesSettings());
    assertTrue(view.callOptionsOptional());
    decided.put("optionsArgOptional", false);
    decided.put("optionsParamRequired", true);
    assertTrue(view.callPassesSettings());
    assertTrue(view.callOptionsRequired());
  }

  @Test
  void flagsReadTheDecoratorThatDecidesThem() {
    decided.put("streamOnly", true);
    decided.put("securityNone", true);
    decided.put("hasMultipleConsumes", true);
    assertTrue(view.callStreamOnly());
    assertTrue(view.callAnonymous());
    assertTrue(view.callSelectsContentType());
    assertFalse(view.callStreamsBinary());
    assertFalse(view.callNamesSchemes());
  }

  @Test
  void theViewSeesWhatIsDecidedAfterItWasBuilt() {
    operation.isDeprecated = true;
    decided.put("cancellationLeadComma", true);
    assertTrue(view.callDeprecated());
    assertTrue(view.callCommaBeforeCancellation());
  }

  @Test
  void theContentTypeChoiceIsTheOneTheLanguageMarked() {
    operation.vendorExtensions.put("hasMultipleConsumes", true);
    assertEquals(true, view.callContentTypeChoice());
  }

  @Test
  void argumentsKeepTheirEntriesAndAnswerTheirRole() {
    final Map<String, Object> options = new HashMap<>();
    options.put("paramName", "options");
    options.put("dataType", "ListItemsOptions");
    options.put("nullable", true);
    options.put("isOptions", true);
    decided.put("signatureArgs", List.of(options));

    final DecidedOperationView.Argument argument = view.callSignature().get(0);
    assertEquals("options", argument.get("paramName"));
    assertEquals("ListItemsOptions", argument.get("dataType"));
    assertTrue(argument.argOptions());
    assertFalse(argument.argBody());
    assertFalse(argument.argPath());
    assertFalse(argument.argServer());
    assertFalse(argument.argUntypedMixed());
  }

  @Test
  void theBodyIsTheBodyParameterOfTheOperation() {
    assertNull(view.callBody());
    operation.bodyParam = new CodegenParameter();
    assertEquals(operation.bodyParam, view.callBody());
  }

  @Test
  void anAbsentListIsEmpty() {
    assertTrue(view.callSignatureNoServer().isEmpty());
    assertTrue(view.callSignatureNoServerNoOptions().isEmpty());
    assertTrue(view.callArgumentsNullServer().isEmpty());
  }

  @Test
  void aTemplateReadsTheViewThroughTheOperation() {
    final Map<String, Object> path = new HashMap<>();
    path.put("paramName", "id");
    path.put("isPath", true);
    final Map<String, Object> body = new HashMap<>();
    body.put("paramName", "payload");
    body.put("isBody", true);
    body.put("untypedMixed", true);
    decided.put("signatureArgs", List.of(path, body));
    operation.vendorExtensions.put("decided", view);

    final String printed =
        Mustache.compiler()
            .compile(
                "{{#vendorExtensions.decided.callSignature}}{{^-first}}, {{/-first}}"
                    + "{{paramName}}{{#argPath}}!{{/argPath}}{{#argUntypedMixed}}?{{/argUntypedMixed}}"
                    + "{{/vendorExtensions.decided.callSignature}}")
            .execute(operation);
    assertEquals("id!, payload?", printed);
  }

    @Test
    void theFirstRequiredFormFieldNamesTheRefusalOfAnEmptyForm() {
        assertEquals("", view.opRequiredFormMessage());
        for (final String name : List.of("note", "file", "label")) {
            final CodegenParameter field = new CodegenParameter();
            field.baseName = name;
            field.required = !"note".equals(name);
            field.vendorExtensions.put("op", Map.of(DecidedParameter.CALL_NAME, "A.b"));
            field.vendorExtensions.put("decided", DecidedParameter.of(field, null, "x", false));
            operation.formParams.add(field);
        }
        assertEquals("Missing the required parameter 'file' when calling A.b", view.opRequiredFormMessage());
    }
}
