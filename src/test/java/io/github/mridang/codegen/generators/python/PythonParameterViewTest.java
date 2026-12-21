package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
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
        assertEquals(YES, view.when().getOrDefault("noCollectionFormat", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("collectionFormatsFlag", java.util.List.of()));
        assertEquals(List.of(true), view.when().getOrDefault("reservedEncoded", java.util.List.of()));
        assertEquals(List.of(), view.when().getOrDefault("formReservedAllowed", java.util.List.of()));
        assertEquals(List.of(true), view.when().getOrDefault("formReservedEncoded", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("cookieValue", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("cookieStyleFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("formField", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("formStyledFlag", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("formPlainValue", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("formReservedValue", java.util.List.of()));
        assertEquals(YES, view.when().getOrDefault("partUntyped", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("partTyped", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("partEncodedFlag", java.util.List.of()));
        assertEquals(List.of(), view.partHeaders());
    }

    @Test
    void theCollectionFormatIsPrintedWhenThereIsOne() {
        final CodegenParameter parameter = query();
        parameter.collectionFormat = "csv";
        assertEquals(YES, of(parameter).when().getOrDefault("collectionFormatsFlag", java.util.List.of()));
        assertEquals(NO, of(parameter).when().getOrDefault("noCollectionFormat", java.util.List.of()));
    }

    @Test
    void exactlyOneQueryBlockIsChosen() {
        final PythonParameterView view = of(query());
        final int chosen = view.when().getOrDefault("deepObject", java.util.List.of()).size() + view.when().getOrDefault("contentFlag", java.util.List.of()).size() + view.when().getOrDefault("requiredNullableFlag", java.util.List.of()).size()
                + view.when().getOrDefault("styledAllowEmpty", java.util.List.of()).size() + view.when().getOrDefault("styled", java.util.List.of()).size();
        assertEquals(1, chosen);
    }
}
