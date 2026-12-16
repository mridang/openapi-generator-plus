package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.generators.helpers.ModelFixtures;
import io.github.mridang.codegen.generators.model.CodeNames;
import io.github.mridang.codegen.generators.model.PipelineInput;
import io.github.mridang.codegen.generators.operation.DecidedOperation.Argument;
import io.swagger.v3.oas.models.Operation;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.CodegenResponse;
import org.openapitools.codegen.CodegenServer;

@SuppressWarnings("NullAway")
class SharedOperationGeneratorTest {

    private final SharedOperationGenerator generator = new SharedOperationGenerator(
            new CodeNames(ModelFixtures.java(), PipelineInput.DEFAULT::sanitize, () -> PipelineInput.DEFAULT));

    private static CodegenOperation operation() {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "getPetById";
        op.operationIdOriginal = "getPetById";
        op.httpMethod = "GET";
        op.path = "/pet/{petId}";
        return op;
    }

    private static CodegenParameter parameter(String name, String type, boolean required) {
        CodegenParameter p = new CodegenParameter();
        p.paramName = name;
        p.dataType = type;
        p.required = required;
        return p;
    }

    private List<Argument> arguments(CodegenOperation op, boolean optionsRequired, boolean everyOperation) {
        return generator.withSignature(generator.decide(op, false), op, optionsRequired, everyOperation, Set.of())
                .arguments();
    }

    @Test
    void anOrdinaryOperationKeepsTheVerbAndThePathOfItsPathItem() {
        DecidedOperation.Http http = SharedOperationGenerator.http("/pets", "get", new Operation());
        assertEquals("get", http.method());
        assertEquals("/pets", http.path());
        assertFalse(http.declared());
    }

    @Test
    void anOperationThatDeclaresItsMethodIsGeneratedWithItAtTheResourcePath() {
        Operation operation = new Operation();
        operation.addExtension(OpenApi32ParserExtension.OPERATION_METHOD, "QUERY");
        DecidedOperation.Http http = SharedOperationGenerator.http("/pets", "post", operation);
        assertEquals("QUERY", http.method());
        assertEquals(OpenApi32ParserExtension.resourcePath("/pets"), http.path());
        assertTrue(http.declared());
    }

    @Test
    void theNamesTheVerbAndThePathAreThoseOfTheOperation() {
        DecidedOperation decided = generator.decide(operation(), false);
        assertEquals("getPetById", decided.methodName());
        assertEquals("GetPetById", decided.typeStem());
        assertEquals("GET", decided.http().method());
        assertEquals("/pet/{petId}", decided.http().path());
    }

    @Test
    void anOperationThatDeclaresItsMethodIsDecidedAsDeclaringIt() {
        CodegenOperation op = operation();
        op.httpMethod = "QUERY";
        assertTrue(generator.decide(op, true).http().declared());
        assertFalse(generator.decide(op, false).http().declared());
    }

    @Test
    void theDocTextCarriesNoHtmlEntities() {
        CodegenOperation op = operation();
        op.summary = "Pets &amp; owners";
        op.notes = "a &lt; b";
        op.unescapedNotes = "say &quot;hi&quot;";
        DecidedOperation.Docs docs = generator.decide(op, false).docs();
        assertEquals("Pets & owners", docs.summary());
        assertEquals("a < b", docs.notes());
        assertEquals("say \"hi\"", docs.unescapedNotes());
        assertNull(SharedOperationGenerator.docText(null));
    }

    @Test
    void decidingLeavesTheOperationItReadsUntouched() {
        CodegenOperation op = operation();
        op.summary = "a &amp; b";
        generator.decide(op, false);
        assertEquals("a &amp; b", op.summary);
    }

    @Test
    void theSignatureIsThePathTheBodyTheServerAndTheOptions() {
        CodegenOperation op = operation();
        op.pathParams = List.of(parameter("petId", "Long", true));
        op.bodyParam = parameter("pet", "Pet", true);
        op.servers = List.of(new CodegenServer());
        op.queryParams = List.of(parameter("verbose", "Boolean", true));
        List<Argument> arguments = arguments(op, true, false);
        assertEquals(List.of(Argument.Role.PATH, Argument.Role.BODY, Argument.Role.OPTIONS, Argument.Role.SERVER),
                arguments.stream().map(Argument::role).collect(Collectors.toList()));
        assertEquals(List.of("Long", "Pet", "GetPetByIdOptions", "GetPetByIdServer"),
                arguments.stream().map(a -> Objects.requireNonNull(a.type()).text()).collect(Collectors.toList()));
    }

    @Test
    void theServerSitsAheadOfAnOptionalOptionsObject() {
        CodegenOperation op = operation();
        op.servers = List.of(new CodegenServer());
        op.headerParams = List.of(parameter("trace", "String", false));
        assertEquals(List.of("server", "options"),
                arguments(op, false, false).stream().map(Argument::name).collect(Collectors.toList()));
    }

    @Test
    void aRequiredArgumentComesAheadOfAnOptionalBody() {
        CodegenOperation op = operation();
        op.bodyParam = parameter("body", "Pet", false);
        op.formParams = List.of(parameter("name", "String", true));
        assertEquals(List.of("options", "body"),
                arguments(op, true, false).stream().map(Argument::name).collect(Collectors.toList()));
    }

    @Test
    void anOptionsObjectIsTakenForParametersAuthenticationOrWhenMinted() {
        CodegenOperation plain = operation();
        assertTrue(arguments(plain, false, false).isEmpty());
        assertEquals(1, arguments(plain, false, true).size());
        CodegenOperation secured = operation();
        secured.hasAuthMethods = true;
        assertEquals(1, arguments(secured, false, false).size());
        CodegenOperation cookies = operation();
        cookies.cookieParams = List.of(parameter("session", "String", false));
        assertEquals(1, arguments(cookies, false, false).size());
    }

    @Test
    void anArgumentKeepsWhetherItsSchemaAdmitsNull() {
        CodegenOperation op = operation();
        CodegenParameter path = parameter("petId", "Long", true);
        path.isNullable = true;
        op.pathParams = List.of(path);
        Argument argument = arguments(op, false, false).get(0);
        assertTrue(argument.nullable());
        assertFalse(argument.optional());
    }

    @Test
    void theReturnTypeIsTheOneTheLanguagePrints() {
        CodegenOperation op = operation();
        op.returnType = "List<Pet>";
        DecidedOperation decided = generator.withSignature(generator.decide(op, false), op, false, false, Set.of("Pet"));
        assertEquals("List<Pet>", Objects.requireNonNull(decided.returnType()).text());
        op.returnType = null;
        assertNull(generator.withSignature(generator.decide(op, false), op, false, false, Set.of()).returnType());
    }

    @Test
    void requiredItemsComeFirstAndEachGroupKeepsItsOrder() {
        assertEquals(List.of("b", "d", "a", "c"),
                SharedOperationGenerator.requiredFirst(List.of("a", "b", "c", "d"), s -> "ac".contains(s)));
    }

    @Test
    void theModelsAreThoseOfEveryParameterTheBodyTheReturnAndEachResponse() {
        CodegenParameter query = new CodegenParameter();
        query.baseType = "Filter";
        CodegenParameter body = new CodegenParameter();
        body.baseType = "Pet";
        CodegenResponse ok = new CodegenResponse();
        ok.baseType = "Order";
        CodegenResponse failed = new CodegenResponse();
        failed.baseType = "Error";
        CodegenOperation op = operation();
        op.allParams = new ArrayList<>(List.of(query, body));
        op.bodyParam = body;
        op.returnBaseType = "Order";
        op.responses = new ArrayList<>(List.of(ok, failed));
        assertEquals(Set.of("Filter", "Pet", "Order", "Error"),
                generator.withModels(generator.decide(op, false), op, Set.of("Filter", "Pet", "Order", "Error")).models());
    }

    @Test
    void aModelIsFoundThroughItemsAndMapValues() {
        CodegenProperty value = new CodegenProperty();
        value.complexType = "Tag";
        CodegenProperty item = new CodegenProperty();
        item.isModel = true;
        item.baseType = "Row";
        item.additionalProperties = value;
        CodegenOperation op = operation();
        op.returnProperty = new CodegenProperty();
        op.returnProperty.items = item;
        assertEquals(Set.of("Row", "Tag"),
                generator.withModels(generator.decide(op, false), op, Set.of("Row", "Tag", "Other")).models());
    }

    @Test
    void aParameterWithoutABaseTypeNamesTheModelItsPrintedTypeNames() {
        CodegenParameter item = parameter("item", "Row1278PATHPARAMETERItemParameter", true);
        CodegenOperation op = operation();
        op.allParams = List.of(item);
        assertEquals(Set.of("Row1278PATHPARAMETERItemParameter"), generator
                .withModels(generator.decide(op, false), op, Set.of("Row1278PATHPARAMETERItemParameter", "Other")).models());
    }

    @Test
    void theCandidatesOfAParameterAreItsBaseTypeItsPrintedNamesAndItsItems() {
        CodegenParameter p = parameter("pets", "List<Pet>", true);
        p.baseType = "array";
        p.items = new CodegenProperty();
        p.items.complexType = "Animal";
        assertEquals(Set.of("array", "List", "Pet", "Animal"), SharedOperationGenerator.parameterModelCandidates(p));
    }

    private DecidedOperation using(String model) {
        CodegenOperation op = operation();
        op.returnBaseType = model;
        return generator.withModels(generator.decide(op, false), op, Set.of(model));
    }

    @Test
    void aModelNoOperationUsesIsNotImportedAndAModelOneUsesIs() {
        List<Map<String, String>> imports = SharedOperationGenerator.imports(
                List.of(Map.of("classname", "Order", "import", "models.Order")),
                List.of(using("Pet")), Set.of("Pet", "Order"), Map.of(), name -> "models." + name);
        assertEquals(List.of(Map.of("classname", "Pet", "import", "models.Pet")), imports);
    }

    @Test
    void aDeclaredMappingIsTheImportOfTheModelItNames() {
        List<Map<String, String>> imports = SharedOperationGenerator.imports(
                List.of(), List.of(using("Pet")), Set.of("Pet"), Map.of("Pet", "other.Pet"), name -> "models." + name);
        assertEquals(List.of(Map.of("classname", "Pet", "import", "other.Pet")), imports);
    }

    @Test
    void aLibraryTypeTakenForAModelIsDroppedAndAnyOtherLibraryImportIsKept() {
        List<Map<String, String>> imports = SharedOperationGenerator.imports(
                List.of(Map.of("classname", "BigDecimal", "import", "models.BigDecimal"),
                        Map.of("classname", "UUID", "import", "java.util.UUID")),
                List.of(), Set.of(), Map.of(), name -> "models." + name);
        assertEquals(List.of(Map.of("classname", "UUID", "import", "java.util.UUID")), imports);
    }

    @Test
    void theImportsAreSortedByClassName() {
        List<Map<String, String>> imports = SharedOperationGenerator.imports(
                List.of(Map.of("classname", "UUID", "import", "java.util.UUID"),
                        Map.of("classname", "Pet", "import", "models.Pet")),
                List.of(using("Pet"), using("Order")), Set.of("Pet", "Order"), Map.of(), name -> "models." + name);
        assertEquals(List.of("Order", "Pet", "UUID"),
                imports.stream().map(entry -> entry.get("classname")).collect(Collectors.toList()));
    }

    @Test
    void aLineThatEndsInALowerCaseNameImportsNoType() {
        assertFalse(SharedOperationGenerator.importsType("com.example.file"));
        assertFalse(SharedOperationGenerator.importsType("from typing import overload"));
        assertTrue(SharedOperationGenerator.importsType("com.example.Pet"));
        assertTrue(SharedOperationGenerator.importsType("from pets import Pet"));
        assertTrue(SharedOperationGenerator.importsType("Pet"));
        assertTrue(SharedOperationGenerator.importsType(""));
        assertTrue(SharedOperationGenerator.importsType(null));
    }
}
