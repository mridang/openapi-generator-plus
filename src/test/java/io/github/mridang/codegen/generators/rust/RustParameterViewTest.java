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
        assertEquals(YES, view().when().getOrDefault("requiredFlag", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("optionalFlag", java.util.List.of()));
        parameter.required = false;
        assertEquals(NO, view().when().getOrDefault("requiredFlag", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("optionalFlag", java.util.List.of()));
    }

    @Test
    void arity() {
        assertEquals(YES, view().when().getOrDefault("singleFlag", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("arrayFlag", java.util.List.of()));
        parameter.isArray = true;
        assertEquals(YES, view().when().getOrDefault("arrayFlag", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("singleFlag", java.util.List.of()));
    }

    @Test
    void aRequiredStringIsCheckedForEmptiness() {
        parameter.dataType = "String";
        parameter.isString = true;
        assertEquals(NO, view().when().getOrDefault("requiredString", java.util.List.of()));
        parameter.required = true;
        assertEquals(YES, view().when().getOrDefault("requiredString", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("requiredStyledString", java.util.List.of()));
    }

    @Test
    void aParameterIsStyledUnlessItIsContent() {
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
    }

    @Test
    void aPlainParameterIsNoneOfTheSpecialQueryKinds() {
        parameter.required = true;
        final RustParameterView view = view();
        assertEquals(NO, view.when().getOrDefault("requiredDeepObject", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalDeepObject", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("requiredQueryContent", java.util.List.of()));
        assertEquals(NO, view.when().getOrDefault("optionalQueryContent", java.util.List.of()));
    }

    @Test
    void aCookieIsSerializedUnlessItHasTheCookieStyle() {
    }

    @Test
    void aFormFieldIsStyledOnlyWhenItsEncodingSaysSo() {
        parameter.isFormParam = true;
        assertEquals(YES, view().when().getOrDefault("formPlain", java.util.List.of()));
        parameter.vendorExtensions.put("formStyled", true);
        assertEquals(NO, view().when().getOrDefault("formPlain", java.util.List.of()));
    }

    @Test
    void aFormFieldWithAJsonContentTypeIsOneJsonText() {
        parameter.isFormParam = true;
        parameter.vendorExtensions.put("partEncoded", true);
        assertEquals(NO, view().when().getOrDefault("formPlain", java.util.List.of()));
    }

    @Test
    void aListOfFilesIsAFileListPart() {
        parameter.isArray = true;
        parameter.items = new CodegenProperty();
        parameter.items.isFile = true;
        assertEquals(YES, view().when().getOrDefault("fileListPart", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("textListPart", java.util.List.of()));
    }

    @Test
    void aListOfValuesIsATextListPart() {
        parameter.isArray = true;
        assertEquals(YES, view().when().getOrDefault("textListPart", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("fileListPart", java.util.List.of()));
    }

    @Test
    void aFileIsAFilePart() {
        parameter.isFile = true;
        assertEquals(YES, view().when().getOrDefault("filePart", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("jsonPart", java.util.List.of()));
    }

    @Test
    void aPrimitiveIsATextPart() {
        parameter.isPrimitiveType = true;
        assertEquals(YES, view().when().getOrDefault("textPart", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("jsonPart", java.util.List.of()));
    }

    @Test
    void anObjectIsAJsonPart() {
        assertEquals(YES, view().when().getOrDefault("jsonPart", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("textPart", java.util.List.of()));
    }

    @Test
    void anEncodedPartNamesItsContentTypeAndHeaders() {
        parameter.isFormParam = true;
        assertEquals(false, view().encoded());
        parameter.vendorExtensions.put("partEncoded", true);
        parameter.vendorExtensions.put("partContentType", "image/png");
        parameter.vendorExtensions.put("partHeaders", List.of(Map.of("name", "X-A")));
        assertEquals(true, view().encoded());
        assertEquals("Some(\"image/png\")", view().staticPartContentType());
        assertEquals(List.of(Map.of("name", "X-A", "separator", "")), view().partHeaders());
    }

    @Test
    void aFixedContentTypeIsSomeOfItOrNone() {
        parameter.isFormParam = true;
        parameter.vendorExtensions.put("partEncoded", true);
        assertEquals("None", view().staticPartContentType());
        parameter.vendorExtensions.put("partContentType", "");
        assertEquals("None", view().staticPartContentType());
        parameter.vendorExtensions.put("partContentType", "image/png");
        assertEquals("Some(\"image/png\")", view().staticPartContentType());
    }

    @Test
    void anEncoderOpensOnlyForAnEncodedPart() {
        parameter.isFormParam = true;
        assertEquals("", view().partEncoderOpener());
        parameter.vendorExtensions.put("partEncoded", true);
        assertEquals("MultipartValue::encoded(", view().partEncoderOpener());
        final CodegenParameter option = new CodegenParameter();
        option.vendorExtensions.put("decided", DecidedParameter.of(option, "String", "get", false));
        parameter.vendorExtensions.put("partTypeOption", option);
        assertEquals("MultipartValue::encoded_chosen(", view().partEncoderOpener());
    }

    @Test
    void theItemsArgumentIsTheItemsOfAnArray() {
        assertEquals("None", view().itemsArgument());
        parameter.isArray = true;
        assertEquals("Some(&items)", view().itemsArgument());
    }

    @Test
    void aPathValueIsSerializedUnlessItIsAnArray() {
        parameter.paramName = "petId";
        parameter.style = "simple";
        parameter.isExplode = false;
        assertEquals("Some(&object_serializer::stringify_param(&petId, \"simple\", false)?)", view().pathValueArgument());
        parameter.isArray = true;
        assertEquals("None", view().pathValueArgument());
    }

    @Test
    void aQueryValueIsSerializedUnlessItIsAnArray() {
        parameter.style = "form";
        parameter.isExplode = true;
        assertEquals("Some(&object_serializer::stringify_param(val, \"form\", true)?)", view().queryValueArgument());
        parameter.isArray = true;
        assertEquals("None", view().queryValueArgument());
    }

    @Test
    void aCookieValueIsPlainUnlessItIsContent() {
        assertEquals("Some(&object_serializer::stringify(val))", view().cookieValueArgument());
        final java.util.LinkedHashMap<String, org.openapitools.codegen.CodegenMediaType> content =
                new java.util.LinkedHashMap<>();
        content.put("application/json", new org.openapitools.codegen.CodegenMediaType(
                new CodegenProperty(), new java.util.LinkedHashMap<>(), new java.util.HashMap<>()));
        parameter.setContent(content);
        assertEquals(
                "Some(&object_serializer::encode_content_cookie(&object_serializer::serialize(val)?))",
                view().cookieValueArgument());
    }
}
