package io.github.mridang.codegen.spec.java;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.spec.AbstractFormattingSpec;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies that generated Java code is already properly formatted according to google-java-format.
 * If this test fails, the Java templates need to be fixed.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-java")
public class JavaFormattingSpec extends AbstractFormattingSpec implements JavaSpec {

  @Override
  protected String[] getBuildCommands() {
    // The generated pom pins google-java-format 1.28.0, which runs on JDK 25,
    // so Spotless checks both the main and the test sources.
    return new String[] {"mvn spotless:check -B"};
  }

  @Override
  protected String getFileExtension() {
    return ".java";
  }

  @Override
  protected Path getSourceRoot() {
    return tempOutputDir.resolve("src");
  }

  @Override
  protected boolean includeFileForInlineCommentCheck(Path file) {
    return file.toString().contains("/src/main/");
  }

  /**
   * Pattern matches '//' or '////' but NOT '///' (Java 23+ markdown doc-comments).
   * Negative lookahead at position after '//' excludes a single trailing slash.
   */
  @Override
  protected String getInlineCommentPattern() {
    return "^\\s*//(?!/[^/])";
  }

  @Override
  protected boolean skipFileHeaderComments() {
    return true;
  }

  @Test
  void generatedCodeShouldBeProperlyFormatted() {
    ExecResult result = executeInRuntimeContainer(getBuildCommands());

    assertThat(result.isSuccess())
        .withFailMessage("Generated Java code is not properly formatted:\n%s", result.output())
        .isTrue();
  }

  @Test
  void pluralExamplesShouldBeAttributedToParameter() throws java.io.IOException {
    Path api = tempOutputDir.resolve("src/main/java/com/example/petstore/api/PetApi.java");
    String src = java.nio.file.Files.readString(api);
    assertThat(src)
        .as("PetApi.java should attribute plural examples to their parameter")
        .contains("triple quotes. (required)\n   *     Example — Small breed ID (A common small-breed pet identifier): {@code 1}")
        .contains("Example — Large");
  }
}
