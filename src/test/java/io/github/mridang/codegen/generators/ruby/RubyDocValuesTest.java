package io.github.mridang.codegen.generators.ruby;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class RubyDocValuesTest {

    private static final DocText DOC = new DocText(RubyModelDescriptor.DESCRIPTOR);
    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static Map<String, Object> put(final Map<String, Object> properties) {
        final Map<String, Object> data = new HashMap<>();
        new RubyDocValues(DOC, data, properties::get).put();
        return data;
    }

    private static CodegenOperation operation(final Map<String, Object> decorators) {
        final CodegenOperation op = new CodegenOperation();
        op.operationId = "list";
        op.httpMethod = "GET";
        op.path = "/pets";
        op.vendorExtensions.put("op", decorators);
        op.vendorExtensions.put("decided", new DecidedOperationView(op, decorators::get));
        return op;
    }

    @Test
    void theLicenseLineOpensItsAddressOnlyWhenThereIsOne() {
        assertEquals(List.of(Map.of("name", "MIT", "urls", NO)),
                put(Map.of("licenseName", "MIT")).get("rubyLicenseLines"));
        assertEquals(List.of(Map.of("name", "MIT", "urls", List.of("https://x"))),
                put(Map.of("licenseName", "MIT", "licenseUrl", "https://x")).get("rubyLicenseLines"));
        assertEquals(NO, put(Map.of()).get("rubyLicenseLines"));
    }

    @Test
    void aMissingValueLeavesItsLineOut() {
        assertEquals(List.of("Ann"), put(Map.of("infoContactName", "Ann")).get("rubyContactNames"));
        assertEquals(NO, put(Map.of()).get("rubyContactNames"));
    }

    @Test
    void schemeDescriptionsAreOneLine() {
        assertEquals(List.of(Map.of("schemeId", "key", "line", DOC.singleLine("a\nb"))),
                put(Map.of("securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "a\nb"))))
                        .get("rubySchemeDescriptions"));
    }

    @Test
    void anOperationWithoutScopesReadsNone() {
        assertEquals("none", RubyDocValues.scopeRow(operation(Map.of())).get("scopeText"));
        assertEquals("read", RubyDocValues.scopeRow(
                operation(Map.of("hasScopeSummary", true, "scopeSummary", "read"))).get("scopeText"));
    }

    @Test
    void aStreamOnlyOperationIsListedByItsStreamMethod() {
        final Map<String, Object> row = RubyDocValues.memberRow(
                operation(Map.of("streamOnly", true, "streamMethodName", "list_stream")));
        assertEquals(List.of("list_stream"), row.get("streams"));
        assertEquals(NO, row.get("calls"));
        assertEquals(List.of("list"), RubyDocValues.memberRow(operation(Map.of())).get("calls"));
    }

    @Test
    void theFirstOperationTakesItsPathParametersThenItsBody() {
        final CodegenOperation op = operation(Map.of());
        final CodegenParameter id = new CodegenParameter();
        id.paramName = "id";
        op.pathParams = new ArrayList<>(List.of(id));
        op.bodyParam = new CodegenParameter();
        op.bodyParam.paramName = "pet";
        assertEquals(List.of(Map.of("paramName", "id", "lead", ""), Map.of("paramName", "pet", "lead", ", ")),
                RubyDocValues.firstOperation(op, "pets").get("params"));
    }

    @Test
    void theInlineServerTypesListTheDefinitionItsEnumsThenItsVariants() {
        assertEquals(List.of(Map.of("name", "S", "suffix", ""), Map.of("name", "S", "suffix", "Env"),
                        Map.of("name", "S", "suffix", "Eu")),
                RubyDocValues.serverTypeNames(List.of(Map.of("serverTypeName", "S", "variants", List.of(Map.of(
                        "variantName", "Eu", "serverVariables", List.of(
                                Map.of("hasEnumValues", true, "enumTypeName", "Env"), Map.of())))))));
    }

    @Test
    void anExampleIsLeftOutWhenTheApiHasNoSuchOperation() {
        assertEquals(NO, put(Map.of()).get("rubySseExamples"));
    }

    @Test
    void anExampleCarriesItsGroupAndMethodNames() {
        final Map<String, Object> data = put(Map.of("hasPagedOperation", true,
                "pagedOperation", operation(Map.of("pagesMethodName", "list_pages")),
                "pagedGroup", Map.of("clientPropertyName", "pets")));
        final Map<?, ?> block = (Map<?, ?>) ((List<?>) data.get("rubyPagedExamples")).get(0);
        final Map<?, ?> row = (Map<?, ?>) ((List<?>) block.get("operations")).get(0);
        assertEquals("pets", row.get("clientPropertyName"));
        assertEquals("list_pages", row.get("pagesMethodName"));
    }

    @Test
    void theModelExampleUsesTheFirstFieldOfTheFirstModel() {
        final CodegenModel model = new CodegenModel();
        final CodegenProperty field = new CodegenProperty();
        field.name = "title";
        model.vars = new ArrayList<>(List.of(field));
        final Map<String, Object> properties = Map.of("models", List.of(Map.of("model", model)));
        assertEquals(List.of("title"), put(properties).get("rubyModelExampleFields"));
        model.isEnum = true;
        assertEquals(NO, put(properties).get("rubyModelExampleFields"));
    }

    @Test
    void aTrueFlagOpensItsMustacheBlockAndAFalseOneDoesNot() {
        assertEquals(YES, put(Map.of("hasServers", true)).get("rubyServerBlocks"));
        assertEquals(NO, put(Map.of()).get("rubyServerBlocks"));
    }
}
