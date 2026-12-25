package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.PathParameter;
import io.swagger.v3.oas.models.parameters.QueryParameter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class ReferencePageTest {

    private final Map<String, Object> decorators = new HashMap<>();
    private final CodegenOperation op = new CodegenOperation();

    private static CodegenParameter parameter(String name, boolean path) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = name;
        parameter.baseName = name;
        parameter.dataType = "Text";
        parameter.required = true;
        parameter.isPathParam = path;
        parameter.isQueryParam = !path;
        return parameter;
    }

    private static Map<String, Object> argument(String kind, String name, String type, boolean optional) {
        return Map.of("kind", kind, "paramName", name, "dataType", type, "nullable", optional);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> entry() {
        op.operationId = "getPet";
        op.httpMethod = "GET";
        op.path = "/pet/{id}";
        op.vendorExtensions.put("op", decorators);
        final ReferenceSyntax syntax = new ReferenceSyntax().argument("*", "%{value}").argument("*?", "nil")
                .parameter("*", "%{type} %{name}");
        final List<Map<String, Object>> groups = new ReferencePage(null, syntax, (schema, value) -> "<" + value + ">")
                .groups(List.of(Map.of("operations",
                        Map.of("clientPropertyName", "pet", "classname", "PetApi", "operation", List.of(op)))));
        assertEquals("pet", groups.getFirst().get("property"));
        return ((List<Map<String, Object>>) Objects.requireNonNull(groups.getFirst().get("entries"))).getFirst();
    }

    private Map<?, ?> call() {
        return (Map<?, ?>) ((List<?>) Objects.requireNonNull(entry().get("calls"))).getFirst();
    }

    @Test
    void theCallPassesWhatTheOperationRequires() {
        op.pathParams.add(parameter("id", true));
        op.queryParams.add(parameter("tag", false));
        decorators.put("optionsParamRequired", true);
        decorators.put("signatureArgs", List.of(argument("path", "id", "Text", false),
                argument("options", "options", "GetPetOptions", false), argument("server", "server", "Server", true)));
        decorators.put(ReferencePage.DECLARATION, new Operation()
                .addParametersItem(new PathParameter().name("id").schema(new IntegerSchema()))
                .addParametersItem(new QueryParameter().name("tag").schema(new StringSchema()).example("tiny")));
        assertEquals("<1>, GetPetOptions(tag: <tiny>)", call().get("arguments"));
        assertEquals("", call().get("parameters"));
    }

    @Test
    void aValueThatCannotBeMadeUpIsAnArgumentOfTheExample() {
        op.pathParams.add(parameter("id", true));
        decorators.put("signatureArgs", List.of(argument("path", "id", "Text", false)));
        decorators.put(ReferencePage.DECLARATION, new Operation().addParametersItem(
                new PathParameter().name("id").schema(new StringSchema().pattern("^[0-9]+$"))));
        assertEquals("id", call().get("arguments"));
        assertEquals(", Text id", call().get("parameters"));
    }

    @Test
    void aStreamedOperationIsCalledByItsStreamMethod() {
        decorators.put("streamOnly", true);
        decorators.put("streamMethodName", "getPetStream");
        decorators.put("optionsClassName", "GetPetOptions");
        assertEquals("getPetStream", entry().get("method"));
        assertEquals("GetPetStream", entry().get("typeStem"));
        assertEquals(List.of(true), call().get("returning"));
    }

    @Test
    void aDeprecatedOperationIsListedWithoutACall() {
        op.isDeprecated = true;
        decorators.put(ReferencePage.DECLARATION, new Operation().summary("Get\n  a pet"));
        assertEquals(List.of(), entry().get("calls"));
        assertEquals(List.of("Deprecated: This operation is deprecated."), entry().get("deprecations"));
        assertEquals(List.of("Get a pet"), entry().get("summaries"));
    }
}
