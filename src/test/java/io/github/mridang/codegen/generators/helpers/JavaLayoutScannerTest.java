package io.github.mridang.codegen.generators.helpers;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JavaLayoutScannerTest {

  @Test
  void aStringThatSpansLinesOrIsIndentedIsLayout() {
    assertEquals(
        List.of("\\n        %{name},", "    <Tag>", "\\tvalue", "a\\n", "\"\"\""),
        JavaLayoutScanner.layouts(
            "f(\"\\n        %{name},\", \"    <Tag>\", \"\\tvalue\", \"a\\n\", \"\"\"\n  \\n x\n\"\"\", \"plain\");"));
  }

  @Test
  void lineBreaksCommentMarkersPatternsAndCommentsAreNotLayout() {
    assertEquals(
        List.of(),
        JavaLayoutScanner.layouts(
            "/* \"\\n  x\" */ // \"\\n  x\"\n f('\"', \"\\n\", \"\\n/// \", \"\\n * \", \"\\\\r?\\\\n x\", \" = %{name}\");"));
  }

  @Test
  void anEntryNeedsAReasonAndAFinding(@TempDir Path root) throws IOException {
    Files.writeString(root.resolve("View.java"), "f(\"a\\n\", \"b\\n\");");
    Files.writeString(root.resolve("Tool.java"), "f(\"c\\n\");");
    assertEquals(
        List.of(
            "an entry needs a file, a literal and a reason: View.java\tb\\n",
            "a stale entry: View.java\tz\\n",
            "View.java\tb\\n"),
        JavaLayoutScanner.problems(
            root,
            List.of("# note", "View.java\ta\\n\tone reason", "Tool.java\t*\tno view", "View.java\tb\\n",
                "View.java\tz\\n\tgone")));
  }
}
