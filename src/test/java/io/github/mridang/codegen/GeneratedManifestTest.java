package io.github.mridang.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.OpenAPI;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceAccessMode;
import org.junit.jupiter.api.parallel.ResourceLock;

/**
 * Reads the package description back out of every generated manifest, with the rules of that manifest's format, and
 * compares it with the description of the petstore document. Go and Swift have no description in their manifest.
 */
@ResourceLock(value = "generated-csharp", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-dart", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-elixir", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-java", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-kotlin", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-node", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-php", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-python", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-ruby", mode = ResourceAccessMode.READ)
@ResourceLock(value = "generated-rust", mode = ResourceAccessMode.READ)
class GeneratedManifestTest {

  private static final Path GOLDENS = Paths.get("src/spec/resources/generated");
  private static final ObjectMapper JSON = new ObjectMapper();

  private String description;

  @BeforeEach
  void readTheDocument() {
    final OpenAPI document = new io.swagger.parser.OpenAPIParser()
        .readLocation(new File("src/spec/resources/specs/petstore/openapi.yaml").getPath(), null, null)
        .getOpenAPI();
    description = document.getInfo().getDescription().strip().replaceAll("\\s+", " ");
    assertThat(description).contains("\"quoted\"", "it's", "*/", "\"\"\"");
  }

  private static String read(String path) throws Exception {
    return Files.readString(GOLDENS.resolve(path), StandardCharsets.UTF_8);
  }

  private static String capture(String path, String pattern) throws Exception {
    final Matcher matcher = Pattern.compile(pattern, Pattern.MULTILINE | Pattern.DOTALL).matcher(read(path));
    assertThat(matcher.find()).as("a description in %s", path).isTrue();
    return matcher.group(1);
  }

  private static String xmlDescription(Path path) throws Exception {
    return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(path.toFile())
        .getElementsByTagName("description").item(0).getTextContent().strip();
  }

  @Test
  void theJsonManifestsHoldTheDescriptionOfTheDocument() throws Exception {
    assertThat(JSON.readTree(read("php/composer.json")).get("description").asText()).isEqualTo(description);
    assertThat(JSON.readTree(read("node/package.json")).get("description").asText()).isEqualTo(description);
  }

  /** A TOML basic string and a double-quoted YAML scalar spell these characters the way a JSON string does. */
  @Test
  void theTomlAndYamlManifestsHoldTheDescriptionOfTheDocument() throws Exception {
    final String line = "^description ?[=:] ?(\".*?\")$";
    for (final String path : new String[] {"python/pyproject.toml", "rust/Cargo.toml", "dart/pubspec.yaml"}) {
      assertThat(JSON.readValue(capture(path, line), String.class)).as(path).isEqualTo(description);
    }
  }

  @Test
  void theXmlManifestsHoldTheDescriptionOfTheDocument() throws Exception {
    assertThat(xmlDescription(GOLDENS.resolve("java/pom.xml"))).isEqualTo(description);
    final Path project = GOLDENS.resolve("csharp/src/PetstoreClient/PetstoreClient.csproj");
    assertThat(DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(project.toFile())
        .getElementsByTagName("Description").item(0).getTextContent().strip()).isEqualTo(description);
    assertThat(read("csharp/index.md")).contains("\n" + description + "\n");
  }

  @Test
  void theManifestsWrittenInTheirLanguageHoldTheDescriptionOfTheDocument() throws Exception {
    assertThat(capture("ruby/petstore_client.gemspec", "s\\.description = '(.*?)'$")
        .replaceAll("\\\\(['\\\\])", "$1")).isEqualTo(description);
    assertThat(capture("elixir/mix.exs", "description:\\s+\"(.*?)\",$")
        .replaceAll("\\\\([\"#\\\\])", "$1")).isEqualTo(description);
    assertThat(capture("kotlin/build.gradle.kts", "description\\.set\\(\\s*\"(.*?)\",?\\s*\\)$")
        .replaceAll("\"\\s*\\+\\s*\"", "").replaceAll("\\\\([\"$\\\\])", "$1")).isEqualTo(description);
  }
}
