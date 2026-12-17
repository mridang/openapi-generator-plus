package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;

class JavaFilesViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();
    private final Map<String, Object> data = new HashMap<>();
    private final JavaFilesView view =
            new JavaFilesView(data, Map.of("generateTests", true), new DocText(JavaModelDescriptor.DESCRIPTOR));

    @Test
    void aFlagIsReadFromTheDataOrTheProperties() {
        assertEquals(YES, view.tests());
        assertEquals(NO, view.examples());
        assertEquals(NO, view.digest());
        data.put("hasDigestAuth", true);
        assertEquals(YES, view.digest());
    }

    @Test
    void theAuthenticationKindsAreSeparateLists() {
        data.put("hasBasicAuth", true);
        data.put("hasApiKeyAuth", false);
        assertEquals(YES, view.basic());
        assertEquals(NO, view.apiKey());
        assertEquals(NO, view.bearer());
        assertEquals(NO, view.deviceAuthorization());
        assertEquals(NO, view.nullableModule());
    }

    @Test
    void theApiKeyHeadersAreSeparated() {
        assertEquals(List.of(), view.apiKeyHeaderSets());
        data.put("hasApiKeyHeaderNames", true);
        data.put("apiKeyHeaderNames", List.of(Map.of("name", "A"), Map.of("name", "B")));
        final List<?> names = (List<?>) java.util.Objects.requireNonNull(view.apiKeyHeaderSets().get(0).get("names"));
        assertEquals(", ", ((Map<?, ?>) names.get(1)).get("lead"));
    }

    @Test
    void thePackageMetadataIsPrintedOnlyWhenItIsKnown() {
        assertEquals(YES, view.undescribed());
        assertEquals(List.of(), view.organizations());
        assertEquals(List.of(), view.developerBlocks());
        data.put("appDescription", "Pets.");
        data.put("homepageUrl", "https://example.com");
        data.put("repositoryUrl", "");
        data.put("infoContactName", "Acme");
        data.put("authorList", List.of(Map.of("name", "Ann")));
        assertEquals(List.of("Pets."), view.descriptions());
        assertEquals(List.of("https://example.com"), view.homepages());
        assertEquals(List.of(), view.repositories());
        assertEquals(List.of(), view.issueTrackers());
        assertEquals("Acme", view.organizations().get(0).get("name"));
        assertEquals(1, view.developerBlocks().size());
    }

    @Test
    void theGroupsComeFromTheApiInfo() {
        assertEquals(List.of(), view.groups());
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", Map.of("classname", "PetApi")))));
        assertEquals("PetApi", view.groups().get(0).get("classname"));
    }

    @Test
    void aSchemeCarriesItsIdAsALiteral() {
        assertEquals(NO, view.schemeSetters());
        data.put("clientSchemes", List.of(Map.of("schemeId", "a\"b")));
        assertEquals("a\\\"b", view.schemes().get(0).get("schemeLiteral"));
    }

    @Test
    void aServerWithoutDescriptionNameOrVariablesTakesTheEmptyForms() {
        data.put("serverConfigs", List.of(Map.of("serverIndex", 0, "serverUrl", "https://a"),
                Map.of("serverIndex", 1, "serverUrl", "https://b", "serverName", "b", "hasVariables", true,
                        "serverVariables", List.of(Map.of("varName", "v", "varDefault", "d")))));
        final Map<String, Object> first = view.servers().get(0);
        assertEquals(YES, first.get("undescribed"));
        assertEquals(YES, first.get("unnamed"));
        assertEquals(YES, first.get("withoutVariables"));
        assertEquals(",", first.get("end"));
        final Map<String, Object> second = view.servers().get(1);
        assertEquals(List.of("b"), second.get("named"));
        assertEquals("", second.get("end"));
    }

    @Test
    void theExampleCallDependsOnWhetherTheOperationReturns() {
        assertEquals(YES, view.noExampleCall());
        assertEquals(List.of(), view.exampleCalls());
        data.put("hasExampleOperation", true);
        data.put("exampleOperation", new CodegenOperation());
        data.put("exampleOperationGroup", Map.of("clientPropertyName", "pets"));
        assertEquals(YES, view.exampleCalls().get(0).get("voiding"));
        assertEquals("pets", view.exampleCalls().get(0).get("group"));
    }

    @Test
    void withoutModelsNothingIsReflectedOrConstrained() {
        assertEquals(List.of(), view.reflected());
        assertEquals(List.of(), view.constrained());
    }
}
