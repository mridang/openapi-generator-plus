package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class PythonParameterViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private static CodegenParameter query(String... flags) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isQueryParam = true;
        for (final String flag : flags) {
            parameter.vendorExtensions.put(flag, true);
        }
        parameter.vendorExtensions.put(
                "decided", DecidedParameter.of(parameter, null, "getX", false));
        return parameter;
    }

    private static PythonParameterView of(CodegenParameter parameter) {
        return new PythonParameterView(parameter, text -> "c:" + text);
    }

    @Test
    void valuesCountAsPresentUnlessNullFalseOrEmpty() {
        assertFalse(OptionalBlock.isSet(null));
        assertFalse(OptionalBlock.isSet(false));
        assertFalse(OptionalBlock.isSet(""));
        assertFalse(OptionalBlock.isSet(List.of()));
        assertTrue(OptionalBlock.isSet("x"));
        assertTrue(OptionalBlock.isSet(List.of(1)));
        assertTrue(OptionalBlock.isSet(1));
    }

    @Test
    void theFlagsOfTheParameterBecomeBlocks() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.required = true;
        parameter.isString = true;
        parameter.isDeprecated = true;
        assertEquals(YES, of(parameter).when().getOrDefault("requiredFlag", java.util.List.of()));
        assertEquals(YES, of(parameter).when().getOrDefault("stringChecks", java.util.List.of()));
        assertEquals(true, of(parameter).deprecations());
        assertEquals(NO, of(new CodegenParameter()).when().getOrDefault("requiredFlag", java.util.List.of()));
        assertEquals(NO, of(new CodegenParameter()).when().getOrDefault("stringChecks", java.util.List.of()));
        assertEquals(false, of(new CodegenParameter()).deprecations());
    }

    @Test
    void theEmptyChecksAndFormValueNameTheParameter() {
        final CodegenParameter parameter = query();
        parameter.paramName = "limit";
        parameter.isString = true;
        assertEquals(" or limit == ''", of(parameter).emptyCheck());
        assertEquals(" or options.limit == ''", of(parameter).optionEmptyCheck());
        assertEquals("options.limit", of(parameter).formValueText());
        parameter.isString = false;
        assertEquals("", of(parameter).emptyCheck());
        assertEquals("", of(parameter).optionEmptyCheck());
    }

    @Test
    void theReservedAndFormatArgumentsAreDecidedValues() {
        final CodegenParameter parameter = query();
        assertEquals("False", of(parameter).reservedText());
        assertEquals("False", of(parameter).formReservedText());
    }

    @Test
    void aQueryParameterKeepingReservedCharactersSaysSo() {
        final CodegenParameter parameter = query("allowReserved");
        assertEquals("True", of(parameter).reservedText());
        assertEquals("False", of(parameter).formReservedText());
    }

    @Test
    void aFormParameterKeepingReservedCharactersWrapsItsValue() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isFormParam = true;
        parameter.paramName = "note";
        parameter.vendorExtensions.put("allowReserved", true);
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, null, "getX", false));
        assertEquals("True", of(parameter).formReservedText());
        assertEquals("ValueSerializer.maybe_allow_reserved(options.note, True)", of(parameter).formValueText());
    }

    @Test
    void aDeprecatedParameterNamesItsDeprecationInTheDocumentationLine() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isDeprecated = true;
        assertEquals(" (deprecated)", of(parameter).deprecatedText());
        assertEquals("", of(new CodegenParameter()).deprecatedText());
    }

    @Test
    void examplesHaveTheirDescriptionMadeSafe() {
        assertEquals(
                List.of(
                        Map.of("summary", "s", "description", "d", "pyComment", "c:d"), Map.of("pyComment", "")),
                PythonParameterView.examplesOf(
                        List.of(Map.of("summary", "s", "description", "d"), Map.of()), text -> "c:" + text));
        assertEquals(List.of(), of(new CodegenParameter()).examples());
    }

    @Test
    void aRequiredParameterIsCheckedForAValue() {
        final CodegenParameter parameter = query();
        parameter.required = true;
        assertEquals(YES, of(parameter).when().getOrDefault("requiredValueChecks", java.util.List.of()));
        assertEquals(NO, of(parameter).when().getOrDefault("requiredNullableChecks", java.util.List.of()));
        assertEquals(NO, of(query()).when().getOrDefault("requiredValueChecks", java.util.List.of()));
    }

    @Test
    void aParameterWithoutADecidedViewGetsTheDefaultBlocks() {
        final PythonParameterView view = of(new CodegenParameter());
        assertEquals(YES, view.when().getOrDefault("styledValue", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("contentFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("pathPlain", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("pathReserved", java.util.List.of()));
        assertEquals("None", view.collectionFormatArgument());
        assertEquals(NO, view.when().getOrDefault("collectionFormatsFlag", java.util.List.of()));
        assertEquals("False", view.reservedText());
        assertEquals("False", view.formReservedText());
        assertEquals(YES, view.when().getOrDefault("cookieValue", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("cookieStyleFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("formField", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("formStyledFlag", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("partEncodedFlag", java.util.List.of()));
        assertEquals("", view.formPartOpen());
        assertEquals("", view.formPartTypeArgument());
        assertEquals(List.of(), view.partHeaders());
    }

    private static CodegenParameter formPart(boolean encoded, @Nullable String contentType) {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.isFormParam = true;
        if (encoded) {
            parameter.vendorExtensions.put("partEncoded", true);
        }
        if (contentType != null) {
            parameter.vendorExtensions.put("partContentType", contentType);
        }
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, null, "getX", false));
        return parameter;
    }

    @Test
    void aMultipartPartIsWrittenThroughTheEncodedPartCallWithItsDeclaredTypeOrNone() {
        assertEquals("", of(formPart(false, null)).formPartOpen());
        assertEquals("", of(formPart(false, null)).formPartTypeArgument());
        assertEquals("", of(formPart(false, "text/plain")).formPartOpen());
        assertEquals("", of(formPart(false, "text/plain")).formPartTypeArgument());
        assertEquals("ValueSerializer.encoded_part(", of(formPart(true, "text/plain")).formPartOpen());
        assertEquals("'text/plain'", of(formPart(true, "text/plain")).formPartTypeArgument());
        assertEquals("ValueSerializer.encoded_part(", of(formPart(true, null)).formPartOpen());
        assertEquals("None", of(formPart(true, null)).formPartTypeArgument());
        assertEquals("ValueSerializer.encoded_part(", of(formPart(true, "")).formPartOpen());
        assertEquals("None", of(formPart(true, "")).formPartTypeArgument());
    }

    @Test
    void theCollectionFormatIsPrintedWhenThereIsOne() {
        final CodegenParameter parameter = query();
        parameter.collectionFormat = "csv";
        assertEquals(YES, of(parameter).when().getOrDefault("collectionFormatsFlag", java.util.List.of()));
        assertEquals("'csv'", of(parameter).collectionFormatArgument());
    }

    @Test
    void exactlyOneQueryBlockIsChosen() {
        final PythonParameterView view = of(query());
        final int chosen = view.when().getOrDefault("deepObject", java.util.List.of()).size() + view.when().getOrDefault("contentFlag", java.util.List.of()).size() + view.when().getOrDefault("requiredNullableFlag", java.util.List.of()).size()
                + view.when().getOrDefault("styledAllowEmpty", java.util.List.of()).size() + view.when().getOrDefault("styled", java.util.List.of()).size();
        assertEquals(1, chosen);
    }

    @Test
    void anExampleIsWrittenAsLinesOfTheDocstring() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.vendorExtensions.put("pluralExamples", List.of(
                Map.of("summary", "In C:\\Users", "description", "A \\N and \"\"\"", "value", "C:\\Users\\me\\")));
        final Map<String, Object> row = of(parameter).examples().get(0);
        assertEquals("# In C:\\\\Users", row.get("summaryLine"));
        assertEquals("# A \\\\N and \\\"\\\"\\\"", row.get("descriptionLine"));
        assertEquals("# >>> C:\\\\Users\\\\me\\\\", row.get("valueLine"));
    }

    @Test
    void thePathLinesFollowTheirBlocks() {
        final PythonParameterView plain = of(new CodegenParameter());
        assertEquals(List.of(), plain.pathContentLines());
        assertEquals(List.of(), plain.pathReservedLines());
        assertEquals(1, plain.pathPlainLines().size());
        assertEquals(true, plain.pathPlainLines().get(0).startsWith("path = path.replace("));
        assertEquals(plain.contentFlag(), !plain.pathContentLines().isEmpty());
        assertEquals(plain.pathReserved(), !plain.pathReservedLines().isEmpty());
    }

    @Test
    void theCookieLinesFollowTheirBlocks() {
        final PythonParameterView plain = of(new CodegenParameter());
        assertEquals(List.of(), plain.cookieContentLines());
        assertEquals(1, plain.cookieStyledLines().size());
        assertEquals(true, plain.cookieStyledLines().get(0).startsWith("cookie_value = str("));
        assertEquals(plain.contentFlag(), !plain.cookieContentLines().isEmpty());
    }

    @Test
    void thePartSuffixIsWrittenOnlyForAnEncodedPart() {
        assertEquals("", of(new CodegenParameter()).partEncodedSuffix());
        assertEquals("", of(formPart(false, "text/plain")).partEncodedSuffix());
        final String suffix = of(formPart(true, "text/plain")).partEncodedSuffix();
        assertEquals(true, suffix.startsWith(", "));
        assertEquals(true, suffix.endsWith(")"));
    }
}
