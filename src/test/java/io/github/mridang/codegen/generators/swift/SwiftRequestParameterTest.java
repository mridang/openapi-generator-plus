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
        return new SwiftRequestParameter(p, true, "Pets.getPet");
    }

    @Test
    void aFormFieldIsWrittenAsItsValueUnlessAnEncodingApplies() {
        final CodegenParameter plain = decide(parameter(true, true));
        assertEquals("options.id", row(plain).formValueExpression());
        plain.isDate = true;
        assertEquals("ValueSerializer.calendarDateValue(options.id, schemaType: \"date\")", row(plain).formValueExpression());
    }

    private static CodegenParameter formField(boolean required) {
        final CodegenParameter p = new CodegenParameter();
        p.paramName = "id";
        p.baseName = "the-id";
        p.dataType = "String";
        p.style = "form";
        p.isExplode = true;
        p.required = required;
        p.isFormParam = true;
        p.vendorExtensions.put("wireLiteral", "the-id");
        return p;
    }

    private static String formExpression(CodegenParameter p) {
        return row(decide(p)).formValueExpression();
    }

    private static final String STYLED = "ValueSerializer.serializeStyled(\"the-id\", value: options.id, location: "
            + "\"query\", schemaType: \"string\", collectionFormat: \"\", style: \"form\", explode: true)";

    @Test
    void anOptionalFormFieldReadsItsUnwrappedValue() {
        assertEquals("val", formExpression(formField(false)));
    }

    @Test
    void aStyledFormFieldIsWrittenByItsStyle() {
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("formStyled", true);
        assertEquals(STYLED, formExpression(p));
    }

    @Test
    void aFormFieldThatAllowsReservedCharactersIsWrappedAroundItsValue() {
        final CodegenParameter plain = formField(true);
        plain.vendorExtensions.put("allowReserved", true);
        assertEquals("ValueSerializer.maybeAllowReserved(options.id, allowReserved: true)", formExpression(plain));

        final CodegenParameter styled = formField(true);
        styled.vendorExtensions.put("allowReserved", true);
        styled.vendorExtensions.put("formStyled", true);
        assertEquals("ValueSerializer.maybeAllowReserved(" + STYLED + ", allowReserved: true)",
                formExpression(styled));

        final CodegenParameter date = formField(true);
        date.isDate = true;
        date.vendorExtensions.put("allowReserved", true);
        assertEquals("ValueSerializer.maybeAllowReserved(ValueSerializer.calendarDateValue(options.id, "
                + "schemaType: \"date\"), allowReserved: true)", formExpression(date));
    }

    @Test
    void anEncodedPartWithADeclaredTypeAndHeadersWritesThemInline() {
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partContentType", "image/png");
        p.vendorExtensions.put("partHeaders", List.of(
                Map.of("name", "X-A", "value", "1", "separator", ", "),
                Map.of("name", "X-B", "value", "2", "separator", "")));
        assertEquals("ValueSerializer.encodedPart(options.id, contentType: \"image/png\", headers: "
                + "[(name: \"X-A\", value: \"1\"), (name: \"X-B\", value: \"2\")])", formExpression(p));
    }

    @Test
    void anEncodedPartWithoutADeclaredTypeWritesNilAndNoHeaders() {
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        assertEquals("ValueSerializer.encodedPart(options.id, contentType: nil, headers: [])", formExpression(p));
    }

    @Test
    void anEncodedPartAroundAStyledReservedValueNestsTheCalls() {
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("formStyled", true);
        p.vendorExtensions.put("allowReserved", true);
        assertEquals("ValueSerializer.encodedPart(ValueSerializer.maybeAllowReserved(" + STYLED
                + ", allowReserved: true), contentType: nil, headers: [])", formExpression(p));
    }

    @Test
    void aPartWhoseTypeTheCallerChoosesIsCheckedAgainstTheListedTypes() {
        final CodegenParameter option = new CodegenParameter();
        option.paramName = "idType";
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partTypeOption", option);
        p.vendorExtensions.put("partChoices", List.of("image/png", "image/gif"));
        assertEquals("ValueSerializer.encodedPart(options.id, contentType: try ValueSerializer.partContentType("
                + "\"the-id\", chosen: options.idType, allowed: [\"image/png\", \"image/gif\"]), headers: "
                + "try ValueSerializer.partHeaders(\"the-id\", fixed: [], supplied: []))", formExpression(p));
    }

    @Test
    void aPartWithSuppliedHeadersChecksThemAndKeepsItsDeclaredType() {
        final CodegenParameter header = new CodegenParameter();
        header.paramName = "token";
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partContentType", "image/png");
        p.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A", "value", "1", "separator", "")));
        p.vendorExtensions.put("partHeaderOptions", List.of(Map.of("name", "X-T", "param", header)));
        assertEquals("ValueSerializer.encodedPart(options.id, contentType: \"image/png\", headers: "
                + "try ValueSerializer.partHeaders(\"the-id\", fixed: [(name: \"X-A\", value: \"1\")], "
                + "supplied: [(name: \"X-T\", value: options.token)]))", formExpression(p));
    }

    @Test
    void aSuppliedHeaderOnAnUntypedPartWritesNilForItsType() {
        final CodegenParameter header = new CodegenParameter();
        header.paramName = "token";
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put("partHeaderOptions", List.of(Map.of("name", "X-T", "param", header)));
        assertEquals("ValueSerializer.encodedPart(options.id, contentType: nil, headers: "
                + "try ValueSerializer.partHeaders(\"the-id\", fixed: [], supplied: [(name: \"X-T\", "
                + "value: options.token)]))", formExpression(p));
    }

    @Test
    void aNestedEncodingEndsTheEncodedPart() {
        final CodegenParameter p = formField(true);
        p.vendorExtensions.put("partEncoded", true);
        p.vendorExtensions.put(io.github.mridang.codegen.generators.operation.PositionalParts.NESTED, Map.of());
        assertEquals("ValueSerializer.encodedPart(options.id, contentType: nil, headers: [], nested: "
                + "ValueSerializer.NestedEncoding(named: [:], prefix: [], item: nil))", formExpression(p));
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
        assertEquals(0, new SwiftRequestParameter(p, false, "Pets.getPet").emptyGuards().size());
        assertEquals(1, row(p).emptyGuards().size());
        p.isDate = true;
        assertEquals(2, row(p).emptyGuards().size());
    }

    @Test
    void aRequiredPathValueIsCheckedByItsType() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(List.of(), row(p).pathGuardLines());
        p.isString = true;
        assertEquals(List.of("try ValueSerializer.requirePathParam(\"\", "
                + p.paramName + ", operation: \"Pets.getPet\")"), row(p).pathGuardLines());
        p.isString = false;
        p.isDate = true;
        assertEquals(1, row(p).pathGuardLines().size());
        assertEquals("date", row(p).schemaType());
    }

    @Test
    void aValueIsSerializedAsADocumentOrByItsStyle() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(1, row(p).styledValues().size());
        assertEquals(List.of(), row(p).contentPathValues());
        assertEquals(List.of(), row(p).contentHeaderLines());
        p.vendorExtensions.put("swiftContent", true);
        p.vendorExtensions.put("wireLiteral", "X-Id");
        assertEquals(
                List.of("ValueSerializer.encodeStyledPathValue(try ObjectSerializer.serialize(id))"),
                row(p).contentPathValues());
        assertEquals(
                List.of("headerParams[\"X-Id\"] = try ObjectSerializer.serialize(options.id)"),
                row(p).contentHeaderLines());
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
        assertEquals(1, row(p).styledQueries().size());
        assertEquals(0, row(p).deepObjectQueries().size());
        assertEquals(0, row(p).contentQueries().size());
    }

    @Test
    void aHeaderIsWrittenDirectlyOnlyWhenItIsAlwaysThere() {
        final SwiftRequestParameter direct = row(parameter(true, true));
        assertEquals(1, direct.when().getOrDefault("directWrites", java.util.List.of()).size());
        assertEquals("options.id", direct.value());
        final SwiftRequestParameter optional = row(parameter(false, true));
        assertEquals(1, optional.optionalWrites().size());
        assertEquals("val", optional.value());
        assertEquals(1, row(parameter(false, false)).when().getOrDefault("absentOptionsWrites", java.util.List.of()).size());
    }

    @Test
    void aCookieIsWrittenAsPairsForItsStyleAndCheckedOtherwise() {
        final CodegenParameter p = parameter(true, true);
        assertEquals(1, row(p).styledCookies().size());
        assertEquals(1, row(p).plainCookieBlocks().size());
        p.vendorExtensions.put("cookieStyle", true);
        decide(p);
        assertEquals(1, row(p).cookieStyleBlocks().size());
        assertEquals(0, row(p).plainCookieBlocks().size());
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
