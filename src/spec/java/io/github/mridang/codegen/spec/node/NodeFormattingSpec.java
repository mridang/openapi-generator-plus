package io.github.mridang.codegen.spec.node;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.mridang.codegen.spec.AbstractFormattingSpec;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Verifies that generated TypeScript code is already properly formatted according to prettier. If
 * this test fails, the Node templates need to be fixed.
 */
@SuppressWarnings("NewClassNamingConvention")
@Testcontainers
@ResourceLock("generated-node")
public class NodeFormattingSpec extends AbstractFormattingSpec implements NodeSpec {

  @Override
  protected String[] getBuildCommands() {
    return new String[] {"npx prettier --check ."};
  }

  @Override
  protected String getFileExtension() {
    return ".ts";
  }

  @Override
  protected Path getSourceRoot() {
    return tempOutputDir.resolve("src");
  }

  @Override
  protected boolean skipFileHeaderComments() {
    return true;
  }

  @Test
  void generatedCodeShouldBeProperlyFormatted() {
    ExecResult result = executeInRuntimeContainer(getBuildCommands());

    assertThat(result.isSuccess())
        .withFailMessage(
            "Generated TypeScript code is not properly formatted:\n%s", result.output())
        .isTrue();
  }

  @Test
  void pluralExamplesShouldBeAttributedToParameter() throws java.io.IOException {
    String src = java.nio.file.Files.readString(tempOutputDir.resolve("src/api/pet-api.ts"));
    assertThat(src)
        .as("node pet-api.ts should attribute plural examples to their parameter")
        .contains("@example petId: Small breed ID (A common small-breed pet identifier) - 1")
        .contains("@example petId: Large breed ID (A common large-breed pet identifier) - 42");
  }
}
