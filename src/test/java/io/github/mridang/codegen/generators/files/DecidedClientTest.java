package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import org.openapitools.codegen.CodegenModel;
import java.util.Set;
import java.util.List;
import java.util.LinkedHashMap;
import io.github.mridang.codegen.generators.python.PythonModelDescriptor;
import io.github.mridang.codegen.generators.java.JavaModelDescriptor;
import io.github.mridang.codegen.generators.model.DocText;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.samskivert.mustache.Mustache;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DecidedClientTest {

  /** The members that compute their answer; every other member hands over the value of one key. */
  private static final Set<String> COMPUTED =
      Set.of(
          "clientAppNameComment",
          "clientDescriptionComment",
          "clientDescriptionXml",
          "clientAuthorsXml",
          "clientHomepageXml",
          "clientRepositoryXml",
          "clientTagSummaryRst",
          "clientTagDescriptionRst",
          "clientTagParentRst",
          "clientTagDocsRst",
          "clientTagParentComment",
          "clientStandardImports",
          "clientExternalImports",
          "clientOwnImports",
          "clientApiKeyHeaderLiterals");

  private final Map<String, Object> data = new HashMap<>();
  private final DecidedClient client = DecidedClient.of(data);

  @Test
  void eachMemberReadsTheDecisionItIsNamedFor() throws ReflectiveOperationException {
    int members = 0;
    for (final java.lang.reflect.Method method : DecidedClient.class.getDeclaredMethods()) {
      final String name = method.getName();
      if (!name.startsWith("client") || method.getReturnType() != Object.class || COMPUTED.contains(name)) {
        continue;
      }
      final String key = Character.toLowerCase(name.charAt(6)) + name.substring(7);
      assertNull(method.invoke(client), name);
      data.put(key, name);
      assertEquals(name, method.invoke(client), name);
      members++;
    }
    assertEquals(42, members);
  }

  @Test
  void aFlagBecomesABlockOfOneItemOrNone() {
    assertEquals(List.of(), client.clientWhen().get("hasServers"));
    assertEquals(List.of(true), client.clientUnless().get("hasServers"));
    for (final Object off : new Object[] {false, ""}) {
      data.put("hasServers", off);
      assertEquals(List.of(), client.clientWhen().get("hasServers"));
      assertEquals(List.of(true), client.clientUnless().get("hasServers"));
    }
    data.put("hasServers", true);
    assertEquals(List.of(true), client.clientWhen().get("hasServers"));
    assertEquals(List.of(), client.clientUnless().get("hasServers"));
  }

  @Test
  void aTemplateReadsAFlagByItsKey() {
    data.put("decided", client);
    data.put("hasServers", true);
    assertEquals(
        "yes",
        Mustache.compiler()
            .compile("{{#decided.clientWhen.hasServers}}yes{{/decided.clientWhen.hasServers}}")
            .execute(data));
  }

  @Test
  void theDigestTextIsPrintedOnlyForAClientWithDigestAuthentication() {
    assertEquals(List.of(), client.clientDigestAuthBlocks());
    data.put("hasDigestAuth", false);
    assertEquals(List.of(), client.clientDigestAuthBlocks());
    data.put("hasDigestAuth", true);
    assertEquals(List.of(true), client.clientDigestAuthBlocks());
  }

  @Test
  void writesTheTextOfTheDocumentTheWayTheLanguageSpellsIt() {
    data.put(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(text -> "# " + text, text -> "//! " + text,
        (description, name) -> description.isEmpty() ? "Client for " + name : description,
        text -> "<" + text + ">"));
    data.put("appName", "Store");
    assertEquals("# Store", client.clientAppNameComment());
    assertEquals("Client for Store", client.clientManifestDescription());
    data.put("appDescription", "Sells pets");
    data.put("appDescriptionProse", "Sells pets.");
    assertEquals("# Sells pets.", client.clientDescriptionComment());
    assertEquals("//! Sells pets.", client.clientDescriptionModuleDoc());
    assertEquals("Sells pets", client.clientManifestDescription());
  }

  @Test
  void aLineOfTheFileHeaderIsPrintedOnlyWhenItsValueIsThere() {
    data.put(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(text -> "# " + text, text -> text,
        (description, name) -> name, text -> text));
    data.put("docText", new DocText(JavaModelDescriptor.DESCRIPTOR));
    assertEquals(List.of(), client.clientAppNameComments());
    assertEquals(List.of(), client.clientDescriptionComments());
    assertEquals(List.of(), client.clientVersionComments());
    data.put("appName", "Store");
    data.put("appDescriptionProse", "Sells pets.");
    data.put("version", "1.2.3");
    assertEquals(List.of("# Store"), client.clientAppNameComments());
    assertEquals(List.of("# Sells pets."), client.clientDescriptionComments());
    assertEquals(List.of("1.2.3"), client.clientVersionComments());
  }

  @Test
  void aTemplateSeesWhatIsDecidedAfterTheViewWasBuilt() {
    data.put("decided", client);
    data.put("hasDigestAuth", true);
    assertEquals(
        "digest",
        Mustache.compiler()
            .compile("{{#decided.clientHasDigestAuth}}digest{{/decided.clientHasDigestAuth}}")
            .execute(data));
  }

  @Test
  void theImportsOfAFileFollowTheDeclaredOrderOfTheFlagsThatAreSet() {
    final Map<String, String> declared = new LinkedHashMap<>();
    declared.put("hasIo", "io");
    declared.put("hasStrings", "strings");
    declared.put("hasTime", "time");
    data.put("standardImportFlags", declared);
    data.put("hasTime", true);
    data.put("hasIo", true);
    assertEquals(List.of("io", "time"), client.clientStandardImports());
    assertEquals(List.of(), client.clientExternalImports());
    assertEquals(List.of(), client.clientOwnImports());
  }

  @Test
  void anApiKeyHeaderWithoutALowerCaseNameIsNotListed() {
    data.put(
        "apiKeyHeaderNames",
        List.of(Map.of("nameLowerLiteral", "x-key"), Map.of("nameLowerLiteral", ""), Map.of("name", "X")));
    assertEquals(List.of("x-key"), client.clientApiKeyHeaderLiterals());
  }

  @Test
  void aRoundTripModelIsComparedByOperatorOnlyWhenItIsAnEnum() {
    final Map<String, Object> row = new HashMap<>();
    row.put("isEnum", true);
    assertTrue(DecidedClient.row(data, row).rowComparesByOperator());
    row.put("isEnum", false);
    row.put("model", new CodegenModel());
    assertFalse(DecidedClient.row(data, row).rowComparesByOperator());
  }

  @Test
  void theUrlAndDescriptionOfAServerCannotEndABlockComment() {
    data.put("docText", new DocText(JavaModelDescriptor.DESCRIPTOR));
    final DecidedClient.Row view =
        DecidedClient.row(data, Map.of("serverUrl", "https://x/*/", "serverDescription", "plain"));
    assertEquals("https://x/*\\/", view.rowUrlBlockComment());
    assertEquals("plain", view.rowDescriptionBlockComment());
  }

  @Test
  void theTextOfATagIsWrittenAsTheLanguageSpellsATagLine() {
    data.put(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(text -> text, text -> text,
        (description, name) -> description, text -> "<" + text + ">"));
    data.put("tagSummary", "s");
    data.put("tagDescription", "d");
    data.put("tagExternalDocs", Map.of("description", "e"));
    assertEquals("<s>", client.clientTagSummaryLine());
    assertEquals("<d>", client.clientTagDescriptionLine());
    assertEquals("<e>", client.clientTagDocsLine());
    data.put("tagExternalDocs",
        new io.swagger.v3.oas.models.ExternalDocumentation().description("f"));
    assertEquals("<f>", client.clientTagDocsLine());
  }

  @Test
  void theDataOfAFileIsReadBeforeTheDataOfTheClient() {
    data.put("tagParent", "file");
    final Map<String, Object> root = new HashMap<>();
    root.put("tagParent", "root");
    root.put("homepageUrl", "https://root");
    root.put("docText", new DocText(JavaModelDescriptor.DESCRIPTOR));
    root.put(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(text -> "# " + text, text -> text,
        (description, name) -> description, text -> "<" + text + ">"));
    final DecidedClient view = DecidedClient.of(data, root);
    assertEquals("# file", view.clientTagParentComment());
    assertEquals("<It belongs to the file API group.>", view.clientTagParentLine());
    assertEquals("https://root", view.clientHomepageXml());
  }

  @Test
  void theDocumentsSayHowTheDetectorFindsAPagedOperation() {
    assertEquals(
        io.github.mridang.codegen.generators.operation.PaginationDetector.documentation(),
        client.clientPagingDetection());
  }
}
