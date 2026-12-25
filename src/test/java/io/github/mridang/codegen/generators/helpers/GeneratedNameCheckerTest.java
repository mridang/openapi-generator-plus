package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

class GeneratedNameCheckerTest {

  @SuppressWarnings("NullAway.Init") // JUnit assigns the temporary directory before any test
  @TempDir
  Path dir;

  private void write(String relative, String text) throws IOException {
    Path file = dir.resolve(relative);
    Files.createDirectories(file.getParent());
    Files.writeString(file, text);
  }

  private List<String> check(String language) throws IOException {
    return GeneratedNameChecker.check(language, "Coinc", dir);
  }

  @Test
  void aCleanJavaPackageHasNoFinding() throws IOException {
    write("a/Coinc.java", "package p.models;\npublic class Coinc {}\n");
    write("a/CoincOptions.java", "package p.options;\npublic class CoincOptions {}\n");
    assertEquals(List.of(), check("java"));
  }

  @Test
  void twoJavaFilesDeclaringOneTypeInOnePackageAreReported() throws IOException {
    write("a/CoincError.java", "package p.models;\npublic class CoincError {}\n");
    write("b/CoincError.java", "package p.models;\npublic final class CoincError {}\n");
    List<String> findings = check("java");
    assertEquals(1, findings.size(), findings.toString());
    assertTrue(findings.get(0).contains("CoincError twice in p.models"), findings.get(0));
  }

  @Test
  void aNestedJavaTypeDoesNotCollideWithATopLevelOne() throws IOException {
    write(
        "a/CoincTicket.java",
        "package p.models;\npublic class CoincTicket {\n  public enum CoincStatus {}\n}\n");
    write("a/CoincStatus.java", "package p.models;\npublic class CoincStatus {}\n");
    assertEquals(List.of(), check("java"));
  }

  @Test
  void aSwiftModuleSharesOneNamespaceAcrossFolders() throws IOException {
    write("Sources/M/Models/CoincOptions.swift", "public struct CoincOptions {}\n");
    write("Sources/M/Api/CoincOptions.swift", "public struct CoincOptions {}\n");
    List<String> findings = check("swift");
    assertEquals(2, findings.size(), findings.toString());
    assertTrue(findings.stream().anyMatch(f -> f.contains("one name")), findings.toString());
    assertTrue(findings.stream().anyMatch(f -> f.contains("CoincOptions twice")), findings.toString());
  }

  @Test
  void aNodeExportBarrelReportsTwoExportsOfOneName() throws IOException {
    write("src/models/a.ts", "export type CoincPetFoodType = string;\n");
    write("src/models/b.ts", "export class CoincPetFoodType {}\n");
    List<String> findings = check("node");
    assertEquals(1, findings.size(), findings.toString());
  }

  @Test
  void aNodeConstAndTypeOfOneNameInOneFileAreMerged() throws IOException {
    write(
        "src/models/a.ts",
        "export const CoincStatus = {} as const;\nexport type CoincStatus = string;\n");
    assertEquals(List.of(), check("node"));
  }

  @Test
  void aGoDotImportMergesTheScopeOfTheImportedPackage() throws IOException {
    write("pkg/errors.go", "package sdk\n\nimport . \"sdk/pkg/models\"\n\ntype CoincBlockedError struct{}\n");
    write("pkg/models/coinc_blocked_error.go", "package models\n\ntype CoincBlockedError struct{}\n");
    List<String> findings = check("go");
    assertEquals(1, findings.size(), findings.toString());
    assertTrue(findings.get(0).contains("dot-imported"), findings.get(0));
  }

  @Test
  void aGoPackageWithoutADotImportMayRepeatANameOfAnotherPackage() throws IOException {
    write("pkg/errors/e.go", "package errors\n\ntype CoincBlockedError struct{}\n");
    write("pkg/models/m.go", "package models\n\ntype CoincBlockedError struct{}\n");
    assertEquals(List.of(), check("go"));
  }

  @Test
  void aPythonDirectoryIsOneNamespaceAndAnAliasTakesPartInIt() throws IOException {
    write("pkg/models/a.py", "class CoincPetFoodType:\n    pass\n");
    write("pkg/models/b.py", "CoincPetFoodType = Union[int, str]\n");
    List<String> findings = check("python");
    assertEquals(1, findings.size(), findings.toString());
  }

  @Test
  void aUsedNameThatNothingDeclaresIsReported() throws IOException {
    write("a/Use.java", "package p;\nclass Use {\n  CoincMissing field;\n}\n");
    List<String> findings = check("java");
    assertEquals(1, findings.size(), findings.toString());
    assertTrue(findings.get(0).contains("CoincMissing"), findings.get(0));
  }

  @Test
  void aNameWrittenOnlyInACommentIsNotAUse() throws IOException {
    write("a/Use.java", "package p;\n// see CoincMissing\n/**\n * CoincMissing\n */\nclass Use {}\n");
    assertEquals(List.of(), check("java"));
  }

  @Test
  void aCsharpMemberOfThatNameDeclaresIt() throws IOException {
    write(
        "a/Api.cs",
        """
        namespace N;
        public class Api {
          public Task CoincCheckAsync() => null;
        }
        public class Use { void F() { CoincCheckAsync(); } }
        """);
    assertEquals(List.of(), check("csharp"));
  }

  @Test
  void anElixirModuleIsComparedByItsFullName() throws IOException {
    write("lib/a.ex", "defmodule S.Models.CoincBox do\n  defmodule Item do\n  end\nend\n");
    write("lib/b.ex", "defmodule S.Api.CoincBox do\nend\n");
    assertEquals(List.of(), check("elixir"));
  }

  @Test
  void everyLanguageOfTheMatrixIsKnown() {
    assertEquals(12, GeneratedNameChecker.languages().size());
  }

  /**
   * Reads the snapshot that {@code SNAPSHOT_DIR=<dir> etc/benchmarks/run.sh matrix32 snapshot}
   * wrote and reports every language's findings. It fails while any language has a finding, so it
   * runs only when {@code -Dmatrix.snapshot=<dir>/matrix32} is given.
   */
  @Test
  @EnabledIfSystemProperty(named = "matrix.snapshot", matches = ".+")
  void theMatrixSnapshotHasNoDuplicateAndNoUndeclaredName() throws IOException {
    Path root = Path.of(System.getProperty("matrix.snapshot"));
    List<String> all = new ArrayList<>();
    for (String language : GeneratedNameChecker.languages()) {
      Path sdk = root.resolve(language);
      if (Files.isDirectory(sdk)) {
        all.addAll(GeneratedNameChecker.check(language, "Coinc", sdk));
      } else {
        all.add(language + " produced no output in " + root);
      }
    }
    assertTrue(all.isEmpty(), "\n" + String.join("\n", all));
  }
}
