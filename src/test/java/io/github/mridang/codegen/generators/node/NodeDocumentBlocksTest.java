package io.github.mridang.codegen.generators.node;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DocText;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.model.ModelMap;

class NodeDocumentBlocksTest {

    private static final NodeDocumentBlocks BLOCKS =
            new NodeDocumentBlocks(new DocText(NodeModelDescriptor.DESCRIPTOR));

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    @Test
    void theInformationBlockHoldsOnlyWhatTheDocumentStates() {
        final Map<String, Object> data = new HashMap<>(Map.of("hasInfoBlock", true, "licenseName", "MIT"));
        BLOCKS.information(data);
        assertEquals(List.of(Map.of("summaryLines", NO, "contactNameLines", NO, "contactEmailLines", NO,
                "contactUrlLines", NO, "termsLines", NO,
                "licenses", List.of(Map.of("name", "MIT", "urls", NO)))), data.get("infoBlocks"));
        data.put("hasInfoBlock", false);
        BLOCKS.information(data);
        assertEquals(List.of(), data.get("infoBlocks"));
    }

    @Test
    void onlySchemesWithVariablesAreListedForTheEnvironment() {
        final Map<String, Object> data = new HashMap<>(Map.of("perSchemeAuthEntries", List.of(
                Map.of("className", "A", "envVarsText", "A_KEY"), Map.of("className", "B"))));
        BLOCKS.security(data);
        assertEquals(List.of(Map.of("className", "A", "envVarsText", "A_KEY")), data.get("schemeEnvironmentLines"));
        assertEquals(NO, data.get("bearerDocBlocks"));
    }

    @Test
    void anExampleSkipsEveryWrapperFieldButTheLast() {
        final CodegenOperation op = new CodegenOperation();
        op.nickname = "list";
        op.vendorExtensions.put("op", Map.of("requestWrapperFields", List.of("a", "b", "c"),
                "streamMethodName", "watch"));
        final Map<String, Object> data = new HashMap<>(Map.of("hasSseStreamOperation", true,
                "sseStreamOperation", op, "sseStreamGroup", Map.of("clientPropertyName", "pets")));
        BLOCKS.examples(data);
        assertEquals(List.of(Map.of("clientPropertyName", "pets", "nickname", "list", "methodName", "watch",
                "leadingArguments", List.of("undefined", "undefined"))), data.get("sseExamples"));
        assertEquals(List.of(), data.get("requestExamples"));
    }

    @Test
    void theFirstModelIsTheOneShown() {
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        final ModelMap entry = new ModelMap();
        entry.setModel(model);
        final Map<String, Object> data = new HashMap<>(Map.of("models", List.of(entry)));
        BLOCKS.examples(data);
        assertEquals(List.of(Map.of("classname", "Pet")), data.get("firstModels"));
    }

    @Test
    void theFirstCallTakesThePathParametersThenTheBody() {
        final CodegenOperation op = new CodegenOperation();
        op.nickname = "update";
        final CodegenParameter id = new CodegenParameter();
        id.paramName = "id";
        id.dataType = "string";
        op.pathParams.add(id);
        op.bodyParam = new CodegenParameter();
        op.bodyParam.paramName = "pet";
        op.bodyParam.dataType = "Pet";
        op.bodyParam.isModel = true;
        final Map<String, Object> data = new HashMap<>(Map.of("apiInfo", Map.of("apis", List.of(
                Map.of("operations", Map.of("operation", List.of(op), "clientPropertyName", "pets"))))));
        BLOCKS.operations(data);
        assertEquals(List.of(Map.of("nickname", "update", "clientPropertyName", "pets",
                "parameters", List.of(Map.of("paramName", "id", "dataType", "string"),
                        Map.of("paramName", "pet", "dataType", "Pet")),
                "arguments", NodeOperationBlocks.separated(List.of("id", "pet"), ", "),
                "modelImports", List.of("Pet"))), data.get("firstCalls"));
        assertEquals("none", op.vendorExtensions.get("nodeScopeCell"));
    }

    @Test
    void theScopesCellIsTheSummaryOrNone() {
        assertEquals("read:pets", NodeDocumentBlocks.scopeCell(true, "read:pets"));
        assertEquals("none", NodeDocumentBlocks.scopeCell(false, ""));
    }

    @Test
    void aRoundTripRowIsDecodedByItsKind() {
        final Map<String, Object> data = new HashMap<>(Map.of("roundTripModels", List.of(
                Map.of("classname", "Kind", "isEnum", true),
                Map.of("classname", "Pet", "isObject", true),
                Map.of("classname", "Any", "isUnion", true),
                Map.of("classname", "One", "isUnion", true, "isOneOf", true))));
        BLOCKS.roundTrip(data);
        assertEquals(List.of(
                Map.of("classname", "Kind", "enumBlocks", YES, "classBlocks", NO, "firstOfBlocks", List.of()),
                Map.of("classname", "Pet", "enumBlocks", NO, "classBlocks", YES, "firstOfBlocks", List.of()),
                Map.of("classname", "Any", "enumBlocks", NO, "classBlocks", YES, "firstOfBlocks", List.of()),
                Map.of("classname", "One", "enumBlocks", NO, "classBlocks", NO,
                        "firstOfBlocks", List.of(Map.of("variants", List.of())))), data.get("roundTripRows"));
    }
}
