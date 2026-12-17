package io.github.mridang.codegen.generators.files;

import java.util.Map;
import javax.annotation.Nullable;

/**
 * The decided view of the client as a whole, read by templates as {@code decided}: which credentials
 * it takes, which environment variables configure it and which operations its examples show. Every
 * member is prefixed with {@code client}.
 *
 * <p>The view reads the data of the template being rendered when the template asks, so what a
 * language adds or rewrites after the shared decisions were made is what the template sees.
 */
public final class DecidedClient {

  private final Map<String, Object> data;

  private final Map<String, Object> operations;

  private final Map<String, Object> group;

  private DecidedClient(
      Map<String, Object> data, Map<String, Object> operations, Map<String, Object> group) {
    this.group = group;
    this.data = data;
    this.operations = operations;
  }

  /**
   * The view of the data a template is rendered with.
   *
   * @param data the template data
   * @return the view
   */
  public static DecidedClient of(Map<String, Object> data) {
    return new DecidedClient(data, Map.of(), Map.of());
  }

  /**
   * The view of the data the templates of one API group are rendered with.
   *
   * @param data the template data of the client
   * @param operations the data of the group's operations
   * @param group the data of the group itself
   * @return the view
   */
  public static DecidedClient of(
      Map<String, Object> data, Map<String, Object> operations, Map<String, Object> group) {
    return new DecidedClient(data, operations, group);
  }

  @Nullable
  private Object value(String key) {
    if (operations.containsKey(key)) {
      return operations.get(key);
    }
    return group.containsKey(key) ? group.get(key) : data.get(key);
  }

  /** The server types of the group's operations that declare their own servers. */
  @Nullable
  public Object clientServerTypeDefs() {
    return value("serverTypeDefs");
  }

  /** Whether event streams end with a sentinel event. */
  @Nullable
  public Object clientHasSseTerminator() {
    return data.get("hasSseTerminator");
  }

  /** Whether any server of the document has a variable in its URL. */
  @Nullable
  public Object clientHasAnyServerVariables() {
    return data.get("hasAnyServerVariables");
  }

  /** The decided value of {@code clientSchemes}. */
  @Nullable
  public Object clientClientSchemes() {
    return data.get("clientSchemes");
  }

  /** The decided value of {@code hasClientSchemes}. */
  @Nullable
  public Object clientHasClientSchemes() {
    return data.get("hasClientSchemes");
  }

  /** The decided value of {@code hasDigestAuth}. */
  @Nullable
  public Object clientHasDigestAuth() {
    return data.get("hasDigestAuth");
  }

  /** The decided value of {@code hasApiKeyAuth}. */
  @Nullable
  public Object clientHasApiKeyAuth() {
    return data.get("hasApiKeyAuth");
  }

  /** The decided value of {@code hasBasicAuth}. */
  @Nullable
  public Object clientHasBasicAuth() {
    return data.get("hasBasicAuth");
  }

  /** The decided value of {@code apiKeyHeaderNames}. */
  @Nullable
  public Object clientApiKeyHeaderNames() {
    return data.get("apiKeyHeaderNames");
  }

  /** The decided value of {@code hasApiKeyHeaderNames}. */
  @Nullable
  public Object clientHasApiKeyHeaderNames() {
    return data.get("hasApiKeyHeaderNames");
  }

  /** The decided value of {@code hasOAuth2ClientCredentials}. */
  @Nullable
  public Object clientHasOAuth2ClientCredentials() {
    return data.get("hasOAuth2ClientCredentials");
  }

  /** The decided value of {@code hasOAuth2Password}. */
  @Nullable
  public Object clientHasOAuth2Password() {
    return data.get("hasOAuth2Password");
  }

  /** The decided value of {@code hasOAuth2AuthorizationCode}. */
  @Nullable
  public Object clientHasOAuth2AuthorizationCode() {
    return data.get("hasOAuth2AuthorizationCode");
  }

  /** The decided value of {@code hasOAuth2DeviceAuthorization}. */
  @Nullable
  public Object clientHasOAuth2DeviceAuthorization() {
    return data.get("hasOAuth2DeviceAuthorization");
  }

  /** The decided value of {@code securitySchemeDescriptions}. */
  @Nullable
  public Object clientSecuritySchemeDescriptions() {
    return data.get("securitySchemeDescriptions");
  }

  /** The decided value of {@code hasSecuritySchemeDescriptions}. */
  @Nullable
  public Object clientHasSecuritySchemeDescriptions() {
    return data.get("hasSecuritySchemeDescriptions");
  }

  /** The decided value of {@code securitySchemeEnvVars}. */
  @Nullable
  public Object clientSecuritySchemeEnvVars() {
    return data.get("securitySchemeEnvVars");
  }

  /** The decided value of {@code hasSecuritySchemeEnvVars}. */
  @Nullable
  public Object clientHasSecuritySchemeEnvVars() {
    return data.get("hasSecuritySchemeEnvVars");
  }

  /** The decided value of {@code serverConfigs}. */
  @Nullable
  public Object clientServerConfigs() {
    return data.get("serverConfigs");
  }

  /** The decided value of {@code hasExampleOperation}. */
  @Nullable
  public Object clientHasExampleOperation() {
    return data.get("hasExampleOperation");
  }

  /** The decided value of {@code exampleOperation}. */
  @Nullable
  public Object clientExampleOperation() {
    return data.get("exampleOperation");
  }

  /** The decided value of {@code exampleOperationGroup}. */
  @Nullable
  public Object clientExampleOperationGroup() {
    return data.get("exampleOperationGroup");
  }

  /** The decided value of {@code pagedOperation}. */
  @Nullable
  public Object clientPagedOperation() {
    return data.get("pagedOperation");
  }

  /** The decided value of {@code pagedGroup}. */
  @Nullable
  public Object clientPagedGroup() {
    return data.get("pagedGroup");
  }

  /** The decided value of {@code sseStreamOperation}. */
  @Nullable
  public Object clientSseStreamOperation() {
    return data.get("sseStreamOperation");
  }

  /** The decided value of {@code sseStreamGroup}. */
  @Nullable
  public Object clientSseStreamGroup() {
    return data.get("sseStreamGroup");
  }

  /** The decided value of {@code hasSseStreamOperation}. */
  @Nullable
  public Object clientHasSseStreamOperation() {
    return data.get("hasSseStreamOperation");
  }

  /** The decided value of {@code jsonLinesStreamOperation}. */
  @Nullable
  public Object clientJsonLinesStreamOperation() {
    return data.get("jsonLinesStreamOperation");
  }

  /** The decided value of {@code jsonLinesStreamGroup}. */
  @Nullable
  public Object clientJsonLinesStreamGroup() {
    return data.get("jsonLinesStreamGroup");
  }

  /** The decided value of {@code hasJsonLinesStreamOperation}. */
  @Nullable
  public Object clientHasJsonLinesStreamOperation() {
    return data.get("hasJsonLinesStreamOperation");
  }

  /** The decided value of {@code binaryStreamOperation}. */
  @Nullable
  public Object clientBinaryStreamOperation() {
    return data.get("binaryStreamOperation");
  }

  /** The decided value of {@code binaryStreamGroup}. */
  @Nullable
  public Object clientBinaryStreamGroup() {
    return data.get("binaryStreamGroup");
  }

  /** The decided value of {@code hasBinaryStreamOperation}. */
  @Nullable
  public Object clientHasBinaryStreamOperation() {
    return data.get("hasBinaryStreamOperation");
  }

  /** The decided value of {@code perSchemeAuthEntries}. */
  @Nullable
  public Object clientPerSchemeAuthEntries() {
    return data.get("perSchemeAuthEntries");
  }

  /** The decided value of {@code schemeAuthTests}. */
  @Nullable
  public Object clientSchemeAuthTests() {
    return data.get("schemeAuthTests");
  }

  /** The decided value of {@code hasOpenIdConnect}. */
  @Nullable
  public Object clientHasOpenIdConnect() {
    return data.get("hasOpenIdConnect");
  }

  /** The decided value of {@code hasOAuth2Implicit}. */
  @Nullable
  public Object clientHasOAuth2Implicit() {
    return data.get("hasOAuth2Implicit");
  }

  /** The decided value of {@code hasAnyOAuth2}. */
  @Nullable
  public Object clientHasAnyOAuth2() {
    return data.get("hasAnyOAuth2");
  }

  /** The decided value of {@code errorSchemas}. */
  @Nullable
  public Object clientErrorSchemas() {
    return data.get("errorSchemas");
  }

  /** The decided value of {@code hasErrorSchemas}. */
  @Nullable
  public Object clientHasErrorSchemas() {
    return data.get("hasErrorSchemas");
  }

  /** The decided value of {@code constraintModels}. */
  @Nullable
  public Object clientConstraintModels() {
    return data.get("constraintModels");
  }

  /** The decided value of {@code hasConstraintModels}. */
  @Nullable
  public Object clientHasConstraintModels() {
    return data.get("hasConstraintModels");
  }

  /** The decided value of {@code hasPagedOperation}. */
  @Nullable
  public Object clientHasPagedOperation() {
    return value("hasPagedOperation");
  }

  /** The decided value of {@code hasCredentialEnvVars}. */
  @Nullable
  public Object clientHasCredentialEnvVars() {
    return value("hasCredentialEnvVars");
  }

  /** The decided value of {@code licenseIsSpdx}. */
  @Nullable
  public Object clientLicenseIsSpdx() {
    return value("licenseIsSpdx");
  }

  /** The decided value of {@code appSummary}. */
  @Nullable
  public Object clientAppSummary() {
    return value("appSummary");
  }

  /** The decided value of {@code authors}. */
  @Nullable
  public Object clientAuthors() {
    return value("authors");
  }

  /** The decided value of {@code packageName}. */
  @Nullable
  public Object clientPackageName() {
    return value("packageName");
  }

  /** The decided value of {@code emitUnitTests}. */
  @Nullable
  public Object clientEmitUnitTests() {
    return value("emitUnitTests");
  }

  /** The decided value of {@code hasAnyOptionsClasses}. */
  @Nullable
  public Object clientHasAnyOptionsClasses() {
    return value("hasAnyOptionsClasses");
  }

  /** The decided value of {@code oauth2MetadataUrlSchemes}. */
  @Nullable
  public Object clientOauth2MetadataUrlSchemes() {
    return value("oauth2MetadataUrlSchemes");
  }

  /** The decided value of {@code deviceSchemes}. */
  @Nullable
  public Object clientDeviceSchemes() {
    return value("deviceSchemes");
  }

  /** The decided value of {@code deviceAuthorizationSchemes}. */
  @Nullable
  public Object clientDeviceAuthorizationSchemes() {
    return value("deviceAuthorizationSchemes");
  }

  /** The decided value of {@code credentialSchemes}. */
  @Nullable
  public Object clientCredentialSchemes() {
    return value("credentialSchemes");
  }

  /** The decided value of {@code hasSchemeCredentials}. */
  @Nullable
  public Object clientHasSchemeCredentials() {
    return value("hasSchemeCredentials");
  }

  /** The decided value of {@code schemeCredentials}. */
  @Nullable
  public Object clientSchemeCredentials() {
    return value("schemeCredentials");
  }

  /** The decided value of {@code credentialSchemeEnvVars}. */
  @Nullable
  public Object clientCredentialSchemeEnvVars() {
    return value("credentialSchemeEnvVars");
  }

  /** The decided value of {@code hasAnySecurityNoneOp}. */
  @Nullable
  public Object clientHasAnySecurityNoneOp() {
    return value("hasAnySecurityNoneOp");
  }

  /** The decided value of {@code hasBinaryStream}. */
  @Nullable
  public Object clientHasBinaryStream() {
    return value("hasBinaryStream");
  }

  /** The decided value of {@code hasSseStream}. */
  @Nullable
  public Object clientHasSseStream() {
    return value("hasSseStream");
  }

  /** The decided value of {@code hasStreamMethod}. */
  @Nullable
  public Object clientHasStreamMethod() {
    return value("hasStreamMethod");
  }

  /** The decided value of {@code hasBinaryUpload}. */
  @Nullable
  public Object clientHasBinaryUpload() {
    return value("hasBinaryUpload");
  }

  /** The decided value of {@code hasDeepInputBody}. */
  @Nullable
  public Object clientHasDeepInputBody() {
    return value("hasDeepInputBody");
  }

  /** The decided value of {@code hasJsonLinesStream}. */
  @Nullable
  public Object clientHasJsonLinesStream() {
    return value("hasJsonLinesStream");
  }

  /** The decided value of {@code hasStreamOptions}. */
  @Nullable
  public Object clientHasStreamOptions() {
    return value("hasStreamOptions");
  }

  /** The decided value of {@code hasEnums}. */
  @Nullable
  public Object clientHasEnums() {
    return value("hasEnums");
  }

  /** The decided value of {@code usesObjectSerializer}. */
  @Nullable
  public Object clientUsesObjectSerializer() {
    return value("usesObjectSerializer");
  }

  /** The decided value of {@code usesValueSerializer}. */
  @Nullable
  public Object clientUsesValueSerializer() {
    return value("usesValueSerializer");
  }

  /** The decided value of {@code hasBrandImports}. */
  @Nullable
  public Object clientHasBrandImports() {
    return value("hasBrandImports");
  }

  /** The decided value of {@code hasTemporalImport}. */
  @Nullable
  public Object clientHasTemporalImport() {
    return value("hasTemporalImport");
  }

  /** The decided value of {@code brandImports}. */
  @Nullable
  public Object clientBrandImports() {
    return value("brandImports");
  }

  /** The decided value of {@code errorImports}. */
  @Nullable
  public Object clientErrorImports() {
    return value("errorImports");
  }

  /** The decided value of {@code errorSchemaImports}. */
  @Nullable
  public Object clientErrorSchemaImports() {
    return value("errorSchemaImports");
  }

  /** The decided value of {@code optionsImports}. */
  @Nullable
  public Object clientOptionsImports() {
    return value("optionsImports");
  }

  /** The decided value of {@code enumParamImports}. */
  @Nullable
  public Object clientEnumParamImports() {
    return value("enumParamImports");
  }

  /** The decided value of {@code hasClientAuthMethod}. */
  @Nullable
  public Object clientHasClientAuthMethod() {
    return value("hasClientAuthMethod");
  }

  /** The decided value of {@code hasOAuth2TokenManager}. */
  @Nullable
  public Object clientHasOAuth2TokenManager() {
    return value("hasOAuth2TokenManager");
  }

  /** The decided value of {@code perSchemeAuthModules}. */
  @Nullable
  public Object clientPerSchemeAuthModules() {
    return value("perSchemeAuthModules");
  }

  /** The decided value of {@code perSchemeOAuthModules}. */
  @Nullable
  public Object clientPerSchemeOAuthModules() {
    return value("perSchemeOAuthModules");
  }

  /** The decided value of {@code perSchemeAuthExports}. */
  @Nullable
  public Object clientPerSchemeAuthExports() {
    return value("perSchemeAuthExports");
  }

  /** The decided value of {@code perSchemeAuthImports}. */
  @Nullable
  public Object clientPerSchemeAuthImports() {
    return value("perSchemeAuthImports");
  }

  /** The decided value of {@code hasAuthSchemeTest}. */
  @Nullable
  public Object clientHasAuthSchemeTest() {
    return value("hasAuthSchemeTest");
  }

  /** The decided value of {@code metadataUrlSchemes}. */
  @Nullable
  public Object clientMetadataUrlSchemes() {
    return value("metadataUrlSchemes");
  }

  /** The decided value of {@code bearerScheme}. */
  @Nullable
  public Object clientBearerScheme() {
    return value("bearerScheme");
  }

  /** The decided value of {@code apiKeyScheme}. */
  @Nullable
  public Object clientApiKeyScheme() {
    return value("apiKeyScheme");
  }

  /** The decided value of {@code basicScheme}. */
  @Nullable
  public Object clientBasicScheme() {
    return value("basicScheme");
  }

  /** The decided value of {@code oauthAuthCodeScheme}. */
  @Nullable
  public Object clientOauthAuthCodeScheme() {
    return value("oauthAuthCodeScheme");
  }

  /** The decided value of {@code oauthClientCredentialsScheme}. */
  @Nullable
  public Object clientOauthClientCredentialsScheme() {
    return value("oauthClientCredentialsScheme");
  }

  /** The decided value of {@code oauthPasswordScheme}. */
  @Nullable
  public Object clientOauthPasswordScheme() {
    return value("oauthPasswordScheme");
  }

  /** The decided value of {@code oauthDeviceAuthorizationScheme}. */
  @Nullable
  public Object clientOauthDeviceAuthorizationScheme() {
    return value("oauthDeviceAuthorizationScheme");
  }

  /** The decided value of {@code oauthImplicitScheme}. */
  @Nullable
  public Object clientOauthImplicitScheme() {
    return value("oauthImplicitScheme");
  }

  /** The decided value of {@code hasBearerAuth}. */
  @Nullable
  public Object clientHasBearerAuth() {
    return value("hasBearerAuth");
  }

  /** The decided value of {@code authorsJson}. */
  @Nullable
  public Object clientAuthorsJson() {
    return value("authorsJson");
  }

  /** The decided value of {@code homepageUrlJson}. */
  @Nullable
  public Object clientHomepageUrlJson() {
    return value("homepageUrlJson");
  }

  /** The decided value of {@code issueTrackerUrlJson}. */
  @Nullable
  public Object clientIssueTrackerUrlJson() {
    return value("issueTrackerUrlJson");
  }

  /** The decided value of {@code repositoryUrlJson}. */
  @Nullable
  public Object clientRepositoryUrlJson() {
    return value("repositoryUrlJson");
  }

  /** The decided value of {@code authorsText}. */
  @Nullable
  public Object clientAuthorsText() {
    return value("authorsText");
  }

  /** The decided value of {@code authorList}. */
  @Nullable
  public Object clientAuthorList() {
    return value("authorList");
  }

  /** The decided value of {@code hasAuthorList}. */
  @Nullable
  public Object clientHasAuthorList() {
    return value("hasAuthorList");
  }

  /** The decided value of {@code hasByteExample}. */
  @Nullable
  public Object clientHasByteExample() {
    return value("hasByteExample");
  }

  /** The decided value of {@code optionsRequires}. */
  @Nullable
  public Object clientOptionsRequires() {
    return value("optionsRequires");
  }

  /** The decided value of {@code brandedErrorRoot}. */
  @Nullable
  public Object clientBrandedErrorRoot() {
    return value("brandedErrorRoot");
  }

  /** The decided value of {@code tagDescription}. */
  @Nullable
  public Object clientTagDescription() {
    return value("tagDescription");
  }

  /** The decided value of {@code tagExternalDocs}. */
  @Nullable
  public Object clientTagExternalDocs() {
    return value("tagExternalDocs");
  }

  /** The decided value of {@code tagParent}. */
  @Nullable
  public Object clientTagParent() {
    return value("tagParent");
  }

  /** The decided value of {@code tagSummary}. */
  @Nullable
  public Object clientTagSummary() {
    return value("tagSummary");
  }

  /** The decided value of {@code dartConstraintHasDecimal}. */
  @Nullable
  public Object clientDartConstraintHasDecimal() {
    return value("dartConstraintHasDecimal");
  }

  /** The decided value of {@code dartConstraintHasMaxSize}. */
  @Nullable
  public Object clientDartConstraintHasMaxSize() {
    return value("dartConstraintHasMaxSize");
  }

  /** The decided value of {@code dartConstraintHasMinSize}. */
  @Nullable
  public Object clientDartConstraintHasMinSize() {
    return value("dartConstraintHasMinSize");
  }

  /** The decided value of {@code dartConstraintHasMultipleOf}. */
  @Nullable
  public Object clientDartConstraintHasMultipleOf() {
    return value("dartConstraintHasMultipleOf");
  }

  /** The decided value of {@code dartConstraintHasPattern}. */
  @Nullable
  public Object clientDartConstraintHasPattern() {
    return value("dartConstraintHasPattern");
  }

  /** The decided value of {@code constraintModelsBySubtype}. */
  @Nullable
  public Object clientConstraintModelsBySubtype() {
    return value("constraintModelsBySubtype");
  }

  /** The decided value of {@code deviceTest}. */
  @Nullable
  public Object clientDeviceTest() {
    return value("deviceTest");
  }

  /** The decided value of {@code metadataUrlTest}. */
  @Nullable
  public Object clientMetadataUrlTest() {
    return value("metadataUrlTest");
  }

  /** The decided value of {@code hasOAuth2MetadataUrl}. */
  @Nullable
  public Object clientHasOAuth2MetadataUrl() {
    return value("hasOAuth2MetadataUrl");
  }

  /** The decided value of {@code schemeDeprecated}. */
  @Nullable
  public Object clientSchemeDeprecated() {
    return value("schemeDeprecated");
  }

  /** The decided value of {@code superArgs}. */
  @Nullable
  public Object clientSuperArgs() {
    return value("superArgs");
  }

  /** The decided value of {@code isOAuth}. */
  @Nullable
  public Object clientIsOAuth() {
    return value("isOAuth");
  }

  /** The decided value of {@code hasCustomConstructor}. */
  @Nullable
  public Object clientHasCustomConstructor() {
    return value("hasCustomConstructor");
  }

  /** The decided value of {@code credentialEnvVars}. */
  @Nullable
  public Object clientCredentialEnvVars() {
    return value("credentialEnvVars");
  }

  /** The decided value of {@code envVars}. */
  @Nullable
  public Object clientEnvVars() {
    return value("envVars");
  }

  /** The decided value of {@code constructorParams}. */
  @Nullable
  public Object clientConstructorParams() {
    return value("constructorParams");
  }

  /** The decided value of {@code typeImports}. */
  @Nullable
  public Object clientTypeImports() {
    return value("typeImports");
  }

  /** The decided value of {@code hasResolutions}. */
  @Nullable
  public Object clientHasResolutions() {
    return value("hasResolutions");
  }

  /** The decided value of {@code resolutions}. */
  @Nullable
  public Object clientResolutions() {
    return value("resolutions");
  }

  /** The decided value of {@code parentIsFamily}. */
  @Nullable
  public Object clientParentIsFamily() {
    return value("parentIsFamily");
  }

  /** The decided value of {@code parentIsApi}. */
  @Nullable
  public Object clientParentIsApi() {
    return value("parentIsApi");
  }

  /** The decided value of {@code statuses}. */
  @Nullable
  public Object clientStatuses() {
    return value("statuses");
  }

  /** The decided value of {@code hasAuthField}. */
  @Nullable
  public Object clientHasAuthField() {
    return value("hasAuthField");
  }

  /** The decided value of {@code hasBodySourceImport}. */
  @Nullable
  public Object clientHasBodySourceImport() {
    return value("hasBodySourceImport");
  }

  /** The decided value of {@code exports}. */
  @Nullable
  public Object clientExports() {
    return value("exports");
  }

  /** The decided value of {@code hasModelImports}. */
  @Nullable
  public Object clientHasModelImports() {
    return value("hasModelImports");
  }

  /** The decided value of {@code modelImports}. */
  @Nullable
  public Object clientModelImports() {
    return value("modelImports");
  }

  /** The decided value of {@code dartImports}. */
  @Nullable
  public Object clientDartImports() {
    return value("dartImports");
  }

  /** The decided value of {@code hasDartImports}. */
  @Nullable
  public Object clientHasDartImports() {
    return value("hasDartImports");
  }

  /** The decided value of {@code hasCursorCopy}. */
  @Nullable
  public Object clientHasCursorCopy() {
    return value("hasCursorCopy");
  }

  /** The decided value of {@code hasPageCursor}. */
  @Nullable
  public Object clientHasPageCursor() {
    return value("hasPageCursor");
  }

  /** The decided value of {@code optionalParams}. */
  @Nullable
  public Object clientOptionalParams() {
    return value("optionalParams");
  }

  /** The decided value of {@code requiredParams}. */
  @Nullable
  public Object clientRequiredParams() {
    return value("requiredParams");
  }

  /** The decided value of {@code hasModelRequires}. */
  @Nullable
  public Object clientHasModelRequires() {
    return value("hasModelRequires");
  }

  /** The decided value of {@code modelRequires}. */
  @Nullable
  public Object clientModelRequires() {
    return value("modelRequires");
  }

  /** The decided value of {@code hasCopy}. */
  @Nullable
  public Object clientHasCopy() {
    return value("hasCopy");
  }

  /** The decided value of {@code hasServers}. */
  @Nullable
  public Object clientHasServers() {
    return data.get("hasServers");
  }

  /** The decided value of {@code roundTripModels}. */
  @Nullable
  public Object clientRoundTripModels() {
    return data.get("roundTripModels");
  }

  /** The decided value of {@code roundTripSchemaChunks}. */
  @Nullable
  public Object clientRoundTripSchemaChunks() {
    return data.get("roundTripSchemaChunks");
  }

  /** The decided value of {@code hasInfoBlock}. */
  @Nullable
  public Object clientHasInfoBlock() {
    return data.get("hasInfoBlock");
  }
}
