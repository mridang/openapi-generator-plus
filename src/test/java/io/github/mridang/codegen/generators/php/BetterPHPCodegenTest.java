package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.files.RequestControls;
import io.github.mridang.codegen.generators.files.LineLengthDirectives;
import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import static org.assertj.core.api.Assertions.assertThat;
import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.ProbeGenerator;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;

/**
 * Validates the string-literal rendering that the PHP authenticator wrappers use
 * for an apiKey parameter name, token URL and scope names, so a legal header or
 * query name never breaks the generated source.
 */
class BetterPHPCodegenTest {

    /* Case-colliding operationIds become `status` and `status_0`, so phpcs must not enforce camel caps. */
    @Test
    void theRenderedPhpcsRulesetExcludesCamelCapsMethodNames() throws Exception {
        String spec =
                """
                      openapi: 3.1.0
                      info: {title: t, version: '1'}
                      paths:
                        /a: {get: {operationId: status, responses: {'200': {description: ok}}}}
                        /b: {get: {operationId: Status, responses: {'200': {description: ok}}}}
                      """;
        Path out = Files.createTempDirectory("php-phpcs").toAbsolutePath();
        Path file = Files.createTempFile("php-phpcs", ".yaml");
        Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
        ProbeGenerator.generate("php-plus", Map.of("skipFormatter", "true"), out, file.toString());

        assertTrue(Files.readString(out.resolve("phpcs.xml"))
                .contains("<exclude name=\"PSR1.Methods.CamelCapsMethodName\"/>"));
    }

    private static Map<String, Object> printedArgument(Map<String, Object> entries) {
        Map<String, Object> arg = new HashMap<>(entries);
        BetterPHPCodegen.printSignatureArguments(Map.of("signatureArgs", List.of(arg)));
        return arg;
    }

    @Test
    void anOptionalBodyArgumentIsAUnionWithNull() {
        Map<String, Object> arg = printedArgument(
                Map.of("isBody", true, "nullable", true, "dataType", "Pet", "paramName", "pet"));
        assertEquals("Pet|null $pet = null", arg.get("phpParameter"));
        assertEquals("Pet|null $pet", arg.get("phpParameterNoDefault"));
        assertEquals("", arg.get("phpPagedParameter"));
    }

    @Test
    void anOptionalMixedBodyArgumentIsNoUnion() {
        Map<String, Object> arg = printedArgument(Map.of("isBody", true, "nullable", true,
                "untypedMixed", true, "dataType", "mixed", "paramName", "body"));
        assertEquals("mixed $body = null", arg.get("phpParameter"));
    }

    @Test
    void aPathArgumentIsTheSameInEveryDeclaration() {
        Map<String, Object> arg = printedArgument(Map.of("isPath", true, "dataType", "int", "paramName", "id"));
        assertEquals("int $id", arg.get("phpParameter"));
        assertEquals("int $id", arg.get("phpParameterNoDefault"));
        assertEquals("int $id", arg.get("phpPagedParameter"));
        assertEquals("int $id", arg.get("phpPageParameter"));
        assertEquals("$id", arg.get("phpForwardCursor"));
        assertEquals("$id", arg.get("phpForwardUrl"));
    }

    @Test
    void anOptionalOptionsArgumentIsNullableAndDefaultsToNewOptionsWhenPaging() {
        Map<String, Object> arg = printedArgument(
                Map.of("isOptions", true, "nullable", true, "dataType", "ListOptions", "paramName", "options"));
        assertEquals("?ListOptions $options = null", arg.get("phpParameter"));
        assertEquals("?ListOptions $options", arg.get("phpParameterNoDefault"));
        assertEquals("?ListOptions $options = null", arg.get("phpPagedParameter"));
        assertEquals("$pageOptions->withPageCursor($pageCursor)", arg.get("phpForwardCursor"));
        assertEquals("$pageOptions->withPageCursor($pageOffset)", arg.get("phpForwardOffset"));
        assertEquals("$pageOptions->withPageCursor($pageNumber)", arg.get("phpForwardNumber"));
        assertEquals("$pageOptions", arg.get("phpForwardUrl"));
    }

    @Test
    void aRequiredOptionsArgumentIsNullableOnlyInThePageMethod() {
        Map<String, Object> arg = printedArgument(
                Map.of("isOptions", true, "nullable", false, "dataType", "ListOptions", "paramName", "options"));
        assertEquals("ListOptions $options", arg.get("phpParameter"));
        assertEquals("?ListOptions $options", arg.get("phpPageParameter"));
    }

    @Test
    void aServerArgumentIsDeclaredOnlyInTheFullSignature() {
        Map<String, Object> arg = printedArgument(
                Map.of("isServer", true, "nullable", true, "dataType", "PetServer", "paramName", "server"));
        assertEquals("?PetServer $server = null", arg.get("phpParameter"));
        assertEquals("", arg.get("phpParameterNoDefault"));
    }

    private static CodegenParameter printedParameter(CodegenParameter p, Map<String, Object> decorators) {
        CodegenOperation op = new CodegenOperation();
        op.vendorExtensions.put("op", decorators);
        op.allParams.add(p);
        BetterPHPCodegen.printParameterText(op, "Acme");
        return p;
    }

    @Test
    void aByteParameterIsBase64EncodedAsAValueAndAsItems() {
        CodegenParameter p = new CodegenParameter();
        p.paramName = "raw";
        p.isByteArray = true;
        assertEquals("\\Acme\\ObjectSerializer::encodeBase64Param($options->raw)",
                printedParameter(p, Map.of()).vendorExtensions.get("phpStyledValue"));
        CodegenParameter list = new CodegenParameter();
        list.paramName = "raws";
        list.isPathParam = true;
        list.items = new CodegenProperty();
        list.items.isByteArray = true;
        assertEquals("\\Acme\\ObjectSerializer::encodeBase64Param($raws)",
                printedParameter(list, Map.of()).vendorExtensions.get("phpStyledValue"));
    }

    @Test
    void aDateParameterIsFormattedInAForm() {
        CodegenParameter p = new CodegenParameter();
        p.paramName = "day";
        p.isDate = true;
        printedParameter(p, Map.of());
        assertEquals("ValueSerializer::formatDateOnly($options->day)", p.vendorExtensions.get("phpFormValue"));
        assertEquals("$options->day", p.vendorExtensions.get("phpStyledValue"));
    }

    @Test
    void theCollectionFormatIsQuotedOrNull() {
        CodegenParameter p = new CodegenParameter();
        p.collectionFormat = "csv";
        assertEquals("'csv'", printedParameter(p, Map.of()).vendorExtensions.get("phpCollectionFormat"));
        assertEquals("null",
                printedParameter(new CodegenParameter(), Map.of()).vendorExtensions.get("phpCollectionFormat"));
    }

    @Test
    void anOptionsGuardIsWrittenUnlessTheOptionsMustBePassed() {
        assertEquals("$options !== null && ",
                printedParameter(new CodegenParameter(), Map.of()).vendorExtensions.get("phpOptionsGuard"));
        assertEquals("", printedParameter(new CodegenParameter(), Map.of("optionsParamRequired", true))
                .vendorExtensions.get("phpOptionsGuard"));
    }

    @Test
    void aFormFieldTakesItsGuardFromItsDecorators() {
        CodegenParameter p = new CodegenParameter();
        p.vendorExtensions.put("param", Map.of("optionsNullable", true, "partContentType", "text/x'y"));
        printedParameter(p, Map.of());
        assertEquals("$options !== null && ", p.vendorExtensions.get("phpFormGuard"));
        CodegenParameter plain = printedParameter(new CodegenParameter(), Map.of());
        assertEquals("", plain.vendorExtensions.get("phpFormGuard"));
    }

    @Test
    void theDocumentationSuffixesFollowRequiredAndDeprecated() {
        CodegenParameter p = new CodegenParameter();
        p.required = true;
        p.isDeprecated = true;
        printedParameter(p, Map.of());
        assertEquals("", p.vendorExtensions.get("phpDocNull"));
        assertEquals(" (deprecated)", p.vendorExtensions.get("phpDeprecatedSuffix"));
    }

    private static final io.github.mridang.codegen.generators.model.DocText VARIANT_TEXT =
            new io.github.mridang.codegen.generators.model.DocText(PhpModelDescriptor.DESCRIPTOR);

    @Test
    void aServerVariantReturnsAfterFillingItsLastVariable() {
        Map<String, Object> view = BetterPHPCodegen.serverVariantView(Map.of("hasVariables", true,
                "serverVariables", List.of(Map.of("name", "a"), Map.of("name", "b"))), VARIANT_TEXT);
        Map<?, ?> templated = (Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(view.get("templated"))).get(0);
        assertEquals(List.of(Map.of("name", "a")), templated.get("replaced"));
        assertEquals(List.of(Map.of("name", "b")), templated.get("returned"));
        assertEquals(List.of(), view.get("fixed"));
    }

    @Test
    void aServerVariantWithoutVariablesReturnsItsUrl() {
        Map<String, Object> view = BetterPHPCodegen.serverVariantView(Map.of(), VARIANT_TEXT);
        assertEquals(List.of(), view.get("templated"));
        assertEquals(List.of(true), view.get("fixed"));
    }

    @Test
    void aServerVariantIsDocumentedOnlyWhenItIsDescribed() {
        assertEquals(List.of("Prod."), BetterPHPCodegen.serverVariantView(
                Map.of("hasDescription", true, "description", "Prod."), VARIANT_TEXT).get("docs"));
        assertEquals(List.of(), BetterPHPCodegen.serverVariantView(Map.of(), VARIANT_TEXT).get("docs"));
    }

    @Test
    void theStatusesOfASchemaErrorAreSeparatedByCommas() {
        assertEquals(List.of(Map.of("status", "404", "separator", ", "), Map.of("status", "410", "separator", "")),
                BetterPHPCodegen.schemaErrorView(Map.of("statuses", List.of("404", "410"))).get("statusRows"));
    }

    @Test
    void aSchemaErrorUnderAFamilyTakesTheStatus() {
        assertEquals(List.of(true),
                BetterPHPCodegen.schemaErrorView(Map.of("parentIsFamily", true)).get("families"));
        assertEquals(List.of(), BetterPHPCodegen.schemaErrorView(Map.of()).get("families"));
    }

    private static Map<String, Object> scheme(Object... entries) {
        Map<String, Object> ctx = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) {
            ctx.put((String) entries[i], entries[i + 1]);
        }
        return BetterPHPCodegen.schemeAuthenticatorView(ctx);
    }

    @Test
    void aPassThroughSchemeClassHasNoMembers() {
        Map<String, Object> view = scheme();
        assertEquals(List.of(List.of(), List.of(), List.of()),
                List.of(view.get("metadata"), view.get("environments"), view.get("constructors")));
    }

    @Test
    void theMetadataConstantIsFollowedByAnEmptyLineOnlyBeforeAnotherMember() {
        assertEquals(List.of(Map.of("literal", "'u'", "gaps", List.of())),
                scheme("hasOAuth2MetadataUrl", true, "oauth2MetadataUrlLiteral", "'u'").get("metadata"));
        assertEquals(List.of(Map.of("literal", "'u'", "gaps", List.of(true))),
                scheme("hasOAuth2MetadataUrl", true, "oauth2MetadataUrlLiteral", "'u'",
                        "hasCredentialEnvVars", true, "credentialEnvVars", List.of()).get("metadata"));
    }

    @Test
    void theEnvironmentTableIsFollowedByAnEmptyLineBeforeAConstructor() {
        assertEquals(List.of(Map.of("variables", List.of(), "gaps", List.of(true))),
                scheme("hasCredentialEnvVars", true, "credentialEnvVars", List.of(), "hasCustomConstructor", true,
                        "constructorParams", List.of(), "superArgs", List.of()).get("environments"));
    }

    @Test
    void aSchemeConstructorSeparatesItsParametersAndArguments() {
        Map<String, Object> view = scheme("hasCustomConstructor", true,
                "constructorParams", List.of(Map.of("name", "a", "type", "string"),
                        Map.of("name", "b", "type", "?string", "sensitive", "true", "defaultNull", "true")),
                "superArgs", List.of("$a", "$b"));
        assertEquals(List.of(Map.of(
                "params", List.of(
                        Map.of("attributePrefix", "", "type", "string", "name", "a", "defaultSuffix", "",
                                "separator", ","),
                        Map.of("attributePrefix", "#[\\SensitiveParameter] ", "type", "?string", "name", "b",
                                "defaultSuffix", " = null", "separator", "")),
                "args", List.of(Map.of("value", "$a", "separator", ","), Map.of("value", "$b", "separator", "")),
                "revocations", List.of())),
                view.get("constructors"));
    }

    @Test
    void aDeclaredRevocationUrlGivesTheSchemeClassAConstructorThatSetsIt() {
        Map<String, Object> view = scheme("revocationUrlLiteral", "'u'",
                "constructorParams", List.of(), "superArgs", List.of());
        assertEquals(List.of(Map.of("params", List.of(), "args", List.of(), "revocations", List.of("'u'"))),
                view.get("constructors"));
    }

    @Test
    void aDeprecatedSchemeSaysSo() {
        assertEquals(List.of(true), scheme("schemeDeprecated", true).get("deprecations"));
    }

    private static Map<String, Object> options(Map<String, Object> context, Map<String, Object> row) {
        return BetterPHPCodegen.optionsView(context, List.of(row), VARIANT_TEXT);
    }

    private static Map<?, ?> only(Map<?, ?> view, String key) {
        return (Map<?, ?>) ((List<?>) java.util.Objects.requireNonNull(view.get(key))).get(0);
    }

    @Test
    void anOptionalOptionIsNullable() {
        Map<String, Object> view = options(Map.of(), Map.of("paramName", "q", "phpType", "string"));
        assertEquals("?", only(view, "optional").get("nullMark"));
        assertEquals(List.of(), view.get("required"));
    }

    @Test
    void anUntypedOptionTakesNoNullMark() {
        assertEquals("", only(options(Map.of(), Map.of("untypedMixed", true)), "optional").get("nullMark"));
    }

    @Test
    void aRequiredOptionIsNullableOnlyWhenItsSchemaIs() {
        assertEquals("", only(options(Map.of(), Map.of("required", true)), "required").get("nullMark"));
        assertEquals("?", only(options(Map.of(), Map.of("required", true, "requiredNullable", true)), "required")
                .get("nullMark"));
    }

    @Test
    void aDocumentedOptionStatesItsTypeNullAndExamples() {
        Map<String, Object> view = options(Map.of(), Map.of("hasDocType", true, "phpDocType", "list<int>",
                "paramName", "ids", "description", "The ids.", "exampleLines", List.of("1")));
        Map<?, ?> doc = only(view, "docs");
        assertEquals("|null", doc.get("nullSuffix"));
        assertEquals(List.of("The ids."), doc.get("descriptions"));
        assertEquals(List.of(VARIANT_TEXT.tagValue("1")), doc.get("examples"));
    }

    @Test
    void anOptionWhoseDocTypeIsItsNativeTypeIsNotDocumented() {
        assertEquals(List.of(), options(Map.of(), Map.of()).get("docs"));
    }

    @Test
    void theCursorCopyReplacesOnlyTheCursor() {
        Map<String, Object> view = BetterPHPCodegen.optionsView(Map.of("hasPageCursor", true),
                List.of(Map.of("paramName", "after", "isPageCursor", true), Map.of("paramName", "limit")),
                VARIANT_TEXT);
        assertEquals(List.of(
                Map.of("paramName", "after", "argumentValue", "$cursor"),
                Map.of("paramName", "limit", "argumentValue", "$this->limit")),
                only(view, "cursors").get("arguments"));
    }

    @Test
    void anOptionsClassImportsItsModelsAndItsAuthType() {
        Map<String, Object> view = options(Map.of("hasModelImports", true, "modelImports", List.of("Pet"),
                "hasAuthField", true), Map.of());
        assertEquals(List.of(Map.of("models", List.of("Pet"))), view.get("imports"));
        assertEquals(List.of(true), view.get("auth"));
    }

    private static Map<String, Object> responseHeaders(String kind, boolean array) {
        return responseHeaders(kind, array, "X-Value");
    }

    private static Map<String, Object> responseHeaders(String kind, boolean array, String wireName) {
        CodegenOperation op = new CodegenOperation();
        org.openapitools.codegen.CodegenResponse response = new org.openapitools.codegen.CodegenResponse();
        response.code = "200";
        response.is2xx = true;
        CodegenProperty item = new CodegenProperty();
        item.isString = "string".equals(kind);
        item.isInteger = "integer".equals(kind);
        item.isLong = "long".equals(kind);
        item.isNumber = "number".equals(kind);
        item.isBoolean = "boolean".equals(kind);
        item.isDateTime = "date-time".equals(kind);
        item.dataType = kind;
        CodegenProperty header = item;
        if (array) {
            header = new CodegenProperty();
            header.isArray = true;
            header.isContainer = true;
            header.items = item;
        }
        header.baseName = wireName;
        header.name = "xValue";
        response.headers.add(header);
        op.responses.add(response);
        return BetterPHPCodegen.responseHeadersView(
                io.github.mridang.codegen.generators.operation.DecidedResponseHeaders.of(op, "Probe",
                        new BetterPHPCodegen().responseHeaderDialect())
                        .withLiteralSpelling(PhpModelDescriptor.DESCRIPTOR::stringBody), VARIANT_TEXT);
    }

    @Test
    void aTextHeaderIsReadAsItIs() {
        Map<?, ?> row = only(responseHeaders("string", false), "headers");
        assertEquals(List.of(true), row.get("texts"));
        assertEquals(List.of(), row.get("scalars"));
    }

    @Test
    void anIntegerHeaderIsParsedAndBringsItsParser() {
        Map<String, Object> view = responseHeaders("integer", false);
        assertEquals(List.of("self::parseInt('X-Value', 'integer', $raw)"), only(view, "headers").get("scalars"));
        assertEquals(List.of(true), view.get("integers"));
        assertEquals(List.of(true), view.get("parsing"));
        assertEquals(List.of(), view.get("lists"));
    }

    @Test
    void aListHeaderReadsItsItems() {
        Map<String, Object> view = responseHeaders("boolean", true);
        assertEquals("self::parseBool('X-Value', trim($item))", only(only(view, "headers"), "arrays").get("itemExpression"));
        assertEquals(List.of(true), view.get("lists"));
    }

    private static Object itemExpressionOf(String kind) {
        return java.util.Objects.requireNonNull(
                only(only(responseHeaders(kind, true), "headers"), "arrays").get("itemExpression"));
    }

    @Test
    void aTextListItemIsOnlyTrimmed() {
        assertEquals("trim($item)", itemExpressionOf("string"));
    }

    @Test
    void anIntegerListItemIsParsedWithItsKind() {
        assertEquals("self::parseInt('X-Value', 'integer', trim($item))", itemExpressionOf("integer"));
    }

    @Test
    void aLongListItemIsParsedWithItsKind() {
        assertEquals("self::parseInt('X-Value', 'long', trim($item))", itemExpressionOf("long"));
    }

    @Test
    void aNumberListItemIsParsedAsAFloat() {
        assertEquals("self::parseFloat('X-Value', trim($item))", itemExpressionOf("number"));
    }

    @Test
    void aBooleanListItemIsParsed() {
        assertEquals("self::parseBool('X-Value', trim($item))", itemExpressionOf("boolean"));
    }

    @Test
    void aListItemWritesTheWireNameAsASingleQuotedLiteral() {
        assertEquals("self::parseBool('X-A\\'B&C', trim($item))",
                only(only(responseHeaders("boolean", true, "X-A'B&C"), "headers"), "arrays").get("itemExpression"));
    }

    @Test
    void aDateTimeListItemIsParsed() {
        assertEquals("self::parseDateTime('X-Value', trim($item))", itemExpressionOf("date-time"));
    }

    @Test
    void aConstrainedPropertyListsItsNullGuardNestedModelAndMessage() {
        Map<String, Object> check = new HashMap<>(Map.of("keyword", "minLength", "limit", 2, "message", "it's short"));
        Map<String, Object> property = new HashMap<>(Map.of("admitsNull", true, "hasNestedModel", true,
                "nestedModel", "Tag", "checks", List.of(check)));
        org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.vendorExtensions.put("constraintProps", List.of(property));
        BetterPHPCodegen.printConstraintConditions(model);
        assertEquals(List.of(true), property.get("phpNullables"));
        assertEquals(List.of("Tag"), property.get("phpNestedModels"));
        assertEquals(List.of(), property.get("phpNestedItems"));
        assertEquals("it\\'s short", check.get("phpMessage"));
        assertEquals(List.of(true), property.get("phpHeld"));
    }

    private static Map<String, Object> condition(boolean decimal, Map<String, Object> entries) {
        Map<String, Object> check = new HashMap<>(entries);
        org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.vendorExtensions.put("constraintProps",
                List.of(new HashMap<>(Map.of("decimalNumber", decimal, "checks", List.of(check)))));
        BetterPHPCodegen.printConstraintConditions(model);
        Map<String, Object> chosen = new HashMap<>();
        chosen.put(String.valueOf(check.get("phpHelper")), check.get("phpLimit"));
        return chosen;
    }

    @Test
    void eachConstraintKeywordHasItsCondition() {
        for (String keyword : List.of("minLength", "maxLength", "minimum", "maximum", "exclusiveMinimum",
                "exclusiveMaximum", "multipleOf")) {
            assertEquals(Map.of(keyword, "2"), condition(false, Map.of("keyword", keyword, "limit", 2)));
        }
        assertEquals(Map.of("minCount", "2"), condition(false, Map.of("keyword", "minItems", "limit", 2)));
        assertEquals(Map.of("maxCount", "2"), condition(false, Map.of("keyword", "maxItems", "limit", 2)));
        assertEquals(Map.of("minCount", "2"), condition(false, Map.of("keyword", "minProperties", "limit", 2)));
        assertEquals(Map.of("maxCount", "2"), condition(false, Map.of("keyword", "maxProperties", "limit", 2)));
        assertEquals(Map.of("pattern", "'/a\\'b/u'"),
                condition(false, Map.of("keyword", "pattern", "patternText", "/a'b/u")));
    }

    @Test
    void theBoundsOfADecimalPropertyAreComparedAsDecimals() {
        for (String keyword : List.of("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum")) {
            assertEquals(Map.of("decimal" + Character.toUpperCase(keyword.charAt(0)) + keyword.substring(1), "'1.5'"),
                    condition(true, Map.of("keyword", keyword, "limit", "1.5")));
        }
    }

    @Test
    void quoteInNameIsEscaped() {
        assertEquals("'X-Api\\'Key'", BetterPHPCodegen.toPhpStringLiteral("X-Api'Key"));
    }

    @Test
    void backslashInNameIsEscaped() {
        assertEquals("'a\\\\b'", BetterPHPCodegen.toPhpStringLiteral("a\\b"));
    }

    @Test
    void dollarSignStaysLiteralInSingleQuotes() {
        assertEquals("'$apiKey'", BetterPHPCodegen.toPhpStringLiteral("$apiKey"));
    }

    @Test
    void controlCharacterUsesDoubleQuotedEscape() {
        assertEquals("\"a\\tb\\$c\"", BetterPHPCodegen.toPhpStringLiteral("a\tb$c"));
    }

    @Test
    void prefixesAModelNamedLikeAForbiddenClassName() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("ModelString", codegen.toModelName("String"));
        assertEquals("ModelObject", codegen.toModelName("Object"));
        assertEquals("ModelInt", codegen.toModelName("Int"));
        assertEquals("ModelMixed", codegen.toModelName("Mixed"));
    }

    @Test
    void keepsAModelNamedLikeAnSdkOrBuiltInTypeThatPhpAllows() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("Error", codegen.toModelName("Error"));
        assertEquals("Result", codegen.toModelName("Result"));
        assertEquals("Pet", codegen.toModelName("Pet"));
    }

    @Test
    void suffixesAParameterNamedLikeAnInjectedArgument() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();

        assertEquals("optionsParam", codegen.toParamName("options"));
        assertEquals("serverParam", codegen.toParamName("server"));
        assertEquals("requestContentTypeParam", codegen.toParamName("requestContentType"));
        assertEquals("petId", codegen.toParamName("pet_id"));
    }

    @Test
    void rendersTheNamedExamplesOfAParameterAsDocblockLines() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.vendorExtensions = new HashMap<>();
        parameter.vendorExtensions.put(
                "pluralExamples",
                List.of(
                        Map.of("value", "available", "summary", "Only free items"),
                        Map.of("value", "a*/b", "summary", "Bad */ text")));

        assertEquals(
                List.of("available Only free items", "a*_/b Bad *_/ text"),
                BetterPHPCodegen.exampleDocLines(parameter));
    }

    @Test
    void rendersNoExampleLinesForAParameterWithoutExamples() {
        final CodegenParameter parameter = new CodegenParameter();

        assertEquals(List.of(), BetterPHPCodegen.exampleDocLines(parameter));
    }

    @Test
    void rendersTheOasExamplesMapOfAnOptionalParameterBeforeTheSharedPassRuns() {
        final CodegenParameter parameter = new CodegenParameter();
        parameter.examples = new java.util.LinkedHashMap<>();
        final io.swagger.v3.oas.models.examples.Example example =
                new io.swagger.v3.oas.models.examples.Example();
        example.setSummary("Sold pets");
        example.setValue("sold");
        parameter.examples.put("sold_pets", example);

        assertEquals(List.of("sold Sold pets"), BetterPHPCodegen.exampleDocLines(parameter));
    }

    /* mixed already includes null, so an untyped option is written as bare mixed, never ?mixed. */
    @Test
    void anUntypedOptionIsWrittenAsBareMixed() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.additionalProperties().put(RequestControls.KEY, new RequestControls());
        codegen.invokerPackage = "Acme";
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "registerPetWebhook";
        final CodegenParameter filter = new CodegenParameter();
        filter.paramName = "filter";
        filter.baseName = "filter";
        filter.dataType = "mixed";
        filter.required = false;

        final String content =
                java.util.Objects.requireNonNull(codegen.generateOptionsFileContent(op, List.of(filter), "RegisterPetWebhookOptions"));

        assertTrue(content.contains("public readonly mixed $filter = null"));
        assertFalse(content.contains("?mixed"));
    }

    /* An array of a fully qualified enum imports the short class name, never the qualified one again. */
    @Test
    void anArrayOfAQualifiedModelImportsTheShortName() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.additionalProperties().put(RequestControls.KEY, new RequestControls());
        codegen.invokerPackage = "Acme";
        codegen.setModelPackage("Acme\\Models");
        codegen.setApiPackage("Acme\\Api");
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.operationId = "listDimensions";
        final CodegenParameter dimensions = new CodegenParameter();
        dimensions.paramName = "dimensions";
        dimensions.baseName = "dimensions";
        dimensions.dataType = "array";
        dimensions.isArray = true;
        dimensions.required = false;
        dimensions.items = new CodegenProperty();
        dimensions.items.baseType = "\\Acme\\Models\\DimensionsEnum";
        dimensions.items.dataType = "\\Acme\\Models\\DimensionsEnum";
        dimensions.vendorExtensions.put("decidedModels", java.util.Set.of("DimensionsEnum"));

        final String content =
                java.util.Objects.requireNonNull(codegen.generateOptionsFileContent(op, List.of(dimensions), "ListDimensionsOptions"));

        assertTrue(content.contains("use Acme\\Models\\DimensionsEnum;"), content);
        assertFalse(content.contains("Models\\\\Acme"), content);
    }

    @Test
    void mintsAnOptionsObjectForEveryOperation() {
        assertTrue(new BetterPHPCodegen().mintsOptionsForEveryOperation());
    }

    @Test
    void readsTheCredentialsOfBearerOAuth2AndOpenIdConnectSchemesFromTheEnvironment() {
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put(
                "envVars",
                List.of(
                        envVar("host", "ACME_HOST"),
                        envVar("token", "ACME_TOKEN"),
                        envVar("clientId", "ACME_CLIENT_ID"),
                        envVar("redirectUri", "ACME_REDIRECT_URI")));

        assertEquals(
                List.of(envVar("token", "ACME_TOKEN")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("BearerAuthenticator", "token"), ctx));
        assertEquals(
                List.of(envVar("clientId", "ACME_CLIENT_ID")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("OAuth2ImplicitAuthenticator", "clientId"), ctx));
        assertEquals(
                List.of(
                        envVar("clientId", "ACME_CLIENT_ID"),
                        envVar("redirectUri", "ACME_REDIRECT_URI")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("OAuth2AuthorizationCodeAuthenticator", "clientId", "redirectUri"),
                        ctx));
        assertEquals(
                List.of(
                        envVar("clientId", "ACME_CLIENT_ID"),
                        envVar("redirectUri", "ACME_REDIRECT_URI")),
                BetterPHPCodegen.schemeCredentialEnvVars(
                        scheme("OpenIdConnectAuthenticator", "clientId", "redirectUri"), ctx));
    }

    @Test
    void readsTheUsernameAndPasswordOfABasicSchemeFromTheEnvironment() {
        final Map<String, Object> ctx = new HashMap<>();
        ctx.put(
                "envVars",
                List.of(envVar("username", "ACME_USERNAME"), envVar("password", "ACME_PASSWORD")));

        assertEquals(
                List.of(envVar("username", "ACME_USERNAME"), envVar("password", "ACME_PASSWORD")),
                BetterPHPCodegen.schemeCredentialEnvVars(scheme("BasicAuthenticator", "username", "password"), ctx));
    }




    @Test
    void writesTheSecurityRequirementOfAnOperationAsAlternativesOfSchemeIds() {
        final SecurityRequirement either = new SecurityRequirement();
        either.addList("apiKey");
        final SecurityRequirement both = new SecurityRequirement();
        both.addList("bearer");
        both.addList("it's");

        assertEquals(
                "[['apiKey'], ['bearer', 'it\\'s']]",
                BetterPHPCodegen.securityRequirementsLiteral(List.of(either, both)));
    }

    @Test
    void writesNoSecurityRequirementForAnOperationWithoutOne() {
        assertEquals("[]", BetterPHPCodegen.securityRequirementsLiteral(null));
        assertEquals("[]", BetterPHPCodegen.securityRequirementsLiteral(List.of()));
        assertEquals(
                "[]", BetterPHPCodegen.securityRequirementsLiteral(List.of(new SecurityRequirement())));
    }

    @Test
    void givesNoOperationAPerCallAuthenticatorField() {
        final Map<String, Object> context = new HashMap<>();
        final org.openapitools.codegen.CodegenOperation operation =
                new org.openapitools.codegen.CodegenOperation();
        operation.hasAuthMethods = true;

        new BetterPHPCodegen().injectAuthFieldContext(operation, context);

        assertEquals(false, context.get("hasAuthField"));
    }

    private static Map<String, Object> envVar(String field, String envName) {
        final Map<String, Object> entry = new HashMap<>();
        entry.put("field", field);
        entry.put("envName", envName);
        return entry;
    }

    private static SchemeAuthSpec scheme(String baseClass, String... params) {
        final List<String> paramNames = new ArrayList<>(List.of("host"));
        paramNames.addAll(List.of(params));
        return new SchemeAuthSpec(
                "scheme", "Scheme", "", baseClass, false, paramNames,
                null, null, null, null, null, null, null);
    }

    @Test
    void writesThePackageMetadataOptionsIntoTheComposerManifest() {
        final Map<String, Object> options = new HashMap<>();
        options.put("homepageUrl", "https://example.com");
        options.put("repositoryUrl", "https://github.com/acme/sdk");
        options.put("documentationUrl", "https://docs.example.com");
        options.put("issueTrackerUrl", "https://github.com/acme/sdk/issues");
        options.put("authors", "Ada Lovelace <ada@example.com>, Bob \"B\" Smith");

        assertEquals(
                List.of(
                        "\"homepage\": \"https://example.com\"",
                        "\"authors\": [{\"name\": \"Ada Lovelace\", \"email\": \"ada@example.com\"},"
                        + " {\"name\": \"Bob \\\"B\\\" Smith\"}]",
                        "\"support\": {\"source\": \"https://github.com/acme/sdk\","
                        + " \"docs\": \"https://docs.example.com\","
                        + " \"issues\": \"https://github.com/acme/sdk/issues\"}"),
                BetterPHPCodegen.composerExtras(options));
    }

    @Test
    void writesTheContactOfTheDocumentAsTheAuthorWithoutAnAuthorsOption() {
        final Map<String, Object> options = new HashMap<>();
        options.put("infoContactName", "Support");
        options.put("infoContactEmail", "help@example.com");
        options.put("infoContactUrl", "https://example.com/help");

        assertEquals(
                List.of("\"authors\": [{\"name\": \"Support\", \"email\": \"help@example.com\","
                        + " \"homepage\": \"https://example.com/help\"}]"),
                BetterPHPCodegen.composerExtras(options));

        options.put("authors", "Ada Lovelace");
        assertEquals(
                List.of("\"authors\": [{\"name\": \"Ada Lovelace\"}]"),
                BetterPHPCodegen.composerExtras(options));
    }

    @Test
    void writesNoPackageMetadataWhenNoOptionIsSet() {
        assertEquals(List.of(), BetterPHPCodegen.composerExtras(new HashMap<>()));
    }

    @Test
    void aPatternIsDelimitedWithItsSlashesEscaped() {
        assertEquals("/^\\d+\\/[a-z]+$/uD", BetterPHPCodegen.phpRegex("^\\d+/[a-z]+$"));
        assertEquals("/a\\/b/uD", BetterPHPCodegen.phpRegex("a\\/b"));
        assertEquals("/a\\\\\\/b/uD", BetterPHPCodegen.phpRegex("a\\\\/b"));
    }


    /** Exposes the protected reserved-word lookup of BetterPHPCodegen to this test. */
    private static final class ReservedWordProbe extends BetterPHPCodegen {
      boolean isReserved(String word) {
        return isReservedWord(word);
      }
    }

    @Test
    void reservesHaltCompilerKeyword() {
        assertTrue(new ReservedWordProbe().isReserved("__halt_compiler"));
    }

    @Test
    void multipartFileFieldsAreBodySources() {
        final BetterPHPCodegen codegen = new BetterPHPCodegen();
        codegen.invokerPackage = "Acme";
        final org.openapitools.codegen.CodegenOperation op = new org.openapitools.codegen.CodegenOperation();
        op.isMultipart = true;
        final CodegenParameter file = new CodegenParameter();
        file.isFormParam = true;
        file.isFile = true;
        final CodegenParameter files = new CodegenParameter();
        files.isFormParam = true;
        files.isArray = true;
        files.items = new CodegenProperty();
        files.items.isFile = true;
        final CodegenParameter caption = new CodegenParameter();
        caption.isFormParam = true;
        caption.isString = true;

        assertEquals("\\Acme\\BodySource", codegen.multipartFileType(op, file));
        assertEquals("\\Acme\\BodySource", codegen.multipartFileType(op, files));
        assertNull(codegen.multipartFileType(op, caption));
        op.isMultipart = false;
        assertNull(codegen.multipartFileType(op, file));
    }

    /*
     * A model return type is passed to the deserializer as a class constant, not a
     * quoted class name: Rector rewrites the string form, and its parallel run can
     * skip a large file, so the generated code must already be in the final form.
     */
    @Test
    void pureEnumsAreReadAndWrittenThroughTheValueSerializerNotASeparateNormalizer() throws IOException {
        final Path work = Path.of("build", "probe-php-pure-enum").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
            openapi: 3.0.3
            info:
              title: Probe
              version: '1'
            paths: {}
            components:
              schemas:
                Level:
                  type: number
                  enum: [1.5, 2]
                Thing:
                  type: object
                  properties:
                    level:
                      $ref: '#/components/schemas/Level'
            """);
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, spec.toString());
        final Path lib = out.resolve("lib");
        assertFalse(Files.exists(lib.resolve("Serializer").resolve("ValueEnumNormalizer.php")),
            "no separate pure-enum normalizer file");
        final String objectSerializer = Files.readString(lib.resolve("ObjectSerializer.php"));
        final String valueSerializer = Files.readString(lib.resolve("ValueSerializer.php"));
        assertFalse(objectSerializer.contains("ValueEnumNormalizer"), "no registration of the old normalizer");
        assertTrue(objectSerializer.contains("ValueSerializer::pureEnumFromWire($type, $data)"),
            "the adapter reads a pure enum through ValueSerializer");
        assertTrue(objectSerializer.contains("ValueSerializer::pureEnumToWire($object)"),
            "the adapter writes a pure enum through ValueSerializer");
        assertTrue(valueSerializer.contains("public static function pureEnumFromWire("),
            "ValueSerializer holds the pure-enum read");
        assertTrue(valueSerializer.contains("public static function pureEnumToWire("),
            "ValueSerializer holds the pure-enum write");
    }

    @Test
    void aNumericDiscriminatorMappingKeyIsTypedAsAnIntegerKey() throws IOException {
        final Path work = Path.of("build", "probe-php-numeric-mapping").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
            openapi: 3.0.3
            info:
              title: Probe
              version: '1'
            paths: {}
            components:
              schemas:
                Failure:
                  oneOf:
                    - $ref: '#/components/schemas/Missing'
                    - $ref: '#/components/schemas/Invalid'
                  discriminator:
                    propertyName: code
                    mapping:
                      10003: '#/components/schemas/Missing'
                      10016: '#/components/schemas/Invalid'
                Missing:
                  type: object
                  properties:
                    code: {type: integer}
                Invalid:
                  type: object
                  properties:
                    code: {type: integer}
            """);
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, spec.toString());
        final String failure = Files.readString(out.resolve("lib/Models/Failure.php"));
        assertTrue(failure.contains("@var array<int|string, class-string|'object'>"),
            "an integer key is allowed in the mapping");
    }

    @Test
    void aComponentThatSharesAnInlineEnumNameIsDeclaredAndUsedUnderOneName() throws IOException {
        final Path work = Path.of("build", "probe-php-numbered-component").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
            openapi: 3.0.3
            info:
              title: Probe
              version: '1'
            paths:
              /types:
                get:
                  operationId: listTypes
                  parameters:
                    - name: origins
                      in: query
                      schema:
                        type: array
                        items:
                          $ref: '#/components/schemas/FindingTypeOriginEnum'
                  responses:
                    '200':
                      description: ok
                      content:
                        application/json:
                          schema:
                            $ref: '#/components/schemas/FindingType'
            components:
              schemas:
                FindingTypeOriginEnum:
                  type: string
                  enum: [a, b]
                FindingType:
                  type: object
                  properties:
                    origin:
                      type: string
                      enum: [x, y]
            """);
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, spec.toString());
        final String options = Files.readString(out.resolve("lib/Api/Options/ListTypesOptions.php"));
        assertTrue(options.contains("FindingTypeOriginEnum2"),
            "the options type names the numbered class");
        assertTrue(Files.exists(out.resolve("lib/Models/FindingTypeOriginEnum2.php")),
            "the class it names is declared in a file of that name");
    }

    @Test
    void aModelReturnTypeIsPassedAsAClassConstant() throws IOException {
        final Path work = Path.of("build", "probe-php-return-class").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
                spec,
                """
            openapi: 3.0.3
            info:
              title: Probe
              version: '1'
            paths:
              /thing:
                get:
                  operationId: getThing
                  responses:
                    '200':
                      description: ok
                      content:
                        application/json:
                          schema:
                            $ref: '#/components/schemas/Thing'
            components:
              schemas:
                Thing:
                  type: object
                  properties:
                    name:
                      type: string
            """);
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, spec.toString());
        final String api;
        try (var files = Files.walk(out)) {
            final Path file = files
                .filter(f -> f.getFileName().toString().equals("DefaultApi.php"))
                .findFirst().orElseThrow();
            api = Files.readString(file);
        }
        assertTrue(api.contains("\\Models\\Thing::class,"), "model return type as ::class");
        assertFalse(api.contains("Models\\Thing',"), "no quoted model class name");
    }

    /* mixed already includes null, so an optional untyped body is written as mixed, never as a mixed|null union. */
    @Test
    void anOptionalUntypedBodyIsWrittenAsBareMixed() throws IOException {
        final String api =
                generatedDefaultApi(
                        "php-untyped-body",
                        """
                                                                   openapi: 3.0.3
                                                                   info:
                                                                     title: Probe
                                                                     version: '1'
                                                                   paths:
                                                                     /thing:
                                                                       post:
                                                                         operationId: postThing
                                                                         requestBody:
                                                                           content:
                                                                             application/json:
                                                                               schema: {}
                                                                         responses:
                                                                           '200':
                                                                             description: ok
                                                                   """);
        assertTrue(api.contains("mixed $body = null"), "the body is bare mixed with a null default");
        assertFalse(api.contains("mixed|null"), "no union with mixed");
    }

    /* A required parameter typed as an object (decimal, time, duration) is no string, so it has no empty-string guard. */
    @Test
    void aRequiredDecimalQueryParameterHasNoEmptyStringGuard() throws IOException {
        final String api =
                generatedDefaultApi(
                        "php-decimal-query",
                        """
                                                                    openapi: 3.0.3
                                                                    info:
                                                                      title: Probe
                                                                      version: '1'
                                                                    paths:
                                                                      /amount:
                                                                        get:
                                                                          operationId: getAmount
                                                                          parameters:
                                                                            - name: amount
                                                                              in: query
                                                                              required: true
                                                                              schema:
                                                                                type: string
                                                                                format: decimal
                                                                            - name: label
                                                                              in: query
                                                                              required: true
                                                                              schema:
                                                                                type: string
                                                                          responses:
                                                                            '200':
                                                                              description: ok
                                                                    """);
        assertFalse(api.contains("$options->amount === ''"), "no empty-string guard on a BigDecimal parameter");
        assertTrue(api.contains("$options->label === ''"), "a plain string parameter keeps its guard");
    }

    /* A container path parameter with no description of its own is still documented, with its generic types. */
    @Test
    void aMapPathParameterIsDocumentedWithItsGenerics() throws IOException {
        final String api =
                generatedDefaultApi(
                        "php-map-path",
                        """
                                                               openapi: 3.0.3
                                                               info:
                                                                 title: Probe
                                                                 version: '1'
                                                               paths:
                                                                 /rows/{item}:
                                                                   get:
                                                                     operationId: getRow
                                                                     parameters:
                                                                       - name: item
                                                                         in: path
                                                                         required: true
                                                                         schema:
                                                                           type: object
                                                                           additionalProperties: true
                                                                     responses:
                                                                       '200':
                                                                         description: ok
                                                               """);
        assertTrue(api.contains("@param \\Ds\\Map<string, mixed> $item"), "the path parameter has generic types");
    }

    /* The zstd decoder is used only when both of its entry points exist, so PHPStan never sees an unguarded call. */
    @Test
    void theZstdDecoderGuardsEveryFunctionItCalls() throws IOException {
        final String client =
                generatedFile(
                        "php-zstd-guard",
                        "AbstractApiClient.php",
                        """
                                                                                       openapi: 3.0.3
                                                                                       info:
                                                                                         title: Probe
                                                                                         version: '1'
                                                                                       paths: {}
                                                                                       """);
        assertTrue(client.contains("function_exists('zstd_uncompress_init') && function_exists('zstd_uncompress_add')"),
            "the decoder is guarded by both zstd functions it calls");
    }

    /* Rector runs each parallel chunk under this timeout; the default of 120 seconds killed a 48-file chunk on a large spec. */
    @Test
    void theRectorConfigGivesEachParallelChunkEnoughTime() throws IOException {
        final String config =
                generatedFile(
                        "php-rector-timeout",
                        "rector.php",
                        """
                                                                                openapi: 3.0.3
                                                                                info:
                                                                                  title: Probe
                                                                                  version: '1'
                                                                                paths: {}
                                                                                """);
        final java.util.regex.Matcher parallel = java.util.regex.Pattern
            .compile("->withParallel\\(timeoutSeconds: (\\d+), jobSize: (\\d+)\\)")
            .matcher(config);
        assertTrue(parallel.find(), "the parallel job timeout is set in the rector config");
        assertTrue(Integer.parseInt(parallel.group(1)) > 120, "the timeout is longer than the 120 second default");
        assertTrue(Integer.parseInt(parallel.group(2)) < 48, "a chunk is smaller than the 48 file default");
    }

    /* One process per tool took longer than the whole benchmark limit on a large spec. */
    @Test
    void theFormattersRunInParallel() {
        final String script = String.join("\n", new BetterPHPCodegen().getFormatterCommands());
        assertThat(script)
            .contains("opcache.jit=tracing", "export PHP_INI_SCAN_DIR=:/tmp/php-ini")
            .contains("->setParallelConfig(new PhpCsFixer\\\\Runner\\\\Parallel\\\\ParallelConfig(")
            .contains("php-cs-fixer fix --quiet --config=/tmp/php-cs-fixer.php")
            .contains("xargs -0 -n1 -P \"$(nproc)\"", "vendor/bin/phpcbf \"$@\"");
    }

    /* A parallel worker returns its diffs in one message, which overflowed rector's buffer on a large spec. */
    @Test
    void rectorDoesNotReportDiffs() {
        assertThat(new BetterPHPCodegen().getFormatterCommands())
            .contains("vendor/bin/rector process --no-progress-bar --no-diffs");
    }

    /* Only phpcbf's success-with-fixes exit code is tolerated, in every shard. */
    @Test
    void aFailingPhpcbfShardFailsTheFormatter() {
        assertThat(String.join("\n", new BetterPHPCodegen().getFormatterCommands()))
            .contains("|| [ $? -eq 1 ] || { printf \"%s\\n\" \"$out\"; exit 1; }");
    }

    private static String generatedDefaultApi(String dir, String spec) throws IOException {
        return generatedFile(dir, "DefaultApi.php", spec);
    }

    private static String generatedFile(String dir, String name, String spec) throws IOException {
        final Path work = Path.of("build", "probe-" + dir).toAbsolutePath();
        Files.createDirectories(work);
        final Path specFile = work.resolve("openapi.yaml");
        Files.writeString(specFile, spec);
        final Path out = work.resolve("php-plus");
        ProbeGenerator.generate(
            "php-plus", Map.of("packageName", "probe", "skipFormatter", "true"), out, specFile.toString());
        try (var files = Files.walk(out)) {
            final Path file = files
                .filter(f -> f.getFileName().toString().equals(name))
                .findFirst().orElseThrow();
            return Files.readString(file);
        }
    }





    private static final String QUOTED_PARAM_SPEC =
            String.join(
                    "\n",
                    "openapi: 3.0.3",
                    "info: {title: Quotes, version: '1'}",
                    "paths:",
                    "  /pets/{name}:",
                    "    get:",
                    "      operationId: getPet",
                    "      parameters:",
                    "        - {name: name, in: path, required: true, description: 'Holds \"\"\" triple quotes', schema: {type: string}}",
                    "      responses:",
                    "        '200': {description: ok}",
                    "");

    /** The quotes of a description are not escaped; the one without a partner would open a string in the docblock. */
    @Test
    void phpParamDocKeepsItsQuotesAndPairsThem(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, QUOTED_PARAM_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "php-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        final String doc = lineHolding(out, "triple quotes");
        assertTrue(doc.contains("Holds \"\"' triple quotes"), doc);
        assertFalse(doc.contains("Holds \\\"\\\"\\\""), doc);
    }

    private static String lineHolding(Path out, String marker) throws IOException {
        try (Stream<Path> files = Files.walk(out)) {
            for (final Path file : files.filter(Files::isRegularFile).collect(java.util.stream.Collectors.toList())) {
                for (final String line : Files.readAllLines(file)) {
                    if (line.contains(marker)) {
                        return line;
                    }
                }
            }
        }
        throw new AssertionError("no line holds " + marker);
    }

    /** Reaches the protected multi-flow scheme specs and rendering of the generator. */
    private static final class MultiFlowRenderer extends BetterPHPCodegen {
        java.util.List<String> renderEachFlow(String schemeId, io.swagger.v3.oas.models.security.SecurityScheme scheme) {
            return buildSchemeAuthSpecs(schemeId, scheme).stream()
                    .map(this::renderSchemeAuthenticator)
                    .collect(java.util.stream.Collectors.toList());
        }
    }

    /* D190 - a flow after the first gets its own class, which renders the metadata URL too. */
    @Test
    void everyFlowAuthenticatorOfAMetadataSchemeRendersTheMetadataUrl(
            @TempDir final java.nio.file.Path dir) throws java.io.IOException {
        final String metadataUrl = "https://id.example.com/.well-known/oauth-authorization-server";
        final java.nio.file.Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                "openapi: 3.2.0\n"
                        + "components:\n"
                        + "  securitySchemes:\n"
                        + "    machine:\n"
                        + "      type: oauth2\n"
                        + "      oauth2MetadataUrl: " + metadataUrl + "\n"
                        + "      flows:\n"
                        + "        clientCredentials:\n"
                        + "          tokenUrl: https://id.example.com/token\n"
                        + "          scopes:\n"
                        + "            read: Read\n"
                        + "        password:\n"
                        + "          tokenUrl: https://id.example.com/token\n"
                        + "          scopes:\n"
                        + "            read: Read\n");
        final MultiFlowRenderer codegen = new MultiFlowRenderer();
        codegen.setInputSpec(spec.toString());
        codegen.setOutputDir(dir.resolve("out").toString());
        codegen.processOpts();
        final io.swagger.v3.oas.models.security.SecurityScheme machine =
                new io.swagger.v3.oas.models.security.SecurityScheme()
                        .type(io.swagger.v3.oas.models.security.SecurityScheme.Type.OAUTH2)
                        .flows(
                                new io.swagger.v3.oas.models.security.OAuthFlows()
                                        .clientCredentials(metadataFlow())
                                        .password(metadataFlow()));
        final java.util.List<String> sources = codegen.renderEachFlow("machine", machine);
        assertEquals(2, sources.size());
        for (final String source : sources) {
            assertTrue(source.contains(metadataUrl), source);
        }
    }

    private static io.swagger.v3.oas.models.security.OAuthFlow metadataFlow() {
        return new io.swagger.v3.oas.models.security.OAuthFlow()
                .tokenUrl("https://id.example.com/token")
                .scopes(new io.swagger.v3.oas.models.security.Scopes().addString("read", "Read"));
    }

    /* phpcs enforces PSR-12's 120 columns, so a line no formatter can wrap is marked, outside vendor/ only. */
    @Test
    void aLongPhpLineIsMarkedWithABlockCommentPhpcsReads() {
        BetterPHPCodegen codegen = new BetterPHPCodegen();
        LineLengthDirectives directives =
                java.util.Objects.requireNonNull(codegen.lineLengthDirectives("lib/Api/PetApi.php"));

        assertEquals(120, codegen.maxLineLength());
        assertEquals(
                "/* phpcs:ignore Generic.Files.LineLength.TooLong */",
                directives.comment(directives.ignoreNextLine()));
        assertTrue(java.util.Objects.requireNonNull(directives.multiLineStringOpen()).matcher("    return <<<'PHP'").find());
        assertNull(codegen.lineLengthDirectives("vendor/a/b.php"));
        assertNull(codegen.lineLengthDirectives("README.md"));
    }
  @Test
  void aPropertyListIsDocumentedWithItsItemTypeAsTheDsGeneric() {
    assertEquals("\\Ds\\Vector<\\DiscordHttpApiPreview\\Models\\Thing>",
        new BetterPHPCodegen().docArrayType("\\DiscordHttpApiPreview\\Models\\Thing", "\\Ds\\Vector", false));
  }

  @Test
  void aBareDsLeafGetsTheDefaultGenerics() {
    assertEquals("\\Ds\\Map<array-key, mixed>",
        new BetterPHPCodegen().docLeafType("\\Ds\\Map", new HashMap<>()));
  }

  @Test
  void anOptionsFieldListIsDocumentedAsAPlainList() {
    assertEquals("list<string>", new BetterPHPCodegen().docArrayType("string", "array", true));
  }

  @Test
  void anOptionsFieldMapIsDocumentedAsAPlainArray() {
    assertEquals("array<string, string>", new BetterPHPCodegen().docMapType("string", true));
  }


  @Test
  @DisplayName("a boolean or null member name is escaped, because PHP reserves those words")
  void aMemberNamedAfterAPhpConstantIsEscaped() {
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    assertNotEquals("TRUE", codegen.toEnumVarName("true", "bool"));
    assertNotEquals("NULL", codegen.toEnumVarName("null", "String"));
    assertEquals("ACTIVE", codegen.toEnumVarName("active", "String"));
  }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

  @ResourceLock(value = "generated-php", mode = ResourceAccessMode.READ)
  @Test
  @DisplayName("a number enum is a pure enum with a value() method and tryFrom() helper")
  void aNumberEnumIsAPureEnumWithAValueMethod() throws IOException {
    final String model =
        Files.readString(Path.of("src/spec/resources/generated/php/lib/Models/AllowanceWeightEnum.php"));
    assertThat(model).contains("enum AllowanceWeightEnum\n{");
    assertThat(model).contains("public static function tryFrom(float $value): ?self");
  }

  @Test
  @DisplayName("a required property with a constant is written after the required ones")
  void aRequiredConstantIsNotWrittenBeforeARequiredParameter(@TempDir Path tmp) throws IOException {
        final String spec =
                """
        openapi: 3.1.0
        info: {title: Ordered, version: '1'}
        paths: {}
        components:
          schemas:
            Event:
              type: object
              required: [event_version, event_id, occurred_at]
              properties:
                event_version: {const: 1, type: number}
                event_id: {type: string}
                occurred_at: {type: string, format: date-time}
        """;
    final Path specFile = tmp.resolve("openapi.yaml");
    Files.writeString(specFile, spec);
    final Path out = tmp.resolve("out");
    ProbeGenerator.generate(
            "php-plus",
            Map.of("invokerPackage", "OrderedClient", "skipFormatter", "true"),
            out,
            specFile.toString());

    final String model = Files.readString(out.resolve("lib/Models/Event.php"));
    assertTrue(
            model.indexOf("$occurredAt,") < model.indexOf("$eventVersion = "),
            "the required occurredAt is not written after the defaulted eventVersion");
  }

  @Test
  @DisplayName("a discriminator that maps no variant matches by shape and looks up no mapping")
  void anUnmappedDiscriminatorDoesNotLookUpAnEmptyMapping(@TempDir Path tmp) throws IOException {
        final String spec =
                """
        openapi: 3.0.3
        info: {title: Unmapped, version: '1'}
        paths: {}
        components:
          schemas:
            Track: {type: object, properties: {type: {type: string}, name: {type: string}}}
            Episode: {type: object, properties: {type: {type: string}, show: {type: string}}}
            Item:
              oneOf:
                - $ref: '#/components/schemas/Track'
                - $ref: '#/components/schemas/Episode'
              discriminator:
                propertyName: type
        """;
    final Path specFile = tmp.resolve("openapi.yaml");
    Files.writeString(specFile, spec);
    final Path out = tmp.resolve("out");
    ProbeGenerator.generate(
            "php-plus",
            Map.of("invokerPackage", "UnmappedClient", "skipFormatter", "true"),
            out,
            specFile.toString());

    final String model = Files.readString(out.resolve("lib/Models/Item.php"));
    assertFalse(
            model.contains("self::DISCRIMINATOR_MAPPING"),
            "no lookup into an empty DISCRIMINATOR_MAPPING constant");
    assertTrue(
            model.contains("resolveOneOf($data, self::oneOfCandidates())"),
            "a value is matched to the variant its shape fits");
  }

  @Test
  @DisplayName("a path parameter of a model type is imported, so its short name resolves in the API namespace")
  @SuppressWarnings("unchecked")
  void aModelTypedPathParameterIsImported() {
    final CodegenParameter id = new CodegenParameter();
    id.paramName = "id";
    id.dataType = "MatrixModel";
    id.isModel = true;
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "getModelRefLeaf";
    op.pathParams = new ArrayList<>(List.of(id));
    op.allParams = new ArrayList<>(List.of(id));
    final org.openapitools.codegen.model.OperationsMap objs =
        new org.openapitools.codegen.model.OperationsMap();
    final org.openapitools.codegen.model.OperationMap operations =
        new org.openapitools.codegen.model.OperationMap();
    operations.setOperation(new ArrayList<>(List.of(op)));
    objs.setOperation(operations);
    final BetterPHPCodegen codegen = new BetterPHPCodegen();
    codegen.additionalProperties().put(RequestControls.KEY, new RequestControls());
    codegen.postProcessOperationsWithModels(objs, List.of());
    final java.util.Collection<?> imports =
        Objects.requireNonNull((java.util.Collection<?>) objs.get("enumParamImports"));
    assertTrue(imports.contains("MatrixModel"));
  }

  /** A discriminator default on an enum-typed property is the enum case, not the string literal. */
  @Test
  void aDiscriminatorDefaultOnAnEnumIsTheCaseInPhp() throws IOException {
        final String spec =
                """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Sink:
                              oneOf:
                                - $ref: '#/components/schemas/HttpSink'
                                - $ref: '#/components/schemas/QueueSink'
                              discriminator:
                                propertyName: type
                                mapping:
                                  http: HttpSink
                                  queue: QueueSink
                            HttpSink:
                              type: object
                              required: [type]
                              properties:
                                type:
                                  type: string
                                  enum: [http]
                            QueueSink:
                              type: object
                              required: [type]
                              properties:
                                type:
                                  type: string
                                  enum: [queue]
                        """;
    final Path out = Files.createTempDirectory("php-enum-discriminator").toAbsolutePath();
    final Path file = Files.createTempFile("php-enum-discriminator", ".yaml");
    Files.writeString(file, spec, java.nio.charset.StandardCharsets.UTF_8);
    ProbeGenerator.generate("php-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("HttpSink.php")).findFirst().orElseThrow(),
          java.nio.charset.StandardCharsets.UTF_8);
    }
    assertTrue(model.contains("HttpSinkTypeEnum::HTTP"));
    assertFalse(model.contains("= 'http'"));
  }

  private static String generatePhpModel(final String schemas, final String file) throws IOException {
    final String spec = "openapi: 3.1.0\ninfo:\n  title: Probe\n  version: '1'\npaths: {}\n"
        + "components:\n  schemas:\n" + schemas;
    final Path out = Files.createTempDirectory("php-model-probe").toAbsolutePath();
    final Path yaml = Files.createTempFile("php-model-probe", ".yaml");
    Files.writeString(yaml, spec, java.nio.charset.StandardCharsets.UTF_8);
    ProbeGenerator.generate("php-plus", Map.of("skipFormatter", "true"), out, yaml.toString());
    try (Stream<Path> files = Files.walk(out)) {
      return Files.readString(
          files.filter(p -> p.getFileName().toString().equals(file)).findFirst().orElseThrow(),
          java.nio.charset.StandardCharsets.UTF_8);
    }
  }

  @Test
  void aClassTypedStringPropertyHasNoStringDefault() throws IOException {
        final String model =
                generatePhpModel(
                        """
            Holder:
              type: object
              properties:
                id:
                  type: string
                  format: uuid
                  default: 00000000-0000-0000-0000-000000000000
                at:
                  type: string
                  format: date-time
                  default: '2020-01-01T00:00:00Z'
                file:
                  type: string
                  format: binary
                  default: abc
                clock:
                  type: string
                  format: time
                  default: '03:04:05'
                span:
                  type: string
                  format: duration
                  default: P1D
                label:
                  type: string
                  default: abc
        """,
                        "Holder.php");
    assertFalse(model.contains("Uuid $id = '"), model);
    assertFalse(model.contains("$at = '"), model);
    assertFalse(model.contains("$file = '"), model);
    assertFalse(model.contains("$clock = '"), model);
    assertFalse(model.contains("$span = '"), model);
    assertTrue(model.contains("$label = 'abc'"), model);
  }

    @org.junit.jupiter.api.Test
    void aDecimalDefaultInsideANullableUnionIsLeftOut(@org.junit.jupiter.api.io.TempDir final java.nio.file.Path dir)
            throws java.io.IOException {
        final java.nio.file.Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                """
                                              openapi: 3.1.0
                                              info: {title: T, version: '1'}
                                              paths: {}
                                              components:
                                                schemas:
                                                  Holder:
                                                    type: object
                                                    required: [a]
                                                    properties:
                                                      a: {anyOf: [{type: number, format: decimal, default: 1.5}, {type: 'null'}]}
                                              """);
        final java.nio.file.Path out = dir.resolve("out");
        io.github.mridang.codegen.generators.ProbeGenerator.generate(
                "php-plus", java.util.Map.of("skipFormatter", "true"), out, spec.toString());
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(out)) {
            final java.nio.file.Path holder = files.filter(f -> f.endsWith("Models/Holder.php")).findFirst().orElseThrow();
            org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.readString(holder).contains("= 1.5"));
        }
    }

    @org.junit.jupiter.api.Test
    void aFreeFormMapParameterAndStreamItemDocumentTheirGenerics(@org.junit.jupiter.api.io.TempDir final java.nio.file.Path dir)
            throws java.io.IOException {
        final java.nio.file.Path spec = dir.resolve("openapi.yaml");
        java.nio.file.Files.writeString(
                spec,
                """
                                              openapi: 3.0.3
                                              info: {title: T, version: '1'}
                                              paths:
                                                /x/{item}:
                                                  get:
                                                    operationId: getX
                                                    parameters:
                                                      - {name: item, in: path, required: true, style: matrix, schema: {type: object}}
                                                    responses:
                                                      '204': {description: ok}
                                              """);
        final java.nio.file.Path out = dir.resolve("out");
        io.github.mridang.codegen.generators.ProbeGenerator.generate(
                "php-plus", java.util.Map.of("skipFormatter", "true"), out, spec.toString());
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(out)) {
            for (final java.nio.file.Path api : files.filter(f -> f.toString().endsWith("Api.php")
                    || f.toString().endsWith("ApiInterface.php")).filter(f -> f.toString().contains("Default"))
                    .collect(java.util.stream.Collectors.toList())) {
                final String text = java.nio.file.Files.readString(api);
                org.junit.jupiter.api.Assertions.assertTrue(
                        text.matches("(?s).*@param \\\\Ds\\\\Map<[^>]+> \\$item.*"),
                        () -> text.lines().filter(l -> l.contains("$item")).limit(6)
                                .collect(java.util.stream.Collectors.joining("\n")));
            }
        }
    }

    @Test
    void theManifestDescriptionIsEscapedOnceForItsFormat() {
        assertEquals(
                "a \\\"b\\\" c's */ d ]]> $e #{f} \\\\g",
                new BetterPHPCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
    }

    @Test
    void anEnumCaseNameKeepsWordsAndDropsOuterUnderscores() {
        assertEquals("a_b_c", BetterPHPCodegen.toPhpEnumCaseName("a-b__c"));
        assertEquals("a_b", BetterPHPCodegen.toPhpEnumCaseName("(a b)"));
    }
}
