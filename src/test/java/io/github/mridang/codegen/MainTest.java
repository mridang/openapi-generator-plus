package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openapitools.codegen.CodegenConfig;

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
    void theTableOfOurGeneratorsHoldsTheNamesOfTheServicesFile() {
        final Set<String> registered = new TreeSet<>();
        for (CodegenConfig config : ServiceLoader.load(CodegenConfig.class)) {
            if (config.getClass().getName().startsWith("io.github.mridang.codegen.generators.")) {
                registered.add(config.getName());
            }
        }
        assertEquals(registered, new TreeSet<>(Main.OURS));
        assertEquals(12, registered.size());
    }

    @Test
    void theNameOfOurGeneratorIsKnownWithoutTheLoader() {
        final Thread thread = Thread.currentThread();
        final ClassLoader saved = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(ClassLoader.getPlatformClassLoader());
            assertTrue(Main.ours("go-plus").isPresent());
        } finally {
            thread.setContextClassLoader(saved);
        }
    }

    /** Runs the entrypoint of the image with a {@code java} that prints its arguments. */
    @Test
    void theImagePutsOurGeneratorsInFrontOfTheStockOnes(@TempDir Path root) throws IOException, InterruptedException {
        final Path java = Files.writeString(Files.createDirectories(root.resolve("bin")).resolve("java"),
                "#!/bin/sh\nprintf '%s\\n' \"$@\"\n");
        assertTrue(java.toFile().setExecutable(true));
        final Path stock = Files.createDirectories(root.resolve("modules/openapi-generator-cli/target"))
                .resolve("openapi-generator-cli.jar");
        Files.createFile(stock);
        final ProcessBuilder builder = new ProcessBuilder("bash", "etc/docker-entrypoint.sh", "generate", "-g", "go-plus")
                .redirectErrorStream(true);
        builder.environment().put("GEN_DIR", root.toString());
        builder.environment().put("PATH", root.resolve("bin") + File.pathSeparator + System.getenv("PATH"));
        final Process process = builder.start();
        final List<String> arguments = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList();
        assertEquals(0, process.waitFor(), arguments.toString());
        assertEquals("/local/codegen-plus.jar:" + stock, arguments.get(arguments.indexOf("-cp") + 1));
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
