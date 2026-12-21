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
        for (final String stem : List.of("binaryStream", "jsonLinesStream", "sseStream", "paged")) {
            data.put(stem + "Operation", stem + "-operation");
            data.put(stem + "Group", stem + "-group");
            data.put(stem + "Example", Map.of("imports", List.of(stem + "-import")));
        }
        data.put("hasBinaryStreamOperation", true);
        data.put("hasJsonLinesStreamOperation", true);
        data.put("hasSseStreamOperation", true);
        data.put("hasPagedOperation", true);
        assertEquals(List.of("binaryStream-operation"), view.binaryStreamOperations());
        assertEquals(List.of("binaryStream-group"), view.binaryStreamGroups());
        assertEquals(List.of("jsonLinesStream-operation"), view.jsonLinesStreamOperations());
        assertEquals(List.of("jsonLinesStream-group"), view.jsonLinesStreamGroups());
        assertEquals(List.of("jsonLinesStream-import"), view.jsonLinesStreamImports());
        assertEquals(List.of("sseStream-operation"), view.sseStreamOperations());
        assertEquals(List.of("sseStream-group"), view.sseStreamGroups());
        assertEquals(List.of("sseStream-import"), view.sseStreamImports());
        assertEquals(List.of("paged-operation"), view.pagedOperations());
        assertEquals(List.of("paged-group"), view.pagedGroups());
    }

    @Test
    void schemeDescriptionsAreFoldedOntoOneLine() {
        data.put("hasSecuritySchemeDescriptions", true);
        data.put("securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "a key")));
        assertEquals(List.of(Map.of("schemeId", "key", "description", "l:a key")), view.schemeDescriptionRows());
    }

    @Test
    void environmentVariablesAreListedOrSaidToBeAbsent() {
        assertEquals(YES, view.when().getOrDefault("noEnvVars", java.util.List.of()));
        data.put("hasSecuritySchemeEnvVars", true);
        data.put("securitySchemeEnvVars", List.of("A"));
        assertEquals(NO, view.when().getOrDefault("noEnvVars", java.util.List.of()));
        assertEquals(List.of("A"), view.envVarRows());
    }

    @Test
    void serversAreOptional() {
        data.put("hasServers", true);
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
    void anArgumentIsGivenTheLiteralOfItsKind() {
        assertEquals("None", value(property -> { }, true));
        assertEquals("\"example\"", value(property -> property.isString = true, true));
        assertEquals("1", value(property -> property.isLong = true, true));
        assertEquals("True", value(property -> property.isBoolean = true, true));
        assertEquals("[]", value(property -> property.isArray = true, true));
        assertEquals("{}", value(property -> property.isMap = true, true));
        assertEquals(List.of(), PythonGuideView.arguments(null, true));
    }

    @Test
    void aModelArgumentIsBuiltWithItsRequiredArgumentsOnlyBelowTheTopLevel() {
        final CodegenProperty child = new CodegenProperty();
        child.name = "id";
        child.isInteger = true;
        final CodegenProperty owner = new CodegenProperty();
        owner.name = "owner";
        owner.isModel = true;
        owner.dataType = "Owner";
        owner.setRequiredVars(List.of(child));
        assertEquals("Owner(id=1)", PythonGuideView.exampleValue(owner, true));
        assertEquals("Owner()", PythonGuideView.exampleValue(owner, false));
        assertEquals("Owner()", PythonGuideView.exampleValue(model("Owner"), true));
        final Map<String, Object> row = PythonGuideView.arguments(List.of(owner), true).get(0);
        assertEquals("owner", row.get("name"));
        assertEquals("", row.get("separator"));
        assertEquals("Owner(id=1)", row.get("exampleValue"));
    }

    private static CodegenProperty model(String dataType) {
        final CodegenProperty property = new CodegenProperty();
        property.isModel = true;
        property.dataType = dataType;
        return property;
    }

    private static String value(java.util.function.Consumer<CodegenProperty> kind, boolean nest) {
        final CodegenProperty property = new CodegenProperty();
        kind.accept(property);
        return PythonGuideView.exampleValue(property, nest);
    }
}
