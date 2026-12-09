package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.AbstractBetterCodegen.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ImportDeriver;
import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.v3.oas.models.OpenAPI;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.openapitools.codegen.CodegenComposedSchemas;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenParameter;
import org.openapitools.codegen.CodegenProperty;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.Scopes;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Unit tests for {@link BetterJavaCodegen}: the generator identity, naming conventions and
 * collection type templates, plus Bucket 4.8 ({@code format:time} -> {@code LocalTime},
 * {@code format:duration} -> {@code Duration}) and Bucket 3.1 (API-key header
 * harvesting) in {@link BetterJavaCodegen}. Both behaviours are pure codegen
 * settings — no generation roundtrip is needed.
 */
class BetterJavaCodegenTest {

    /* Bucket 4.8 — typeMapping + importMapping for java.time.LocalTime. */
    @Test
    void timeFormatMapsToLocalTime() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("LocalTime", codegen.typeMapping().get("time"));
        assertEquals("java.time.LocalTime", codegen.importMapping().get("LocalTime"));
    }

    /* Only Error clashes with java.lang; Result keeps its own name. */
    @Test
    void onlyErrorIsPrefixedAsModelName() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("Result", codegen.toModelName("Result"));
        assertEquals("ModelError", codegen.toModelName("Error"));
    }

    /* An apiKey header name goes into a Java string literal, so quotes and backslashes are escaped. */
    @Test
    void apiKeyHeaderNamesAreEscapedForJavaLiterals() {
        assertEquals("X-Api\\\"Key\\\\", BetterJavaCodegen.escapeJavaLiteral("X-Api\"Key\\"));
        assertEquals("X-Api'Key$", BetterJavaCodegen.escapeJavaLiteral("X-Api'Key$"));
    }

    /* A schema named like a java.lang type is prefixed so it cannot shadow it (F173). */
    @Test
    void javaLangNamedModelsArePrefixed() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("ModelString", codegen.toModelName("String"));
        assertEquals("ModelObject", codegen.toModelName("Object"));
        assertEquals("ModelException", codegen.toModelName("Exception"));
        assertEquals("Pet", codegen.toModelName("Pet"));
    }

    /* Bucket 4.8 — typeMapping + importMapping for java.time.Duration. */
    @Test
    void durationFormatMapsToDuration() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("Duration", codegen.typeMapping().get("duration"));
        assertEquals("java.time.Duration", codegen.importMapping().get("Duration"));
    }

    /*
     * Bucket 3.1 — apiKey-in-header security schemes are harvested at
     * processOpenAPI time and exposed as `apiKeyHeaderNames`. The triple
     * Authorization/Cookie/Proxy-Authorization is always present at runtime
     * via the static initializer in DefaultApiClient.java; this codegen-side
     * test asserts that custom names are surfaced for the template to merge.
     */
    @Test
    void apiKeyInHeaderSchemesAreHarvested() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();

        OpenAPI openAPI = new OpenAPI();
        Components components = new Components();
        SecurityScheme headerKey = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER)
                .name("X-Api-Key");
        SecurityScheme queryKey = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.QUERY)
                .name("api_key");
        SecurityScheme bearer = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer");
        components.addSecuritySchemes("headerKey", headerKey);
        components.addSecuritySchemes("queryKey", queryKey);
        components.addSecuritySchemes("bearer", bearer);
        openAPI.setComponents(components);

        codegen.processOpenAPI(openAPI);

        @SuppressWarnings("unchecked")
        List<Map<String, String>> harvested =
                (List<Map<String, String>>) codegen.additionalProperties().get("apiKeyHeaderNames");
        assertNotNull(harvested);
        assertEquals(1, harvested.size(),
                "only apiKey schemes with in=header must be harvested");
        assertEquals("X-Api-Key", harvested.get(0).get("name"));
        assertEquals("x-api-key", harvested.get(0).get("lowerName"),
                "lowercased mirror must be emitted for the runtime sensitive-header set");
        Boolean flag = (Boolean) codegen.additionalProperties().get("hasApiKeyHeaderNames");
        assertNotNull(flag);
        assertTrue(flag);
    }

    @Test
    void apiKeyHarvestDeduplicatesByLowercase() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        OpenAPI openAPI = new OpenAPI();
        Components components = new Components();
        components.addSecuritySchemes("k1", new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name("X-Token"));
        components.addSecuritySchemes("k2", new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name("x-token"));
        openAPI.setComponents(components);

        codegen.processOpenAPI(openAPI);
        @SuppressWarnings("unchecked")
        List<Map<String, String>> harvested =
                (List<Map<String, String>>) codegen.additionalProperties().get("apiKeyHeaderNames");
        assertNotNull(harvested);
        assertEquals(1, harvested.size(), "duplicate (case-insensitive) names must dedupe");
    }

    /* An apiKey scheme name holding quotes or backslashes must stay one literal. */
    @Test
    void apiKeyNameIsEscapedForJavaLiteral() {
        assertEquals("X-Api\\\"Key\\\\", BetterJavaCodegen.escapeJavaLiteral("X-Api\"Key\\"));
        assertEquals("X-Api'Key$", BetterJavaCodegen.escapeJavaLiteral("X-Api'Key$"));
    }

    /* F803 — the server argument comes before the options object. */
    @Test
    void serverArgumentPrecedesTheOptionsObject() {
        Map<String, Object> path = Map.of("kind", "path", "paramName", "petId");
        Map<String, Object> options = Map.of("kind", "options", "isOptions", true, "paramName", "options");
        Map<String, Object> server = Map.of("kind", "server", "isServer", true, "paramName", "server");
        List<Map<String, Object>> reordered =
                BetterJavaCodegen.serverBeforeOptions(List.of(path, options, server));
        assertEquals(List.of(path, server, options), reordered);
        assertEquals(List.of(path, options), BetterJavaCodegen.serverBeforeOptions(List.of(path, options)));
        assertEquals(List.of(path, server), BetterJavaCodegen.serverBeforeOptions(List.of(path, server)));
    }

    @Test
    void generatorIdentityIsJavaPlus() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("java-plus", codegen.getName());
        assertEquals(org.openapitools.codegen.GeneratorLanguage.JAVA, codegen.generatorLanguage());
    }

    @Test
    void sourceFolderDefaultsToMavenMainJava() {
        assertEquals(java.nio.file.Path.of("src", "main", "java").toString(),
                new BetterJavaCodegen().getSourceFolder());
    }

    @Test
    void variablesAndOperationsAreCamelCaseAndEnumsUpperSnakeCase() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals(io.github.mridang.codegen.generators.NamingConvention.CAMEL_CASE,
                codegen.modelDescriptor().casing(
                        io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind.FIELD));
        assertEquals(io.github.mridang.codegen.generators.NamingConvention.CAMEL_CASE,
                codegen.getOperationIdCasing());
        assertEquals(io.github.mridang.codegen.generators.NamingConvention.UPPER_SNAKE_CASE,
                codegen.modelDescriptor().casing(
                        io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind.ENUM_MEMBER));
    }

    @Test
    void collectionTypeTemplatesProduceGenericJavaTypes() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("List<String>", String.format(codegen.getArrayTypeTemplate(), "List", "String"));
        assertEquals("Map<String, Integer>",
                String.format(codegen.getMapTypeTemplate(), "Map", "String", "Integer"));
        assertEquals("LinkedHashSet<", codegen.getUniqueItemsSetType());
    }

    @Test
    void discriminatorHandlingIsEnabledForJava() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals(io.github.mridang.codegen.generators.model.ModelDescriptor.ParentForm.EXTENDS,
                codegen.modelDescriptor().parentForm());
        assertTrue(codegen.modelDescriptor().discriminatorOnVariant());
    }

    @Test
    void renamesAParameterNamedLikeAnInjectedArgument() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("optionsParam", codegen.toParamName("options"));
        assertEquals("serverParam", codegen.toParamName("server"));
        assertEquals("requestContentTypeParam", codegen.toParamName("requestContentType"));
    }

    @Test
    void renamesAParameterNamedLikeAPerCallSetting() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("timeoutParam", codegen.toParamName("timeout"));
        assertEquals("maxRetriesParam", codegen.toParamName("maxRetries"));
        assertEquals("headersParam", codegen.toParamName("headers"));
    }

    /* A reserved word is escaped to a name Checkstyle's ParameterName and MemberName accept. */
    @Test
    void reservedWordsEscapeToCheckstyleLegalNames() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        Pattern legal = Pattern.compile("^[a-z]([a-z0-9][a-zA-Z0-9]*)?$");
        assertEquals("defaultValue", codegen.toVarName("default"));
        assertEquals("defaultValue", codegen.toParamName("default"));
        assertEquals("yieldValue", codegen.toVarName("yield"));
        for (String word : List.of("default", "class", "return", "null", "true", "false", "yield", "_")) {
            String escaped = codegen.toVarName(word);
            assertTrue(legal.matcher(escaped).matches(), escaped);
            assertEquals(escaped, codegen.toParamName(word));
        }
    }

    /* An inline enum of an escaped property is named after the wire name, not the escape. */
    @Test
    void inlineEnumOfAReservedWordPropertyKeepsItsWireName() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        CodegenProperty escaped = new CodegenProperty();
        escaped.baseName = "class";
        escaped.name = codegen.toVarName("class");
        assertEquals("ClassEnum", codegen.toEnumName(escaped));
        CodegenProperty plain = new CodegenProperty();
        plain.baseName = "defaultValue";
        plain.name = codegen.toVarName("defaultValue");
        assertEquals("DefaultValueEnum", codegen.toEnumName(plain));
    }

    /* F857 - the per-call authenticator is gone, so a parameter named auth keeps its name. */
    @Test
    void aParameterNamedAuthKeepsItsNameBecauseNoOptionsObjectHasAnAuthSetting() {
        assertEquals("auth", new BetterJavaCodegen().toParamName("auth"));
    }

    /* F857 - each client scheme carries the authenticator import and the builder setter name. */
    @Test
    void clientSchemesCarryTheAuthenticatorImportAndTheBuilderSetterName() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        /* processOpenAPI writes the authenticator files, so keep them out of the repository. */
        codegen.setOutputDir(
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "client-schemes-render")
                        .toString());
        OpenAPI openAPI = new OpenAPI().components(new Components()
                .addSecuritySchemes("petStoreBasic",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic"))
                .addSecuritySchemes("machine_auth",
                        new SecurityScheme().type(SecurityScheme.Type.OAUTH2)
                                .flows(new io.swagger.v3.oas.models.security.OAuthFlows()
                                        .clientCredentials(new io.swagger.v3.oas.models.security.OAuthFlow()
                                                .tokenUrl("https://auth.example.com/token")
                                                .scopes(new io.swagger.v3.oas.models.security.Scopes()))))
                .addSecuritySchemes("default",
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer"))
                .addSecuritySchemes("build",
                        new SecurityScheme().type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER).name("X-Key")));

        codegen.processOpenAPI(openAPI);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> schemes =
                (List<Map<String, Object>>) codegen.additionalProperties().get("clientSchemes");
        assertNotNull(schemes);
        assertEquals(List.of("petStoreBasic", "machine_auth", "default", "build"),
                schemes.stream().map(s -> s.get("schemeId")).collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of("petStoreBasic", "machineAuth", "defaultCredential", "buildCredential"),
                schemes.stream().map(s -> s.get("methodName")).collect(java.util.stream.Collectors.toList()));
        assertTrue(String.valueOf(schemes.get(0).get("importName")).endsWith(".auth.PetStoreBasicAuthenticator"));
        assertTrue(String.valueOf(schemes.get(1).get("importName"))
                .endsWith(".auth.oauth.MachineAuthClientCredentialsAuthenticator"));
        assertEquals(true, codegen.additionalProperties().get("hasClientSchemes"));
    }

    @Test
    void recordsHowACollectionPropertyIsCopiedIntoTheImmutableModel() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        String[][] rows = {
            {"List<String>", "List", "ArrayList"},
            {"Set<String>", "Set", "LinkedHashSet"},
            {"Map<String, Integer>", "Map", "LinkedHashMap"},
        };
        for (String[] row : rows) {
            CodegenProperty property = new CodegenProperty();
            property.dataType = row[0];
            codegen.postProcessModelProperty(new CodegenModel(), property);
            assertEquals(row[1], property.vendorExtensions.get("copyKind"), row[0]);
            assertEquals(row[2], property.vendorExtensions.get("copyImpl"), row[0]);
        }
        CodegenProperty scalar = new CodegenProperty();
        scalar.dataType = "String";
        codegen.postProcessModelProperty(new CodegenModel(), scalar);
        assertTrue(scalar.vendorExtensions.get("copyKind") == null);
    }

    @Test
    void namesTheVariantsOfAUnionForTheTypedFactories() {
        CodegenModel model = new CodegenModel();
        List<CodegenProperty> variants = new java.util.ArrayList<>();
        for (String type : new String[] {"Reservation", "List<String>", "byte[]", "Map<String, Object>"}) {
            CodegenProperty variant = new CodegenProperty();
            variant.dataType = type;
            variants.add(variant);
        }
        model.setComposedSchemas(
                new CodegenComposedSchemas(List.of(), variants, List.of(), null));

        nameUnionVariants(model);

        assertEquals("Reservation", variants.get(0).vendorExtensions.get("variantName"));
        assertEquals("ListOfString", variants.get(1).vendorExtensions.get("variantName"));
        assertEquals("ByteArray", variants.get(2).vendorExtensions.get("variantName"));
        assertEquals("MapOfStringObject", variants.get(3).vendorExtensions.get("variantName"));
        assertEquals(true, variants.get(0).vendorExtensions.get("isPlainVariant"));
        assertEquals(false, variants.get(1).vendorExtensions.get("isPlainVariant"));
        assertEquals(false, variants.get(2).vendorExtensions.get("isPlainVariant"));
    }

    @Test
    void anObjectVariantIsTestedByANullCheckBecauseInstanceofObjectIsRejected() {
        CodegenProperty object = new CodegenProperty();
        object.dataType = "Object";
        CodegenProperty reservation = new CodegenProperty();
        reservation.dataType = "Reservation";
        CodegenModel model = new CodegenModel();
        model.setComposedSchemas(
                new CodegenComposedSchemas(List.of(), List.of(object, reservation), List.of(), null));

        nameUnionVariants(model);

        assertEquals(true, object.vendorExtensions.get("isObjectVariant"));
        assertEquals(false, reservation.vendorExtensions.get("isObjectVariant"));
    }

    @Test
    void onlyAnOperationWithNothingButAnOptionalBodyGetsTheNoArgumentOverload() {
        CodegenOperation op = new CodegenOperation();
        op.bodyParam = new CodegenParameter();
        op.bodyParam.required = false;
        assertTrue(BetterJavaCodegen.hasOptionalBodyOnly(op));

        op.bodyParam.required = true;
        assertTrue(!BetterJavaCodegen.hasOptionalBodyOnly(op));

        op.bodyParam.required = false;
        op.pathParams.add(new CodegenParameter());
        assertTrue(!BetterJavaCodegen.hasOptionalBodyOnly(op));

        op = new CodegenOperation();
        op.bodyParam = new CodegenParameter();
        op.hasAuthMethods = true;
        assertTrue(!BetterJavaCodegen.hasOptionalBodyOnly(op));
    }

    @Test
    void homepageDefaultsToTheRepositoryAndAuthorsBecomeAList() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        codegen.additionalProperties().put("repositoryUrl", "https://example.com/acme/client");
        codegen.additionalProperties().put("authors", "Ada Lovelace, Grace Hopper");

        codegen.processOpts();

        assertEquals("https://example.com/acme/client", codegen.additionalProperties().get("homepageUrl"));
        assertEquals(
                List.of(Map.of("name", "Ada Lovelace"), Map.of("name", "Grace Hopper")),
                codegen.additionalProperties().get("authorList"));
    }

    /* F827 - every operation gets an Options object so each call has a per-call settings slot. */
    @Test
    void everyOperationGetsAnOptionsObject() {
        assertTrue(new BetterJavaCodegen().mintsOptionsForEveryOperation());
    }

    /* javadoc needs a summary sentence: an operation without one gets a generated sentence. */
    @Test
    void anOperationWithoutASummaryGetsAGeneratedOne() {
        CodegenOperation op = new CodegenOperation();
        op.operationId = "pingHealth";
        op.summary = " ";
        BetterJavaCodegen.ensureSummary(op);
        assertEquals("Calls pingHealth.", op.summary);

        op.summary = "Reports liveness";
        BetterJavaCodegen.ensureSummary(op);
        assertEquals("Reports liveness", op.summary);
    }

    /* The unwrapping helper is declared only when an operation of the group returns a body. */
    @Test
    void theUnwrappingHelperIsNeededOnlyByABodyReturningOperation() {
        CodegenOperation voidOp = new CodegenOperation();
        assertFalse(BetterJavaCodegen.anyBodyReturn(List.of(voidOp)));

        CodegenOperation bodyOp = new CodegenOperation();
        bodyOp.returnType = "String";
        assertTrue(BetterJavaCodegen.anyBodyReturn(List.of(voidOp, bodyOp)));
    }

    /** Reaches the protected scheme rendering of the generator. */
    private static final class SchemeRenderer extends BetterJavaCodegen {
        String render(String schemeId, SecurityScheme scheme) {
            return renderSchemeAuthenticator(
                    java.util.Objects.requireNonNull(buildSchemeAuthSpec(schemeId, scheme)));
        }
    }

    private static String renderedScheme(String schemeId, SecurityScheme scheme) {
        SchemeRenderer codegen = new SchemeRenderer();
        /* processOpenAPI writes the authenticator files, so keep them out of the repository. */
        codegen.setOutputDir(
                java.nio.file.Path.of(System.getProperty("java.io.tmpdir"), "scheme-render-" + schemeId)
                        .toString());
        codegen.additionalProperties().put("envVarPrefix", "Acme SDK");
        codegen.processOpts();
        codegen.processOpenAPI(
                new OpenAPI()
                        .info(new io.swagger.v3.oas.models.info.Info().title("Acme").version("1"))
                        .components(new Components().addSecuritySchemes(schemeId, scheme)));
        return codegen.render(schemeId, scheme);
    }

    /* F862 - a credential passed as null or empty is read from the scheme's variable. */
    @Test
    void apiKeyWrapperResolvesItsKeyFromTheEnvironmentVariable() {
        String source =
                renderedScheme(
                        "headerKey",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-Api-Key"));

        assertTrue(source.contains("@Nullable String apiKey"), source);
        assertTrue(
                source.contains("resolveCredential(apiKey, \"apiKey\", \"ACME_SDK_API_KEY\", environment)"),
                source);
        assertTrue(source.contains("this(host, apiKey, System.getenv())"), source);
        assertTrue(!source.contains("Supplier"), source);
    }

    /* F857 - a wrapper can be built from the host alone, every credential coming from the environment. */
    @Test
    void everyWrapperCanBeBuiltFromTheHostAlone() {
        String apiKey =
                renderedScheme(
                        "headerKey",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.HEADER)
                                .name("X-Api-Key"));
        assertTrue(apiKey.contains("public HeaderKeyAuthenticator(String host)"), apiKey);
        assertTrue(apiKey.contains("this(host, null, System.getenv())"), apiKey);

        String basic =
                renderedScheme(
                        "basicLogin", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic"));
        assertTrue(basic.contains("public BasicLoginAuthenticator(String host)"), basic);
        assertTrue(basic.contains("this(host, null, null, System.getenv())"), basic);

        io.swagger.v3.oas.models.security.OAuthFlow flow =
                new io.swagger.v3.oas.models.security.OAuthFlow().tokenUrl("https://auth.example.com/t");
        String oauth =
                renderedScheme(
                        "machine",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .flows(new io.swagger.v3.oas.models.security.OAuthFlows().clientCredentials(flow)));
        assertTrue(oauth.contains("public MachineClientCredentialsAuthenticator(String host)"), oauth);
        assertTrue(oauth.contains("this(host, null, null, System.getenv())"), oauth);
    }

    /* F862 - a bearer wrapper resolves its token like any other credential. */
    @Test
    void bearerWrapperResolvesItsTokenFromTheEnvironmentVariable() {
        String source =
                renderedScheme(
                        "bearer", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer"));

        assertTrue(
                source.contains("resolveCredential(token, \"token\", \"ACME_SDK_TOKEN\", environment)"),
                source);
        assertTrue(source.contains("@Nullable String token"), source);
        assertTrue(
                source.contains("(String host, java.util.function.Supplier<String> tokenProvider)"), source);
    }

    /* F862 - the OAuth wrappers resolve every credential before the base constructor runs. */
    @Test
    void oauthWrapperResolvesEveryCredentialBeforeTheSuperConstructor() {
        io.swagger.v3.oas.models.security.OAuthFlow flow =
                new io.swagger.v3.oas.models.security.OAuthFlow().tokenUrl("https://auth.example.com/t");
        String source =
                renderedScheme(
                        "machine",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .flows(new io.swagger.v3.oas.models.security.OAuthFlows().clientCredentials(flow)));

        assertTrue(source.contains("\"ACME_SDK_CLIENT_ID\""), source);
        assertTrue(source.contains("\"ACME_SDK_CLIENT_SECRET\""), source);
        assertTrue(source.contains("resolveCredential(clientId,"), source);
        assertTrue(source.contains("resolveCredential(clientSecret,"), source);
    }

    @Test
    void authorizationCodeWrapperCastsAMissingRefreshUrl() {
        io.swagger.v3.oas.models.security.OAuthFlow flow =
                new io.swagger.v3.oas.models.security.OAuthFlow()
                        .authorizationUrl("https://auth.example.com/authorize")
                        .tokenUrl("https://auth.example.com/t");
        String source =
                renderedScheme(
                        "pkce",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .flows(new io.swagger.v3.oas.models.security.OAuthFlows().authorizationCode(flow)));

        assertTrue(source.contains("(String) null"), source);
    }

  @Test
  void aUnionDefaultIsWrappedByTheUnionsOwnConstructor() {
    final BetterJavaCodegen codegen = new BetterJavaCodegen();
    org.junit.jupiter.api.Assertions.assertEquals(
        "Level.ofString(\"high\")", codegen.formatUnionDefault("Level", 0, "String", "\"high\""));
    org.junit.jupiter.api.Assertions.assertEquals(
        "Level.ofLong(7L)", codegen.formatUnionDefault("Level", 1, "Long", "7"));
  }

  @Test
  void aUnionDefaultOfABranchTheLanguageCannotWriteIsDropped() {
    org.junit.jupiter.api.Assertions.assertNull(
        new BetterJavaCodegen().formatUnionDefault("Level", 0, "List<String>", "x"));
  }

    /** Reaches the protected multi-flow scheme specs and rendering of the generator. */
    private static final class MultiFlowRenderer extends BetterJavaCodegen {
        List<String> renderEachFlow(String schemeId, SecurityScheme scheme) {
            return buildSchemeAuthSpecs(schemeId, scheme).stream()
                    .map(this::renderSchemeAuthenticator)
                    .collect(java.util.stream.Collectors.toList());
        }
    }

    /* D190 - a flow after the first gets its own class, which renders the metadata URL too. */
    @Test
    void everyFlowAuthenticatorOfAMetadataSchemeRendersTheMetadataUrl(@TempDir final Path dir)
            throws IOException {
        final String metadataUrl = "https://id.example.com/.well-known/oauth-authorization-server";
        final Path spec = dir.resolve("openapi.yaml");
        Files.writeString(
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
        codegen.additionalProperties().put("envVarPrefix", "Acme SDK");
        codegen.processOpts();
        final SecurityScheme machine =
                new SecurityScheme()
                        .type(SecurityScheme.Type.OAUTH2)
                        .flows(
                                new OAuthFlows()
                                        .clientCredentials(flow())
                                        .password(flow()));
        final List<String> sources = codegen.renderEachFlow("machine", machine);
        assertEquals(2, sources.size());
        for (final String source : sources) {
            assertTrue(
                    source.contains("METADATA_URL = \"" + metadataUrl + "\";"),
                    source);
        }
    }

    private static OAuthFlow flow() {
        return new OAuthFlow()
                .tokenUrl("https://id.example.com/token")
                .scopes(new Scopes().addString("read", "Read"));
    }

    @Test
    void objectMethodNamesKeepTheFieldAndRenameOnlyTheAccessor() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("wait", codegen.toVarName("wait"));
        assertTrue(new BetterJavaCodegen().rootObjectMemberNames().contains("wait"));
        assertTrue(new BetterJavaCodegen().rootObjectMemberNames().contains("hashCode"));
        assertFalse(new BetterJavaCodegen().rootObjectMemberNames().contains("ids"));
    }

    /* Import derivation (issue #297): the model and enum files of the SDK. */
    private static final String MODELS = "com.example.petstore.models";

    private static final String PET_PATH = "src/main/java/com/example/petstore/models/Pet.java";

    /* A model file as the templates render it: an unused UUID import, and no BigDecimal import. */
    private static final String PET_MODEL =
            String.join(
                    "\n",
                    "// Generated by: https://openapi-generator.tech",
                    "",
                    "package com.example.petstore.models;",
                    "",
                    "import com.fasterxml.jackson.annotation.JsonProperty;",
                    "import java.util.UUID;",
                    "import javax.annotation.Nullable;",
                    "",
                    "/** Pet. */",
                    "public class Pet {",
                    "",
                    "  /** The {@code price} property. */",
                    "  @JsonProperty(\"price\")",
                    "  @Nullable",
                    "  public final BigDecimal price;",
                    "}",
                    "");

    private static BetterJavaCodegen javaModels() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        codegen.setModelPackage(MODELS);
        return codegen;
    }

    /* Derives the imports of the text, then rewrites its import block with them. */
    private static String rewritten(BetterJavaCodegen codegen, String text) {
        final SortedSet<String> derived =
                new ImportDeriver(
                                Map.of(),
                                codegen.libraryTypeImports(),
                                codegen.neverDropImports(),
                                Objects.requireNonNull(codegen.importDelimiters(PET_PATH)))
                        .derive(text, Set.of("Pet"));
        return codegen.rewriteImportBlock(PET_PATH, text, derived);
    }

    /* Only a model or enum file directly in the model package is claimed. */
    @Test
    void importDelimitersClaimOnlyTheModelFiles() {
        BetterJavaCodegen codegen = javaModels();
        assertNotNull(codegen.importDelimiters(PET_PATH));
        assertNull(codegen.importDelimiters("src/main/java/com/example/petstore/api/PetApi.java"));
        assertNull(
                codegen.importDelimiters(
                        "src/main/java/com/example/petstore/models/nested/Pet.java"));
        assertNull(
                codegen.importDelimiters(
                        "src/test/java/com/example/petstore/models/PetTest.java"));
        assertNull(codegen.importDelimiters("pom.xml"));
    }

    /* Java line comments start with two slashes, block comments with a slash and a star. */
    @Test
    void importDelimitersAreJavasCommentAndQuoteTokens() {
        assertEquals(
                new ImportDeriver.Delimiters("//", "/*", "*/", "\"'"),
                javaModels().importDelimiters(PET_PATH));
    }

    @Test
    void formatImportLineWritesOneImportStatement() {
        assertEquals("import java.util.List;", javaModels().formatImportLine("java.util.List"));
    }

    @Test
    void presentImportsReadsTheNonStaticImportsOfTheFile() {
        final String text =
                String.join(
                        "\n",
                        "package com.example.petstore.models;",
                        "",
                        "import java.util.List;",
                        "import static java.util.Objects.requireNonNull;",
                        "import javax.annotation.Nullable;",
                        "",
                        "/** Pet. */",
                        "public class Pet {}");
        assertEquals(
                Set.of("java.util.List", "javax.annotation.Nullable"),
                javaModels().presentImports(PET_PATH, text));
    }

    @Test
    void rewriteImportBlockDropsAnImportTheFileDoesNotUse() {
        assertFalse(rewritten(javaModels(), PET_MODEL).contains("import java.util.UUID;"));
    }

    @Test
    void rewriteImportBlockAddsAnImportTheFileNeeds() {
        assertTrue(rewritten(javaModels(), PET_MODEL).contains("import java.math.BigDecimal;"));
    }

    @Test
    void rewriteImportBlockReplacesOnlyTheImportBlock() {
        final String expected =
                String.join(
                        "\n",
                        "// Generated by: https://openapi-generator.tech",
                        "",
                        "package com.example.petstore.models;",
                        "",
                        "import com.fasterxml.jackson.annotation.JsonProperty;",
                        "import java.math.BigDecimal;",
                        "import javax.annotation.Nullable;",
                        "",
                        "/** Pet. */",
                        "public class Pet {",
                        "",
                        "  /** The {@code price} property. */",
                        "  @JsonProperty(\"price\")",
                        "  @Nullable",
                        "  public final BigDecimal price;",
                        "}",
                        "");
        assertEquals(expected, rewritten(javaModels(), PET_MODEL));
    }

    @Test
    void rewriteImportBlockKeepsAnImportOfAnUnmanagedClass() {
        final String text = PET_MODEL.replace("import java.util.UUID;", "import com.acme.Helper;");
        assertTrue(rewritten(javaModels(), text).contains("import com.acme.Helper;"));
    }

    @Test
    void rewriteImportBlockNeverImportsAClassOfTheModelPackage() {
        final SortedSet<String> imports =
                new TreeSet<>(Set.of(MODELS + ".Owner", "java.util.List"));
        final String rewritten = javaModels().rewriteImportBlock(PET_PATH, PET_MODEL, imports);
        assertFalse(rewritten.contains("models.Owner"));
    }

    @Test
    void rewriteImportBlockLeavesATextWithoutAPackageLineAlone() {
        assertEquals(
                "class Pet {}\n",
                javaModels().rewriteImportBlock(PET_PATH, "class Pet {}\n", new TreeSet<>()));
    }

  @Test
  @DisplayName("each resolved enum kind maps to this language's raw type and literal")
  void enumKindsMapToRawTypesAndLiterals() {
    final BetterJavaCodegen codegen = new BetterJavaCodegen();
    final io.github.mridang.codegen.generators.model.ModelDescriptor d = codegen.modelDescriptor();
    assertEquals("int", d.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.INT32));
    assertEquals("long", d.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.INT64));
    assertEquals("double", d.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.FLOAT64));
    assertEquals("boolean", d.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.BOOL));
    assertEquals("String", d.enumRawType(io.github.mridang.codegen.generators.model.Literal.Kind.STRING));
    assertEquals("5L", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "5", true));
    assertEquals("-1", codegen.formatEnumLiteral(EnumValueKind.INTEGER, "-1", false));
    assertEquals("1.0", codegen.formatEnumLiteral(EnumValueKind.NUMBER, "1", false));
    assertEquals("true", codegen.formatEnumLiteral(EnumValueKind.BOOLEAN, "true", false));
  }

    /** Marks the variants as the model is built, then runs the shared pass that names them (#299). */
    private static void nameUnionVariants(final CodegenModel model) {
        BetterJavaCodegen.markUnionVariantFlags(model);
        model.name = "Union";
        model.classname = "Union";
        final org.openapitools.codegen.model.ModelMap modelMap = new org.openapitools.codegen.model.ModelMap();
        modelMap.setModel(model);
        final org.openapitools.codegen.model.ModelsMap modelsMap = new org.openapitools.codegen.model.ModelsMap();
        modelsMap.setModels(List.of(modelMap));
        new BetterJavaCodegen().postProcessAllModels(java.util.Map.of("Union", modelsMap));
    }

    @Test
    @DisplayName("a schema reference to a model named File is that model, not the InputStream of a binary format")
    void aReferenceToAModelNamedFileIsTheModel() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("File", codegen.getSchemaType(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/File")));
        assertEquals("InputStream", codegen.getSchemaType(new io.swagger.v3.oas.models.media.StringSchema().format("binary")));
    }


  @Test
  @DisplayName("a model named Builder takes the Model suffix, because each model nests a Builder class")
  void aModelNamedBuilderGetsTheSuffix() {
    final BetterJavaCodegen codegen = new BetterJavaCodegen();
    assertEquals("BuilderModel", codegen.toModelName("Builder"));
    assertEquals("Widget", codegen.toModelName("Widget"));
  }

  @Test
  @DisplayName("an options class imports InputStream for a binary parameter, which its header does not")
  void anOptionsClassImportsInputStreamForABinaryParameter() {
    final org.openapitools.codegen.CodegenParameter binary =
        new org.openapitools.codegen.CodegenParameter();
    binary.dataType = "InputStream";
    final java.util.Map<String, String> importMapping =
        java.util.Map.of("InputStream", "java.io.InputStream", "List", "java.util.List");
    assertEquals(
        java.util.Set.of("java.io.InputStream"),
        BetterJavaCodegen.optionsExtraImports(java.util.List.of(binary), importMapping));
  }

  @Test
  void anOperationReturningAListOfMapsNeedsTheListImport() {
    final CodegenOperation op = new CodegenOperation();
    op.returnType = "List<Map<String, MatrixAnyOf>>";
    assertTrue(BetterJavaCodegen.referencesList(op));
  }

  @Test
  void anOperationWithoutAListTypeDoesNotNeedTheListImport() {
    final CodegenOperation op = new CodegenOperation();
    op.returnType = "Map<String, String>";
    assertFalse(BetterJavaCodegen.referencesList(op));
  }

  @Test
  void theOperationsFileImportsListWhenAnOperationNamesIt() {
    final CodegenOperation op = new CodegenOperation();
    op.returnType = "List<Map<String, MatrixAnyOf>>";
    final org.openapitools.codegen.model.OperationsMap objs =
        new org.openapitools.codegen.model.OperationsMap();
    BetterJavaCodegen.putListImportWhenReferenced(objs, List.of(op));
    final List<?> imports = Objects.requireNonNull((List<?>) objs.get("imports"));
    assertTrue(
        imports.stream()
            .anyMatch(entry -> "java.util.List".equals(((Map<?, ?>) entry).get("import"))));
  }

  @Test
  void aFreeFormObjectParameterIsNotCopiedAsAMap() {
    final CodegenParameter freeForm = new CodegenParameter();
    freeForm.dataType = "Object";
    freeForm.isMap = true;
    assertNull(BetterJavaCodegen.collectionCopyFactory(freeForm));
  }

  @Test
  void aMapParameterIsCopiedAsAMap() {
    final CodegenParameter map = new CodegenParameter();
    map.dataType = "Map<String, String>";
    map.isMap = true;
    assertEquals("java.util.Map", BetterJavaCodegen.collectionCopyFactory(map));
  }

  /** A scheme whose name keeps an acronym gets a file named after its class, which the compiler requires. */
  @Test
  void aSchemeAuthenticatorFileIsNamedAfterItsClass() throws IOException {
    final String spec = String.join(
        "\n",
        "openapi: 3.0.3",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  securitySchemes:",
        "    HTTPBearer:",
        "      type: http",
        "      scheme: bearer",
        "");
    final Path out = Files.createTempDirectory("java-scheme-file-name").toAbsolutePath();
    final Path file = Files.createTempFile("java-scheme-file-name", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());
    try (Stream<Path> files = Files.walk(out)) {
      assertTrue(files.anyMatch(p -> p.getFileName().toString().equals("HTTPBearerAuthenticator.java")));
    }
  }

  /** A discriminator default on an enum-typed property is the enum member, not the string literal. */
  @Test
  void aDiscriminatorDefaultOnAnEnumIsTheMemberInJava() throws IOException {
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
    final Path out = Files.createTempDirectory("java-enum-discriminator").toAbsolutePath();
    final Path file = Files.createTempFile("java-enum-discriminator", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("HttpSink.java")).findFirst().orElseThrow(),
          StandardCharsets.UTF_8);
    }
    assertTrue(model.contains("type = TypeEnum.HTTP;"));
    assertFalse(model.contains("type = \"http\";"));
  }

  /** A null default on a nullable uri property is the null literal, not the string "null". */
  @Test
  void aNullDefaultOnANullableUriIsTheNullLiteralInJava() throws IOException {
    final String spec = String.join(
        "\n",
        "openapi: 3.1.0",
        "info: {title: t, version: '1'}",
        "paths: {}",
        "components:",
        "  schemas:",
        "    Settings:",
        "      type: object",
        "      properties:",
        "        logo:",
        "          type: [string, \"null\"]",
        "          format: uri",
        "          default: null",
        "");
    final Path out = Files.createTempDirectory("java-null-uri-default").toAbsolutePath();
    final Path file = Files.createTempFile("java-null-uri-default", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("Settings.java")).findFirst().orElseThrow(),
          StandardCharsets.UTF_8);
    }
    assertTrue(model.contains("URI logo = null;"));
    assertFalse(model.contains("= \"null\";"));
  }

    @Test
    void theTypeMappingComesFromTheDescriptor() {
        Map<String, String> expected = new java.util.HashMap<>();
        expected.put("array", "List");
        expected.put("map", "Map");
        expected.put("set", "Set");
        expected.put("boolean", "Boolean");
        expected.put("string", "String");
        expected.put("int", "Integer");
        expected.put("integer", "Integer");
        expected.put("long", "Long");
        expected.put("short", "Short");
        expected.put("float", "Float");
        expected.put("double", "Double");
        expected.put("number", "BigDecimal");
        expected.put("decimal", "BigDecimal");
        expected.put("char", "String");
        expected.put("object", "Object");
        expected.put("AnyType", "Object");
        expected.put("binary", "InputStream");
        expected.put("ByteArray", "byte[]");
        expected.put("byte", "byte[]");
        expected.put("file", "InputStream");
        expected.put("date", "LocalDate");
        expected.put("DateTime", "OffsetDateTime");
        expected.put("date-time", "OffsetDateTime");
        expected.put("time", "LocalTime");
        expected.put("duration", "Duration");
        expected.put("UUID", "UUID");
        expected.put("URI", "URI");
        expected.put("BigDecimal", "BigDecimal");
        assertEquals(expected, new BetterJavaCodegen().typeMapping());
    }

    @Test
    void theInstantiationTypesAreTheMutableCollections() {
        Map<String, String> instantiation = new BetterJavaCodegen().instantiationTypes();
        assertEquals("ArrayList", instantiation.get("array"));
        assertEquals("LinkedHashSet", instantiation.get("set"));
        assertEquals("HashMap", instantiation.get("map"));
    }

    @Test
    void theJacksonAnnotationsAreImportedFromTheirPackage() {
        assertEquals("com.fasterxml.jackson.annotation.JsonSubTypes",
                new BetterJavaCodegen().importMapping().get("JsonSubTypes"));
    }

    @Test
    void bodySourceIsAPrimitiveAndNeverAModel() {
        assertTrue(new BetterJavaCodegen().languageSpecificPrimitives().contains("BodySource"));
    }
}
