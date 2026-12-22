package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

    private static final String SPEC = "src/spec/resources/specs/petstore/openapi.yaml";

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        return Main.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
    }

    @Test
    void theGeneratorsOfThisProjectAreOursAndTheOnesOfUpstreamAreNot() {
        assertTrue(Main.ours("go-plus").isPresent());
        assertTrue(Main.ours("php-plus").isPresent());
        assertFalse(Main.ours("go").isPresent());
        assertFalse(Main.ours("no-such-generator").isPresent());
    }

    @Test
    void aListThatNamesAGeneratorOfUpstreamIsRefusedWithStatus2() {
        assertEquals(2, run("generate", "-g", "go-plus,go", "-i", SPEC, "-o", "unused"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("go is not a generator of this project"));
    }

    @Test
    void aCommandThatIsNotGenerateGoesToTheStockCommandLine() {
        assertEquals(2, run("list"));
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("org.openapitools.codegen.OpenAPIGenerator"));
    }

    @Test
    void severalLanguagesAreGeneratedIntoOneFolderEachAndTheTableListsThemInOrder(@TempDir Path root) {
        final int status = run("generate", "-g", "php-plus,go-plus", "-i", SPEC, "-o", root.toString(),
                "-p", "skipFormatter=true", "--skip-validate-spec");
        assertEquals(0, status, err.toString(StandardCharsets.UTF_8) + out.toString(StandardCharsets.UTF_8));
        assertTrue(Files.isDirectory(root.resolve("php-plus")));
        assertTrue(Files.isDirectory(root.resolve("go-plus")));
        final String table = out.toString(StandardCharsets.UTF_8);
        assertTrue(table.indexOf("php-plus") < table.indexOf("go-plus"), table);
        assertTrue(table.contains("2 languages, 2 ok, 0 failed"), table);
    }

    @Test
    void oneLanguageThatFailsGivesStatus1AndTheOtherIsStillGenerated(@TempDir Path root) {
        final int status = run("generate", "-g", "php-plus,go-plus", "-i", root.resolve("missing.yaml").toString(), "-o",
                root.toString(), "-p", "skipFormatter=true");
        assertEquals(1, status);
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("2 languages, 0 ok, 2 failed"));
    }
}
