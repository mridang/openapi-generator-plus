package io.github.mridang.codegen.generators.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.operation.DecidedParameter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

class RustParameterViewTest {

    private static final List<Boolean> YES = List.of(true);
    private static final List<Boolean> NO = List.of();

    private final CodegenParameter parameter = new CodegenParameter();

    private RustParameterView view() {
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, "String", "get", false));
        return new RustParameterView(parameter);
    }

    @Test
    void presence() {
        parameter.required = true;
        assertEquals(YES, view().required());
        assertEquals(NO, view().optional());
        parameter.required = false;
        assertEquals(NO, view().required());
        assertEquals(YES, view().optional());
    }

    @Test
    void arity() {
        assertEquals(YES, view().single());
        assertEquals(NO, view().array());
        parameter.isArray = true;
        assertEquals(YES, view().array());
        assertEquals(NO, view().single());
    }

    @Test
    void aRequiredStringIsCheckedForEmptiness() {
        parameter.dataType = "String";
        parameter.isString = true;
        assertEquals(NO, view().requiredString());
        assertEquals(YES, view().stringTyped());
        parameter.required = true;
        assertEquals(YES, view().requiredString());
        assertEquals(YES, view().requiredStyledString());
    }

    @Test
    void aParameterIsStyledUnlessItIsContent() {
        assertEquals(YES, view().styled());
        assertEquals(NO, view().content());
    }

    @Test
    void theCollectionFormatIsEmptyWithoutOne() {
        assertEquals("", view().collectionFormat());
    }

    @Test
    void thePlaceholderBracesTheWireName() {
        parameter.vendorExtensions.put("wireLiteral", "petId");
        assertEquals("{petId}", view().placeholder());
    }

    @Test
    void aPathValueIsEncodedUnlessReservedIsAllowed() {
        assertEquals(YES, view().pathEncoded());
        assertEquals(NO, view().pathAllowReserved());
    }

    @Test
    void aPlainParameterIsNoneOfTheSpecialQueryKinds() {
        parameter.required = true;
        final RustParameterView view = view();
        assertEquals(NO, view.requiredDeepObject());
        assertEquals(NO, view.optionalDeepObject());
        assertEquals(NO, view.requiredQueryContent());
        assertEquals(NO, view.optionalQueryContent());
        assertEquals(NO, view.queryRequiredNullable());
        assertEquals(NO, view.queryStyledAllowEmpty());
        assertEquals(YES, view.queryStyled());
    }

    @Test
    void aCookieIsSerializedUnlessItHasTheCookieStyle() {
        assertEquals(YES, view().cookieSerialized());
        assertEquals(NO, view().cookieStyle());
    }

    @Test
    void aFormFieldIsStyledOnlyWhenItsEncodingSaysSo() {
        parameter.isFormParam = true;
        assertEquals(YES, view().formPlain());
        parameter.vendorExtensions.put("formStyled", true);
        assertEquals(YES, view().formStyled());
        assertEquals(NO, view().formPlain());
    }

    @Test
    void aFormFieldWithAJsonContentTypeIsOneJsonText() {
        parameter.isFormParam = true;
        assertEquals(NO, view().formJson());
        parameter.vendorExtensions.put("partEncoded", true);
        assertEquals(YES, view().formJson());
        assertEquals(NO, view().formPlain());
    }

    @Test
    void aListOfFilesIsAFileListPart() {
        parameter.isArray = true;
        parameter.items = new CodegenProperty();
        parameter.items.isFile = true;
        assertEquals(YES, view().fileListPart());
        assertEquals(NO, view().textListPart());
    }

    @Test
    void aListOfValuesIsATextListPart() {
        parameter.isArray = true;
        assertEquals(YES, view().textListPart());
        assertEquals(NO, view().fileListPart());
    }

    @Test
    void aFileIsAFilePart() {
        parameter.isFile = true;
        assertEquals(YES, view().filePart());
        assertEquals(NO, view().jsonPart());
    }

    @Test
    void aPrimitiveIsATextPart() {
        parameter.isPrimitiveType = true;
        assertEquals(YES, view().textPart());
        assertEquals(NO, view().jsonPart());
    }

    @Test
    void anObjectIsAJsonPart() {
        assertEquals(YES, view().jsonPart());
        assertEquals(NO, view().textPart());
    }

    @Test
    void anEncodedPartNamesItsContentTypeAndHeaders() {
        parameter.isFormParam = true;
        assertEquals(NO, view().encoded());
        assertEquals(YES, view().noPartContentType());
        parameter.vendorExtensions.put("partEncoded", true);
        parameter.vendorExtensions.put("partContentType", "image/png");
        parameter.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A")));
        assertEquals(YES, view().encoded());
        assertEquals(List.of("image/png"), view().partContentTypes());
        assertEquals(NO, view().noPartContentType());
        assertEquals(List.of(Map.of("name", "X-A", "separator", "")), view().partHeaders());
    }
}
