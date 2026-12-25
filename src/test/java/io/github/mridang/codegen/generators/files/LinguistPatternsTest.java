package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LinguistPatternsTest {

  @Test
  void aFolderIsMatchedAtAnyDepthRelativeToTheRootOfTheSdk() {
    assertEquals(
        "src/main/java/com/example/api/**",
        LinguistPatterns.everythingIn(
            "out/sdk", Path.of("out", "sdk", "src", "main", "java", "com", "example", "api").toString()));
  }

  @Test
  void aGlobMatchesTheFilesDirectlyInAFolder() {
    assertEquals(
        "pkg/*_api.go",
        LinguistPatterns.filesIn("out/sdk", Path.of("out", "sdk", "pkg").toString(), "*_api.go"));
  }

  @Test
  void aRootThatIsWrittenWithATrailingSlashGivesTheSamePattern() {
    assertEquals("src/api/**", LinguistPatterns.everythingIn("out/sdk/", "out/sdk/src/api"));
  }
}
