package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.model.EnumValueKind;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.ProbeGenerator;
import io.swagger.v3.oas.models.OpenAPI;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.stream.Stream;
import io.github.mridang.codegen.generators.operation.ServerPlacement;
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

    @Test
    @DisplayName("the formatter downloads google-java-format to a unique name and renames it into place")
    void theFormatterDownloadsTheJarToAUniqueNameBeforeRenaming() {
        final String commands = String.join("\n", new BetterJavaCodegen().getFormatterCommands());

        assertTrue(commands.contains("mktemp /cache/gjf-1.28.0.jar.XXXXXX"));
        assertTrue(commands.contains("mv \"$t\" /cache/gjf-1.28.0.jar"));
        assertFalse(commands.contains("gjf-1.28.0.jar.part"));
    }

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
        assertEquals("X-Api\\\"Key\\\\", JavaModelDescriptor.DESCRIPTOR.stringBody("X-Api\"Key\\"));
        assertEquals("X-Api'Key$", JavaModelDescriptor.DESCRIPTOR.stringBody("X-Api'Key$"));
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
        assertEquals("x-api-key", harvested.get(0).get("nameLowerLiteral"),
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
        assertEquals("X-Api\\\"Key\\\\", JavaModelDescriptor.DESCRIPTOR.stringBody("X-Api\"Key\\"));
        assertEquals("X-Api'Key$", JavaModelDescriptor.DESCRIPTOR.stringBody("X-Api'Key$"));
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
                codegen.modelDescriptor().operationCasing());
        assertEquals(io.github.mridang.codegen.generators.NamingConvention.UPPER_SNAKE_CASE,
                codegen.modelDescriptor().casing(
                        io.github.mridang.codegen.generators.model.ModelDescriptor.CasingKind.ENUM_MEMBER));
    }

    @Test
    void collectionTypeTemplatesProduceGenericJavaTypes() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("List<String>", String.format(codegen.modelDescriptor().arrayTemplate(), "List", "String"));
        assertEquals("Map<String, Integer>",
                String.format(codegen.modelDescriptor().mapTemplate(), "Map", "String", "Integer"));
        assertEquals("Set<{0}>", codegen.modelDescriptor().setPattern());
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
        assertEquals("pathParam", codegen.toParamName("path"));
        assertEquals("queryParamsParam", codegen.toParamName("queryParams"));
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

    /** Runs the shared pass that names and marks the variants (#299). */
    private static void nameUnionVariants(final CodegenModel model) {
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
        final String spec =
                """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          securitySchemes:
                            HTTPBearer:
                              type: http
                              scheme: bearer
                        """;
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

  /** A property with a blank description has no description: no empty Javadoc block is written. */
  @Test
  void aBlankPropertyDescriptionIsNoDescriptionInJava() throws IOException {
        final String spec =
                """
                        openapi: 3.1.0
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Sink:
                              type: object
                              properties:
                                friendlyName:
                                  type: string
                                  description: ''
                        """;
    final Path out = Files.createTempDirectory("java-blank-description").toAbsolutePath();
    final Path file = Files.createTempFile("java-blank-description", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String model;
    try (Stream<Path> files = Files.walk(out)) {
      model = Files.readString(
          files.filter(p -> p.getFileName().toString().equals("Sink.java")).findFirst().orElseThrow(),
          StandardCharsets.UTF_8);
    }
    assertFalse(model.contains("/** */"));
    assertTrue(model.contains("The {@code friendlyName} property."));
  }

  /** A null default on a nullable uri property is the null literal, not the string "null". */
  @Test
  void aNullDefaultOnANullableUriIsTheNullLiteralInJava() throws IOException {
        final String spec =
                """
                        openapi: 3.1.0
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Settings:
                              type: object
                              properties:
                                logo:
                                  type: [string, "null"]
                                  format: uri
                                  default: null
                        """;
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

    @Test
    void theDeserializerOfAModelRepeatsItsName() {
        assertEquals("WidgetDeserializer", BetterJavaCodegen.nestedName("Widget", "Deserializer", Set.of()));
    }

    @Test
    void theDeserializerOfALongModelNameFitsInAFileName() {
        final String name = "LongSegment".repeat(20);
        assertEquals("Deserializer", BetterJavaCodegen.nestedName(name, "Deserializer", Set.of(name)));
    }

    @Test
    void theShortDeserializerNameShadowsNoModel() {
        final String name = "LongSegment".repeat(20);
        assertEquals("Deserializer3",
                BetterJavaCodegen.nestedName(name, "Deserializer", Set.of("Deserializer", "Deserializer2")));
    }

  @Test
  void aPropertyNamedObjectOfAnAllOfModelIsNotNumbered(@TempDir final Path dir) throws IOException {
    final Path file = dir.resolve("openapi.yaml");
        Files.writeString(
                file,
                """
                            openapi: 3.1.0
                            info:
                              title: Probe
                              version: '1'
                            paths: {}
                            components:
                              schemas:
                                Base:
                                  type: object
                                  properties:
                                    id:
                                      type: string
                                Stamped:
                                  allOf:
                                    - $ref: '#/components/schemas/Base'
                                    - type: object
                                      properties:
                                        object:
                                          type: string
                            """,
                StandardCharsets.UTF_8);
    final Path out = dir.resolve("out");
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());

    try (java.util.stream.Stream<Path> files = Files.walk(out)) {
      final String model = Files.readString(
          files.filter(f -> f.endsWith("Stamped.java")).findFirst().orElseThrow());
      assertFalse(model.contains("object2"), model);
    }
  }

  /** A numbered operation name such as submitTicket_0 is public API, so Checkstyle must not reject it. */
  @Test
  void theCheckstyleSuppressionsAllowANumberedOperationName() throws IOException {
        final String spec =
                """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        """;
    final Path out = Files.createTempDirectory("java-suppressions").toAbsolutePath();
    final Path file = Files.createTempFile("java-suppressions", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String suppressions = Files.readString(out.resolve("checkstyle-suppressions.xml"), StandardCharsets.UTF_8);
    final java.util.regex.Matcher rule = Pattern
        .compile("<suppress checks=\"MethodName\" files=\"([^\"]*)\"/>")
        .matcher(suppressions);
    assertTrue(rule.find(), suppressions);
    assertTrue(Pattern.compile(rule.group(1)).matcher("src/main/java/x/api/StoreApiInterface.java").find());
    assertTrue(Pattern.compile(rule.group(1)).matcher("src/main/java/x/api/StoreApi.java").find());
    final java.util.regex.Matcher models = Pattern
        .compile("<suppress checks=\"MethodName\\|ParameterName\" files=\"([^\"]*models[^\"]*)\"/>")
        .matcher(suppressions);
    assertTrue(models.find(), suppressions);
    assertTrue(Pattern.compile(models.group(1)).matcher("src/main/java/x/models/Workspace.java").find());
  }

  /** The SKILLS.md model example names a type from the models package, so it must import that package. */
  @Test
  void theSkillsModelExampleImportsEveryModel() throws IOException {
        final String spec =
                """
                        openapi: 3.0.3
                        info: {title: t, version: '1'}
                        paths: {}
                        components:
                          schemas:
                            Refusal:
                              type: object
                              properties:
                                error:
                                  type: object
                                  properties:
                                    code: {type: string}
                        """;
    final Path out = Files.createTempDirectory("java-skills-import").toAbsolutePath();
    final Path file = Files.createTempFile("java-skills-import", ".yaml");
    Files.writeString(file, spec, StandardCharsets.UTF_8);
    ProbeGenerator.generate("java-plus", Map.of("skipFormatter", "true"), out, file.toString());
    final String skills = Files.readString(out.resolve("SKILLS.md"), StandardCharsets.UTF_8);
    assertTrue(skills.contains("changed(Refusal model, RefusalError value)"), skills);
    assertTrue(Pattern.compile("import [\\w.]+\\.\\*;\\n\\nclass Models").matcher(skills).find(), skills);
  }

    @Test
    void theServerSelectorIsMovedBeforeTheOptions() {
      org.junit.jupiter.api.Assertions.assertEquals(ServerPlacement.MOVED_BEFORE_OPTIONS, new BetterJavaCodegen().serverPlacement());
    }

    @org.junit.jupiter.api.Test
    void anExampleThatEndsACommentIsEscapedInTheJavadoc() {
        io.github.mridang.codegen.generators.model.DocText docText =
                new io.github.mridang.codegen.generators.model.DocText(JavaModelDescriptor.DESCRIPTOR);
        org.junit.jupiter.api.Assertions.assertAll(
                () -> org.junit.jupiter.api.Assertions.assertEquals(
                        "{\"accept\":\"*{@literal /}*\"}",
                        BetterJavaCodegen.javadocCode("{\"accept\":\"*/*\"}", docText)),
                () -> org.junit.jupiter.api.Assertions.assertEquals(
                        "C:\\{@literal u}sers", BetterJavaCodegen.javadocCode("C:\\users", docText)),
                () -> org.junit.jupiter.api.Assertions.assertEquals(
                        "{@code {\"accept\":\"text\"}}",
                        BetterJavaCodegen.javadocCode("{\"accept\":\"text\"}", docText)));
    }

    @org.junit.jupiter.api.Test
    void signatureArgumentsAreWrittenPerSlot() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        codegen.setApiPackage("com.acme.api");
        java.util.function.BiFunction<String, Boolean, Map<String, String>> write = (kind, optional) ->
                new io.github.mridang.codegen.generators.operation.DecidedArgumentSlot(kind)
                        .withSyntax(codegen.argumentSyntax())
                        .withSignatureType(Map.of("paramName", "arg", "dataType", "T", "nullable", optional),
                                java.util.function.UnaryOperator.identity())
                        .slotText();
        String importLine = "import com.acme.api.options.T;";
        assertEquals(
                Map.of("nullableMark", "", "nullOptions", "arg", "pageOptions", "arg", "unlessOptions", "arg",
                        "pageOptionsDeclaration", "", "optionsImport", ""),
                write.apply("path", false));
        assertEquals(
                Map.of("nullableMark", "@Nullable ", "nullOptions", "arg", "pageOptions", "arg",
                        "unlessOptions", "arg", "pageOptionsDeclaration", "", "optionsImport", ""),
                write.apply("body", true));
        assertEquals(
                Map.of("nullableMark", "", "nullOptions", "null", "pageOptions", "pageOptions", "unlessOptions", "",
                        "pageOptionsDeclaration", "final T pageOptions = options.copy();",
                        "optionsImport", importLine),
                write.apply("options", false));
        assertEquals(
                Map.of("nullableMark", "@Nullable ", "nullOptions", "null", "pageOptions", "pageOptions",
                        "unlessOptions", "",
                        "pageOptionsDeclaration",
                        "final T pageOptions = options == null ? new T() : options.copy();",
                        "optionsImport", importLine),
                write.apply("options", true));
    }

    @org.junit.jupiter.api.Test
    void proseOfTheDocumentIsUnescapedAndThenEscapedForJavadoc() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("a \"b\" {@literal <}c{@literal >}", codegen.docProseText("a \\\"b\\\" <c>"));
        assertEquals("a \"b\" {@literal <}c{@literal >}", codegen.docLineText("a \\\"b\\\" <c>"));
    }

    @org.junit.jupiter.api.Test
    void aValueOfTheDocumentIsInlineCodeUnlessItEndsTheComment() {
        BetterJavaCodegen codegen = new BetterJavaCodegen();
        assertEquals("{@code text}", codegen.docBlockText("text"));
        assertEquals("*{@literal /}*", codegen.docBlockText("*/*"));
    }

    @org.junit.jupiter.api.Test
    void theViewOfAnOperationIsReachableFromItsServers() {
        CodegenOperation op = new CodegenOperation();
        op.servers = List.of(new org.openapitools.codegen.CodegenServer());
        Object view = new Object();
        op.vendorExtensions.put("decided", view);
        BetterJavaCodegen.mirrorOperationView(op);
        assertTrue(op.servers.get(0).vendorExtensions.get("decided") == view);
    }

    @org.junit.jupiter.api.Test
    void propertiesAreWrittenPerPresence() {
        io.github.mridang.codegen.generators.PresenceSyntax syntax = new BetterJavaCodegen().fieldSyntax();
        java.util.function.BiFunction<Boolean, Boolean, Map<String, String>> write = (required, nullable) ->
                syntax.write(required, nullable, false, key -> "name".equals(key) ? "tag" : null);
        Map<String, String> optional = Map.of("markSetOnCopy", "", "markSetOnSet", "", "setFlag", "",
                "requireSet", "", "superArgument", "builder.tag");
        assertEquals(optional, write.apply(false, false));
        assertEquals(optional, write.apply(false, true));
        assertEquals(
                Map.of("markSetOnCopy", "", "markSetOnSet", "", "setFlag", "", "requireSet", "",
                        "superArgument", "java.util.Objects.requireNonNull(builder.tag, \"tag is required\")"),
                write.apply(true, false));
        assertEquals(
                Map.of(
                        "markSetOnCopy",
                        "builder.tagIsSet = true;",
                        "markSetOnSet",
                        "this.tagIsSet = true;",
                        "setFlag",
                        "private boolean tagIsSet;",
                        "requireSet",
                        "tag",
                        "superArgument",
                        "builder.tag"),
                write.apply(true, true));
    }

    @org.junit.jupiter.api.Test
    void theOptionsObjectIsGuardedWhenItMayBeLeftOut() {
        io.github.mridang.codegen.generators.PresenceSyntax syntax = new BetterJavaCodegen().parameterSyntax();
        assertEquals(
                Map.of("optionsGuard", "options != null && ", "optionsNullCheck", ""),
                syntax.write(false, false, true, key -> null));
        assertEquals(
                Map.of("optionsGuard", "", "optionsNullCheck", "java.util.Objects.isNull(options) || "),
                syntax.write(false, false, false, key -> null));
    }

  @Test
  void theManifestDescriptionIsEscapedOnceForItsFormat() {
    assertEquals(
        "<![CDATA[a \"b\" c's */ d ]]]]><![CDATA[> $e #{f} \\g]]>",
        new BetterJavaCodegen().manifestDescriptionText("a \"b\" c's */ d ]]> $e #{f} \\g"));
  }

    /** The files of the API package sit where {@code apiPackage} says, beside the classes they share it with (#533). */
    @Test
    void everyFileSitsInTheFolderOfItsPackage(@TempDir final Path out) throws IOException {
        ProbeGenerator.generate(
                "java-plus",
                Map.of(
                        "skipFormatter", "true",
                        "invokerPackage", "com.acme.sdk",
                        "apiPackage", "com.acme.calls",
                        "modelPackage", "com.acme.shapes",
                        "generateUnitTests", "true"),
                out);
        final Pattern declared = Pattern.compile("(?m)^package ([\\w.]+)");
        final List<String> misplaced = new java.util.ArrayList<>();
        final Set<String> packages = new java.util.TreeSet<>();
        try (Stream<Path> files = Files.walk(out)) {
            for (final Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                final java.util.regex.Matcher line = declared.matcher(Files.readString(file, java.nio.charset.StandardCharsets.UTF_8));
                if (line.find()) {
                    packages.add(line.group(1));
                    if (!Objects.requireNonNull(file.getParent()).endsWith(line.group(1).replace('.', '/'))) {
                        misplaced.add(out.relativize(file) + ": " + line.group(1));
                    }
                }
            }
        }
        assertEquals(List.of(), misplaced);
        assertTrue(packages.contains("com.acme.calls"), packages.toString());
        assertFalse(packages.contains("com.acme.sdk.api"), packages.toString());
    }

    @Test
    void aUnionWhoseVariantsBelongToAnotherUnionReadsItsDiscriminator(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws java.io.IOException {
        final String text = io.github.mridang.codegen.generators.ProbeGenerator.generateText("java-plus",
                io.github.mridang.codegen.generators.ProbeGenerator.SHARED_VARIANTS_SPEC, directory);
        final String type = "com.fasterxml.jackson.core.type.TypeReference<";
        assertTrue(text.contains("java.util.Map.entry(\"kitty\", new " + type + "Cat>() {})"));
        assertTrue(text.contains("java.util.Map.entry(\"puppy\", new " + type + "Dog>() {})"));
        assertTrue(text.contains("ONE_OF_DEFAULT = new " + type + "Other>() {}"));
        assertTrue(text.contains("ONE_OF_DEFAULT = null"));
        assertTrue(text.contains("java.util.Map.entry(\"bare\", new " + type + "Map<String, Object>>() {})"));
        assertTrue(text.contains("ONE_OF_DEFAULT = new " + type + "Map<String, Object>>() {}"));
        assertTrue(text.contains("@javax.annotation.Nullable\n  private static final " + type + "?> ONE_OF_DEFAULT"));
        assertFalse(text.contains("ONE_OF_SCHEMAS"), "a union read by its discriminator has no variants to try");
    }

    @Test
    void anOrderedMultipartBodyNamesItsTypeWithThePackageSinceTheApiClassImportsNone(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws java.io.IOException {
        final String text = io.github.mridang.codegen.generators.ProbeGenerator.generateText("java-plus", """
                openapi: 3.2.0
                info: {title: Probe, version: 1.0.0}
                paths:
                  /parts:
                    post:
                      operationId: sendParts
                      requestBody:
                        required: true
                        content: {multipart/mixed: {schema: {type: array, items: {type: string}}}}
                      responses: {'204': {description: ok}}
                """, directory);
        assertTrue(java.util.regex.Pattern.compile("[a-z]\\.ObjectSerializer\\.OrderedParts requestBodyOrdered =")
                .matcher(text).find());
    }
}
