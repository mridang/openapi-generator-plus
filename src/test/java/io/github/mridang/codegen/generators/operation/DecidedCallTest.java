package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.samskivert.mustache.Mustache;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class DecidedCallTest {

  private final CodegenOperation operation = new CodegenOperation();
  private final Map<String, Object> decorators = new HashMap<>();
  private final DecidedCall call = DecidedCall.of(operation, decorators);

  @Test
  void anOperationWithoutAReturnTypePrintsTheWordForNothing() {
    assertFalse(call.callReturns());
    assertEquals("void", call.callReturnOrVoid());
    assertEquals("Void", call.callReturnOrBoxedVoid());
    assertEquals("Unit", call.callReturnOrUnit());
    assertEquals("object?", call.callReturnOrObject());
    assertEquals("None", call.callReturnOrNone());
  }

  @Test
  void anOperationWithAReturnTypePrintsIt() {
    operation.returnType = "Item";
    assertTrue(call.callReturns());
    assertEquals("Item", call.callReturnOrVoid());
    assertEquals("Item", call.callReturnOrBoxedVoid());
    assertEquals("Item", call.callReturnOrUnit());
    assertEquals("Item", call.callReturnOrObject());
    assertEquals("Item", call.callReturnOrNone());
  }

  @Test
  void theSpecOperationIdFallsBackToTheGeneratedOne() {
    operation.operationId = "listItems";
    assertEquals("listItems", call.callSpecOperationId());
    operation.operationIdOriginal = "";
    assertEquals("listItems", call.callSpecOperationId());
    operation.operationIdOriginal = "list_items";
    assertEquals("list_items", call.callSpecOperationId());
  }

  @Test
  void settingsArePassedWhetherTheOptionsAreOptionalOrRequired() {
    assertFalse(call.callPassesSettings());
    decorators.put("optionsArgOptional", true);
    assertTrue(call.callPassesSettings());
    assertTrue(call.callOptionsOptional());
    decorators.put("optionsArgOptional", false);
    decorators.put("optionsParamRequired", true);
    assertTrue(call.callPassesSettings());
    assertTrue(call.callOptionsRequired());
  }

  @Test
  void flagsReadTheDecoratorThatDecidesThem() {
    decorators.put("streamOnly", true);
    decorators.put("securityNone", true);
    decorators.put("hasMultipleConsumes", true);
    assertTrue(call.callStreamOnly());
    assertTrue(call.callAnonymous());
    assertTrue(call.callSelectsContentType());
    assertFalse(call.callStreamsBinary());
    assertFalse(call.callNamesSchemes());
  }

  @Test
  void theViewSeesWhatIsDecidedAfterItWasBuilt() {
    operation.isDeprecated = true;
    decorators.put("cancellationLeadComma", true);
    assertTrue(call.callDeprecated());
    assertTrue(call.callCommaBeforeCancellation());
  }

  @Test
  void theContentTypeChoiceIsTheOneTheLanguageMarked() {
    operation.vendorExtensions.put("hasMultipleConsumes", true);
    assertEquals(true, call.callContentTypeChoice());
  }

  @Test
  void argumentsKeepTheirEntriesAndAnswerTheirRole() {
    final Map<String, Object> options = new HashMap<>();
    options.put("paramName", "options");
    options.put("dataType", "ListItemsOptions");
    options.put("nullable", true);
    options.put("isOptions", true);
    decorators.put("signatureArgs", List.of(options));

    final DecidedCall.Argument argument = call.callSignature().get(0);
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
    assertNull(call.callBody());
    operation.bodyParam = new CodegenParameter();
    assertEquals(operation.bodyParam, call.callBody());
  }

  @Test
  void anAbsentListIsEmpty() {
    assertTrue(call.callSignatureNoServer().isEmpty());
    assertTrue(call.callSignatureNoServerNoOptions().isEmpty());
    assertTrue(call.callArgumentsNullServer().isEmpty());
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
    decorators.put("signatureArgs", List.of(path, body));
    operation.vendorExtensions.put("decidedCall", call);

    final String printed =
        Mustache.compiler()
            .compile(
                "{{#vendorExtensions.decidedCall.callSignature}}{{^-first}}, {{/-first}}"
                    + "{{paramName}}{{#argPath}}!{{/argPath}}{{#argUntypedMixed}}?{{/argUntypedMixed}}"
                    + "{{/vendorExtensions.decidedCall.callSignature}}")
            .execute(operation);
    assertEquals("id!, payload?", printed);
  }

  @Test
  void theStarsOfADocstringAreEscaped() {
    operation.summary = "a * b";
    decorators.put("responseSummaries", List.of("200: *ok*"));
    assertEquals("a \\\\* b", call.callSummaryDocstring());
    assertEquals(List.of("200: \\\\*ok\\\\*"), call.callResponseDocstrings());
    assertNull(call.callNotesDocstring());
    operation.notes = "n";
    assertEquals("n", call.callNotesDocstring());
  }
}
