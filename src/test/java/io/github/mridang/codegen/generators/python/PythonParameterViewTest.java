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
        assertEquals(YES, of(parameter).required());
        assertEquals(YES, of(parameter).stringChecks());
        assertEquals(YES, of(parameter).deprecations());
        assertEquals(NO, of(new CodegenParameter()).required());
        assertEquals(NO, of(new CodegenParameter()).stringChecks());
        assertEquals(NO, of(new CodegenParameter()).deprecations());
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
        assertEquals(YES, of(parameter).requiredValueChecks());
        assertEquals(NO, of(parameter).requiredNullableChecks());
        assertEquals(NO, of(query()).requiredValueChecks());
    }

    @Test
    void aParameterWithoutADecidedViewGetsTheDefaultBlocks() {
        final PythonParameterView view = of(new CodegenParameter());
        assertEquals(YES, view.styledValue());
        assertEquals(NO, view.content());
        assertEquals(YES, view.pathPlain());
        assertEquals(NO, view.pathReserved());
        assertEquals(YES, view.noCollectionFormat());
        assertEquals(NO, view.collectionFormats());
        assertEquals(List.of(true), view.reservedEncoded());
        assertEquals(List.of(), view.formReservedAllowed());
        assertEquals(List.of(true), view.formReservedEncoded());
        assertEquals(YES, view.cookieValue());
        assertEquals(NO, view.cookieStyle());
        assertEquals(YES, view.formField());
        assertEquals(NO, view.formStyled());
        assertEquals(YES, view.formPlainValue());
        assertEquals(NO, view.formReservedValue());
        assertEquals(YES, view.partUntyped());
        assertEquals(NO, view.partTyped());
        assertEquals(NO, view.partEncoded());
        assertEquals(List.of(), view.partHeaders());
    }

    @Test
    void theCollectionFormatIsPrintedWhenThereIsOne() {
        final CodegenParameter parameter = query();
        parameter.collectionFormat = "csv";
        assertEquals(YES, of(parameter).collectionFormats());
        assertEquals(NO, of(parameter).noCollectionFormat());
    }

    @Test
    void exactlyOneQueryBlockIsChosen() {
        final PythonParameterView view = of(query());
        final int chosen = view.deepObject().size() + view.content().size() + view.requiredNullable().size()
                + view.styledAllowEmpty().size() + view.styled().size();
        assertEquals(1, chosen);
    }
}
