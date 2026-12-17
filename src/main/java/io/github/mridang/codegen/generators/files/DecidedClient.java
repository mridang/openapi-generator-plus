package io.github.mridang.codegen.generators.files;

import io.github.mridang.codegen.generators.auth.SchemeAuthSpec;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.swagger.v3.oas.models.ExternalDocumentation;
import org.openapitools.codegen.CodegenModel;
import io.github.mridang.codegen.generators.auth.SchemeKind;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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

  /** Whether any security scheme takes a bearer token. */
  public boolean clientBearerAuth() {
    return Boolean.TRUE.equals(data.get("hasBearerAuth"));
  }

  /** Whether any security scheme gets its token from an OAuth2 or OpenID Connect provider. */
  public boolean clientTokenSchemes() {
    return Boolean.TRUE.equals(data.get("hasAnyOAuth2"))
        || Boolean.TRUE.equals(data.get("hasOpenIdConnect"));
  }

  /** Whether an operation of the file being rendered is sent without authentication. */
  public boolean clientAnonymousOperations() {
    return Boolean.TRUE.equals(data.get("hasAnySecurityNoneOp"));
  }

  /** The authenticators that declare an OAuth2 metadata URL, as their tests list them. */
  @Nullable
  public Object clientMetadataUrlSchemes() {
    return data.get("oauth2MetadataUrlSchemes");
  }

  /** The authenticators of a device authorization flow, as their tests list them. */
  @Nullable
  public Object clientDeviceAuthorizationSchemes() {
    return data.get("deviceAuthorizationSchemes");
  }

  /** The field each security scheme fills in the credentials of the client. */
  @Nullable
  public Object clientCredentialSchemes() {
    return data.get("credentialSchemes");
  }

  /** Whether the document names the terminator of its event streams. */
  public boolean clientSseTerminated() {
    return Boolean.TRUE.equals(data.get("hasSseTerminator"));
  }

  /** Whether the license of the package is an SPDX identifier. */
  public boolean clientSpdxLicense() {
    return Boolean.TRUE.equals(data.get("licenseIsSpdx"));
  }

  /** The description of the API as prose, or null when the document has none. */
  @Nullable
  public Object clientDescriptionProse() {
    return data.get("appDescriptionProse");
  }

  /** The summary of the API, or null when the document has none. */
  @Nullable
  public Object clientSummary() {
    return data.get("appSummary");
  }

  /** The authors of the package, each with a name, as the language listed them. */
  @Nullable
  public Object clientAuthorList() {
    final Object listed = data.get("authorsList");
    return listed == null ? data.get("authorList") : listed;
  }

  /** Whether the package names any author. */
  public boolean clientAuthored() {
    final Object listed = clientAuthorList();
    return listed instanceof List && !((List<?>) listed).isEmpty();
  }

  /** The authors of the package as the option wrote them, or null when none were given. */
  @Nullable
  public Object clientAuthorText() {
    return data.get("authors");
  }

  /** Whether the repository of the package is hosted on GitHub. */
  public boolean clientRepositoryOnGitHub() {
    return Boolean.TRUE.equals(data.get("repositoryIsGitHub"));
  }

  /** Whether the package links to any project page. */
  public boolean clientProjectLinks() {
    return Boolean.TRUE.equals(data.get("hasProjectUrls"));
  }

  /** Whether any server of the document has variables. */
  public boolean clientServerVariables() {
    return Boolean.TRUE.equals(data.get("hasAnyServerVariables"));
  }

  /** The server types the operations of the file being rendered declare. */
  @Nullable
  public Object clientServerTypeDefs() {
    return data.get("serverTypeDefs");
  }

  /** Whether any operation of the file being rendered declares servers of its own. */
  public boolean clientDeclaresServerTypes() {
    return Boolean.TRUE.equals(data.get("hasServerTypeDefs"));
  }

  /** The imports of the options classes the file being rendered uses. */
  @Nullable
  public Object clientOptionsImports() {
    return data.get("optionsImports");
  }

  /** The description of the tag of the file being rendered. */
  @Nullable
  public Object clientTagDescription() {
    return data.get("tagDescription");
  }

  /** The summary of the tag of the file being rendered. */
  @Nullable
  public Object clientTagSummary() {
    return data.get("tagSummary");
  }

  /** The parent of the tag of the file being rendered. */
  @Nullable
  public Object clientTagParent() {
    return data.get("tagParent");
  }

  /** The external documentation of the tag of the file being rendered. */
  @Nullable
  public Object clientTagExternalDocs() {
    return data.get("tagExternalDocs");
  }

  private DocText docText() {
    return (DocText) Objects.requireNonNull(data.get("docText"));
  }

  private String text(String key) {
    return Objects.toString(data.get(key), "");
  }

  private String headerComment(String key) {
    final String prefix = Objects.toString(data.get("headerCommentPrefix"), "// ");
    final String comment = docText().comment(text(key), prefix);
    // A line comment is not a docstring, so the triple quotes a docstring escapes stay as written.
    return "# ".equals(prefix) ? comment.replace("\\\"\\\"\\\"", "\"\"\"") : comment;
  }

  /** The name of the API as the body of the line comment that heads a file. */
  public String clientNameComment() {
    return headerComment("appName");
  }

  /** The description of the API as the body of the line comment that heads a file. */
  public String clientDescriptionComment() {
    return headerComment("appDescriptionProse");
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

  private String rst(String value) {
    return DocText.Escape.RST.apply(docText().singleLine(value));
  }

  /** The summary of the tag of the file being rendered, as one line of reStructuredText. */
  public String clientTagSummaryRst() {
    return rst(text("tagSummary"));
  }

  /** The description of the tag of the file being rendered, as one line of reStructuredText. */
  public String clientTagDescriptionRst() {
    return rst(text("tagDescription"));
  }

  /** The sentence that names the parent of the tag, as one line of reStructuredText. */
  public String clientTagParentRst() {
    return rst("It belongs to the " + text("tagParent") + " API group.");
  }

  /** The link text of the external documentation of the tag, as one line of reStructuredText. */
  public String clientTagDocsRst() {
    final Object docs = data.get("tagExternalDocs");
    final Object description =
        docs instanceof Map
            ? ((Map<?, ?>) docs).get("description")
            : docs instanceof ExternalDocumentation
                ? ((ExternalDocumentation) docs).getDescription()
                : null;
    return rst(Objects.toString(description, ""));
  }

  private String continued(String value) {
    return value.replaceAll("\r?\n", "\n// ");
  }

  /** The parent of the tag of the file being rendered, with its lines kept in a line comment. */
  public String clientTagParentComment() {
    return continued(docText().comment(text("tagParent")));
  }

  /** Whether the client has an operation that returns pages. */
  public boolean clientHasPages() {
    return Boolean.TRUE.equals(data.get("hasPagedOperation"));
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

  /** The models the file being rendered imports, or null when it imports none. */
  @Nullable
  public Object clientModelImports() {
    return Boolean.TRUE.equals(data.get("hasModelImports")) ? data.get("modelImports") : null;
  }

  /** The other types the file being rendered imports, or null when it imports none. */
  @Nullable
  public Object clientExtraImports() {
    return Boolean.TRUE.equals(data.get("hasExtraImports")) ? data.get("extraImports") : null;
  }

  /** Whether the file being rendered imports a model. */
  public boolean clientImportsModels() {
    return Boolean.TRUE.equals(data.get("hasModelImports"));
  }

  /** Whether the options class being rendered can copy itself. */
  public boolean clientCopies() {
    return Boolean.TRUE.equals(data.get("hasCopy"));
  }

  /** The fields of the options class that must be given. */
  @Nullable
  public Object clientRequiredFields() {
    return data.get("requiredParams");
  }

  /** The fields of the options class that may be left out. */
  @Nullable
  public Object clientOptionalFields() {
    return data.get("optionalParams");
  }

  /** The classes a package index re-exports. */
  @Nullable
  public Object clientExports() {
    return data.get("exports");
  }

  /** Whether an operation of the file being rendered returns a body. */
  public boolean clientReturnsBodies() {
    return Boolean.TRUE.equals(data.get("hasBodyReturn"));
  }

  /** Whether the client reads and writes nullable wrappers. */
  public boolean clientNullableWrappers() {
    final Object flag = data.get("openApiNullable");
    return flag != null && !Boolean.FALSE.equals(flag);
  }

  /** Whether the client signs requests with HTTP signatures. */
  public boolean clientSignsRequests() {
    return Boolean.TRUE.equals(data.get("hasHttpSignatureMethods"));
  }

  /** The recursion limit the client raises the interpreter to, or null. */
  @Nullable
  public Object clientRecursionLimit() {
    return data.get("recursionLimit");
  }

  /** Whether an operation the documentation shows has path parameters. */
  public boolean clientDocumentsPathParameters() {
    return Boolean.TRUE.equals(data.get("hasPathParams"));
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

  /** The tuple types of the client. */
  @Nullable
  public Object clientTupleTypes() {
    return data.get("tupleTypes");
  }

  /** The documented example of a binary stream, or null. */
  @Nullable
  public Object clientBinaryStreamExample() {
    return data.get("binaryStreamExample");
  }

  /** The documented example of a stream of JSON lines, or null. */
  @Nullable
  public Object clientJsonLinesStreamExample() {
    return data.get("jsonLinesStreamExample");
  }

  /** The documented example of a stream of server-sent events, or null. */
  @Nullable
  public Object clientSseStreamExample() {
    return data.get("sseStreamExample");
  }

  /** The documented example of a paged operation, or null. */
  @Nullable
  public Object clientPagedExample() {
    return data.get("pagedExample");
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

    private boolean flag(String key) {
      return Boolean.TRUE.equals(row.get(key));
    }

    private String field(String key) {
      return Objects.toString(row.get(key), "");
    }

    private String lines(String key) {
      return field(key).replaceAll("\r?\n", "\n// ");
    }

    /** The heading of an example, with its lines kept in a line comment. */
    public String rowHeadingComment() {
      return lines("heading");
    }

    /** The summary of an example, with its lines kept in a line comment. */
    public String rowSummaryComment() {
      return lines("summary");
    }

    /** The value of an example or an extension, with its lines kept in a line comment. */
    public String rowValueComment() {
      return lines("value");
    }

    /** The name of an extension, with its lines kept in a line comment. */
    public String rowNameComment() {
      return lines("name");
    }

    private String docstring(String key) {
      return DocText.Escape.RST_STAR.apply(
          ((DocText) Objects.requireNonNull(data().get("docText"))).comment(field(key), ""));
    }

    /** The description of the row as text of a docstring, with stars escaped. */
    public String rowDocstring() {
      return docstring("description");
    }

    /** The description of the server as text of a docstring, with stars escaped. */
    public String rowServerDocstring() {
      return docstring("serverDescription");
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

    private boolean is(String key) {
      return Boolean.TRUE.equals(row.get(key));
    }

    /** The named examples of the field, or null when it has none. */
    @Nullable
    public Object rowPluralExamples() {
      return row.get("pluralExamples");
    }

    /** Whether the field has to be given but may be given as null. */
    public boolean rowRequiredNullable() {
      return is("requiredNullable");
    }

    /** Whether the field holds bytes the class copies on the way in and out. */
    public boolean rowByteArray() {
      return is("isByteArrayParam");
    }

    /** Whether the field holds a collection the class copies on the way in and out. */
    public boolean rowMutableCollection() {
      return is("isMutableCollection");
    }

    /** Whether the field is the request value that selects the next page. */
    public boolean rowCursor() {
      return is("isCursor");
    }

    /** Whether the function of a documented example takes parameters. */
    public boolean rowTakesParameters() {
      return is("hasParameters");
    }

    /** The schemes that a security alternative combines. */
    @Nullable
    public Object rowSchemeIds() {
      return row.get("schemeIds");
    }

    /** The checks of a property of the constraint validator. */
    @Nullable
    public Object rowChecks() {
      return row.get("checks");
    }

    /** Whether a property of the constraint validator has a check of its own. */
    public boolean rowChecked() {
      return is("hasChecks");
    }

    /** Whether a property of the constraint validator holds a model that is validated. */
    public boolean rowNestsModel() {
      return is("hasNestedModel");
    }

    /** Whether a property of the constraint validator holds a list of models that are validated. */
    public boolean rowNestsItems() {
      return is("hasNestedItemsModel");
    }

    /** The name of the enum type of the field, or null when it has none. */
    @Nullable
    public Object rowEnumTypeName() {
      return row.get("enumTypeName");
    }

    /** The values of the enum type of the field. */
    @Nullable
    public Object rowEnumMembers() {
      return row.get("enumValues");
    }

    /** The description of an enum value, or null. */
    @Nullable
    public Object rowEnumDescription() {
      return row.get("enumDescription");
    }

    /** Whether the enum type of the field is backed by text. */
    public boolean rowStringEnum() {
      return is("isStringEnum");
    }

    /** Whether the field is a stream, which is absent without being wrapped. */
    public boolean rowReader() {
      return is("isReader");
    }

    /** The default of a server variable, or null when it has none. */
    @Nullable
    public Object rowDefault() {
      return row.get("defaultValue");
    }

    /** Whether the model of a round-trip test is compared with the equality operator of the language. */
    public boolean rowComparesByOperator() {
      if (is("isEnum")) {
        return true;
      }
      final Object model = row.get("model");
      final Object view =
          model instanceof CodegenModel ? ((CodegenModel) model).vendorExtensions.get("decided") : null;
      final Integer arity = view instanceof DecidedModel ? ((DecidedModel) view).genericArity() : null;
      return arity != null;
    }

    /** Whether the model of a round-trip test is a tuple. */
    public boolean rowTuple() {
      final Object model = row.get("model");
      return model instanceof CodegenModel
          && Boolean.TRUE.equals(((CodegenModel) model).vendorExtensions.get("isTuple"));
    }

    /** The description of the server, or null. */
    @Nullable
    public Object rowServerDescription() {
      return row.get("serverDescription");
    }

    /** The name of the server, or null. */
    @Nullable
    public Object rowServerName() {
      return row.get("serverName");
    }

    /** Whether the server has variables. */
    public boolean rowVariables() {
      return flag("hasVariables");
    }

    /** The description of the server variable, or null. */
    @Nullable
    public Object rowVarDescription() {
      return row.get("varDescription");
    }

    /** Whether the server variable takes one of a closed set of values. */
    public boolean rowEnumerated() {
      return flag("hasEnumValues");
    }

    /** The values a variable of a document server takes, as the document wrote them. */
    @Nullable
    public Object rowVarValues() {
      return row.get("varEnumValues");
    }

    /** The values a variable of an operation server takes, with their member names. */
    @Nullable
    public Object rowValues() {
      return row.get("enumValues");
    }

    /** Whether the response declares a schema. */
    public boolean rowTyped() {
      return flag("hasSchema");
    }

    /** Whether the response is declared for a whole class of statuses, such as 2XX. */
    public boolean rowRange() {
      return flag("isRange");
    }

    /** Whether the response is the last of its operation. */
    public boolean rowLast() {
      return flag("isLast");
    }

    /** The statuses an error schema is declared under. */
    @Nullable
    public Object rowStatuses() {
      return row.get("statuses");
    }

    /** Whether the error class extends the root or one of the two status families. */
    public boolean rowFamilyParent() {
      return flag("parentIsFamily");
    }

    /** Whether the error class extends the root API error. */
    public boolean rowApiParent() {
      return flag("parentIsApi");
    }
  }

  /**
   * The view of one security scheme's authenticator, which also answers everything the client view
   * answers, so a template inside a loop over schemes still reads {@code decided.client*}.
   *
   * @param root the template data of the client
   * @param entry the template data of the authenticator
   * @param spec the authenticator as the shared generator decided it
   * @param earlier the entries listed before this one, each carrying its own view
   * @return the view
   */
  public static Scheme scheme(
      Map<String, Object> root,
      Map<String, Object> entry,
      SchemeAuthSpec spec,
      List<Map<String, Object>> earlier) {
    final List<SchemeKind> before = new ArrayList<>();
    for (final Map<String, Object> other : earlier) {
      before.add(((Scheme) Objects.requireNonNull(other.get("decided"))).spec.kind());
    }
    return new Scheme(root, entry, spec, before);
  }

  /**
   * One authenticator: its kind, its place among the authenticators listed with it and the values
   * its language spelled for it.
   */
  public static class Scheme extends DecidedClient {

    private final Map<String, Object> entry;
    private final SchemeAuthSpec spec;
    private final List<SchemeKind> before;

    Scheme(
        Map<String, Object> root,
        Map<String, Object> entry,
        SchemeAuthSpec spec,
        List<SchemeKind> before) {
      super(root);
      this.entry = entry;
      this.spec = spec;
      this.before = List.copyOf(before);
    }

    private boolean is(SchemeKind kind) {
      return spec.kind() == kind;
    }

    private boolean firstOf(SchemeKind kind) {
      return is(kind) && !before.contains(kind);
    }

    private boolean keyIn(String location) {
      return location.equals(Objects.toString(spec.keyIn(), "header").toLowerCase(Locale.ROOT));
    }

    /** Whether the scheme is HTTP basic. */
    public boolean schemeBasic() {
      return is(SchemeKind.BASIC);
    }

    /** Whether the scheme is a bearer token. */
    public boolean schemeBearer() {
      return is(SchemeKind.BEARER);
    }

    /** Whether the scheme is HTTP digest. */
    public boolean schemeDigest() {
      return is(SchemeKind.DIGEST);
    }

    /** Whether the scheme is an API key. */
    public boolean schemeApiKey() {
      return is(SchemeKind.API_KEY);
    }

    /** Whether the authenticator is one of the OAuth2 or OpenID Connect ones. */
    public boolean schemeOAuth() {
      return spec.isOAuth();
    }

    /** Whether the authenticator runs the password flow. */
    public boolean schemePasswordFlow() {
      return is(SchemeKind.PASSWORD);
    }

    /** Whether the authenticator runs the client credentials flow. */
    public boolean schemeClientCredentialsFlow() {
      return is(SchemeKind.CLIENT_CREDENTIALS);
    }

    /** Whether the authenticator runs the authorization code flow. */
    public boolean schemeAuthorizationCodeFlow() {
      return is(SchemeKind.AUTHORIZATION_CODE);
    }

    /** Whether the authenticator runs the implicit flow. */
    public boolean schemeImplicitFlow() {
      return is(SchemeKind.IMPLICIT);
    }

    /** Whether an API key of this scheme travels in a header. */
    public boolean schemeHeaderKey() {
      return keyIn("header");
    }

    /** Whether an API key of this scheme travels in the query string. */
    public boolean schemeQueryKey() {
      return keyIn("query");
    }

    /** Whether an API key of this scheme travels in a cookie. */
    public boolean schemeCookieKey() {
      return keyIn("cookie");
    }

    /** Whether constructing the authenticator can reject its credentials. */
    public boolean schemeFallible() {
      return spec.kind().validatesCredentials();
    }

    /** Whether this is the first basic authenticator of its list. */
    public boolean schemeFirstBasic() {
      return firstOf(SchemeKind.BASIC);
    }

    /** Whether this is the first bearer authenticator of its list. */
    public boolean schemeFirstBearer() {
      return firstOf(SchemeKind.BEARER);
    }

    /** Whether this is the first API key authenticator of its list. */
    public boolean schemeFirstApiKey() {
      return firstOf(SchemeKind.API_KEY);
    }

    /**
     * Whether this is the first authenticator of its list that is not the first basic one, which
     * has tests of its own.
     */
    public boolean schemeFirstEnvironment() {
      final List<SchemeKind> all = new ArrayList<>(before);
      all.add(spec.kind());
      int first = 0;
      if (all.get(0) == SchemeKind.BASIC) {
        first = 1;
      }
      return all.size() - 1 == first;
    }

    /** Whether the document marks the scheme deprecated. */
    public boolean schemeRetired() {
      return Boolean.TRUE.equals(entry.get("schemeDeprecated"));
    }

    /** Whether the scheme declares an OAuth2 metadata URL. */
    public boolean schemeDeclaresMetadataUrl() {
      return Boolean.TRUE.equals(entry.get("hasOAuth2MetadataUrl"));
    }

    /** Whether this authenticator's tests are the ones that read the metadata URL. */
    public boolean schemeTestsMetadataUrl() {
      return Boolean.TRUE.equals(entry.get("metadataUrlTest"));
    }

    /** The id of the test that rejects a bad environment variable, when this one has it. */
    @Nullable
    public Object schemeFailureId() {
      return entry.get("failsId");
    }

    /** The id of the test that names an empty or unset variable, when this one has it. */
    @Nullable
    public Object schemeNamingFailureId() {
      return entry.get("failsNamingId");
    }

    /** Whether this authenticator's tests include the empty variable behaviour. */
    public boolean schemeTestsEmptyVariable() {
      return Boolean.TRUE.equals(entry.get("hasEmptyVariableBhv"));
    }

    /** Whether any credential of the authenticator is read from the environment. */
    public boolean schemeReadsEnvironment() {
      return Boolean.TRUE.equals(entry.get("hasEnvVars"));
    }

    /** The environment variables of the authenticator, in argument order. */
    public List<Map<String, Object>> schemeEnvVars() {
      return credentials("envVars");
    }

    /** The constructor parameters of the authenticator. */
    public List<Map<String, Object>> schemeConstructorParams() {
      return credentials("constructorParams");
    }

    /** The credential arguments of the authenticator. */
    public List<Map<String, Object>> schemeCredentialParams() {
      return credentials("credentialParams");
    }

    /** The constructor parameters that fall back to an environment variable. */
    public List<Map<String, Object>> schemeEnvParams() {
      return credentials("envParams");
    }

    /** The arguments passed to the runtime authenticator, as written. */
    @Nullable
    public Object schemeSuperArgs() {
      return entry.get("superArgs");
    }

    private List<Map<String, Object>> credentials(String key) {
      final List<Map<String, Object>> views = new ArrayList<>();
      final Object items = entry.get(key);
      for (final Object item : items instanceof List ? (List<?>) items : List.of()) {
        final Map<String, Object> view = new LinkedHashMap<>();
        for (final Map.Entry<?, ?> field : ((Map<?, ?>) item).entrySet()) {
          view.put((String) field.getKey(), field.getValue());
        }
        view.put("decided", new Credential(this, view));
        views.add(view);
      }
      return views;
    }
  }

  /** One credential of an authenticator. It also answers what its authenticator answers. */
  public static final class Credential extends Scheme {

    private final Map<String, Object> credential;

    Credential(Scheme owner, Map<String, Object> credential) {
      super(owner.data(), owner.entry, owner.spec, owner.before);
      this.credential = credential;
    }

    /** Whether the credential can be left out and read from an environment variable. */
    public boolean credentialFromEnvironment() {
      return Boolean.TRUE.equals(credential.get("hasEnv"));
    }

    /** The environment variable the credential falls back to, or null. */
    @Nullable
    public Object credentialEnvName() {
      return credential.get("envName");
    }

    /** Whether the credential is a URI in the generated language. */
    public boolean credentialUri() {
      return Boolean.TRUE.equals(credential.get("isUri"));
    }
  }

  final Map<String, Object> data() {
    return data;
  }
}
