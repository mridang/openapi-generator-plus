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
    assertEquals(43, members);
  }

  @Test
  void writesTheTextOfTheDocumentTheWayTheLanguageSpellsIt() {
    data.put(DecidedClient.Spelling.KEY, new DecidedClient.Spelling(text -> "# " + text, text -> "//! " + text,
        (description, name) -> description.isEmpty() ? "Client for " + name : description));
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
        List.of(Map.of("nameLower", "x-key"), Map.of("nameLower", ""), Map.of("name", "X")));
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
  void theLinesOfARowStayInsideItsLineComment() {
    final Map<String, Object> row = new HashMap<>();
    row.put("heading", "a\nb");
    row.put("summary", "c\r\nd");
    row.put("value", "e\nf");
    row.put("name", "g\nh");
    final DecidedClient.Row view = DecidedClient.row(data, row);
    assertEquals("a\n// b", view.rowHeadingComment());
    assertEquals("c\n// d", view.rowSummaryComment());
    assertEquals("e\n// f", view.rowValueComment());
    assertEquals("g\n// h", view.rowNameComment());
  }

  @Test
  void theDescriptionOfARowIsADocstringWithItsStarsEscaped() {
    data.put("docText", new DocText(PythonModelDescriptor.DESCRIPTOR));
    final DecidedClient.Row view =
        DecidedClient.row(data, Map.of("description", "a * b", "serverDescription", "c * d"));
    assertEquals("a \\\\* b", view.rowDocstring());
    assertEquals("c \\\\* d", view.rowServerDocstring());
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
  void theDataOfAFileIsReadBeforeTheDataOfTheClient() {
    data.put("tagParent", "file");
    final Map<String, Object> root = new HashMap<>();
    root.put("tagParent", "root");
    root.put("homepageUrl", "https://root");
    root.put("docText", new DocText(JavaModelDescriptor.DESCRIPTOR));
    final DecidedClient view = DecidedClient.of(data, root);
    assertEquals("file", view.clientTagParentComment());
    assertEquals("https://root", view.clientHomepageXml());
  }

}
