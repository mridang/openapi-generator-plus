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
    void requiredAndOptionalFlagsFollowTheParameterPresence() {
        parameter.required = true;
        assertEquals(YES, view().when().getOrDefault("requiredFlag", java.util.List.of()));
        assertEquals(NO, view().when().getOrDefault("optionalFlag", java.util.List.of()));
        parameter.required = false;
        assertEquals(NO, view().when().getOrDefault("requiredFlag", java.util.List.of()));
        assertEquals(YES, view().when().getOrDefault("optionalFlag", java.util.List.of()));
    }

    @Test
    void singleAndArrayFlagsFollowWhetherTheParameterIsAnArray() {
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
    }

    @Test
    void aPrimitiveIsATextPart() {
        parameter.isPrimitiveType = true;
        assertEquals(YES, view().when().getOrDefault("textPart", java.util.List.of()));
    }

    @Test
    void anObjectIsAJsonPart() {
        assertEquals(NO, view().when().getOrDefault("filePart", java.util.List.of()));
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
    void aPartThatIsNotEncodedHasNoTail() {
        parameter.isFormParam = true;
        assertEquals("", view().partTail());
    }

    @Test
    void aStaticPartEndsWithItsDeclaredTypeAndFixedHeaders() {
        parameter.isFormParam = true;
        parameter.vendorExtensions.put("partEncoded", true);
        assertEquals(", None, &[])", view().partTail());
        parameter.vendorExtensions.put("partContentType", "image/png");
        parameter.vendorExtensions.put("partHeaders", List.of(
                Map.of("name", "X-A", "value", "1"), Map.of("name", "X&B", "value", "two")));
        assertEquals(", Some(\"image/png\"), &[(\"X-A\", r#\"1\"#), (\"X&B\", r#\"two\"#)])",
                view().partTail());
    }

    @Test
    void aPartTheCallerShapesEndsWithItsCheckedArguments() {
        parameter.isFormParam = true;
        parameter.baseName = "file";
        parameter.vendorExtensions.put("partEncoded", true);
        final CodegenParameter option = new CodegenParameter();
        option.paramName = "file_type";
        option.vendorExtensions.put("decided", DecidedParameter.of(option, "String", "get", false));
        parameter.vendorExtensions.put("partTypeOption", option);
        parameter.vendorExtensions.put("partChoices", List.of("image/png"));
        assertEquals(", value_serializer::part_content_type(\"file\", opts.file_type.as_deref(), &[\"image/png\"])?, "
                + "value_serializer::part_headers(\"file\", &[], &[])?)", view().partTail());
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
        parameter.vendorExtensions.put("wireLiteral", "pet-id");
        parameter.style = "simple";
        parameter.isExplode = false;
        assertEquals("Some(&object_serializer::stringify_param(\"pet-id\", &petId, \"simple\", false)?)", view().pathValueArgument());
        parameter.isArray = true;
        assertEquals("None", view().pathValueArgument());
    }

    @Test
    void aQueryValueIsSerializedUnlessItIsAnArray() {
        parameter.vendorExtensions.put("wireLiteral", "tags");
        parameter.style = "form";
        parameter.isExplode = true;
        assertEquals("Some(&object_serializer::stringify_param(\"tags\", val, \"form\", true)?)", view().queryValueArgument());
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

    private RustParameterView partView() {
        parameter.paramName = "file";
        parameter.required = true;
        parameter.vendorExtensions.put(
                "decided",
                DecidedParameter.of(parameter, "String", "get", false)
                        .withSyntax(new io.github.mridang.codegen.generators.PresenceSyntax()
                                .form("partValue", "required", "opts.%{name}")
                                .form("partValue", "optional", "val")
                                .form("partBorrowed", "required", "&opts.%{name}")
                                .form("partBorrowed", "optional", "val")));
        return new RustParameterView(parameter);
    }

    @Test
    void aListOfFilesIsOneListOfFileParts() {
        parameter.isArray = true;
        parameter.items = new CodegenProperty();
        parameter.items.isFile = true;
        assertEquals(
                "MultipartValue::List(opts.file.iter().map(|b| MultipartValue::File(b.clone())).collect())",
                partView().partValueExpression());
    }

    @Test
    void aListOfValuesIsOneListOfTextParts() {
        parameter.isArray = true;
        assertEquals(
                "MultipartValue::List(opts.file.iter().map(|v| MultipartValue::Text(object_serializer::stringify(v)))"
                        + ".collect())",
                partView().partValueExpression());
    }

    @Test
    void aFileIsOneFilePartAndAnOptionalOneReadsTheBoundValue() {
        parameter.isFile = true;
        assertEquals("MultipartValue::File(opts.file.clone())", partView().partValueExpression());
        parameter.required = false;
        parameter.vendorExtensions.put(
                "decided",
                DecidedParameter.of(parameter, "String", "get", false)
                        .withSyntax(new io.github.mridang.codegen.generators.PresenceSyntax()
                                .form("partValue", "required", "opts.%{name}")
                                .form("partValue", "optional", "val")));
        assertEquals("MultipartValue::File(val.clone())", new RustParameterView(parameter).partValueExpression());
    }

    @Test
    void aPrimitiveIsOneTextPartOfTheBorrowedValue() {
        parameter.isPrimitiveType = true;
        assertEquals(
                "MultipartValue::Text(object_serializer::stringify(&opts.file))", partView().partValueExpression());
    }

    @Test
    void anObjectIsOneJsonPartOfTheBorrowedValue() {
        assertEquals(
                "MultipartValue::Json(object_serializer::serialize(&opts.file)?)", partView().partValueExpression());
    }

    @Test
    void aNestedNamedPartIsOneNestedBody() {
        parameter.isFormParam = true;
        parameter.vendorExtensions.put("partEncoded", true);
        parameter.vendorExtensions.put("nested", Map.of("named", Map.of("a", Map.of())));
        assertEquals(
                "MultipartValue::Nested { body: crate::api_client::NestedBody::Named { json: "
                        + "object_serializer::serialize(&opts.file)?, named: &[(\"a\", "
                        + "crate::api_client::PartEncoding { content_type: None, headers: &[] })] } }",
                partView().partValueExpression());
    }

    @Test
    void aListOfNestedNamedPartsIsOneBodyPerElement() {
        parameter.isFormParam = true;
        parameter.isArray = true;
        parameter.vendorExtensions.put("partEncoded", true);
        parameter.vendorExtensions.put("nested", Map.of("named", Map.of("a", Map.of())));
        assertEquals(
                "MultipartValue::List(opts.file.iter().map(|element| -> Result<MultipartValue, "
                        + "crate::errors::configuration_exception::ConfigurationException> { "
                        + "Ok(MultipartValue::Nested { body: crate::api_client::NestedBody::Named { json: "
                        + "object_serializer::serialize(element)?, named: &[(\"a\", "
                        + "crate::api_client::PartEncoding { content_type: None, headers: &[] })] } }) })"
                        + ".collect::<Result<Vec<_>, _>>()?)",
                partView().partValueExpression());
    }

    @Test
    void aNestedPositionalPartIsOneOrderedBody() {
        parameter.isFormParam = true;
        parameter.isArray = true;
        parameter.items = new CodegenProperty();
        parameter.vendorExtensions.put("partEncoded", true);
        parameter.vendorExtensions.put("nested", Map.of("item", Map.of()));
        assertEquals(
                "MultipartValue::Nested { body: crate::api_client::NestedBody::Ordered { items: "
                        + "opts.file.iter().map(|element| -> Result<MultipartValue, "
                        + "crate::errors::configuration_exception::ConfigurationException> { "
                        + "Ok(MultipartValue::Text(object_serializer::stringify(element))) })"
                        + ".collect::<Result<Vec<_>, _>>()?, prefix: &[], item: "
                        + "Some(&crate::api_client::PartEncoding { content_type: None, headers: &[] }) } }",
                partView().partValueExpression());
    }

    @Test
    void aRequiredCookieIsReadFromTheOptions() {
        parameter.paramName = "session";
        assertEquals("Some(&object_serializer::stringify(&opts.session))", view().requiredCookieValueArgument());
        final java.util.LinkedHashMap<String, org.openapitools.codegen.CodegenMediaType> content =
                new java.util.LinkedHashMap<>();
        content.put("application/json", new org.openapitools.codegen.CodegenMediaType(
                new CodegenProperty(), new java.util.LinkedHashMap<>(), new java.util.HashMap<>()));
        parameter.setContent(content);
        assertEquals(
                "Some(&object_serializer::encode_content_cookie(&object_serializer::serialize(&opts.session)?))",
                view().requiredCookieValueArgument());
    }

    @Test
    void aHeaderValueThatWouldCloseTheRawLiteralIsEscaped() {
        assertEquals("r#\"a\"b\"#", RustParameterView.rawLiteral("a\"b"));
        assertEquals("\"a\\\"#b\"", RustParameterView.rawLiteral("a\"#b"));
    }

    @Test
    void aQueryValueIsPlainUnlessItIsSentAsContent() {
        assertEquals(List.of(true), view().when().getOrDefault("plainQueryValue", java.util.List.of()));
        final java.util.LinkedHashMap<String, org.openapitools.codegen.CodegenMediaType> content =
                new java.util.LinkedHashMap<>();
        content.put("application/json", null);
        parameter.setContent(content);
        assertEquals(NO, view().when().getOrDefault("plainQueryValue", java.util.List.of()));
    }

    @Test
    void aCookieIsPlainUnlessItIsInTheCookieStyle() {
        assertEquals(YES, view().when().getOrDefault("plainCookie", java.util.List.of()));
        parameter.vendorExtensions.put("cookieStyle", true);
        assertEquals(NO, view().when().getOrDefault("plainCookie", java.util.List.of()));
    }

    @Test
    void aPathValueIsReplacedPlainlyUnlessItAllowsReservedCharacters() {
        parameter.vendorExtensions.put("wireLiteral", "id");
        assertEquals(List.of("path = path.replace(\"{id}\", &v);"), view().plainPathReplaceLines());
        parameter.vendorExtensions.put("allowReserved", true);
        parameter.isPathParam = true;
        parameter.vendorExtensions.put("decided", DecidedParameter.of(parameter, "String", "get", true));
        assertEquals(List.of(), new RustParameterView(parameter).plainPathReplaceLines());
    }

    @Test
    void anArrayPathValueHasItsItems() {
        parameter.paramName = "ids";
        assertEquals(List.of(), view().pathItemsLines());
        parameter.isArray = true;
        assertEquals(List.of("let items: Vec<String> = ids.iter().map(|i| object_serializer::to_path_value(i)).collect();"),
                view().pathItemsLines());
    }

    @Test
    void anArrayPartHasItsItems() {
        assertEquals(List.of(), view().partItemsLines());
        parameter.isArray = true;
        assertEquals(1, view().partItemsLines().size());
    }

    @Test
    void anArrayQueryValueAndOptionHaveTheirItems() {
        parameter.paramName = "ids";
        assertEquals(List.of(), view().valueItemsLines());
        assertEquals(List.of(), view().optionItemsLines());
        assertEquals(List.of(), view().absentObjectPairsLines());
        parameter.isArray = true;
        assertEquals(List.of("let items: Vec<String> = val.iter().map(object_serializer::stringify).collect();"),
                view().valueItemsLines());
        assertEquals(List.of("let items: Vec<String> = opts.ids.iter().map(object_serializer::stringify).collect();"),
                view().optionItemsLines());
        assertEquals(List.of("let object_pairs: Option<Vec<(String, String)>> = None;"), view().absentObjectPairsLines());
    }

    @Test
    void aSingleQueryValueHasItsObjectPairs() {
        parameter.vendorExtensions.put("wireLiteral", "id");
        parameter.style = "form";
        parameter.isExplode = true;
        assertEquals(List.of("let object_pairs = object_serializer::object_query_pairs(\"id\", val, \"form\", true)?;"),
                view().objectPairsLines());
        parameter.isArray = true;
        assertEquals(List.of(), view().objectPairsLines());
    }

    @Test
    void aPlainFormValueIsPushedWithItsReservedFlag() {
        parameter.vendorExtensions.put("wireLiteral", "id");
        parameter.paramName = "id";
        assertEquals(List.of("form_pairs.push((\"id\".to_string(), serde_json::to_value(&opts.id)?, false));"),
                view().formOptionPushLines());
        assertEquals(List.of("form_pairs.push((\"id\".to_string(), serde_json::to_value(val)?, false));"),
                view().formValuePushLines());
    }
}
