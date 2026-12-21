package io.github.mridang.codegen.generators.swift;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class SwiftRequestParameterTest {

    private static CodegenParameter parameter(boolean required, boolean optionsRequired) {
        final CodegenParameter p = new CodegenParameter();
        p.paramName = "id";
        p.baseName = "the-id";
        p.dataType = "String";
        p.required = required;
        p.vendorExtensions.put("wireLiteral", "the-id");
        p.vendorExtensions.put("op", Map.of("optionsParamRequired", optionsRequired));
        p.vendorExtensions.put("param", Map.of("optionsNullable", !optionsRequired));
        return decide(p);
    }

    private static CodegenParameter decide(CodegenParameter p) {
        p.vendorExtensions.put("decided", DecidedParameter.of(p, "String", "Id", false));
        return p;
    }

    private static SwiftRequestParameter row(CodegenParameter p) {
        return new SwiftRequestParameter(p, true);
    }

    @Test
    void aFormFieldIsWrittenAsItsValueUnlessAnEncodingApplies() {
        final CodegenParameter plain = decide(parameter(true, true));
        assertEquals("options.id", row(plain).formValueExpression());
        plain.isDate = true;
        assertEquals("ValueSerializer.calendarDateValue(options.id, schemaType: \"date\")", row(plain).formValueExpression());
    }

    @Test
    void theEmptinessCheckFollowsWhetherTheValueMayBeNil() {
        assertEquals("!options.id.isEmpty", SwiftRequestParameter.emptyGuardCondition(false, "id"));
        assertEquals("options.id?.isEmpty != true", SwiftRequestParameter.emptyGuardCondition(true, "id"));
    }

    @Test
    void aRequiredValueIsCheckedOnlyWhenItsOptionsMustBePassed() {
        final CodegenParameter p = parameter(true, true);
        p.vendorExtensions.put("guardsEmpty", true);
        decide(p);
        assertEquals(0, new SwiftRequestParameter(p, false).emptyGuards().size());
        assertEquals(1, row(p).emptyGuards().size());
        p.isDate = true;
        assertEquals(2, row(p).emptyGuards().size());
    }

    @Test
    void aRequiredPathValueIsCheckedByItsType() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(0, row(p).when().getOrDefault("textPathGuards", java.util.List.of()).size());
        p.isString = true;
        assertEquals(1, row(p).when().getOrDefault("textPathGuards", java.util.List.of()).size());
        assertEquals(0, row(p).when().getOrDefault("datePathGuards", java.util.List.of()).size());
        p.isString = false;
        p.isDate = true;
        assertEquals(1, row(p).when().getOrDefault("datePathGuards", java.util.List.of()).size());
        assertEquals("date", row(p).schemaType());
    }

    @Test
    void aValueIsSerializedAsADocumentOrByItsStyle() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(1, row(p).styledValues().size());
        p.vendorExtensions.put("swiftContent", true);
        assertEquals(1, row(p).contentValues().size());
        assertEquals(0, row(p).styledValues().size());
    }

    @Test
    void aQueryIsBoundByWhetherItAndItsOptionsMayBeAbsent() {
        assertEquals(1, row(parameter(true, true)).when().getOrDefault("requiredQueries", java.util.List.of()).size());
        assertEquals(1, row(parameter(false, true)).when().getOrDefault("optionalQueries", java.util.List.of()).size());
        assertEquals(1, row(parameter(false, false)).when().getOrDefault("absentOptionsQueries", java.util.List.of()).size());
        assertEquals(0, row(parameter(false, false)).when().getOrDefault("optionalQueries", java.util.List.of()).size());
    }

    @Test
    void aQueryTakesOneStatement() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(1, row(p).styledQueries().size());
        p.isAllowEmptyValue = true;
        assertEquals(1, row(p).when().getOrDefault("emptyValueQueries", java.util.List.of()).size());
        assertEquals(0, row(p).styledQueries().size());
        assertEquals(0, row(p).deepObjectQueries().size());
        assertEquals(0, row(p).contentQueries().size());
    }

    @Test
    void aHeaderIsWrittenDirectlyOnlyWhenItIsAlwaysThere() {
        final SwiftRequestParameter direct = row(parameter(true, true));
        assertEquals(1, direct.when().getOrDefault("directWrites", java.util.List.of()).size());
        assertEquals("options.id", direct.value());
        assertEquals("", direct.indent());
        final SwiftRequestParameter optional = row(parameter(false, true));
        assertEquals(1, optional.optionalWrites().size());
        assertEquals("val", optional.value());
        assertEquals("    ", optional.indent());
        assertEquals(1, row(parameter(false, false)).when().getOrDefault("absentOptionsWrites", java.util.List.of()).size());
    }

    @Test
    void aCookieIsWrittenAsPairsForItsStyleAndCheckedOtherwise() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(1, row(p).styledCookies().size());
        assertEquals(1, row(p).unless().getOrDefault("cookieStyle", List.of()).size());
        p.vendorExtensions.put("cookieStyle", true);
        decide(p);
        assertEquals(1, row(p).when().getOrDefault("cookieStyle", List.of()).size());
        assertEquals(0, row(p).unless().getOrDefault("cookieStyle", List.of()).size());
    }

    @Test
    void aFormFieldIsUnwrappedByWhetherItAndItsOptionsMayBeAbsent() {
        assertEquals(1, row(parameter(true, true)).when().getOrDefault("directFields", java.util.List.of()).size());
        assertEquals(1, row(parameter(true, false)).when().getOrDefault("requiredAbsentFields", java.util.List.of()).size());
        assertEquals(1, row(parameter(false, true)).optionalFields().size());
        assertEquals(1, row(parameter(false, false)).when().getOrDefault("optionalAbsentFields", java.util.List.of()).size());
        assertEquals("options.id", row(parameter(true, true)).formValue());
        assertEquals("val", row(parameter(false, true)).formValue());
    }

    @Test
    void anEncodedPartCarriesItsContentTypeAndHeaders() {
        final CodegenParameter p = parameter(true, false);
        p.isFormParam = true;
        assertEquals(0, row(p).when().getOrDefault("partEncoded", List.of()).size());
        assertEquals(1, row(p).when().getOrDefault("untypedParts", java.util.List.of()).size());
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partContentType", "text/csv");
        p.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1")));
        decide(p);
        assertEquals(1, row(p).when().getOrDefault("partEncoded", List.of()).size());
        assertEquals(List.of("text/csv"), row(p).partContentTypes());
        assertEquals("X-A", row(p).partHeaders().get(0).get("name"));
        assertEquals("", row(p).nestedArgument());
    }

    @Test
    void aFormFieldHasOneValueForm() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(1, row(p).when().getOrDefault("plainFieldsFlag", java.util.List.of()).size());
        p.isDate = true;
        assertEquals(1, row(p).when().getOrDefault("dateFields", java.util.List.of()).size());
        assertEquals(0, row(p).when().getOrDefault("plainFieldsFlag", java.util.List.of()).size());
    }

    @Test
    void aPathValueThatAllowsReservedCharactersIsWrappedInTheCall() {
        final CodegenParameter p = parameter(true, true);
        p.isPathParam = true;
        p.vendorExtensions.put("allowReserved", true);
        p.vendorExtensions.put("decided", DecidedParameter.of(p, "String", "Id", true));
        assertEquals("ValueSerializer.allowReservedInPath(", row(p).reservedValueOpen());
        assertEquals(")", row(p).reservedValueClose());
    }

    @Test
    void aPathValueThatDoesNotAllowReservedCharactersIsNotWrapped() {
        final CodegenParameter p = parameter(true, true);
        p.isPathParam = true;
        assertEquals("", row(p).reservedValueOpen());
        assertEquals("", row(p).reservedValueClose());
    }
}
