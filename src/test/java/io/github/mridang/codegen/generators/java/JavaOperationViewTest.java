package io.github.mridang.codegen.generators.java;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedCall;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.swagger.v3.oas.models.ExternalDocumentation;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenServer;

class JavaOperationViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenOperation operation = new CodegenOperation();
    private final Map<String, Object> decorators = new HashMap<>();
    private final JavaOperationView view;

    JavaOperationViewTest() {
        operation.vendorExtensions.put("op", decorators);
        operation.vendorExtensions.put("decidedCall", DecidedCall.of(operation, decorators));
        operation.vendorExtensions.put("decided", new DecidedOperationView(operation, decorators::get));
        view = new JavaOperationView(operation, new DocText(JavaModelDescriptor.DESCRIPTOR));
    }

    @Test
    void theViewIsAttachedToTheOperationAndItsServers() {
        final CodegenServer server = new CodegenServer();
        operation.servers = List.of(server);
        JavaOperationView.attach(operation, new DocText(JavaModelDescriptor.DESCRIPTOR));
        assertEquals(operation.vendorExtensions.get("javaOp"), server.vendorExtensions.get("javaOp"));
    }

    @Test
    void notesArePrintedWhenThereAreAny() {
        assertEquals(List.of(), view.notes());
        operation.notes = "Read me";
        assertEquals(List.of("Read me"), view.notes());
    }

    @Test
    void responseSummariesAreAListEvenWhenNoneWereDecided() {
        assertEquals(List.of(), view.responseSummaryDocs());
        decorators.put("responseSummaries", List.of("200: ok"));
        assertEquals(List.of("200: ok"), view.responseSummaryDocs());
    }

    @Test
    void scopesAreNotedWhenTheOperationSummarisesThem() {
        assertEquals(NO, view.scopeNotes());
        decorators.put("hasScopeSummary", true);
        assertEquals(YES, view.scopeNotes());
    }

    @Test
    void exactlyOneOfReturningAndReturningNothingIsPrinted() {
        assertEquals(NO, view.returning());
        assertEquals(YES, view.returningNothing());
        operation.returnType = "Pet";
        assertEquals(YES, view.returning());
        assertEquals(NO, view.returningNothing());
    }

    @Test
    void deprecationIsPrintedForADeprecatedOperation() {
        assertEquals(NO, view.deprecated());
        operation.isDeprecated = true;
        assertEquals(YES, view.deprecated());
    }

    @Test
    void externalDocumentationIsEscapedAndOptional() {
        assertEquals(List.of(), view.externalDocumentation());
        operation.externalDocs = new ExternalDocumentation().url("https://example.com").description("More");
        assertEquals(List.of(Map.of("url", "https://example.com", "description", "More")),
                view.externalDocumentation());
    }

    @Test
    void onlyTheFirstServerIsLoopedOver() {
        assertEquals(List.of(), view.firstServers());
        final CodegenServer first = new CodegenServer();
        operation.servers = List.of(first, new CodegenServer());
        assertEquals(List.of(first), view.firstServers());
    }

    @Test
    void declaredOptionsWinOverSettingsOnlyOptions() {
        assertEquals(NO, view.declaredOptions());
        assertEquals(NO, view.settingsOptions());
        decorators.put("optionsForEveryOperation", true);
        assertEquals(YES, view.settingsOptions());
        operation.headerParams = List.of(new CodegenParameter());
        assertEquals(YES, view.declaredOptions());
        assertEquals(NO, view.settingsOptions());
    }

    @Test
    void theFirstExampleOpensTheParagraph() {
        decorators.put("operationExamples",
                List.of(Map.of("heading", "A", "hasDescription", true), Map.of("heading", "B")));
        final Map<?, ?> first = (Map<?, ?>) view.examples().get(0);
        final Map<?, ?> second = (Map<?, ?>) view.examples().get(1);
        assertEquals(YES, first.get("openingExamples"));
        assertEquals(NO, first.get("followingExamples"));
        assertEquals(YES, first.get("exampleDescriptions"));
        assertEquals(NO, second.get("openingExamples"));
        assertEquals(YES, second.get("followingExamples"));
        assertEquals(NO, second.get("exampleDescriptions"));
    }

    @Test
    void theFirstExtensionOpensTheParagraph() {
        decorators.put("exposedExtensions",
                List.of(Map.of("name", "x-a", "value", "1"), Map.of("name", "x-b", "value", "2")));
        assertEquals(YES, ((Map<?, ?>) view.extensions().get(0)).get("openingExtensions"));
        assertEquals(YES, ((Map<?, ?>) view.extensions().get(1)).get("followingExtensions"));
        assertEquals("x-b", ((Map<?, ?>) view.extensions().get(1)).get("name"));
    }

    @Test
    void aDocumentedParameterCarriesItsDeprecationMark() {
        final CodegenParameter id = new CodegenParameter();
        id.paramName = "id";
        id.isDeprecated = true;
        operation.pathParams = List.of(id);
        final JavaOperationView.DocumentedParameter doc = view.pathParameterDocs().get(0);
        assertEquals("id", doc.get("paramName"));
        assertEquals(id.vendorExtensions, doc.get("vendorExtensions"));
        assertEquals(YES, doc.get("deprecatedMarks"));
        assertNull(doc.get("unknown"));
        assertEquals(List.of(), view.bodyParameterDocs());
        operation.bodyParam = new CodegenParameter();
        assertEquals(NO, view.bodyParameterDocs().get(0).get("deprecatedMarks"));
    }
}
