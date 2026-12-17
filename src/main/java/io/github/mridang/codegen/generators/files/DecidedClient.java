package io.github.mridang.codegen.generators.files;

import java.util.Locale;
import java.util.function.UnaryOperator;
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

  private UnaryOperator<String> comment = UnaryOperator.identity();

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

  /** The same view, which writes line comments with the given function. */
  public DecidedClient commenting(UnaryOperator<String> lineComment) {
    this.comment = lineComment;
    return this;
  }

  /** The name of the API as the body of a line comment. */
  public String appNameAsLineComment() {
    return comment.apply(String.valueOf(data.get("appName")));
  }

  /** The description of the API as the body of a line comment. */
  public String descriptionAsLineComment() {
    return comment.apply(String.valueOf(data.get("appDescriptionProse")));
  }

  /** The invoker package in lower case. */
  public String invokerPackageLowerCased() {
    return String.valueOf(data.get("invokerPackage")).toLowerCase(Locale.ROOT);
  }

  /** The package name in upper case. */
  public String packageNameUpperCased() {
    return String.valueOf(data.get("packageName")).toUpperCase(Locale.ROOT);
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
