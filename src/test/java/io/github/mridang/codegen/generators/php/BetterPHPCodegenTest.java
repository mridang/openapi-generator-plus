package io.github.mridang.codegen.generators.php;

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
        String spec = String.join(
                "\n",
                "openapi: 3.1.0",
                "info: {title: t, version: '1'}",
                "paths:",
                "  /a: {get: {operationId: status, responses: {'200': {description: ok}}}}",
                "  /b: {get: {operationId: Status, responses: {'200': {description: ok}}}}",
                "");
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
        assertEquals("", arg.get("phpPageOptionsLine"));
    }

    @Test
    void anOptionalOptionsArgumentIsNullableAndDefaultsToNewOptionsWhenPaging() {
        Map<String, Object> arg = printedArgument(
                Map.of("isOptions", true, "nullable", true, "dataType", "ListOptions", "paramName", "options"));
        assertEquals("?ListOptions $options = null", arg.get("phpParameter"));
        assertEquals("?ListOptions $options", arg.get("phpParameterNoDefault"));
        assertEquals("?ListOptions $options = null", arg.get("phpPagedParameter"));
        assertEquals("        $pageOptions = $options ?? new ListOptions();\n", arg.get("phpPageOptionsLine"));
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
        assertEquals("        $pageOptions = $options;\n", arg.get("phpPageOptionsLine"));
    }

    @Test
    void aServerArgumentIsDeclaredOnlyInTheFullSignature() {
        Map<String, Object> arg = printedArgument(
                Map.of("isServer", true, "nullable", true, "dataType", "PetServer", "paramName", "server"));
        assertEquals("?PetServer $server = null", arg.get("phpParameter"));
        assertEquals("", arg.get("phpParameterNoDefault"));
    }

    @Test
    void theContentTypeTextIsWrittenOnlyWhenTheCallerChooses() {
        CodegenOperation chooses = new CodegenOperation();
        chooses.vendorExtensions.put("op", Map.of("hasMultipleConsumes", true));
        BetterPHPCodegen.printCallText(chooses);
        assertEquals(", ?string $requestContentType = null",
                chooses.vendorExtensions.get("phpContentTypeParameter"));
        assertEquals(", $requestContentType", chooses.vendorExtensions.get("phpContentTypeForward"));
        assertEquals("$requestContentType ?? ", chooses.vendorExtensions.get("phpContentTypeFallback"));
        CodegenOperation fixed = new CodegenOperation();
        BetterPHPCodegen.printCallText(fixed);
        assertEquals("", fixed.vendorExtensions.get("phpContentTypeParameter"));
        assertEquals("", fixed.vendorExtensions.get("phpContentTypeFallback"));
    }

    @Test
    void optionsAreReadNullSafelyUnlessTheyMustBePassed() {
        CodegenOperation required = new CodegenOperation();
        required.vendorExtensions.put("op", Map.of("hasOptionsParam", true, "optionsParamRequired", true));
        BetterPHPCodegen.printCallText(required);
        assertEquals("->", required.vendorExtensions.get("phpOptionsArrow"));
        assertEquals("", required.vendorExtensions.get("phpOptionsDocNull"));
        CodegenOperation optional = new CodegenOperation();
        optional.vendorExtensions.put("op", Map.of("hasOptionsParam", true));
        BetterPHPCodegen.printCallText(optional);
        assertEquals("?->", optional.vendorExtensions.get("phpOptionsArrow"));
        assertEquals("|null", optional.vendorExtensions.get("phpOptionsDocNull"));
        CodegenOperation none = new CodegenOperation();
        BetterPHPCodegen.printCallText(none);
        assertEquals("?->", none.vendorExtensions.get("phpOptionsArrow"));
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
    void aDateParameterIsMarkedInItsTypeAndFormattedInAForm() {
        CodegenParameter p = new CodegenParameter();
        p.paramName = "day";
        p.isDate = true;
        printedParameter(p, Map.of());
        assertEquals(" . '|date'", p.vendorExtensions.get("phpDateSuffix"));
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
    void aFormFieldTakesItsGuardAndPartTypeFromItsDecorators() {
        CodegenParameter p = new CodegenParameter();
        p.vendorExtensions.put("param", Map.of("optionsNullable", true, "partContentType", "text/x'y"));
        printedParameter(p, Map.of());
        assertEquals("$options !== null && ", p.vendorExtensions.get("phpFormGuard"));
        assertEquals("'text/x\\'y'", p.vendorExtensions.get("phpPartContentType"));
        CodegenParameter plain = printedParameter(new CodegenParameter(), Map.of());
        assertEquals("", plain.vendorExtensions.get("phpFormGuard"));
        assertEquals("null", plain.vendorExtensions.get("phpPartContentType"));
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

    private static CodegenOperation documented(Map<String, Object> decorators) {
        CodegenOperation op = new CodegenOperation();
        op.vendorExtensions.put("op", decorators);
        CodegenParameter id = new CodegenParameter();
        id.paramName = "id";
        id.description = "The id";
        id.isDeprecated = true;
        id.vendorExtensions.put("docType", "int");
        id.vendorExtensions.put("phpDocType", "int");
        id.vendorExtensions.put("pluralExamples", List.of(Map.of("value", "7", "summary", "seven")));
        op.pathParams.add(id);
        op.bodyParam = new CodegenParameter();
        op.bodyParam.paramName = "items";
        op.bodyParam.isArray = true;
        op.bodyParam.vendorExtensions.put("docType", "Item[]");
        op.bodyParam.vendorExtensions.put("phpDocType", "\\Ds\\Vector<Item>");
        BetterPHPCodegen.printMethodDocs(op,
                new io.github.mridang.codegen.generators.model.DocText(PhpModelDescriptor.DESCRIPTOR));
        return op;
    }

    @Test
    void theMethodDocumentsDeprecationAndExamplesAndTheHttpInfoVariantDoesNot() {
        CodegenOperation op = documented(Map.of());
        assertEquals("     * @param int $id The id (deprecated)\n     * @example 7 seven\n"
                + "     * @param Item[]|null $items\n", op.vendorExtensions.get("phpMethodDoc"));
        assertEquals("     * @param int $id The id\n     * @param Item[]|null $items\n",
                op.vendorExtensions.get("phpWithHttpInfoDoc"));
    }

    @Test
    void theInterfaceDocumentsAnUndescribedBodyOnlyWhenItNeedsATag() {
        assertEquals("     * @param int $id The id\n",
                documented(Map.of()).vendorExtensions.get("phpInterfaceWithHttpInfoDoc"));
    }

    @Test
    void theOptionsTagSaysWhetherTheOptionsMustBePassed() {
        assertEquals("     * @param O $options Options for query, header, form, and cookie parameters\n",
                documented(Map.of("optionsClassName", "O", "hasOptionsParam", true, "optionsParamRequired", true))
                        .vendorExtensions.get("phpOptionsDoc"));
        assertEquals("     * @param O|null $options Options carrying the per-call timeout, headers and retry count\n",
                documented(Map.of("optionsClassName", "O", "optionsMinted", true))
                        .vendorExtensions.get("phpOptionsDoc"));
        assertEquals("", documented(Map.of()).vendorExtensions.get("phpOptionsDoc"));
    }

    @Test
    void theStreamSettingsAreDocumentedOnlyOnTheMethodItself() {
        CodegenOperation op = documented(Map.of("streamOnly", true));
        assertTrue(String.valueOf(op.vendorExtensions.get("phpMethodDoc")).contains("$streamOptions"));
        assertFalse(String.valueOf(op.vendorExtensions.get("phpWithHttpInfoDoc")).contains("$streamOptions"));
    }

    @Test
    void theContentTypeTagNamesTheDefault() {
        assertTrue(String.valueOf(documented(Map.of("hasMultipleConsumes", true, "effectiveConsumes", "application/json")).vendorExtensions.get("phpWithHttpInfoDoc"))
                .contains("defaulting to the first (application/json)\n"));
    }

    private static Map<String, Object> modelDocs(
            org.openapitools.codegen.CodegenModel model) {
        model.classname = "Pet";
        BetterPHPCodegen.printModelDocs(model,
                new io.github.mridang.codegen.generators.model.DocText(PhpModelDescriptor.DESCRIPTOR));
        return model.vendorExtensions;
    }

    @Test
    void aModelWithoutDocumentationHasNoClassDocAndSaysWhatItsEnumAndTupleAre() {
        Map<String, Object> docs = modelDocs(new org.openapitools.codegen.CodegenModel());
        assertEquals("", docs.get("phpClassDoc"));
        assertEquals("/**\n * Pet is an enumeration of allowed values.\n */\n", docs.get("phpEnumDoc"));
        assertEquals("/**\n * Pet is a fixed-length tuple, written as a JSON array of its elements in order.\n */\n",
                docs.get("phpTupleDoc"));
    }

    @Test
    void aDescribedModelIsDocumentedByItsDescription() {
        org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.description = "A pet.";
        assertEquals("/**\n * A pet.\n */\n", modelDocs(model).get("phpClassDoc"));
    }

    @Test
    void aModelWithOnlyExternalDocumentationLinksToIt() {
        org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.externalDocumentation = new io.swagger.v3.oas.models.ExternalDocumentation()
                .url("https://example.com/pet").description("More");
        assertEquals("/**\n * @see https://example.com/pet More\n */\n", modelDocs(model).get("phpClassDoc"));
    }

    private static String condition(boolean decimal, Map<String, Object> entries) {
        Map<String, Object> check = new HashMap<>(entries);
        org.openapitools.codegen.CodegenModel model = new org.openapitools.codegen.CodegenModel();
        model.vendorExtensions.put("constraintProps",
                List.of(Map.of("decimalNumber", decimal, "checks", List.of(check))));
        BetterPHPCodegen.printConstraintConditions(model);
        return String.valueOf(check.get("phpCondition"));
    }

    @Test
    void eachConstraintKeywordHasItsCondition() {
        assertEquals("mb_strlen($property, 'UTF-8') < 2", condition(false, Map.of("keyword", "minLength", "limit", 2)));
        assertEquals("mb_strlen($property, 'UTF-8') > 2", condition(false, Map.of("keyword", "maxLength", "limit", 2)));
        assertEquals("!self::matches($property, '/a\\'b/u')",
                condition(false, Map.of("keyword", "pattern", "patternText", "/a'b/u")));
        assertEquals("$property < 2", condition(false, Map.of("keyword", "minimum", "limit", 2)));
        assertEquals("$property > 2", condition(false, Map.of("keyword", "maximum", "limit", 2)));
        assertEquals("$property <= 2", condition(false, Map.of("keyword", "exclusiveMinimum", "limit", 2)));
        assertEquals("$property >= 2", condition(false, Map.of("keyword", "exclusiveMaximum", "limit", 2)));
        assertEquals("!self::isMultipleOf($property, 2)", condition(false, Map.of("keyword", "multipleOf", "limit", 2)));
        assertEquals("count($property) < 2", condition(false, Map.of("keyword", "minItems", "limit", 2)));
        assertEquals("count($property) > 2", condition(false, Map.of("keyword", "maxItems", "limit", 2)));
        assertEquals("count($property) < 2", condition(false, Map.of("keyword", "minProperties", "limit", 2)));
        assertEquals("count($property) > 2", condition(false, Map.of("keyword", "maxProperties", "limit", 2)));
    }

    @Test
    void theBoundsOfADecimalPropertyAreComparedAsDecimals() {
        assertEquals("$property->isLessThan(\\Brick\\Math\\BigDecimal::of('1.5'))",
                condition(true, Map.of("keyword", "minimum", "limit", "1.5")));
        assertEquals("$property->isGreaterThan(\\Brick\\Math\\BigDecimal::of('1.5'))",
                condition(true, Map.of("keyword", "maximum", "limit", "1.5")));
        assertEquals("$property->isLessThanOrEqualTo(\\Brick\\Math\\BigDecimal::of('1.5'))",
                condition(true, Map.of("keyword", "exclusiveMinimum", "limit", "1.5")));
        assertEquals("$property->isGreaterThanOrEqualTo(\\Brick\\Math\\BigDecimal::of('1.5'))",
                condition(true, Map.of("keyword", "exclusiveMaximum", "limit", "1.5")));
    }

    @Test
    void anAnonymousOperationPassesTheNoAuthSentinel() {
        CodegenOperation anonymous = new CodegenOperation();
        anonymous.vendorExtensions.put("op", Map.of("securityNone", true));
        BetterPHPCodegen.printCallText(anonymous);
        assertEquals("NoAuth::instance()", anonymous.vendorExtensions.get("phpAuthArgument"));
        CodegenOperation secured = new CodegenOperation();
        BetterPHPCodegen.printCallText(secured);
        assertEquals("null", secured.vendorExtensions.get("phpAuthArgument"));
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
        codegen.invokerPackage = "Acme";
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
        options.put("authors", "Ada Lovelace <ada@example.com>; Bob \"B\" Smith");

        assertEquals(
                "    \"homepage\": \"https://example.com\",\n"
                        + "    \"authors\": [{\"name\": \"Ada Lovelace\", \"email\": \"ada@example.com\"},"
                        + " {\"name\": \"Bob \\\"B\\\" Smith\"}],\n"
                        + "    \"support\": {\"source\": \"https://github.com/acme/sdk\","
                        + " \"docs\": \"https://docs.example.com\","
                        + " \"issues\": \"https://github.com/acme/sdk/issues\"},\n",
                BetterPHPCodegen.composerExtras(options));
    }

    @Test
    void writesNoPackageMetadataWhenNoOptionIsSet() {
        assertEquals("", BetterPHPCodegen.composerExtras(new HashMap<>()));
    }

    @Test
    void readsTheAuthorsOptionAsAListOrAString() {
        assertEquals(List.of("A", "B"), BetterPHPCodegen.authorList("A, B,"));
        assertEquals(List.of("A", "B"), BetterPHPCodegen.authorList(List.of(" A ", "B", " ")));
        assertEquals(List.of(), BetterPHPCodegen.authorList(null));
    }

    @Test
    void aPatternIsDelimitedWithItsSlashesEscaped() {
        assertEquals("/^\\d+\\/[a-z]+$/u", BetterPHPCodegen.phpRegex("^\\d+/[a-z]+$"));
        assertEquals("/a\\/b/u", BetterPHPCodegen.phpRegex("a\\/b"));
        assertEquals("/a\\\\\\/b/u", BetterPHPCodegen.phpRegex("a\\\\/b"));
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
        final Path work = Path.of("target", "probe-php-pure-enum").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
            spec,
            "openapi: 3.0.3\n"
                + "info:\n  title: Probe\n  version: '1'\n"
                + "paths: {}\n"
                + "components:\n  schemas:\n    Level:\n      type: number\n      enum: [1.5, 2]\n"
                + "    Thing:\n      type: object\n      properties:\n        level:\n"
                + "          $ref: '#/components/schemas/Level'\n");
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
    void aModelReturnTypeIsPassedAsAClassConstant() throws IOException {
        final Path work = Path.of("target", "probe-php-return-class").toAbsolutePath();
        Files.createDirectories(work);
        final Path spec = work.resolve("openapi.yaml");
        Files.writeString(
            spec,
            "openapi: 3.0.3\n"
                + "info:\n  title: Probe\n  version: '1'\n"
                + "paths:\n  /thing:\n    get:\n      operationId: getThing\n"
                + "      responses:\n        '200':\n          description: ok\n"
                + "          content:\n            application/json:\n"
                + "              schema:\n                $ref: '#/components/schemas/Thing'\n"
                + "components:\n  schemas:\n    Thing:\n      type: object\n"
                + "      properties:\n        name:\n          type: string\n");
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
        final String api = generatedDefaultApi("php-untyped-body", "openapi: 3.0.3\n"
            + "info:\n  title: Probe\n  version: '1'\n"
            + "paths:\n  /thing:\n    post:\n      operationId: postThing\n"
            + "      requestBody:\n        content:\n          application/json:\n"
            + "            schema: {}\n"
            + "      responses:\n        '200':\n          description: ok\n");
        assertTrue(api.contains("mixed $body = null"), "the body is bare mixed with a null default");
        assertFalse(api.contains("mixed|null"), "no union with mixed");
    }

    /* A required parameter typed as an object (decimal, time, duration) is no string, so it has no empty-string guard. */
    @Test
    void aRequiredDecimalQueryParameterHasNoEmptyStringGuard() throws IOException {
        final String api = generatedDefaultApi("php-decimal-query", "openapi: 3.0.3\n"
            + "info:\n  title: Probe\n  version: '1'\n"
            + "paths:\n  /amount:\n    get:\n      operationId: getAmount\n"
            + "      parameters:\n"
            + "        - name: amount\n          in: query\n          required: true\n"
            + "          schema:\n            type: string\n            format: decimal\n"
            + "        - name: label\n          in: query\n          required: true\n"
            + "          schema:\n            type: string\n"
            + "      responses:\n        '200':\n          description: ok\n");
        assertFalse(api.contains("$options->amount === ''"), "no empty-string guard on a BigDecimal parameter");
        assertTrue(api.contains("$options->label === ''"), "a plain string parameter keeps its guard");
    }

    /* A container path parameter with no description of its own is still documented, with its generic types. */
    @Test
    void aMapPathParameterIsDocumentedWithItsGenerics() throws IOException {
        final String api = generatedDefaultApi("php-map-path", "openapi: 3.0.3\n"
            + "info:\n  title: Probe\n  version: '1'\n"
            + "paths:\n  /rows/{item}:\n    get:\n      operationId: getRow\n"
            + "      parameters:\n"
            + "        - name: item\n          in: path\n          required: true\n"
            + "          schema:\n            type: object\n            additionalProperties: true\n"
            + "      responses:\n        '200':\n          description: ok\n");
        assertTrue(api.contains("@param \\Ds\\Map<string, mixed> $item"), "the path parameter has generic types");
    }

    /* The zstd decoder is used only when both of its entry points exist, so PHPStan never sees an unguarded call. */
    @Test
    void theZstdDecoderGuardsEveryFunctionItCalls() throws IOException {
        final String client = generatedFile("php-zstd-guard", "AbstractApiClient.php", "openapi: 3.0.3\n"
            + "info:\n  title: Probe\n  version: '1'\n"
            + "paths: {}\n");
        assertTrue(client.contains("function_exists('zstd_uncompress_init') && function_exists('zstd_uncompress_add')"),
            "the decoder is guarded by both zstd functions it calls");
    }

    /* Rector runs each parallel chunk under this timeout; the default of 120 seconds killed a 48-file chunk on a large spec. */
    @Test
    void theRectorConfigGivesEachParallelChunkEnoughTime() throws IOException {
        final String config = generatedFile("php-rector-timeout", "rector.php", "openapi: 3.0.3\n"
            + "info:\n  title: Probe\n  version: '1'\n"
            + "paths: {}\n");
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
        final Path work = Path.of("target", "probe-" + dir).toAbsolutePath();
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

    /** A PHP docblock reads a parameter description with the triple quotes raw. */
    @Test
    void phpParamDocKeepsRawTripleQuotes(@TempDir Path tmp) throws IOException {
        final Path spec = tmp.resolve("openapi.yaml");
        Files.writeString(spec, QUOTED_PARAM_SPEC);
        final Path out = tmp.resolve("out");
        ProbeGenerator.generate(
                "php-plus", Map.of("skipFormatter", "true"), out, spec.toString());

        final String doc = lineHolding(out, "triple quotes");
        assertTrue(doc.contains("Holds \"\"\" triple quotes"), doc);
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
        String.join(
            "\n",
            "openapi: 3.1.0",
            "info: {title: Ordered, version: '1'}",
            "paths: {}",
            "components:",
            "  schemas:",
            "    Event:",
            "      type: object",
            "      required: [event_version, event_id, occurred_at]",
            "      properties:",
            "        event_version: {const: 1, type: number}",
            "        event_id: {type: string}",
            "        occurred_at: {type: string, format: date-time}",
            "");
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
        String.join(
            "\n",
            "openapi: 3.0.3",
            "info: {title: Unmapped, version: '1'}",
            "paths: {}",
            "components:",
            "  schemas:",
            "    Track: {type: object, properties: {type: {type: string}, name: {type: string}}}",
            "    Episode: {type: object, properties: {type: {type: string}, show: {type: string}}}",
            "    Item:",
            "      oneOf:",
            "        - $ref: '#/components/schemas/Track'",
            "        - $ref: '#/components/schemas/Episode'",
            "      discriminator:",
            "        propertyName: type",
            "");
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
    new BetterPHPCodegen().postProcessOperationsWithModels(objs, List.of());
    final java.util.Collection<?> imports =
        Objects.requireNonNull((java.util.Collection<?>) objs.get("enumParamImports"));
    assertTrue(imports.contains("MatrixModel"));
  }

  /** A discriminator default on an enum-typed property is the enum case, not the string literal. */
  @Test
  void aDiscriminatorDefaultOnAnEnumIsTheCaseInPhp() throws IOException {
    final String spec = String.join(
        "\n",
        "openapi: 3.0.3",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  schemas:",
        "    Sink:",
        "      oneOf:",
        "        - $ref: '#/components/schemas/HttpSink'",
        "        - $ref: '#/components/schemas/QueueSink'",
        "      discriminator:",
        "        propertyName: type",
        "        mapping:",
        "          http: HttpSink",
        "          queue: QueueSink",
        "    HttpSink:",
        "      type: object",
        "      required: [type]",
        "      properties:",
        "        type:",
        "          type: string",
        "          enum: [http]",
        "    QueueSink:",
        "      type: object",
        "      required: [type]",
        "      properties:",
        "        type:",
        "          type: string",
        "          enum: [queue]",
        "");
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
    final String model = generatePhpModel(
        "    Holder:\n      type: object\n      properties:\n"
            + "        id:\n          type: string\n          format: uuid\n"
            + "          default: 00000000-0000-0000-0000-000000000000\n"
            + "        at:\n          type: string\n          format: date-time\n"
            + "          default: '2020-01-01T00:00:00Z'\n"
            + "        file:\n          type: string\n          format: binary\n"
            + "          default: abc\n"
            + "        clock:\n          type: string\n          format: time\n"
            + "          default: '03:04:05'\n"
            + "        span:\n          type: string\n          format: duration\n"
            + "          default: P1D\n"
            + "        label:\n          type: string\n          default: abc\n",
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
        java.nio.file.Files.writeString(spec, "openapi: 3.1.0\ninfo: {title: T, version: '1'}\npaths: {}\ncomponents:\n  schemas:\n"
                + "    Holder:\n      type: object\n      required: [a]\n      properties:\n"
                + "        a: {anyOf: [{type: number, format: decimal, default: 1.5}, {type: 'null'}]}\n");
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
        java.nio.file.Files.writeString(spec, "openapi: 3.0.3\ninfo: {title: T, version: '1'}\npaths:\n"
                + "  /x/{item}:\n    get:\n      operationId: getX\n      parameters:\n"
                + "        - {name: item, in: path, required: true, style: matrix, schema: {type: object}}\n"
                + "      responses:\n        '204': {description: ok}\n");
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
    }}
