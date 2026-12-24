package io.github.mridang.codegen;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.csharp.BetterCSharpCodegen;
import io.github.mridang.codegen.generators.dart.BetterDartCodegen;
import io.github.mridang.codegen.generators.elixir.BetterElixirCodegen;
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.generators.files.GenerationThreads;
import io.github.mridang.codegen.generators.go.BetterGoCodegen;
import io.github.mridang.codegen.generators.java.BetterJavaCodegen;
import io.github.mridang.codegen.generators.kotlin.BetterKotlinCodegen;
import io.github.mridang.codegen.generators.node.BetterNodeCodegen;
import io.github.mridang.codegen.generators.php.BetterPHPCodegen;
import io.github.mridang.codegen.generators.python.BetterPythonCodegen;
import io.github.mridang.codegen.generators.ruby.BetterRubyCodegen;
import io.github.mridang.codegen.generators.rust.BetterRustCodegen;
import io.github.mridang.codegen.generators.swift.BetterSwiftCodegen;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.openapitools.codegen.CodegenConstants;
import org.openapitools.codegen.OnceWritingGenerator;
import org.openapitools.codegen.config.CodegenConfigurator;
import org.openapitools.codegen.config.CodegenConfiguratorUtils;
import org.openapitools.codegen.utils.OptionUtils;

/**
 * Generates one SDK from a document that is in memory and returns the files, for a caller that has no disk and no
 * processes, such as the WebAssembly build that runs in a browser. The files are the ones a run of the command line
 * with {@code skipFormatter=true} writes, byte for byte.
 *
 * <p>Nothing is written to the disk, no process is started and no thread is made: the formatter is always skipped
 * and every stage runs on the calling thread, whatever the options say. A document that refers to another file or
 * URL cannot be read whole, because only the document itself is in memory.
 */
public final class InMemoryGenerator {

    /** The option that turns off the validation of the document when it is {@code false}. */
    public static final String VALIDATE_SPEC = "validateSpec";

    /** The option that holds the normaliser rules, as {@code RULE=value} pairs separated by commas. */
    public static final String OPENAPI_NORMALIZER = "openapiNormalizer";

    private static final String SKIP_FORMATTER = "skipFormatter";

    private static final String RUN_SCRIPT = "RUN_SCRIPT";

    private static final String NORMALIZER_CLASS = "NORMALIZER_CLASS";

    private static final String ROOT = "/";

    private static final Pattern LEADING_SLASHES = Pattern.compile("^/+");

    /**
     * The generator of each language. A generator is named by its class: a lookup by the name of the language goes
     * through the service loader, which constructs every generator on the class path.
     */
    private static final SortedMap<String, Class<? extends AbstractBetterCodegen>> GENERATORS =
            new TreeMap<>(Map.ofEntries(
                    Map.entry("csharp", BetterCSharpCodegen.class),
                    Map.entry("dart", BetterDartCodegen.class),
                    Map.entry("elixir", BetterElixirCodegen.class),
                    Map.entry("go", BetterGoCodegen.class),
                    Map.entry("java", BetterJavaCodegen.class),
                    Map.entry("kotlin", BetterKotlinCodegen.class),
                    Map.entry("node", BetterNodeCodegen.class),
                    Map.entry("php", BetterPHPCodegen.class),
                    Map.entry("python", BetterPythonCodegen.class),
                    Map.entry("ruby", BetterRubyCodegen.class),
                    Map.entry("rust", BetterRustCodegen.class),
                    Map.entry("swift", BetterSwiftCodegen.class)));

    /** Tells the documents of runs at the same time apart. */
    private static final AtomicInteger RUNS = new AtomicInteger();

    private InMemoryGenerator() {
    }

    /**
     * The languages an SDK can be generated in.
     *
     * @return the names, in alphabetical order
     */
    public static List<String> languages() {
        return List.copyOf(GENERATORS.keySet());
    }

    /**
     * Generates the SDK of a document in one language.
     *
     * @param openApiDocument the document, in JSON or YAML
     * @param language one of {@link #languages()}
     * @param options the additional properties of the generator, such as {@code packageName}, and the two options
     *     {@link #VALIDATE_SPEC} and {@link #OPENAPI_NORMALIZER}
     * @return the content of every file by its path, which is relative and has {@code /} between its parts
     * @throws IllegalArgumentException when the language is not known
     * @throws RuntimeException when the document cannot be read or generated; the message says why
     */
    public static SortedMap<String, byte[]> generate(String openApiDocument, String language,
            Map<String, String> options) {
        return generate(openApiDocument, language, options, file -> { });
    }

    /**
     * Generates the SDK of a document in one language and tells how far it is, see
     * {@link #generate(String, String, Map)}.
     *
     * @param openApiDocument the document, in JSON or YAML
     * @param language one of {@link #languages()}
     * @param options the options
     * @param written told the path of each file rendered from a template, on the calling thread
     * @return the content of every file by its path
     * @throws IllegalArgumentException when the language is not known
     * @throws RuntimeException when the document cannot be read or generated; the message says why
     */
    public static SortedMap<String, byte[]> generate(String openApiDocument, String language,
            Map<String, String> options, Consumer<String> written) {
        final Class<? extends AbstractBetterCodegen> generator = GENERATORS.get(language);
        if (generator == null) {
            throw new IllegalArgumentException("Unknown language '" + language + "', it must be one of "
                    + String.join(", ", GENERATORS.keySet()));
        }
        GenerationRun.sizeNameCaches();
        SpecDocuments.raiseYamlCodePointLimit();
        final String location = "/in-memory-" + RUNS.incrementAndGet() + "/openapi.yaml";
        SpecDocuments.give(location, openApiDocument.getBytes(StandardCharsets.UTF_8));
        try (FileSystem files = Jimfs.newFileSystem(
                Configuration.unix().toBuilder().setWorkingDirectory(ROOT).build())) {
            GenerationPool.isolated(language, () -> GenerationPool.serially(() -> new OnceWritingGenerator(files,
                    file -> written.accept(LEADING_SLASHES.matcher(file).replaceFirst("")),
                    options.containsKey(OPENAPI_NORMALIZER))
                    .opts(configurator(location, generator.getName(), options).toClientOptInput()).generate()));
            return read(files.getPath(ROOT));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read the generated files", e);
        } finally {
            SpecDocuments.withdraw(location);
        }
    }

    private static CodegenConfigurator configurator(String location, String generator, Map<String, String> options) {
        final CodegenConfigurator configurator = new CodegenConfigurator().setGeneratorName(generator)
                .setInputSpec(location).setOutputDir(ROOT);
        options.forEach((name, value) -> {
            switch (name) {
                case CodegenConstants.TEMPLATE_DIR -> throw new IllegalArgumentException(
                        "The option templateDir names a folder, and there is no disk to read it from");
                case VALIDATE_SPEC -> configurator.setValidateSpec(Boolean.parseBoolean(value));
                case OPENAPI_NORMALIZER -> {
                    refuseRulesWithoutEffect(OptionUtils.parseCommaSeparatedTuples(value).stream()
                            .collect(Collectors.toMap(rule -> rule.getLeft().trim(), rule -> rule.getRight().trim(),
                                    (first, last) -> last)));
                    CodegenConfiguratorUtils.applyOpenapiNormalizerKvpList(List.of(value), configurator);
                }
                default -> configurator.addAdditionalProperty(name, value);
            }
        });
        configurator.addAdditionalProperty(SKIP_FORMATTER, "true");
        configurator.addAdditionalProperty(GenerationThreads.OPTION, "1");
        return configurator;
    }

    /** The rules of this project do nothing without their normaliser, and a caller here sees no log that says so. */
    private static void refuseRulesWithoutEffect(Map<String, String> rules) {
        if (rules.containsKey(RUN_SCRIPT)) {
            throw new IllegalArgumentException(
                    "The normaliser rule " + RUN_SCRIPT + " reads a script from the disk, and there is none");
        }
        final String advanced = AdvancedOpenAPINormalizer.class.getName();
        final List<String> ours =
                rules.keySet().stream().filter(AdvancedOpenAPINormalizer.RULES::contains).sorted().toList();
        if (!ours.isEmpty() && !advanced.equals(rules.get(NORMALIZER_CLASS))) {
            throw new IllegalArgumentException("The normaliser rule " + String.join(", ", ours) + " needs "
                    + NORMALIZER_CLASS + "=" + advanced + " in " + OPENAPI_NORMALIZER);
        }
    }

    private static SortedMap<String, byte[]> read(Path root) throws IOException {
        final SortedMap<String, byte[]> contents = new TreeMap<>();
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).toList();
        }
        for (Path file : files) {
            contents.put(root.relativize(file).toString(), Files.readAllBytes(file));
        }
        return contents;
    }
}
