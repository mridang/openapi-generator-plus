package io.github.mridang.codegen.generators.files;

import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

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

  private DecidedClient(Map<String, Object> data) {
    this.data = data;
  }

  /**
   * The view of the data a template is rendered with.
   *
   * @param data the template data
   * @return the view
   */
  public static DecidedClient of(Map<String, Object> data) {
    return new DecidedClient(data);
  }

  private java.util.function.UnaryOperator<String> headerComment = java.util.function.UnaryOperator.identity();
  private java.util.function.UnaryOperator<String> moduleDoc = java.util.function.UnaryOperator.identity();
  private java.util.function.BinaryOperator<String> manifest = (description, fallback) -> description;

  /**
   * Gives the view the way the language writes the text of the document that describes the client.
   *
   * @param headerComment how text is written in the comment at the head of a file
   * @param moduleDoc how text is written in the documentation of the root module
   * @param manifest how the description (first argument, empty when the document has none) or the
   *     application name (second argument) becomes the description in the package manifest
   * @return this view
   */
  public DecidedClient withSpelling(java.util.function.UnaryOperator<String> headerComment,
      java.util.function.UnaryOperator<String> moduleDoc, java.util.function.BinaryOperator<String> manifest) {
    this.headerComment = headerComment;
    this.moduleDoc = moduleDoc;
    this.manifest = manifest;
    return this;
  }

  private String text(String key) {
    final Object value = data.get(key);
    return value == null ? "" : value.toString();
  }

  /** The name of the application as the comment at the head of a file prints it. */
  public String clientAppNameComment() {
    return headerComment.apply(text("appName"));
  }

  /** The description of the application as the comment at the head of a file prints it. */
  public String clientDescriptionComment() {
    return headerComment.apply(text("appDescriptionProse"));
  }

  /** The description of the application as the documentation of the root module prints it. */
  public String clientDescriptionModuleDoc() {
    return moduleDoc.apply(text("appDescriptionProse"));
  }

  /** The description of the application as the package manifest prints it. */
  public String clientManifestDescription() {
    return manifest.apply(text("appDescription"), text("appName"));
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

  /** The decided value of {@code licenseIsSpdx}. */
  @Nullable
  public Object clientLicenseIsSpdx() {
    return data.get("licenseIsSpdx");
  }

  /** The decided value of {@code hasAuthors}. */
  @Nullable
  public Object clientHasAuthors() {
    return data.get("hasAuthors");
  }

  /** The decided value of {@code authorList}. */
  @Nullable
  public Object clientAuthorList() {
    return data.get("authorList");
  }

  /** The decided value of {@code appSummary}. */
  @Nullable
  public Object clientAppSummary() {
    return data.get("appSummary");
  }

  /** The decided value of {@code appDescriptionProse}. */
  @Nullable
  public Object clientAppDescriptionProse() {
    return data.get("appDescriptionProse");
  }

  /** The decided value of {@code authorsList}. */
  @Nullable
  public Object clientAuthorsList() {
    return data.get("authorsList");
  }

  /** The decided value of {@code authors}. */
  @Nullable
  public Object clientAuthors() {
    return data.get("authors");
  }

  /** The decided value of {@code oauth2MetadataUrlSchemes}. */
  @Nullable
  public Object clientOauth2MetadataUrlSchemes() {
    return data.get("oauth2MetadataUrlSchemes");
  }

  /** The decided value of {@code hasEventStreamOperation}. */
  @Nullable
  public Object clientHasEventStreamOperation() {
    return data.get("hasEventStreamOperation");
  }

  /** The decided value of {@code hasBodySourceOperation}. */
  @Nullable
  public Object clientHasBodySourceOperation() {
    return data.get("hasBodySourceOperation");
  }

  /** The decided value of {@code perSchemeAuthModules}. */
  @Nullable
  public Object clientPerSchemeAuthModules() {
    return data.get("perSchemeAuthModules");
  }

  /** The decided value of {@code perSchemeOAuthModules}. */
  @Nullable
  public Object clientPerSchemeOAuthModules() {
    return data.get("perSchemeOAuthModules");
  }

  /** The decided value of {@code homepageUrlLiteral}. */
  @Nullable
  public Object clientHomepageUrlLiteral() {
    return data.get("homepageUrlLiteral");
  }

  /** The decided value of {@code repositoryUrlLiteral}. */
  @Nullable
  public Object clientRepositoryUrlLiteral() {
    return data.get("repositoryUrlLiteral");
  }

  /** The decided value of {@code hasPackageLinks}. */
  @Nullable
  public Object clientHasPackageLinks() {
    return data.get("hasPackageLinks");
  }

  /** The decided value of {@code hasSseTerminator}. */
  @Nullable
  public Object clientHasSseTerminator() {
    return data.get("hasSseTerminator");
  }

  /** The decided value of {@code petGroup}. */
  @Nullable
  public Object clientPetGroup() {
    return data.get("petGroup");
  }

  /** The decided value of {@code hasPagedOperation}. */
  @Nullable
  public Object clientHasPagedOperation() {
    return data.get("hasPagedOperation");
  }

  /** Whether any validated model checks a pattern. */
  public boolean clientChecksPattern() {
    return checksAny("pattern");
  }

  /** Whether any validated model checks {@code multipleOf}. */
  public boolean clientChecksMultipleOf() {
    return checksAny("multipleOf");
  }

  /** Whether any validated model checks a smallest length, item count or property count. */
  public boolean clientChecksMinSize() {
    return checksAny("minLength", "minItems", "minProperties");
  }

  /** Whether any validated model checks a largest length, item count or property count. */
  public boolean clientChecksMaxSize() {
    return checksAny("maxLength", "maxItems", "maxProperties");
  }

  private boolean checksAny(String... keywords) {
    final Object models = data.get("constraintModels");
    if (!(models instanceof List)) {
      return false;
    }
    final List<String> wanted = List.of(keywords);
    for (final Object model : (List<?>) models) {
      for (final Object property : listOf(((CodegenModel) model).vendorExtensions.get("constraintProps"))) {
        for (final Object check : listOf(((Map<?, ?>) property).get("checks"))) {
          if (wanted.contains(((Map<?, ?>) check).get("keyword"))) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private static List<?> listOf(@Nullable Object value) {
    return value instanceof List ? (List<?>) value : List.of();
  }
}
