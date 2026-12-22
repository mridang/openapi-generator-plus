package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedParameter.Query;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenMediaType;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class DecidedParameterTest {

    @Test
    void deepObjectWinsOverEveryOtherQueryKind() {
        CodegenParameter param = query();
        param.isDeepObject = true;
        param.required = true;
        param.isNullable = true;
        param.isAllowEmptyValue = true;

        assertTrue(decide(param).queryDeepObject());
        assertFalse(decide(param).queryRequiredNullable());
    }

    @Test
    void contentWinsOverTheStyledKinds() {
        CodegenParameter param = query();
        LinkedHashMap<String, CodegenMediaType> content = new LinkedHashMap<>();
        content.put("application/json", new CodegenMediaType(null, null, null));
        param.setContent(content);
        param.isAllowEmptyValue = true;

        assertTrue(decide(param).queryContent());
        assertFalse(decide(param).queryStyledAllowEmpty());
    }

    @Test
    void requiredNullableWinsOverAllowEmptyValue() {
        CodegenParameter param = query();
        param.required = true;
        param.isNullable = true;
        param.isAllowEmptyValue = true;

        assertEquals(Query.REQUIRED_NULLABLE, decide(param).query());
    }

    @Test
    void requiredNullableNeedsAQueryParameter() {
        CodegenParameter param = new CodegenParameter();
        param.required = true;
        param.isNullable = true;

        assertEquals(Query.STYLED, decide(param).query());
    }

    @Test
    void allowEmptyValueSelectsTheStyledKind() {
        CodegenParameter param = query();
        param.isAllowEmptyValue = true;

        assertTrue(decide(param).queryStyledAllowEmpty());
        assertTrue(decide(query()).queryStyled());
    }

    @Test
    void onlyThePlainStringTypeIsStringTyped() {
        CodegenParameter param = query();
        param.isString = true;
        param.dataType = "String";
        assertTrue(decide(param).stringTyped());

        param.dataType = "URI";
        assertFalse(decide(param).stringTyped());

        param.dataType = "String";
        param.isUuid = true;
        assertFalse(decide(param).stringTyped());

        param.isUuid = false;
        param.isString = false;
        assertFalse(decide(param).stringTyped());
    }

    @Test
    void readsTheFlagsCapturedFromTheDocument() {
        CodegenParameter param = query();
        assertFalse(decide(param).allowReserved());
        assertFalse(decide(param).cookieStyle());

        param.vendorExtensions.put("allowReserved", true);
        param.vendorExtensions.put("cookieStyle", true);
        assertTrue(decide(param).allowReserved());
        assertTrue(decide(param).cookieStyle());
    }

    @Test
    void reservedPathValuesNeedOpenApi32() {
        CodegenParameter param = new CodegenParameter();
        param.isPathParam = true;
        param.vendorExtensions.put("allowReserved", true);

        assertFalse(DecidedParameter.of(param, "String", "Id", false).pathAllowReserved());
        assertTrue(DecidedParameter.of(param, "String", "Id", true).pathAllowReserved());
        assertFalse(DecidedParameter.of(query(), "String", "Id", true).pathAllowReserved());
    }

    @Test
    void aPartHasANestedEncodingOnlyWhenItIsEncodedAndDeclaresOne() {
        CodegenParameter param = query();
        param.isFormParam = true;
        param.vendorExtensions.put(PositionalParts.NESTED, Map.of("named", Map.of()));
        assertNull(decide(param).partNested());

        param.vendorExtensions.put("partEncoded", true);
        assertEquals(Map.of("named", Map.of()), decide(param).partNested());

        param.vendorExtensions.remove(PositionalParts.NESTED);
        assertNull(decide(param).partNested());
    }

    @Test
    void readsThePartChoiceAndTheHeadersTheCallerSupplies() {
        CodegenParameter option = new CodegenParameter();
        DecidedParameter decidedOption = decide(option);
        option.vendorExtensions.put("decided", decidedOption);
        CodegenParameter param = new CodegenParameter();
        param.vendorExtensions.put("partEncoded", true);
        param.vendorExtensions.put("partChoices", List.of("image/png", "image/jpeg"));
        param.vendorExtensions.put("partTypeOption", option);
        param.vendorExtensions.put("partHeaderOptions", List.of(Map.of("name", "X-Note-Id", "param", option)));
        assertTrue(decide(param).partChoices().isEmpty());
        assertNull(decide(param).partTypeOption());
        assertTrue(decide(param).partHeaderOptions().isEmpty());

        param.isFormParam = true;
        assertEquals(List.of("image/png", "image/jpeg"), decide(param).partChoices());
        assertEquals(decidedOption, decide(param).partTypeOption());
        assertEquals(1, decide(param).partHeaderOptions().size());
        assertEquals("X-Note-Id", decide(param).partHeaderOptions().get(0).name());
        assertEquals(decidedOption, decide(param).partHeaderOptions().get(0).option());

        param.vendorExtensions.remove("partChoices");
        param.vendorExtensions.remove("partTypeOption");
        param.vendorExtensions.remove("partHeaderOptions");
        assertTrue(decide(param).partChoices().isEmpty());
        assertNull(decide(param).partTypeOption());
        assertTrue(decide(param).partHeaderOptions().isEmpty());
    }

    @Test
    void readsTheEncodingOfAFormField() {
        CodegenParameter param = new CodegenParameter();
        param.vendorExtensions.put("allowReserved", true);
        param.vendorExtensions.put("formStyled", true);
        param.vendorExtensions.put("partEncoded", true);
        param.vendorExtensions.put("partContentType", "text/csv");
        param.vendorExtensions.put("partHeaders", List.of("X-Part"));
        assertFalse(decide(param).formAllowReserved());
        assertFalse(decide(param).formStyled());
        assertFalse(decide(param).partEncoded());
        assertNull(decide(param).partContentType());
        assertEquals(List.of(), decide(param).partHeaders());

        param.isFormParam = true;
        assertTrue(decide(param).formAllowReserved());
        assertTrue(decide(param).formStyled());
        assertTrue(decide(param).partEncoded());
        assertEquals("text/csv", decide(param).partContentType());
        assertEquals(List.of("X-Part"), decide(param).partHeaders());
    }

    @Test
    void readsWhatIsDecidedAfterTheView() {
        CodegenParameter param = query();
        DecidedParameter decided = decide(param);
        assertNull(decided.namedExamples());
        assertNull(decided.emptyTextGuard());
        assertNull(decided.optionsMayBeAbsent());

        param.vendorExtensions.put("pluralExamples", List.of("one"));
        param.vendorExtensions.put("guardsEmpty", true);
        param.vendorExtensions.put("param", Map.of("optionsNullable", true));
        assertEquals(List.of("one"), decided.namedExamples());
        assertEquals(true, decided.emptyTextGuard());
        assertEquals(true, decided.optionsMayBeAbsent());
    }

    @Test
    void readsTheTypeFlagsOfTheParameter() {
        CodegenParameter param = query();
        DecidedParameter decided = decide(param);
        assertFalse(decided.paramDate() || decided.paramUuid() || decided.paramByteArray()
                || decided.paramBinary() || decided.paramFile() || decided.paramModel() || decided.paramMap()
                || decided.paramNullable() || decided.paramEnumReference());
        assertNull(decided.paramCollectionFormat());

        param.isDate = true;
        param.isUuid = true;
        param.isByteArray = true;
        param.isBinary = true;
        param.isFile = true;
        param.isModel = true;
        param.isMap = true;
        param.isNullable = true;
        param.isEnumRef = true;
        param.collectionFormat = "csv";
        assertTrue(decided.paramDate() && decided.paramUuid() && decided.paramByteArray()
                && decided.paramBinary() && decided.paramFile() && decided.paramModel() && decided.paramMap()
                && decided.paramNullable() && decided.paramEnumReference());
        assertEquals("csv", decided.paramCollectionFormat());
    }

    @Test
    void readsTheFlagsOtherPassesLeaveOnTheParameter() {
        CodegenParameter param = query();
        DecidedParameter decided = decide(param);
        assertNull(decided.paramOptionsRequired());
        assertNull(decided.paramSwiftContent());
        assertNull(decided.paramGoContent());

        param.vendorExtensions.put("op", Map.of("optionsParamRequired", true));
        param.vendorExtensions.put("swiftContent", true);
        param.vendorExtensions.put("goContent", true);
        assertEquals(true, decided.paramOptionsRequired());
        assertEquals(true, decided.paramSwiftContent());
        assertEquals(true, decided.paramGoContent());
    }

    @Test
    void keepsTheGetterName() {
        assertEquals("PetId", decide(query()).getterName());
    }

    @Test
    void binaryAndDateValuesAreDecidedForTheValueAndItsItems() {
        CodegenParameter param = query();
        assertFalse(decide(param).paramByteArray());
        assertFalse(decide(param).valueBase64Items());
        assertFalse(decide(param).paramDate());
        assertFalse(decide(param).valueDateItems());

        param.isByteArray = true;
        param.isDate = true;
        assertTrue(decide(param).paramByteArray());
        assertTrue(decide(param).paramDate());

        param.items = new CodegenProperty();
        param.items.isByteArray = true;
        param.items.isDate = true;
        assertTrue(decide(param).valueBase64Items());
        assertTrue(decide(param).valueDateItems());
    }

    @Test
    void theCollectionFormatIsTheOneOfTheParameter() {
        CodegenParameter param = query();
        assertNull(decide(param).paramCollectionFormat());
        param.collectionFormat = "csv";
        assertEquals("csv", decide(param).paramCollectionFormat());
    }

    @Test
    void aFormFieldReportsItsEncodingAndAnyOtherParameterReportsNone() {
        CodegenParameter other = query();
        other.vendorExtensions.put("allowReserved", true);
        other.vendorExtensions.put("partEncoded", true);
        DecidedParameter plain = decide(other);
        assertFalse(plain.formAllowReserved() || plain.formStyled() || plain.partEncoded());
        assertNull(plain.partContentType());
        assertEquals(java.util.List.of(), plain.partHeaders());

        CodegenParameter field = query();
        field.isFormParam = true;
        field.vendorExtensions.put("allowReserved", true);
        field.vendorExtensions.put("formStyled", true);
        field.vendorExtensions.put("partEncoded", true);
        field.vendorExtensions.put("partContentType", "d");
        field.vendorExtensions.put("partHeaders", java.util.List.of("e"));
        DecidedParameter decided = decide(field);
        assertTrue(decided.formAllowReserved() && decided.formStyled() && decided.partEncoded());
        assertEquals("d", decided.partContentType());
        assertEquals(java.util.List.of("e"), decided.partHeaders());
    }

    private static DecidedParameter decide(CodegenParameter param) {
        return DecidedParameter.of(param, "String", "PetId", false);
    }

    private static CodegenParameter query() {
        CodegenParameter param = new CodegenParameter();
        param.isQueryParam = true;
        return param;
    }

    @org.junit.jupiter.api.Test
    void aRequiredStructuredValueIsAlwaysSetAndAListOrAMapIsNot() {
        org.openapitools.codegen.CodegenParameter model = new org.openapitools.codegen.CodegenParameter();
        model.required = true;
        model.isModel = true;
        org.openapitools.codegen.CodegenParameter list = new org.openapitools.codegen.CodegenParameter();
        list.required = true;
        list.isArray = true;
        org.openapitools.codegen.CodegenParameter map = new org.openapitools.codegen.CodegenParameter();
        map.required = true;
        map.isMap = true;
        org.openapitools.codegen.CodegenParameter optional = new org.openapitools.codegen.CodegenParameter();
        org.junit.jupiter.api.Assertions.assertAll(
                () -> org.junit.jupiter.api.Assertions.assertTrue(
                        DecidedParameter.of(model, null, "Scope", false).valueAlwaysSet()),
                () -> org.junit.jupiter.api.Assertions.assertFalse(
                        DecidedParameter.of(list, null, "Expand", false).valueAlwaysSet()),
                () -> org.junit.jupiter.api.Assertions.assertFalse(
                        DecidedParameter.of(map, null, "Extra", false).valueAlwaysSet()),
                () -> org.junit.jupiter.api.Assertions.assertFalse(
                        DecidedParameter.of(optional, null, "Filter", false).valueAlwaysSet()),
                () -> org.junit.jupiter.api.Assertions.assertTrue(
                        DecidedParameter.of(list, null, "Expand", false).valueList()));
    }

    @Test
    void theDescriptionIsWrittenAsTheLanguageSpellsALineOfDocumentation() {
        org.openapitools.codegen.CodegenParameter parameter = new org.openapitools.codegen.CodegenParameter();
        parameter.description = "a b";
        DecidedParameter view = DecidedParameter.of(parameter, "String", "getX", false)
                .withDocLine(text -> "<" + text + ">");
        org.junit.jupiter.api.Assertions.assertEquals("<a b>", view.paramDocLine());
        parameter.description = null;
        org.junit.jupiter.api.Assertions.assertEquals("<>", view.paramDocLine());
    }

    private static CodegenParameter typed(java.util.function.Consumer<CodegenParameter> arrange) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.dataType = "Printed<Type>";
        arrange.accept(parameter);
        return parameter;
    }

    private static CodegenParameter listOf(java.util.function.Consumer<org.openapitools.codegen.CodegenProperty> arrange) {
        final org.openapitools.codegen.CodegenProperty items = new org.openapitools.codegen.CodegenProperty();
        items.dataType = "Printed<Item>";
        arrange.accept(items);
        return typed(p -> {
            p.isArray = true;
            p.items = items;
        });
    }

    @Test
    void theSchemaTagSaysHowTheTextIsWrittenAndNeverThePrintedType() {
        assertEquals("date", DecidedParameter.schemaTagOf(typed(p -> p.isDate = true)));
        assertEquals("date[]", DecidedParameter.schemaTagOf(listOf(i -> i.isDate = true)));
        assertEquals("time", DecidedParameter.schemaTagOf(typed(p -> p.dataFormat = "time")));
        assertEquals("time[]", DecidedParameter.schemaTagOf(listOf(i -> i.dataFormat = "time")));
        assertEquals("uuid", DecidedParameter.schemaTagOf(typed(p -> {
            p.isString = true;
            p.isUuid = true;
        })));
        assertEquals("uuid[]", DecidedParameter.schemaTagOf(listOf(i -> i.isUuid = true)));
    }

    @Test
    void theSchemaTagOfANamedEnumIsItsName() {
        assertEquals("Color", DecidedParameter.schemaTagOf(typed(p -> {
            p.isEnumRef = true;
            p.dataType = "Color";
        })));
        assertEquals("Color[]", DecidedParameter.schemaTagOf(listOf(i -> {
            i.isEnumRef = true;
            i.dataType = "Color";
        })));
    }

    @Test
    void theSchemaTagOfAnyOtherValueIsItsOpenApiType() {
        assertEquals("string", DecidedParameter.schemaTagOf(typed(p -> p.isString = true)));
        assertEquals("string", DecidedParameter.schemaTagOf(typed(p -> p.isDateTime = true)));
        assertEquals("integer", DecidedParameter.schemaTagOf(typed(p -> p.isLong = true)));
        assertEquals("number", DecidedParameter.schemaTagOf(typed(p -> p.isDouble = true)));
        assertEquals("boolean", DecidedParameter.schemaTagOf(typed(p -> p.isBoolean = true)));
        assertEquals("object", DecidedParameter.schemaTagOf(typed(p -> p.isModel = true)));
        assertEquals("any", DecidedParameter.schemaTagOf(typed(p -> p.isAnyType = true)));
        assertEquals("array", DecidedParameter.schemaTagOf(listOf(i -> i.isString = true)));
        assertEquals("array", DecidedParameter.schemaTagOf(listOf(i -> i.isArray = true)));
        assertEquals("array", DecidedParameter.schemaTagOf(typed(p -> p.isArray = true)));
    }

    @Test
    void theRefusalNamesTheParameterAsTheDocumentDoes() {
        CodegenParameter header = new CodegenParameter();
        header.baseName = "X-Correlation-Id";
        header.paramName = "x_correlation_id";
        header.vendorExtensions.put("op", java.util.Map.of(DecidedParameter.CALL_NAME, "PetApi.get_pet"));
        assertEquals("Missing the required parameter 'X-Correlation-Id' when calling PetApi.get_pet",
                DecidedParameter.of(header, null, "x", false).requiredMessage());
        CodegenParameter reserved = new CodegenParameter();
        reserved.isPathParam = true;
        reserved.baseName = "file";
        reserved.paramName = "_file";
        assertEquals("Missing the required parameter 'file' when calling A.b",
                DecidedParameter.requiredText(reserved, "A.b"));
        CodegenParameter body = new CodegenParameter();
        body.isBodyParam = true;
        body.baseName = "Pet";
        body.paramName = "pet";
        assertEquals("Missing the required parameter 'body' when calling A.b",
                DecidedParameter.requiredText(body, "A.b"));
    }

    @Test
    void theRefusalIsTheInsideOfADoubleQuotedLiteral() {
        CodegenParameter query = new CodegenParameter();
        query.baseName = "a\"b$c";
        assertEquals("Missing the required parameter 'a\\\"b$c' when calling ",
                DecidedParameter.of(query, null, "x", false)
                        .withQuotedLiteral(text -> text.replace("\"", "\\\""))
                        .requiredMessage());
    }
}
