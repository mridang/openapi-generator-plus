package io.github.mridang.codegen.generators.python;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

@SuppressWarnings("NullAway")
class PythonGuideViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final Map<String, Object> data = new HashMap<>();
    private final PythonGuideView view = new PythonGuideView(data, text -> "l:" + text);

    @Test
    void theInformationBlockAndItsLinesAreOptional() {
        assertEquals(NO, view.infoBlock());
        assertEquals(List.of(), view.summaries());
        assertEquals(List.of(), view.contactNames());
        assertEquals(List.of(), view.contactEmails());
        assertEquals(List.of(), view.contactUrls());
        assertEquals(List.of(), view.termsOfService());
        assertEquals(List.of(), view.licenses());
        data.put("hasInfoBlock", true);
        data.put("appSummary", "s");
        data.put("infoContactName", "n");
        data.put("infoContactEmail", "e");
        data.put("infoContactUrl", "u");
        data.put("infoTermsOfService", "t");
        assertEquals(YES, view.infoBlock());
        assertEquals(List.of("s"), view.summaries());
        assertEquals(List.of("n"), view.contactNames());
        assertEquals(List.of("e"), view.contactEmails());
        assertEquals(List.of("u"), view.contactUrls());
        assertEquals(List.of("t"), view.termsOfService());
    }

    @Test
    void aLicenseMayHaveAUrl() {
        data.put("licenseName", "MIT");
        assertEquals(List.of(Map.of("name", "MIT", "pyUrls", List.of())), view.licenses());
        data.put("licenseUrl", "https://mit");
        assertEquals(List.of(Map.of("name", "MIT", "pyUrls", List.of("https://mit"))), view.licenses());
    }

    @Test
    void theExampleSectionsFollowTheirOperations() {
        assertEquals(NO, view.binaryStream());
        assertEquals(NO, view.jsonLinesStream());
        assertEquals(NO, view.sseStream());
        assertEquals(NO, view.paged());
        for (final String stem : List.of("binaryStream", "jsonLinesStream", "sseStream", "paged")) {
            data.put(stem + "Operation", stem + "-operation");
            data.put(stem + "Group", stem + "-group");
            data.put(stem + "Example", Map.of("imports", List.of(stem + "-import")));
        }
        data.put("hasBinaryStreamOperation", true);
        data.put("hasJsonLinesStreamOperation", true);
        data.put("hasSseStreamOperation", true);
        data.put("hasPagedOperation", true);
        assertEquals(YES, view.binaryStream());
        assertEquals(YES, view.jsonLinesStream());
        assertEquals(YES, view.sseStream());
        assertEquals(YES, view.paged());
        assertEquals(List.of("binaryStream-operation"), view.binaryStreamOperations());
        assertEquals(List.of("binaryStream-group"), view.binaryStreamGroups());
        assertEquals(List.of("binaryStream-import"), view.binaryStreamImports());
        assertEquals(List.of("jsonLinesStream-operation"), view.jsonLinesStreamOperations());
        assertEquals(List.of("jsonLinesStream-group"), view.jsonLinesStreamGroups());
        assertEquals(List.of("jsonLinesStream-import"), view.jsonLinesStreamImports());
        assertEquals(List.of("sseStream-operation"), view.sseStreamOperations());
        assertEquals(List.of("sseStream-group"), view.sseStreamGroups());
        assertEquals(List.of("sseStream-import"), view.sseStreamImports());
        assertEquals(List.of("paged-operation"), view.pagedOperations());
        assertEquals(List.of("paged-group"), view.pagedGroups());
        assertEquals(List.of("paged-import"), view.pagedImports());
    }

    @Test
    void schemeDescriptionsAreFoldedOntoOneLine() {
        assertEquals(NO, view.schemeDescriptions());
        data.put("hasSecuritySchemeDescriptions", true);
        data.put("securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "a key")));
        assertEquals(YES, view.schemeDescriptions());
        assertEquals(List.of(Map.of("schemeId", "key", "description", "l:a key")), view.schemeDescriptionRows());
    }

    @Test
    void environmentVariablesAreListedOrSaidToBeAbsent() {
        assertEquals(NO, view.envVars());
        assertEquals(YES, view.noEnvVars());
        data.put("hasSecuritySchemeEnvVars", true);
        data.put("securitySchemeEnvVars", List.of("A"));
        assertEquals(YES, view.envVars());
        assertEquals(NO, view.noEnvVars());
        assertEquals(List.of("A"), view.envVarRows());
    }

    @Test
    void serversAreOptional() {
        assertEquals(NO, view.servers());
        data.put("hasServers", true);
        assertEquals(YES, view.servers());
    }

    @Test
    void theFirstOperationBringsItsImports() {
        assertEquals(List.of(), view.firstOperations());
        data.put("apiInfo", Map.of("apis", List.of(Map.of())));
        assertEquals(List.of(), view.firstOperations());
        data.put("apiInfo", Map.of("apis", List.of(Map.of("operations", Map.of("operation", List.of())))));
        assertEquals(List.of(), view.firstOperations());
        final CodegenOperation operation = new CodegenOperation();
        operation.bodyParam = new CodegenParameter();
        operation.bodyParam.isModel = true;
        data.put("apiInfo", Map.of("apis", List.of(Map.of(
                "operations", Map.of("clientPropertyName", "pets", "operation", List.of(operation))))));
        final Map<String, Object> row = view.firstOperations().get(0);
        assertEquals("pets", row.get("clientPropertyName"));
        assertEquals(List.of(operation), row.get("pyOperation"));
        assertEquals(NO, row.get("pyPathParams"));
        assertEquals(List.of(), row.get("pyOptionsArguments"));
        assertEquals(List.of(operation.bodyParam), row.get("pyModelBodies"));
    }

    @Test
    void theFirstModelListsItsRequiredArguments() {
        assertEquals(List.of(), view.firstModels());
        final CodegenModel model = new CodegenModel();
        model.classname = "Pet";
        final CodegenProperty owner = new CodegenProperty();
        owner.name = "owner";
        owner.dataType = "Owner";
        owner.isModel = true;
        model.requiredVars = List.of(owner);
        data.put("models", List.of(Map.of("model", model)));
        final Map<String, Object> row = view.firstModels().get(0);
        assertEquals("Pet", row.get("classname"));
        assertEquals(List.of("Owner"), row.get("pyImports"));
        assertEquals(List.of("owner"), row.get("pyFirstArguments"));
        assertEquals(1, ((List<?>) row.get("pyArguments")).size());
    }

    @Test
    void anArgumentIsMarkedByTheKindOfItsValue() {
        final CodegenProperty property = new CodegenProperty();
        assertEquals(YES, kind(property, "pyNone", true));
        property.isModel = true;
        assertEquals(YES, kind(property, "pyNested", true));
        assertEquals(YES, kind(property, "pyBare", false));
        property.isMap = true;
        assertEquals(YES, kind(property, "pyMaps", true));
        property.isArray = true;
        assertEquals(YES, kind(property, "pyArrays", true));
        property.isBoolean = true;
        assertEquals(YES, kind(property, "pyBooleans", true));
        property.isLong = true;
        assertEquals(YES, kind(property, "pyNumbers", true));
        property.isString = true;
        assertEquals(YES, kind(property, "pyStrings", true));
        assertEquals(List.of(), PythonGuideView.arguments(null, true));
    }

    private static Object kind(CodegenProperty property, String key, boolean nest) {
        return PythonGuideView.arguments(List.of(property), nest).get(0).get(key);
    }
}
