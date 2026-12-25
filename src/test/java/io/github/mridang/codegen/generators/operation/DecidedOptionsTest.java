package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;

class DecidedOptionsTest {

    private static CodegenParameter parameter(String name, boolean required) {
        CodegenParameter parameter = new CodegenParameter();
        parameter.paramName = name;
        parameter.baseName = name + "-wire";
        parameter.dataType = "T";
        parameter.required = required;
        return parameter;
    }

    private static DecidedOptions decide(Map<String, Object> decorators, CodegenParameter... parameters) {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "listThings";
        op.vendorExtensions.put("op", decorators);
        return DecidedOptions.of(op, List.of(parameters), "ListThingsOptions", p -> "cursor".equals(p.paramName));
    }

    @Test
    void theFieldsKeepTheirOrderAndSplitByRequirement() {
        DecidedOptions options = decide(Map.of(), parameter("a", false), parameter("b", true));
        assertEquals(List.of(options.rows().get(1)), options.context().get("requiredParams"));
        assertEquals(List.of(options.rows().get(0)), options.context().get("optionalParams"));
        assertEquals(true, options.context().get("hasRequiredParams"));
        assertEquals(true, options.context().get("hasOptionalParams"));
        assertEquals("a", options.rows().get(0).get("paramName"));
        assertEquals("b-wire", options.rows().get(1).get("baseName"));
    }

    @Test
    void aClassWithoutFieldsHasNeitherKind() {
        DecidedOptions options = decide(Map.of());
        assertEquals(false, options.context().get("hasRequiredParams"));
        assertEquals(false, options.context().get("hasOptionalParams"));
        assertEquals("ListThingsOptions", options.context().get("className"));
        assertEquals("listThings", options.context().get("operationId"));
        assertEquals("ListThingsOptions", options.className());
        assertEquals("listThings", options.operation().operationId);
    }

    @Test
    void aFieldCarriesDeprecationAndWhetherItMayBeGivenAsNull() {
        CodegenParameter old = parameter("old", false);
        old.isDeprecated = true;
        DecidedOptions options = decide(Map.of(), old, parameter("cursor", true));
        assertEquals(true, options.rows().get(0).get("deprecated"));
        assertEquals(false, options.rows().get(0).get("requiredNullable"));
        assertEquals(true, options.rows().get(1).get("requiredNullable"));
    }

    @Test
    void anEmptyDescriptionIsNoDescription() {
        CodegenParameter blank = parameter("a", false);
        blank.description = "";
        CodegenParameter described = parameter("b", false);
        described.description = "How many";
        DecidedOptions options = decide(Map.of(), blank, described);
        assertFalse(options.rows().get(0).containsKey("description"));
        assertEquals("How many", options.rows().get(1).get("description"));
    }

    @Test
    void namedExamplesAreTheCapturedOnes() {
        CodegenParameter with = parameter("a", false);
        with.vendorExtensions = new HashMap<>(Map.of("pluralExamples", List.of(Map.of("value", "3"))));
        CodegenParameter empty = parameter("b", false);
        empty.vendorExtensions = new HashMap<>(Map.of("pluralExamples", List.of()));
        DecidedOptions options = decide(Map.of(), with, empty, parameter("c", false));
        assertEquals(List.of(Map.of("value", "3")), options.rows().get(0).get("pluralExamples"));
        assertEquals(true, options.rows().get(0).get("hasPluralExamples"));
        assertFalse(options.rows().get(1).containsKey("pluralExamples"));
        assertEquals(false, options.rows().get(2).get("hasPluralExamples"));
        assertEquals(List.of(), options.parameters().get(1).vendorExtensions.get("pluralExamples"));
    }

    @Test
    void aPagedOperationCopiesItsOptions() {
        assertEquals(true, decide(Map.of("hasPagesMethod", true)).context().get("hasCopy"));
        assertEquals(false, decide(Map.of()).context().get("hasCopy"));
    }

    @Test
    void aPageAskedForByARequestValueMarksThatField() {
        for (String style : List.of("isToken", "isId", "isOffset", "isPage")) {
            assertMarksTheRequestValue(style);
        }
    }

    private static void assertMarksTheRequestValue(String style) {
        Map<String, Object> pagination =
                Map.of(style, true, "requestParamName", "cursor", "cursorType", "String");
        DecidedOptions options =
                decide(Map.of("pagination", pagination), parameter("limit", false), parameter("cursor", false));
        assertEquals(true, options.context().get("hasCursorCopy"));
        assertEquals("String", options.context().get("cursorType"));
        assertEquals(false, options.rows().get(0).get("isCursor"));
        assertEquals("cursor", Objects.requireNonNull(options.cursorRow()).get("paramName"));
    }

    @Test
    void aPageAskedForByAUrlMarksNoField() {
        DecidedOptions options =
                decide(Map.of("pagination", Map.of("isLink", true)), parameter("cursor", false));
        assertEquals(false, options.context().get("hasCursorCopy"));
        assertNull(options.cursorRow());
    }

    @Test
    void theModelsOfAllFieldsAreNamedOnceInFieldOrder() {
        CodegenParameter first = parameter("a", false);
        first.vendorExtensions.put("decidedModels", new java.util.TreeSet<>(List.of("Pet", "Cat")));
        CodegenParameter second = parameter("b", false);
        second.vendorExtensions.put("decidedModels", new java.util.TreeSet<>(List.of("Cat", "Zoo")));
        DecidedOptions options = decide(Map.of(), first, second, parameter("c", true));
        assertEquals(List.of("Cat", "Pet", "Zoo"), List.copyOf(options.modelNames()));
        assertEquals(List.of("Cat", "Pet", "Zoo"), options.context().get("modelImports"));
        assertEquals(true, options.context().get("hasModelImports"));
    }

    @Test
    void fieldsThatNameNoModelHaveNoModelImports() {
        DecidedOptions options = decide(Map.of(), parameter("a", false));
        assertEquals(true, options.modelNames().isEmpty());
        assertEquals(List.of(), options.context().get("modelImports"));
        assertEquals(false, options.context().get("hasModelImports"));
    }
}
