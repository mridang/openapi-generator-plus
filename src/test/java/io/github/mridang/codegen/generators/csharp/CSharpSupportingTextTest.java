package io.github.mridang.codegen.generators.csharp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.mridang.codegen.generators.model.DecidedTuple;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

@DisplayName("what the client-wide C# templates print is decided before they render")
class CSharpSupportingTextTest {
  private static Map<String, Object> complete(Map<String, Object> data) {
    final Map<String, Object> out = new HashMap<>();
    new CSharpSupportingText(data::get, text -> "<" + text + ">", text -> text.replace('\n', ' '))
        .complete(out);
    return out;
  }

  @Test
  @DisplayName("an example call keeps its result only when the operation returns a value")
  void exampleCalls() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Ping";
    final Map<String, Object> data = new HashMap<>(Map.of("hasExampleOperation", true,
        "exampleOperation", op, "exampleOperationGroup", Map.of("clientPropertyName", "Health")));
    final Map<String, Object> call =
        Map.of("group", "Health", "operationId", "Ping", "vendorExtensions", op.vendorExtensions);
    assertEquals(List.of(call), complete(data).get("csVoidExamples"));
    assertEquals(List.of(), complete(data).get("csReturningExamples"));
    op.returnType = "Pong";
    assertEquals(List.of(call), complete(data).get("csReturningExamples"));
    assertEquals(List.of(), complete(Map.of()).get("csReturningExamples"));
  }

  @Test
  @DisplayName("a credential argument is the URI or the string form of its field, decided here")
  void explicitArgumentOfEachCredential() {
    final Map<String, Object> uri = new HashMap<>(Map.of("isUri", true, "field", "Endpoint"));
    final Map<String, Object> text = new HashMap<>(Map.of("field", "Token"));
    final Map<String, Object> data = new HashMap<>(Map.of("schemeAuthTests",
        List.of(new HashMap<>(Map.of("isBearer", true, "envVars", List.of(uri, text))))));
    complete(data);
    assertEquals("ExplicitUri", uri.get("explicitArgument"));
    assertEquals("ExplicitValue(\"Token\")", text.get("explicitArgument"));
    assertEquals("ExplicitValue(\"Endpoint\")", uri.get("explicitValue"));
    assertEquals("ExplicitValue(\"Token\")", text.get("explicitValue"));
  }

  @Test
  @DisplayName("a credential parameter is typed by the URI spelling of the run or as a string")
  void credentialTypeOfEachParameter() {
    for (final String uriSpelling : List.of("Uri", "global::System.Uri")) {
      final Map<String, Object> url = new HashMap<>(Map.of("isUri", true));
      final Map<String, Object> token = new HashMap<>(Map.of("isUri", false));
      final Map<String, Object> bare = new HashMap<>();
      final Map<String, Object> scheme = new HashMap<>(Map.of("credentialParams", List.of(url, token, bare)));
      CSharpSupportingText.completeScheme(scheme, uriSpelling);
      assertEquals(uriSpelling, url.get("credentialType"));
      assertEquals("string", token.get("credentialType"));
      assertEquals("string", bare.get("credentialType"));
    }
  }

  @Test
  @DisplayName("a scope row names the scopes of a scoped operation, nothing when it has no summary, none when unscoped")
  void scopeRows() {
    final CodegenOperation scoped = scopedOperation("listPets", "read:pets", true);
    final CodegenOperation bare = scopedOperation("getPet", null, true);
    final CodegenOperation open = scopedOperation("ping", "ignored", false);
    final Map<String, Object> data = Map.of("apiInfo", Map.of("apis", List.of(Map.of("operations",
        Map.of("classname", "PetApi", "operation", List.of(scoped, bare, open))))));
    final List<?> rows = (List<?>) Objects.requireNonNull(complete(data).get("csScopeRows"));
    assertEquals(List.of("read:pets", "", "none"),
        rows.stream().map(row -> ((Map<?, ?>) row).get("scopeText")).collect(java.util.stream.Collectors.toList()));
    assertEquals("listPets", ((Map<?, ?>) rows.get(0)).get("operationId"));
  }

  private static CodegenOperation scopedOperation(String id, @javax.annotation.Nullable String summary, boolean scoped) {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = id;
    final Map<String, Object> deco = new HashMap<>();
    deco.put("scopeSummary", summary);
    deco.put("hasScopeSummary", scoped);
    op.vendorExtensions.put("op", deco);
    op.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, deco::get));
    return op;
  }

  @Test
  @DisplayName("every API group of the client is one row")
  void apiGroups() {
    final Map<String, Object> group = Map.of("classname", "PetApi");
    assertEquals(List.of(group),
        complete(Map.of("apiInfo", Map.of("apis", List.of(Map.of("operations", group))))).get("csApiGroups"));
  }

  @Test
  @DisplayName("only the last client scheme has no separator")
  void clientSchemes() {
    final Object rows = complete(Map.of("clientSchemes",
        List.of(Map.of("argName", "a"), Map.of("argName", "b")))).get("csClientSchemes");
    assertEquals(List.of(Map.of("argName", "a", "separatorText", ","),
        Map.of("argName", "b", "separatorText", "")), rows);
  }

  @Test
  @DisplayName("package metadata is printed when it is configured")
  void packageMetadata() {
    final Map<String, Object> bare = complete(Map.of("packageName", "Acme"));
    assertEquals("Acme", bare.get("csTitleJson"));
    assertEquals("Acme", bare.get("csTitleMarkdown"));
    assertEquals("<PackageLicenseFile>LICENSE</PackageLicenseFile>", bare.get("csLicenseXml"));
    assertEquals(List.of(), bare.get("csAuthors"));
    final Map<String, Object> given = new java.util.HashMap<>(Map.of("appName", "Shop",
        "licenseIsSpdx", true, "licenseId", "MIT", "authors", "me", "homepageUrl", "h", "repositoryUrl", "r",
        "repositoryIsGitHub", true));
    given.put("appNameJson", "Sh\\\"op");
    given.put("appNameMarkdown", "Sh\\<op");
    final Map<String, Object> full = complete(given);
    assertEquals("Sh\\\"op", full.get("csTitleJson"));
    assertEquals("Sh\\<op", full.get("csTitleMarkdown"));
    assertEquals("<PackageLicenseExpression>MIT</PackageLicenseExpression>", full.get("csLicenseXml"));
    assertEquals(List.of(true), full.get("csGitHubRepositories"));
  }

  @Test
  @DisplayName("the contact of the specification names the author when no authors option is given")
  void contactNamesTheAuthor() {
    final Map<String, Object> contact = complete(Map.of("infoContactName", "Ann & Co"));
    assertEquals(List.of(true), contact.get("csContactAuthors"));
    assertEquals("<![CDATA[Ann & Co]]>", contact.get("csContactAuthorXml"));
    final Map<String, Object> given = complete(Map.of("infoContactName", "Ann", "authors", "me"));
    assertEquals(List.of(), given.get("csContactAuthors"));
    assertEquals(List.of(), complete(Map.of("packageName", "Acme")).get("csContactAuthors"));
  }

  @Test
  @DisplayName("digest support, tests and examples switch their blocks on")
  void switches() {
    final Map<String, Object> on =
        complete(Map.of("hasDigestAuth", true, "generateTests", true, "generateExamples", true));
    assertEquals(List.of(true), on.get("csDigests"));
    assertEquals(List.of(true), on.get("csTests"));
    assertEquals(List.of(true), on.get("csExamples"));
    assertEquals(List.of(), complete(Map.of()).get("csDigests"));
  }

  @Test
  @DisplayName("a server is printed plain or with its variables")
  void servers() {
    final Map<String, Object> out = complete(Map.of("serverConfigs", List.of(
        Map.of("serverIndex", 0, "serverUrl", "https://a"),
        Map.of("serverIndex", 1, "serverUrl", "https://{r}", "serverDescription", "regional",
            "serverName", "eu", "hasVariables", true,
            "serverVariables", List.of(Map.of("varName", "r", "varDefault", "eu"))))));
    final List<?> servers = (List<?>) Objects.requireNonNull(out.get("csServers"));
    final Map<?, ?> plain = (Map<?, ?>) servers.get(0);
    assertEquals(List.of(true), plain.get("plains"));
    assertEquals("null", plain.get("descriptionArgument"));
    assertEquals(List.of(), plain.get("names"));
    final Map<?, ?> templated = (Map<?, ?>) servers.get(1);
    assertEquals(List.of(true), templated.get("templated"));
    assertEquals("", plain.get("separator"));
    assertEquals(", ", templated.get("separator"));
    assertEquals("\"<regional>\"", templated.get("descriptionArgument"));
    assertEquals(List.of("<eu>"), templated.get("names"));
    final Map<?, ?> variable =
        (Map<?, ?>) ((List<?>) Objects.requireNonNull(templated.get("serverVariables"))).get(0);
    assertEquals("<r>", variable.get("nameLiteral"));
    assertEquals("null", variable.get("descriptionArgument"));
  }

  @Test
  @DisplayName("a digest authenticator opens its replay note block and adds its challenge check, and nothing otherwise")
  void digestTexts() {
    final Map<String, Object> digest = complete(Map.of("hasDigestAuth", true));
    assertEquals(List.of(true), digest.get("csDigests"));
    assertEquals(" || AcceptsChallenge(effectiveAuth, response.Headers)", digest.get("digestCheckText"));

    final Map<String, Object> plain = complete(Map.of("hasDigestAuth", false));
    assertEquals(List.of(), plain.get("csDigests"));
    assertEquals("", plain.get("digestCheckText"));
  }

  @Test
  @DisplayName("no tuples, no tuple converters")
  void tuples() {
    assertEquals(List.of(), complete(Map.of("tupleTypes", List.<DecidedTuple>of())).get("csTupleTypes"));
  }

  @Test
  @DisplayName("a constraint row says whether it descends into a model or its items")
  void constraints() {
    final Map<String, Object> check = new HashMap<>(Map.of("message", "too long"));
    final Map<String, Object> view =
        new HashMap<>(Map.of("hasNestedModel", true, "checks", List.of(check)));
    final CodegenModel model = new CodegenModel();
    model.vendorExtensions.put("constraintProps", List.of(view));
    complete(Map.of("constraintModels", List.of(model)));
    assertEquals(List.of(true), view.get("csNested"));
    assertEquals(List.of(), view.get("csNestedItems"));
    assertEquals("<too long>", check.get("csMessageLiteral"));
  }

  @Test
  @DisplayName("an error class lists its statuses and knows whether its parent takes the status")
  void errorSchema() {
    final Map<String, Object> schema = new HashMap<>(Map.of("statuses", List.of("400", "422")));
    CSharpSupportingText.completeErrorSchema(schema);
    assertEquals("400, 422", schema.get("csStatuses"));
    assertEquals(List.of(), schema.get("csFamilies"));
    assertEquals("", schema.get("csBaseStatusArgs"));
    final Map<String, Object> family = new HashMap<>(Map.of("statuses", List.of("400"), "parentIsFamily", true));
    CSharpSupportingText.completeErrorSchema(family);
    assertEquals("statusCode, ", family.get("csBaseStatusArgs"));
  }

  @Test
  @DisplayName("a scheme authenticator takes a URI or a string for each credential")
  void scheme() {
    final Map<String, Object> uri = new HashMap<>(Map.of("isUri", true));
    final Map<String, Object> text = new HashMap<>();
    final Map<String, Object> context =
        new HashMap<>(Map.of("isBearer", true, "credentialParams", List.of(uri, text)));
    CSharpSupportingText.completeScheme(context, "global::System.Uri");
    assertEquals(List.of(true), context.get("csBearers"));
    assertEquals(List.of(), context.get("csDeprecations"));
    assertEquals("global::System.Uri", uri.get("credentialType"));
    assertEquals("string", text.get("credentialType"));
  }

  @Test
  @DisplayName("the tests of a scheme are switched by its kind, and its variables are typed")
  void schemeTests() {
    final Map<String, Object> first = new HashMap<>(Map.of("isUri", true));
    final Map<String, Object> last = new HashMap<>();
    final Map<String, Object> scheme =
        new HashMap<>(Map.of("isBearer", true, "envVars", List.of(first, last)));
    complete(Map.of("schemeAuthTests", List.of(scheme)));
    assertEquals(List.of(true), scheme.get("csBearers"));
    assertEquals(List.of(true), scheme.get("csNotBasics"));
    assertEquals(List.of(), scheme.get("csApiKeys"));
    assertEquals("ExplicitUri", first.get("explicitArgument"));
    assertEquals("ExplicitValue(\"null\")", last.get("explicitArgument"));
  }

  @Test
  @DisplayName("a scheme's tests name its authenticator by package, namespace and class")
  void schemeTestClassName() {
    final Map<String, Object> bearer = new HashMap<>(Map.of("className", "BearerAuthenticator",
        "authNamespace", "Auth"));
    final Map<String, Object> flow = new HashMap<>(Map.of("className", "OAuth2PasswordAuthenticator",
        "authNamespace", "Auth.OAuth"));
    complete(Map.of("packageName", "Acme", "schemeAuthTests", List.of(bearer, flow)));
    assertEquals("Acme.Auth.BearerAuthenticator", bearer.get("qualifiedAuthenticator"));
    assertEquals("Acme.Auth.OAuth.OAuth2PasswordAuthenticator", flow.get("qualifiedAuthenticator"));
  }

  @Test
  @DisplayName("a scheme's variables are listed by name and by field, with no variable, one or many")
  void schemeVariableLists() {
    final Map<String, Object> none = new HashMap<>(Map.of("envVars", List.of()));
    final Map<String, Object> one = new HashMap<>(Map.of("envVars",
        List.of(new HashMap<>(Map.of("envName", "ACME_TOKEN", "field", "Token")))));
    final Map<String, Object> many = new HashMap<>(Map.of("envVars", List.of(
        new HashMap<>(Map.of("envName", "ACME_USER", "field", "Username")),
        new HashMap<>(Map.of("envName", "ACME_PASS", "field", "Password")))));
    complete(Map.of("schemeAuthTests", List.of(none, one, many)));
    assertEquals("", none.get("variableNames"));
    assertEquals("", none.get("fieldNames"));
    assertEquals("\"ACME_TOKEN\"", one.get("variableNames"));
    assertEquals("\"Token\"", one.get("fieldNames"));
    assertEquals("\"ACME_USER\", \"ACME_PASS\"", many.get("variableNames"));
    assertEquals("\"Username\", \"Password\"", many.get("fieldNames"));
  }

  @Test
  @DisplayName("only the first API group and the first error schema head their tests")
  void firstRows() {
    final Map<String, Object> first = Map.of("classname", "PetApi");
    final Map<String, Object> out = complete(Map.of(
        "apiInfo", Map.of("apis", List.of(Map.of("operations", first), Map.of("operations", Map.of()))),
        "hasErrorSchemas", true, "errorSchemas", List.of(first, Map.of())));
    assertEquals(List.of(first), out.get("csFirstApiGroups"));
    assertEquals(List.of(first), out.get("csFirstErrorSchemas"));
    assertEquals(List.of(), complete(Map.of()).get("csFirstErrorSchemas"));
  }

  @Test
  @DisplayName("the README and the skills file switch their sections on what the spec declares")
  void docSwitches() {
    final Map<String, Object> out = complete(Map.of("hasBasicAuth", true, "hasInfoBlock", true,
        "securitySchemeDescriptions", List.of(Map.of("schemeId", "key", "description", "two\nlines"))));
    assertEquals(List.of(true), out.get("csBasicAuths"));
    assertEquals(List.of(true), out.get("csInfoBlocks"));
    assertEquals(List.of(), out.get("csApiKeyAuths"));
    assertEquals(List.of(Map.of("schemeId", "key", "line", "two lines")), out.get("csSchemeRows"));
    assertEquals(List.of(), out.get("csBinaryExamples"));
    assertEquals(List.of(), out.get("csFirstCalls"));
  }

  @Test
  @DisplayName("the copy example uses the first property of the first model, unless it is an enum")
  void firstModel() {
    final CodegenModel model = new CodegenModel();
    model.classname = "Pet";
    final org.openapitools.codegen.CodegenProperty property =
        new org.openapitools.codegen.CodegenProperty();
    property.name = "Name";
    model.vars.add(property);
    final org.openapitools.codegen.model.ModelMap entry = new org.openapitools.codegen.model.ModelMap();
    entry.setModel(model);
    final Map<String, Object> data = Map.of("models", List.of(entry));
    assertEquals(List.of(Map.of("classname", "Pet", "name", "Name")), complete(data).get("csFirstModels"));
    model.isEnum = true;
    assertEquals(List.of(), complete(data).get("csFirstModels"));
  }

  @Test
  @DisplayName("a documented call lists its arguments and asks for the usings it needs")
  void callRows() {
    final CodegenOperation op = new CodegenOperation();
    op.operationId = "Upload";
    final Map<String, Object> deco = new HashMap<>();
    deco.put("signatureArgsNoServer", List.of(
        new HashMap<>(Map.of("paramName", "id", "dataType", "string")),
        new HashMap<>(Map.of("paramName", "options", "dataType", "UploadOptions", "isOptions", true))));
    op.vendorExtensions.put("decided",
        new io.github.mridang.codegen.generators.operation.DecidedOperationView(op, deco::get));
    final Map<String, Object> row = CSharpSupportingText.callRow(op, "Files", true);
    assertEquals("id, options", row.get("arguments"));
    assertEquals("Files", row.get("group"));
    assertEquals(List.of(true), row.get("modelUsings"));
    assertEquals(List.of(true), row.get("optionsUsings"));

    final Map<String, Object> data = new HashMap<>(Map.of("hasBinaryStreamOperation", true,
        "binaryStreamOperation", op, "binaryStreamGroup", Map.of("clientPropertyName", "Files")));
    assertEquals(1, ((List<?>) Objects.requireNonNull(complete(data).get("csBinaryExamples"))).size());
    data.put("hasBinaryStreamOperation", false);
    assertEquals(List.of(), complete(data).get("csBinaryExamples"));
  }
}
