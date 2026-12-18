package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;

class JavaDocsViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();
    private final Map<String, Object> data = new HashMap<>();
    private final JavaDocsView view =
            new JavaDocsView(data, Map.of(), new DocText(JavaModelDescriptor.DESCRIPTOR));

    @Test
    void theFactsAboutTheApiArePrintedWhenTheyAreKnown() {
        assertEquals(NO, view.info());
        assertEquals(List.of(), view.licenses());
        data.put("hasInfoBlock", true);
        data.put("appSummary", "Pets.");
        data.put("licenseName", "MIT");
        data.put("licenseUrl", "https://mit.example");
        assertEquals(YES, view.info());
        assertEquals(List.of("Pets."), view.summaries());
        assertEquals(List.of(Map.of("name", "MIT", "urls", List.of("https://mit.example"))), view.licenses());
    }

    @Test
    void theLinksAreListsOfAtMostOne() {
        data.put("homepageUrl", "https://example.com");
        data.put("authors", "");
        assertEquals(List.of("https://example.com"), view.homepages());
        assertEquals(List.of(), view.authors());
        assertEquals(List.of(), view.repositories());
        assertEquals(List.of(), view.documentation());
        assertEquals(List.of(), view.issueTrackers());
        assertEquals(List.of(), view.contacts());
        assertEquals(List.of(), view.contactEmails());
        assertEquals(List.of(), view.contactUrls());
        assertEquals(List.of(), view.terms());
    }

    @Test
    void theSchemeKindsAreSeparateLists() {
        data.put("hasOAuth2Password", true);
        assertEquals(YES, view.password());
        assertEquals(NO, view.implicit());
        assertEquals(NO, view.clientCredentials());
        assertEquals(NO, view.authorizationCode());
        assertEquals(NO, view.openIdConnect());
        assertEquals(NO, view.anyOauth());
        assertEquals(NO, view.serverSection());
        assertEquals(NO, view.schemeDescriptions());
    }

    @Test
    void aSchemeDescriptionIsPutOnOneLine() {
        data.put("securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "one\ntwo")));
        assertEquals("one two", view.describedSchemes().get(0).get("text"));
    }

    @Test
    void aSnippetCarriesItsArgumentsAndItsBodyModel() {
        final CodegenOperation operation = new CodegenOperation();
        operation.operationId = "add";
        operation.bodyParam = new CodegenParameter();
        operation.bodyParam.isModel = true;
        operation.bodyParam.dataType = "Pet";
        operation.vendorExtensions.put("op", Map.of("signatureArgsNoServer",
                List.of(Map.of("paramName", "pet"), Map.of("paramName", "options"))));
        final Map<String, Object> snippet = JavaDocsView.snippet(operation, "pets");
        assertEquals(List.of("Pet"), snippet.get("bodyModels"));
        assertEquals(YES, snippet.get("voiding"));
        assertEquals(List.of(Map.of("paramName", "pet", "lead", ""), Map.of("paramName", "options", "lead", ", ")),
                snippet.get("passed"));
    }

    @Test
    void anExampleIsShownOnlyWhenTheDocumentHasTheOperation() {
        assertEquals(NO, view.binary());
        assertEquals(List.of(), view.binaryExamples());
        assertEquals(List.of(), view.jsonLinesExamples());
        assertEquals(List.of(), view.eventExamples());
        assertEquals(List.of(), view.pagedExamples());
        assertEquals(NO, view.jsonLines());
        assertEquals(NO, view.events());
        assertEquals(NO, view.paged());
        data.put("hasPagedOperation", true);
        data.put("pagedOperation", new CodegenOperation());
        assertEquals(1, view.pagedExamples().size());
    }

    @Test
    void theScopeTableSaysWhichOperationsAskForScopes() {
        final CodegenOperation scoped = new CodegenOperation();
        scoped.vendorExtensions.put("op", Map.of("hasScopeSummary", true, "scopeSummary", "read"));
        final CodegenOperation open = new CodegenOperation();
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", Map.of("operation", List.of(scoped, open))))));
        assertEquals(List.of("read"), view.scopeRows().get(0).get("scoped"));
        assertEquals(YES, view.scopeRows().get(1).get("unscoped"));
        assertEquals(1, view.firstCalls().size());
    }

    @Test
    void theModelExampleNeedsAClassWithAProperty() {
        assertEquals(List.of(), view.modelExamples());
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        final ModelMap map = new ModelMap();
        map.setModel(model);
        data.put("models", List.of(map));
        assertEquals(List.of(), view.modelExamples());
        final CodegenProperty property = new CodegenProperty();
        property.name = "id";
        property.dataType = "Long";
        model.vars.add(property);
        assertEquals(List.of("Long"), view.modelExamples().get(0).get("plainTypes"));
    }
}
