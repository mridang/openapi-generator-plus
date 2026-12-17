package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class PythonSdkViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> data = new HashMap<>();
    private final PythonSdkView view = new PythonSdkView(data, text -> "'" + text + "'");

    @Test
    void nothingIsPrintedForAnEmptySdk() {
        assertEquals(NO, view.tests());
        assertEquals(NO, view.basicAuth());
        assertEquals(NO, view.digestAuth());
        assertEquals(NO, view.apiKeyAuth());
        assertEquals(NO, view.anyOAuth2());
        assertEquals(NO, view.oauth2ClientCredentials());
        assertEquals(NO, view.oauth2Password());
        assertEquals(NO, view.oauth2PasswordOnly());
        assertEquals(NO, view.oauth2AuthorizationCode());
        assertEquals(NO, view.oauth2Implicit());
        assertEquals(NO, view.oauth2DeviceAuthorization());
        assertEquals(NO, view.openIdConnect());
        assertEquals(NO, view.apiKeyHeaders());
        assertEquals(YES, view.noApiKeyHeaders());
    }

    @Test
    void eachFlagPrintsItsBlock() {
        for (final String key : List.of(
                "generateTests",
                "hasBasicAuth",
                "hasDigestAuth",
                "hasApiKeyAuth",
                "hasAnyOAuth2",
                "hasOAuth2ClientCredentials",
                "hasOAuth2Password",
                "hasOAuth2AuthorizationCode",
                "hasOAuth2Implicit",
                "hasOAuth2DeviceAuthorization",
                "hasOpenIdConnect",
                "hasApiKeyHeaderNames")) {
            data.put(key, true);
        }
        assertEquals(YES, view.tests());
        assertEquals(YES, view.basicAuth());
        assertEquals(YES, view.digestAuth());
        assertEquals(YES, view.apiKeyAuth());
        assertEquals(YES, view.anyOAuth2());
        assertEquals(YES, view.oauth2ClientCredentials());
        assertEquals(YES, view.oauth2Password());
        assertEquals(YES, view.oauth2AuthorizationCode());
        assertEquals(YES, view.oauth2Implicit());
        assertEquals(YES, view.oauth2DeviceAuthorization());
        assertEquals(YES, view.openIdConnect());
        assertEquals(YES, view.apiKeyHeaders());
        assertEquals(NO, view.noApiKeyHeaders());
    }

    @Test
    void thePasswordGrantStandsAloneOnlyWithoutClientCredentials() {
        data.put("hasOAuth2Password", true);
        assertEquals(YES, view.oauth2PasswordOnly());
        data.put("hasOAuth2ClientCredentials", true);
        assertEquals(NO, view.oauth2PasswordOnly());
    }

    @Test
    void anExampleCallNamesItsOperationAndGroup() {
        assertEquals(YES, view.noExampleCall());
        assertEquals(NO, view.exampleCall());
        assertEquals(List.of(), view.exampleOperations());
        assertEquals(List.of(), view.exampleGroups());
        final CodegenOperation operation = new CodegenOperation();
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", operation);
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        assertEquals(NO, view.noExampleCall());
        assertEquals(YES, view.exampleCall());
        assertEquals(List.of(operation), view.exampleOperations());
        assertEquals(List.of(Map.of("clientPropertyName", "pets")), view.exampleGroups());
    }

    @Test
    void apiKeyHeaderNamesAreSeparated() {
        data.put("apiKeyHeaderNames", List.of(Map.of("name", "A"), Map.of("name", "B")));
        assertEquals(", ", view.apiKeyHeaderNames().get(0).get("separator"));
        assertEquals("", view.apiKeyHeaderNames().get(1).get("separator"));
    }

    @Test
    void apiKeyHeaderLiteralsSkipNamesThatAreMissing() {
        data.put("apiKeyHeaderNames", List.of(Map.of("nameLower", "x-key"), Map.of("nameLower", ""), Map.of()));
        assertEquals(List.of("'x-key'"), view.apiKeyHeaderLiterals());
    }

    @Test
    void theFirstErrorSchema() {
        assertEquals(List.of(), view.firstErrorSchemas());
        data.put("errorSchemas", List.of("a", "b"));
        assertEquals(List.of(), view.firstErrorSchemas());
        data.put("hasErrorSchemas", true);
        assertEquals(List.of("a"), view.firstErrorSchemas());
    }
}
