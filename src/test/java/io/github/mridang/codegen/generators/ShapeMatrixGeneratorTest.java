package io.github.mridang.codegen.generators;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShapeMatrixGeneratorTest {

  @Test
  void theMatrixParsesWithoutErrorsAndKeepsEveryContainerDepth(@TempDir Path dir)
      throws IOException {
    Path spec = dir.resolve("matrix.json");
    ShapeMatrixGenerator.main(new String[] {spec.toString()});
    ParseOptions options = new ParseOptions();
    options.setResolve(false);
    SwaggerParseResult result = new OpenAPIV3Parser().readLocation(spec.toString(), null, options);
    assertTrue(result.getMessages().isEmpty(), "parser messages: " + result.getMessages());
    OpenAPI openAPI = result.getOpenAPI();
    assertEquals("Shape Matrix API", openAPI.getInfo().getTitle());
    assertTrue(openAPI.getComponents().getSchemas().containsKey("ShapeString_MMM"));
    assertTrue(openAPI.getComponents().getSchemas().size() > 300);
    assertTrue(openAPI.getComponents().getSchemas().size() < 600);
  }

  @Test
  void everyReservedWordOfTheTwelveLanguagesIsAPropertyName(@TempDir Path dir) throws IOException {
    java.util.Set<String> words = ShapeMatrixGenerator.reservedWords();
    assertTrue(words.contains("class"));
    assertTrue(words.contains("select"));
    String json = Files.readString(writeMatrix(dir));
    for (String word : words) {
      assertTrue(json.contains("\"" + word + "\""), "missing reserved word " + word);
    }
  }

  @Test
  void theDocTextCarriesTheCharactersThatBreakEscaping() {
    assertTrue(ShapeMatrixGenerator.DOC.contains("*/"));
    assertTrue(ShapeMatrixGenerator.DOC.contains("`"));
    assertFalse(ShapeMatrixGenerator.DOC.isEmpty());
  }

  private static Path writeMatrix(Path dir) throws IOException {
    Path spec = dir.resolve("matrix.json");
    ShapeMatrixGenerator.main(new String[] {spec.toString()});
    return spec;
  }
}
