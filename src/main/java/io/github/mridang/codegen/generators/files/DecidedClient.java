package io.github.mridang.codegen.generators.files;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.ExternalDocumentation;
import org.openapitools.codegen.CodegenModel;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The decided view of the client as a whole, read by templates as {@code decided}: which credentials
 * it takes, which environment variables configure it and which operations its examples show. Every
 * member is prefixed with {@code client}.
 *
 * <p>The view reads the data of the template being rendered when the template asks, so what a
 * language adds or rewrites after the shared decisions were made is what the template sees.
 */
public class DecidedClient {

  private final Map<String, Object> data;

  /**
   * A view over the data of the client, for a view of one thing that templates read as
   * {@code decided} as well.
   *
   * @param data the template data of the client
   */
  protected DecidedClient(Map<String, Object> data) {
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

  /**
   * The view of one generated file of several: what the file's own data decides first, and the data
   * of the client for everything else.
   *
   * @param file the data of the file
   * @param root the data of the client
   * @return the view
   */
  public static DecidedClient of(Map<String, Object> file, Map<String, Object> root) {
    return new DecidedClient(
        new AbstractMap<String, Object>() {
          @Override
          @Nullable
          public Object get(Object key) {
            return file.containsKey(key) ? file.get(key) : root.get(key);
          }

          @Override
          public Set<Map.Entry<String, Object>> entrySet() {
            final Map<String, Object> merged = new HashMap<>(root);
            merged.putAll(file);
            return merged.entrySet();
          }
        });
  }

  /**
   * The view of the operations of one generated file: what the operations decide first, then the
   * file, then the client.
   *
   * @param operations the data of the operations
   * @param file the data of the file
   * @param root the data of the client
   * @return the view
   */
  public static DecidedClient of(
      Map<String, Object> operations, Map<String, Object> file, Map<String, Object> root) {
    return of(operations, of(file, root).data());
  }

  /** How the language writes the text of the document that describes the client. */
  public static final class Spelling {
    /** The key the spelling is kept under in the data of the client. */
    public static final String KEY = "clientSpelling";

    private final UnaryOperator<String> headerComment;
    private final UnaryOperator<String> moduleDoc;
    private final BinaryOperator<String> manifest;
    private final UnaryOperator<String> tagLine;

    /**
     * @param headerComment how text is written in the comment at the head of a file
     * @param moduleDoc how text is written in the documentation of the root module
     * @param manifest how the description (first argument, empty when the document has none) or the
     *     application name (second argument) becomes the description in the package manifest
     * @param tagLine how text of a tag is written as one line of the documentation of its API class
     */
    public Spelling(UnaryOperator<String> headerComment, UnaryOperator<String> moduleDoc,
        BinaryOperator<String> manifest, UnaryOperator<String> tagLine) {
      this.tagLine = tagLine;
      this.headerComment = headerComment;
      this.moduleDoc = moduleDoc;
      this.manifest = manifest;
    }
  }

  private Spelling spelling() {
    return (Spelling) Objects.requireNonNull(data.get(Spelling.KEY), "no client spelling");
  }

  /** The name of the application as the comment at the head of a file prints it. */
  public String clientAppNameComment() {
    return spelling().headerComment.apply(text("appName"));
  }

  /** The description of the application as the comment at the head of a file prints it. */
  public String clientDescriptionComment() {
    return spelling().headerComment.apply(text("appDescriptionProse"));
  }

  /** The name line of the comment at the head of a file, when the application has a name. */
  public List<String> clientAppNameComments() {
    return OptionalBlock.of(text("appName").isEmpty() ? null : clientAppNameComment());
  }

  /** The description line of the comment at the head of a file, when the application has one. */
  public List<String> clientDescriptionComments() {
    return OptionalBlock.of(text("appDescriptionProse").isEmpty() ? null : clientDescriptionComment());
  }

  /** The version of the document as a comment prints it, when the document has one. */
  public List<String> clientVersionComments() {
    final String version = text("version");
    return OptionalBlock.of(version.isEmpty() ? null : ((DocText) Objects.requireNonNull(data.get("docText"), "no doc text")).comment(version));
  }

  /** The description of the application as the documentation of the root module prints it. */
  public String clientDescriptionModuleDoc() {
    return spelling().moduleDoc.apply(text("appDescriptionProse"));
  }

  /** The description of the application as the package manifest prints it. */
  public String clientManifestDescription() {
    return spelling().manifest.apply(text("appDescription"), text("appName"));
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

  /** The text that is printed only for a client with HTTP Digest authentication. */
  public List<Boolean> clientDigestAuthBlocks() {
    final Object has = clientHasDigestAuth();
    return OptionalBlock.when(has != null && !Boolean.FALSE.equals(has));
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

  private String text(String key) {
    return Objects.toString(data.get(key), "");
  }

  private static String xml(String value) {
    return DocText.Escape.XML.apply(value);
  }

  /** The description of the package as XML text. */
  public String clientDescriptionXml() {
    return xml(DocText.Unescape.DOUBLE_QUOTED.apply(text("appDescription")));
  }

  /** The authors of the package as XML text. */
  public String clientAuthorsXml() {
    return xml(text("authors"));
  }

  /** The homepage of the package as XML text. */
  public String clientHomepageXml() {
    return xml(text("homepageUrl"));
  }

  /** The repository of the package as XML text. */
  public String clientRepositoryXml() {
    return xml(text("repositoryUrl"));
  }

  private String tagLine(String value) {
    return spelling().tagLine.apply(value);
  }

  /** The summary of the tag of the file being rendered, as one line of documentation. */
  public String clientTagSummaryLine() {
    return tagLine(text("tagSummary"));
  }

  /** The description of the tag of the file being rendered, as one line of documentation. */
  public String clientTagDescriptionLine() {
    return tagLine(text("tagDescription"));
  }

  /** The sentence that names the parent of the tag, as one line of documentation. */
  public String clientTagParentLine() {
    return tagLine("It belongs to the " + text("tagParent") + " API group.");
  }

  /** The link text of the external documentation of the tag, as one line of documentation. */
  public String clientTagDocsLine() {
    final Object docs = data.get("tagExternalDocs");
    final Object description =
        docs instanceof Map
            ? ((Map<?, ?>) docs).get("description")
            : docs instanceof ExternalDocumentation
                ? ((ExternalDocumentation) docs).getDescription()
                : null;
    return tagLine(Objects.toString(description, ""));
  }

  /** The parent of the tag of the file being rendered, as the body of a comment. */
  public String clientTagParentComment() {
    return spelling().headerComment.apply(text("tagParent"));
  }

  private List<Object> flagged(String table) {
    final List<Object> paths = new ArrayList<>();
    final Object declared = data.get(table);
    if (declared instanceof Map) {
      for (final Map.Entry<?, ?> entry : ((Map<?, ?>) declared).entrySet()) {
        if (Boolean.TRUE.equals(data.get(String.valueOf(entry.getKey())))) {
          paths.add(entry.getValue());
        }
      }
    }
    return paths;
  }

  /**
   * The packages of the standard library that the file being rendered imports when it needs them, in
   * the order the language declares under {@code standardImportFlags}.
   */
  public List<Object> clientStandardImports() {
    return flagged("standardImportFlags");
  }

  /** The third-party packages the file being rendered imports, as declared under {@code externalImportFlags}. */
  public List<Object> clientExternalImports() {
    return flagged("externalImportFlags");
  }

  /** The packages of the client itself that the file being rendered imports, as declared under {@code ownImportFlags}. */
  public List<Object> clientOwnImports() {
    return flagged("ownImportFlags");
  }

  /** The lower-case names of the headers that carry an API key. */
  public List<Object> clientApiKeyHeaderLiterals() {
    final List<Object> names = new ArrayList<>();
    final Object entries = data.get("apiKeyHeaderNames");
    for (final Object entry : entries instanceof List ? (List<?>) entries : List.of()) {
      final Object lowered = entry instanceof Map ? ((Map<?, ?>) entry).get("nameLower") : null;
      if (lowered != null && !lowered.toString().isEmpty()) {
        names.add(lowered);
      }
    }
    return names;
  }

  /**
   * The view of one row of shared template data (a server, a server variable, a response), which
   * also answers everything the client view answers.
   *
   * @param root the template data of the client
   * @param row the row
   * @return the view
   */
  public static Row row(Map<String, Object> root, Map<String, ?> row) {
    return new Row(root, row);
  }

  /**
   * Gives every row of a list its view, under {@code decided}.
   *
   * @param root the template data of the client
   * @param rows the rows, or null
   */
  @SuppressWarnings("unchecked")
  public static void decideRows(Map<String, Object> root, @Nullable Object rows) {
    for (final Object row : rows instanceof List ? (List<?>) rows : List.of()) {
      ((Map<String, Object>) row).put("decided", row(root, (Map<String, Object>) row));
    }
  }

  /** One row of shared template data. */
  public static final class Row extends DecidedClient {

    private final Map<String, ?> row;

    Row(Map<String, Object> root, Map<String, ?> row) {
      super(root);
      this.row = row;
    }

    private String field(String key) {
      return Objects.toString(row.get(key), "");
    }

    /** The URL of the server as text of a block comment. */
    public String rowUrlBlockComment() {
      return DocText.Escape.BLOCK_END.apply(field("serverUrl"));
    }

    /** The description of the server as one line of a block comment. */
    public String rowDescriptionBlockComment() {
      return DocText.Escape.BLOCK_END.apply(
          ((DocText) Objects.requireNonNull(data().get("docText"))).line(field("serverDescription")));
    }

    /** Whether the model of a round-trip test is compared with the equality operator of the language. */
    public boolean rowComparesByOperator() {
      if (Boolean.TRUE.equals(row.get("isEnum"))) {
        return true;
      }
      final Object model = row.get("model");
      final Object view =
          model instanceof CodegenModel ? ((CodegenModel) model).vendorExtensions.get("decided") : null;
      final Integer arity = view instanceof DecidedModel ? ((DecidedModel) view).genericArity() : null;
      return arity != null;
    }
  }

  final Map<String, Object> data() {
    return data;
  }

  /** One item when {@code hasAnyOAuth2} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenAnyOAuth2() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasAnyOAuth2")));
  }


  /** One item when {@code hasApiKeyAuth} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenApiKeyAuth() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasApiKeyAuth")));
  }


  /** One item when {@code hasApiKeyHeaderNames} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenApiKeyHeaderNames() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasApiKeyHeaderNames")));
  }


  /** One item when {@code hasAuthors} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenAuthors() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasAuthors")));
  }


  /** One item when {@code hasBasicAuth} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenBasicAuth() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasBasicAuth")));
  }


  /** One item when {@code hasBinaryStreamOperation} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenBinaryStreamOperation() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasBinaryStreamOperation")));
  }


  /** One item when {@code hasClientSchemes} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenClientSchemes() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasClientSchemes")));
  }


  /** One item when {@code hasConstraintModels} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenConstraintModels() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasConstraintModels")));
  }


  /** One item when {@code hasDigestAuth} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenDigestAuth() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasDigestAuth")));
  }


  /** One item when {@code hasExampleOperation} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenExampleOperation() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasExampleOperation")));
  }


  /** One item when {@code hasInfoBlock} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenInfoBlock() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasInfoBlock")));
  }


  /** One item when {@code hasJsonLinesStreamOperation} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenJsonLinesStreamOperation() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasJsonLinesStreamOperation")));
  }


  /** One item when {@code hasOAuth2AuthorizationCode} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenOAuth2AuthorizationCode() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasOAuth2AuthorizationCode")));
  }


  /** One item when {@code hasOAuth2ClientCredentials} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenOAuth2ClientCredentials() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasOAuth2ClientCredentials")));
  }


  /** One item when {@code hasOAuth2DeviceAuthorization} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenOAuth2DeviceAuthorization() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasOAuth2DeviceAuthorization")));
  }


  /** One item when {@code hasOAuth2Implicit} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenOAuth2Implicit() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasOAuth2Implicit")));
  }


  /** One item when {@code hasOAuth2Password} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenOAuth2Password() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasOAuth2Password")));
  }


  /** One item when {@code hasOpenIdConnect} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenOpenIdConnect() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasOpenIdConnect")));
  }


  /** One item when {@code hasPagedOperation} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenPagedOperation() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasPagedOperation")));
  }


  /** One item when {@code hasSecuritySchemeDescriptions} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenSecuritySchemeDescriptions() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasSecuritySchemeDescriptions")));
  }


  /** One item when {@code hasSecuritySchemeEnvVars} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenSecuritySchemeEnvVars() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasSecuritySchemeEnvVars")));
  }


  /** One item when {@code hasServers} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenServers() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasServers")));
  }


  /** One item when {@code hasSseStreamOperation} is set, for a logicless template to loop over. */
  public List<Boolean> clientWhenSseStreamOperation() {
    return OptionalBlock.when(OptionalBlock.isSet(data.get("hasSseStreamOperation")));
  }
}
