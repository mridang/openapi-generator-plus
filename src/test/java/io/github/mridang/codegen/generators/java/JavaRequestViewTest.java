package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class JavaRequestViewTest {

    private final CodegenOperation operation = new CodegenOperation();
    private final JavaRequestView view = new JavaRequestView(operation);

    private static CodegenParameter parameter(boolean required, String type) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.required = required;
        parameter.dataType = type;
        parameter.isString = "String".equals(type);
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, "String", "getIt", false));
        return parameter;
    }

    @Test
    void onlyRequiredParametersAreCheckedAndStringsAreCheckedForEmptiness() {
        final CodegenParameter text = parameter(true, "String");
        final CodegenParameter other = parameter(true, "int");
        operation.headerParams = List.of(text, parameter(false, "String"), other);
        assertEquals(List.of(Map.of("stringCheck", List.of(text)), Map.of("plainCheck", List.of(other))),
                view.headerChecks());
        operation.pathParams = List.of(text);
        operation.formParams = List.of(other);
        operation.cookieParams = List.of(other);
        operation.queryParams = List.of(text);
        assertEquals(1, view.pathChecks().size());
        assertEquals(1, view.formChecks().size());
        assertEquals(1, view.cookieChecks().size());
        assertEquals(1, view.queryChecks().size());
    }

    @Test
    void theBodyIsCheckedWhenItIsRequired() {
        assertEquals(List.of(), view.bodyChecks());
        operation.bodyParam = parameter(true, "String");
        assertEquals(List.of(operation.bodyParam), view.bodyChecks());
        operation.bodyParam.required = false;
        assertEquals(List.of(), view.bodyChecks());
    }

    @Test
    void aPathIsALiteralUntilItHasParameters() {
        operation.path = "/pets";
        operation.vendorExtensions.put("decided", new DecidedOperationView(operation, key -> null));
        assertEquals(" = \"/pets\";", view.literalPathAssignment());
        assertEquals(List.of(), view.when().getOrDefault("templatedPath", java.util.List.of()));
        final CodegenParameter id = parameter(true, "String");
        operation.pathParams = List.of(id);
        assertEquals("", view.literalPathAssignment());
        assertEquals(List.of(true), view.when().getOrDefault("templatedPath", java.util.List.of()));
        assertEquals(
                List.of(Map.of("styledValue", List.of(id), "pathPlaceholder", "\"{\" + \"\" + \"}\"")),
                view.pathValues());
    }

    @Test
    void aPathPlaceholderIsTheWireNameInBraces() {
        final CodegenParameter id = parameter(true, "String");
        id.vendorExtensions.put("wireLiteral", "petId");
        operation.pathParams = List.of(id);
        assertEquals("\"{\" + \"petId\" + \"}\"", view.pathValues().get(0).get("pathPlaceholder"));
    }

    @Test
    void aCookieNamesItsVariablesAndThePairItAddsToTheHeader() {
        final CodegenParameter session = parameter(false, "String");
        session.paramName = "session";
        session.vendorExtensions.put("wireLiteral", "sid");
        operation.cookieParams = List.of(session);
        final Map<String, Object> cookie = view.cookieValues().get(0);
        assertEquals("sessionCookiePairs", cookie.get("cookiePairsName"));
        assertEquals("sessionCookieValue", cookie.get("cookieValueName"));
        assertEquals("\"sid=\" + sessionCookieValue", cookie.get("cookieAssignment"));
    }

    @Test
    void headersAndCookiesAreSortedByHowTheirValueIsWritten() {
        final CodegenParameter plain = parameter(false, "String");
        operation.headerParams = List.of(plain);
        operation.cookieParams = List.of(plain);
        assertEquals(List.of(Map.of("styledHeader", List.of(plain))), view.headerValues());
        assertEquals(1, view.cookieValues().size());
        assertEquals(List.of(true), view.when().getOrDefault("getHasCookieParams", List.of()));
    }

    @Test
    void aQueryParameterIsUnderExactlyOneCase() {
        final CodegenParameter plain = parameter(false, "String");
        operation.queryParams = List.of(plain);
        assertEquals(1, view.queryValues().size());
        assertEquals(1, view.queryValues().get(0).size());
    }

    @Test
    void aFormFieldSaysWhetherItIsRequired() {
        assertEquals(List.of(), view.formValues());
        final CodegenParameter needed = parameter(true, "String");
        final CodegenParameter spare = parameter(false, "String");
        operation.formParams = List.of(needed, spare);
        final List<Map<String, Object>> fields = view.formValues();
        assertEquals(1, fields.get(0).keySet().stream().filter(k -> k.startsWith("required")).count());
        assertEquals(1, fields.get(1).keySet().stream().filter(k -> k.startsWith("optional")).count());
        assertEquals(List.of(true), view.when().getOrDefault("formFlag", java.util.List.of()));
    }
}
