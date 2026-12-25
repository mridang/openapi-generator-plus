package io.github.mridang.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.config.CodegenConfigurator;

class GenerateArgumentsTest {

    private static final Set<String> OURS = Set.of("go-plus", "java-plus", "php-plus");

    private static final String SPEC = "src/spec/resources/specs/petstore/openapi.yaml";

    private static Optional<String> ours(String name) {
        return OURS.contains(name) ? Optional.of(name) : Optional.empty();
    }

    private static GenerateArguments parse(String... args) {
        return GenerateArguments.parse(args, GenerateArgumentsTest::ours);
    }

    @Test
    void anotherCommandGoesToTheStockCommandLine() {
        assertEquals(GenerateArguments.Kind.DELEGATE, parse("list").kind());
        assertEquals(GenerateArguments.Kind.DELEGATE, parse().kind());
        assertEquals(GenerateArguments.Kind.DELEGATE, parse("version").kind());
    }

    @Test
    void aListOfLanguagesWritesEachToAFolderOfItsOwnUnderTheOutputFolder() {
        final GenerateArguments arguments = parse("generate", "-g", "go-plus,java-plus", "-i", "spec.yaml", "-o", "out");
        assertEquals(GenerateArguments.Kind.GENERATE, arguments.kind());
        assertEquals(List.of("go-plus", "java-plus"), arguments.languages());
        assertEquals("spec.yaml", arguments.spec());
        assertEquals(Path.of("out", "go-plus").toAbsolutePath(), arguments.jobs().get(0).outputDir());
        assertEquals(Path.of("out", "java-plus").toAbsolutePath(), arguments.jobs().get(1).outputDir());
    }

    @Test
    void oneLanguageWritesToTheOutputFolderItself() {
        final GenerateArguments arguments = parse("generate", "-g", "go-plus", "-i", "spec.yaml", "-o", "out");
        assertEquals(GenerateArguments.Kind.GENERATE, arguments.kind());
        assertEquals(Path.of("out").toAbsolutePath(), arguments.jobs().get(0).outputDir());
    }

    @Test
    void theLongFormWithAnEqualsSignAndTheShortFormsReadTheSame() {
        final GenerateArguments arguments = parse("generate", "--generator-name=go-plus,php-plus", "--input-spec=s.yaml",
                "--output=o");
        assertEquals(List.of("go-plus", "php-plus"), arguments.languages());
        assertEquals("s.yaml", arguments.spec());
    }

    @Test
    void aFlagThatTakesAValueAndHasNoneIsRefused() {
        assertEquals(GenerateArguments.Kind.ERROR, parse("generate", "-g", "go-plus,php-plus", "-i").kind());
    }

    @Test
    void aGeneratorThatIsNotOursGoesToTheStockCommandForOneLanguageAndIsRefusedInAList() {
        assertEquals(GenerateArguments.Kind.DELEGATE, parse("generate", "-g", "spring", "-i", "s", "-o", "o").kind());
        final GenerateArguments many = parse("generate", "-g", "go-plus,spring", "-i", "s", "-o", "o");
        assertEquals(GenerateArguments.Kind.ERROR, many.kind());
        assertTrue(many.message().contains("spring"));
    }

    @Test
    void aFlagThisTableDoesNotKnowGoesToTheStockCommandForOneLanguageAndNamesItInAList() {
        assertEquals(GenerateArguments.Kind.DELEGATE,
                parse("generate", "-g", "go-plus", "-i", "s", "-o", "o", "--made-up", "x").kind());
        final GenerateArguments many = parse("generate", "-g", "go-plus,php-plus", "-i", "s", "-o", "o", "--made-up", "x");
        assertEquals(GenerateArguments.Kind.ERROR, many.kind());
        assertTrue(many.message().contains("--made-up"));
    }

    @Test
    void aLanguageNamedTwiceAndAListWithoutAnOutputFolderOrAnInputAreRefused() {
        assertEquals(GenerateArguments.Kind.ERROR, parse("generate", "-g", "go-plus,go-plus", "-i", "s", "-o", "o").kind());
        assertEquals(GenerateArguments.Kind.ERROR, parse("generate", "-g", "go-plus,php-plus", "-i", "s").kind());
        assertEquals(GenerateArguments.Kind.ERROR, parse("generate", "-g", "go-plus,php-plus", "-o", "o").kind());
    }

    @Test
    void noGeneratorGoesToTheStockCommandSoItSaysWhatIsMissing() {
        assertEquals(GenerateArguments.Kind.DELEGATE, parse("generate", "-i", "s", "-o", "o").kind());
    }

    @Test
    void aConfigurationFileBelongsToOneLanguageWhenItIsNamedAndToAllWhenItIsNot() {
        final GenerateArguments arguments = parse("generate", "-g", "go-plus,php-plus,java-plus", "-i", "s", "-o", "o",
                "-c", "all.yaml", "-c", "php-plus=php.yaml");
        assertEquals("all.yaml", arguments.jobs().get(0).configFile());
        assertEquals("php.yaml", arguments.jobs().get(1).configFile());
        assertEquals("all.yaml", arguments.jobs().get(2).configFile());
    }

    @Test
    void theFlagsOfTheStockCommandAreAllKnown() {
        final List<String> stock = List.of("additional-properties", "api-name-suffix", "api-package", "artifact-id",
                "artifact-version", "auth", "config", "dry-run", "enable-post-process-file", "engine", "enum-name-mappings",
                "generate-alias-as-model", "generator-name", "git-host", "git-repo-id", "git-user-id", "global-property",
                "group-id", "http-user-agent", "ignore-file-override", "import-mappings", "inline-schema-name-mappings",
                "inline-schema-options", "input-spec", "instantiation-types", "invoker-package", "language-specific-primitives",
                "library", "log-to-stderr", "minimal-update", "model-name-mappings", "model-name-prefix", "model-name-suffix",
                "model-package", "name-mappings", "openapi-generator-ignore-list", "openapi-normalizer",
                "operation-id-name-mappings", "output", "package-name", "parameter-name-mappings", "release-note",
                "remove-operation-id-prefix", "reserved-words-mappings", "schema-mappings", "server-variables",
                "skip-operation-example", "skip-overwrite", "skip-validate-spec", "strict-spec", "template-dir", "type-mappings",
                "verbose");
        assertTrue(GenerateArguments.knownFlags().containsAll(stock), "missing: " + stock.stream()
                .filter(name -> !GenerateArguments.knownFlags().contains(name)).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void theOptionsOfTheCommandLineReachTheConfiguratorOfEveryLanguage() {
        final GenerateArguments arguments = parse("generate", "-g", "go-plus,php-plus", "-i", SPEC, "-o", "o",
                "--package-name", "acme", "-p", "alpha=beta,gamma=delta", "--api-package=api");
        for (GenerationRun.Job job : arguments.jobs()) {
            final CodegenConfigurator configurator = new CodegenConfigurator().setGeneratorName(job.generator())
                    .setInputSpec(SPEC).setOutputDir("o").setValidateSpec(false);
            job.customize(configurator);
            final var settings = configurator.toContext().getGeneratorSettings();
            assertEquals("acme", settings.getPackageName());
            assertEquals("api", settings.getApiPackage());
            assertEquals("beta", settings.getAdditionalProperties().get("alpha"));
            assertEquals("delta", settings.getAdditionalProperties().get("gamma"));
        }
    }

    @Test
    void skipValidateSpecTurnsTheValidationOffForTheRun() {
        final GenerateArguments arguments = parse("generate", "-g", "go-plus", "-i", "s", "-o", "o", "--skip-validate-spec");
        assertEquals(GenerateArguments.Kind.GENERATE, arguments.kind());
        assertEquals(false, arguments.options().validateSpecSetting());
    }
}
