package io.github.mridang.codegen;

import io.github.mridang.codegen.generators.files.GenerationPool;
import java.io.File;
import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.openapitools.codegen.ClientOptInput;
import org.openapitools.codegen.DefaultGenerator;
import org.openapitools.codegen.OnceWritingGenerator;
import org.openapitools.codegen.auth.AuthParser;
import org.openapitools.codegen.config.CodegenConfigurator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One run that generates many languages from one specification, all at the same time. Each language is one element
 * of a stream on the shared {@link GenerationPool}: it has its own generator, configurator, output folder and
 * {@code GlobalSettings}, so its output is the output of a run of that language alone. A language that fails is
 * reported and does not stop the others.
 */
public final class GenerationRun {

    private static final String NAME_CACHE_SIZE = "org.openapitools.codegen.utils.namecache.cachesize";

    private static final String NAME_CACHE_EXPIRY = "org.openapitools.codegen.utils.namecache.expireafter.seconds";

    private static final String ALLOW_UNICODE = "allowUnicodeIdentifiers";

    /** The document the configurator reads in place of the real one when the real one was read already. */
    private static final String STUB_DOCUMENT = "openapi: 3.0.3\ninfo:\n  title: stub\n  version: '1'\npaths: {}\n";

    private static final Logger LOGGER = LoggerFactory.getLogger(GenerationRun.class);

    /** Held while a language reads and resolves the document, because overlapping parses are not known to be safe. */
    private static final Object PARSE_LOCK = new Object();

    private GenerationRun() {
    }

    /** One language of a run: which generator, where its files go and how it differs from the others. */
    public static final class Job {

        private final String name;

        private final String generator;

        private final Path outputDir;

        private final Map<String, Object> additionalProperties;

        private final Consumer<CodegenConfigurator> customizer;

        @Nullable private final String configFile;

        /**
         * A language with the options it has of its own.
         *
         * @param name the name of the language, used in the result table
         * @param generator the name of its generator, such as {@code go-plus}
         * @param outputDir the folder it writes to; the run makes it absolute
         * @param additionalProperties the options of this language only
         */
        public Job(String name, String generator, Path outputDir, Map<String, Object> additionalProperties) {
            this(name, generator, outputDir, additionalProperties, configurator -> { }, null);
        }

        /**
         * A language with the options it has of its own and a step that applies the options shared by all languages.
         *
         * @param name the name of the language, used in the result table
         * @param generator the name of its generator, such as {@code go-plus}
         * @param outputDir the folder it writes to; the run makes it absolute
         * @param additionalProperties the options of this language only
         * @param customizer applied to the configurator of this language after the configuration file, so that an
         *     option given on the command line wins over the file
         * @param configFile a configuration file of this language, or null
         */
        public Job(String name, String generator, Path outputDir, Map<String, Object> additionalProperties,
                Consumer<CodegenConfigurator> customizer, @Nullable String configFile) {
            this.name = name;
            this.generator = generator;
            this.outputDir = outputDir.toAbsolutePath();
            this.additionalProperties = new HashMap<>(additionalProperties);
            this.customizer = customizer;
            this.configFile = configFile;
        }

        /**
         * The name of the language.
         *
         * @return the name
         */
        public String name() {
            return name;
        }

        /**
         * The name of the generator.
         *
         * @return the generator
         */
        public String generator() {
            return generator;
        }

        /**
         * The absolute output folder.
         *
         * @return the folder
         */
        public Path outputDir() {
            return outputDir;
        }

        /**
         * Applies the options shared by all languages to a configurator, as the run does.
         *
         * @param configurator the configurator of this language
         */
        public void customize(CodegenConfigurator configurator) {
            customizer.accept(configurator);
        }

        /**
         * The configuration file of this language.
         *
         * @return the file, or null when it has none of its own
         */
        @Nullable public String configFile() {
            return configFile;
        }

        /**
         * The options of this language.
         *
         * @return a copy of the options
         */
        public Map<String, Object> additionalProperties() {
            return new HashMap<>(additionalProperties);
        }
    }

    /** What the languages of a run have in common. */
    public static final class Options {

        @Nullable private Boolean validateSpec;

        @Nullable private String auth;

        private boolean generateMetadata = true;

        private boolean cleanOutput;

        private boolean dryRun;

        private boolean parseOnce = !"false".equals(System.getProperty("codegen.parseOnce"));

        /**
         * Sets whether the document is read one time for the whole run, each language then starting from its own
         * exact copy, or from the document itself when no other language needs it any more. It is on by default, and {@code -Dcodegen.parseOnce=false} turns it off. A document that is not
         * a local file, or that the parser has something to say about while validation is on, is always read by each
         * language, as a run of one language reads it.
         *
         * @param value true to read the document once
         * @return these options
         */
        public Options parseOnce(boolean value) {
            this.parseOnce = value;
            return this;
        }

        /**
         * Whether validation was set.
         *
         * @return true or false when set, null when the configuration decides
         */
        @Nullable public Boolean validateSpecSetting() {
            return validateSpec;
        }

        /**
         * Sets whether the document is validated.
         *
         * @param value true to validate; left unset, the configuration decides
         * @return these options
         */
        public Options validateSpec(boolean value) {
            this.validateSpec = value;
            return this;
        }

        /**
         * Sets the authorisation a document at a URL is read with, in the form of the {@code --auth} option. The
         * parser keeps no text of the document, so the run reads it again for the values the parser drops.
         *
         * @param value the encoded headers, or null for none
         * @return these options
         */
        public Options auth(@Nullable String value) {
            this.auth = value;
            return this;
        }

        /**
         * Sets whether the {@code .openapi-generator} folder is written. It is by default.
         *
         * @param value true to write it
         * @return these options
         */
        public Options generateMetadata(boolean value) {
            this.generateMetadata = value;
            return this;
        }

        /**
         * Sets whether the output folder is emptied first (all but {@code .out}).
         *
         * @param value true to empty it
         * @return these options
         */
        public Options cleanOutput(boolean value) {
            this.cleanOutput = value;
            return this;
        }

        /**
         * Sets a dry run, which writes nothing.
         *
         * @param value true for a dry run
         * @return these options
         */
        public Options dryRun(boolean value) {
            this.dryRun = value;
            return this;
        }
    }

    /**
     * Generates every language at once on the shared pool. The result is in the order of the jobs, whatever the order
     * in which the languages end.
     *
     * @param spec the path or URL of the specification
     * @param jobs the languages
     * @param options what the languages have in common
     * @return one outcome per job
     * @throws IllegalArgumentException when the options of the languages cannot share one JVM
     */
    public static List<LanguageOutcome> run(String spec, List<Job> jobs, Options options) {
        refuseMixedUnicodeIdentifiers(jobs);
        sizeNameCaches();
        SpecDocuments.remember(spec, AuthParser.parse(options.auth));
        Path stub = null;
        try {
            final OpenAPI document = options.parseOnce ? parseOnce(spec, options) : null;
            final Master master = document == null ? null : new Master(document, jobs.size());
            if (master != null) {
                stub = Files.createTempFile("codegen-stub-", ".yaml");
                Files.writeString(stub, STUB_DOCUMENT);
            }
            final Shared shared = new Shared(spec, master, stub == null ? null : stub.toString());
            return finish(jobs, GenerationPool.shared().mapSettled(jobs,
                    job -> GenerationPool.isolated(job.name(), () -> generate(shared, job, options))));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot prepare the run of " + spec, e);
        } finally {
            if (stub != null) {
                try {
                    Files.deleteIfExists(stub);
                } catch (IOException e) {
                    LOGGER.debug("Cannot delete {}", stub, e);
                }
            }
        }
    }

    private static List<LanguageOutcome> finish(List<Job> jobs,
            List<GenerationPool.Outcome<LanguageOutcome>> ended) {
        final List<LanguageOutcome> outcomes = new ArrayList<>(jobs.size());
        for (int i = 0; i < jobs.size(); i++) {
            final GenerationPool.Outcome<LanguageOutcome> outcome = ended.get(i);
            final Throwable error = outcome.error();
            if (error instanceof VirtualMachineError virtualMachineError) {
                throw virtualMachineError;
            }
            final LanguageOutcome value = outcome.value();
            outcomes.add(error == null && value != null ? value
                    : LanguageOutcome.failure(jobs.get(i).name(), 0, error == null ? new IllegalStateException("No result") : error));
        }
        return outcomes;
    }

    /**
     * The upstream name caches hold 200 names for 5 seconds, which twelve languages empty twelve times faster. A
     * cache is a pure memo of a pure function, so a larger one gives the same names. A value the caller set is kept.
     */
    static void sizeNameCaches() {
        if (System.getProperty(NAME_CACHE_SIZE) == null) {
            System.setProperty(NAME_CACHE_SIZE, "200000");
        }
        if (System.getProperty(NAME_CACHE_EXPIRY) == null) {
            System.setProperty(NAME_CACHE_EXPIRY, "600");
        }
    }

    /**
     * The upstream cache of sanitised names is shared by every language in the JVM and its key does not hold
     * {@code allowUnicodeIdentifiers}, so two languages that differ in it could read each other's names.
     *
     * @param jobs the languages of a run
     * @throws IllegalArgumentException when the value differs between two languages
     */
    static void refuseMixedUnicodeIdentifiers(List<Job> jobs) {
        final Set<String> values = new HashSet<>();
        for (Job job : jobs) {
            final Object value = job.additionalProperties.get(ALLOW_UNICODE);
            values.add(value == null ? "false" : String.valueOf(value).trim().toLowerCase(Locale.ROOT));
        }
        if (values.size() > 1) {
            throw new IllegalArgumentException(ALLOW_UNICODE + " differs between the languages of one run, and the"
                    + " upstream cache of names cannot hold both; run the languages that differ in separate runs");
        }
    }

    /** What every language of a run reads: the document, and the master copy when it was read one time. */
    private static final class Shared {

        private final String spec;

        @Nullable private final Master master;

        @Nullable private final String stub;

        Shared(String spec, @Nullable Master master, @Nullable String stub) {
            this.spec = spec;
            this.master = master;
            this.stub = stub;
        }
    }

    /**
     * The document that was read one time for a run. Every language gets a copy of it, except the last one to ask:
     * no other language reads the document after that, so the last one gets the document itself and this class lets
     * go of it. A run of one language therefore copies nothing and holds one document.
     */
    static final class Master {

        @Nullable private OpenAPI document;

        private int left;

        /**
         * The document of a run.
         *
         * @param document the document
         * @param languages how many languages will ask for it
         */
        Master(OpenAPI document, int languages) {
            this.document = document;
            this.left = languages;
        }

        /**
         * The document for the next language, which may change it. A language counts as served only when its copy is
         * complete, so nobody gets the document itself while another language still copies it, and languages that ask
         * at the same time copy at the same time. A language that fails before it asks is never counted; then the
         * others all get copies.
         *
         * @return a document no other language has
         */
        OpenAPI next() {
            final OpenAPI current;
            synchronized (this) {
                current = document;
                if (current == null) {
                    throw new IllegalStateException("Every language of the run already has its document");
                }
                if (left == 1) {
                    document = null;
                    return current;
                }
            }
            final OpenAPI copy = DocumentCopier.copy(current);
            synchronized (this) {
                left--;
            }
            return copy;
        }
    }

    /**
     * Reads the document one time the way the configurator does, so that each language can start from a copy. The
     * document is left to each language when it is not a local file (a remote one may need the authorisation the
     * language sets), when it does not parse, or when the parser has messages and validation is not off: then the
     * language reads and reports it exactly as a run of that language alone does.
     */
    @Nullable private static OpenAPI parseOnce(String spec, Options options) {
        if (!Files.isRegularFile(Path.of(spec))) {
            return null;
        }
        final ParseOptions parseOptions = new ParseOptions();
        parseOptions.setResolve(true);
        parseOptions.setResolveResponses(true);
        final SwaggerParseResult result = new OpenAPIParser().readLocation(spec, AuthParser.parse(null), parseOptions);
        final List<String> messages = result.getMessages() == null ? List.of() : result.getMessages();
        if (result.getOpenAPI() == null || (!messages.isEmpty() && !Boolean.FALSE.equals(options.validateSpec))) {
            return null;
        }
        if (!messages.isEmpty()) {
            LOGGER.warn("There were issues with the specification, but validation has been explicitly disabled: {}",
                    messages);
        }
        return result.getOpenAPI();
    }

    /** Hands the language a document of its own and points it at the real file, which it never parsed. */
    @SuppressWarnings("deprecation")
    private static void startFromMaster(ClientOptInput input, String spec, Master master) {
        input.getConfig().setInputSpec(spec);
        input.openAPI(master.next());
    }

    private static LanguageOutcome generate(Shared shared, Job job, Options options) {
        final long start = System.nanoTime();
        try {
            prepareOutput(job.outputDir, options.cleanOutput);
            final CodegenConfigurator configurator =
                    configurator(shared.stub == null ? shared.spec : shared.stub, job, options);
            final ClientOptInput input = GenerationPool.blocking(() -> {
                synchronized (PARSE_LOCK) {
                    return configurator.toClientOptInput();
                }
            });
            final Master master = shared.master;
            if (master != null) {
                startFromMaster(input, shared.spec, master);
            }
            final DefaultGenerator generator = new OnceWritingGenerator(options.dryRun);
            generator.setGenerateMetadata(options.generateMetadata);
            final List<File> written = generator.opts(input).generate();
            return LanguageOutcome.success(job.name, seconds(start), written.size());
        } catch (VirtualMachineError e) {
            throw e;
        } catch (Throwable e) {
            return LanguageOutcome.failure(job.name, seconds(start), e);
        }
    }

    private static CodegenConfigurator configurator(String spec, Job job, Options options) {
        final String configFile = job.configFile;
        final CodegenConfigurator configurator = configFile == null ? new CodegenConfigurator()
                : CodegenConfigurator.fromFile(configFile);
        job.customizer.accept(configurator);
        configurator.setGeneratorName(job.generator).setInputSpec(spec)
                .setOutputDir(job.outputDir.toString().replace("\\", "/"));
        final Boolean validate = options.validateSpec;
        if (validate != null) {
            configurator.setValidateSpec(validate);
        }
        if (configFile == null) {
            configurator.setAdditionalProperties(new HashMap<>(job.additionalProperties));
        } else {
            job.additionalProperties.forEach(configurator::addAdditionalProperty);
        }
        return configurator;
    }

    private static double seconds(long start) {
        return (System.nanoTime() - start) / 1e9;
    }

    private static void prepareOutput(Path outputDir, boolean clean) throws IOException {
        if (clean && Files.exists(outputDir)) {
            final List<Path> entries;
            try (Stream<Path> list = Files.list(outputDir)) {
                entries = list.filter(entry -> !".out".equals(String.valueOf(entry.getFileName())))
                        .collect(Collectors.toList());
            }
            for (Path entry : entries) {
                if (Files.isDirectory(entry)) {
                    deleteRecursively(entry);
                } else {
                    Files.delete(entry);
                }
            }
        }
        Files.createDirectories(outputDir);
    }

    private static void deleteRecursively(Path dir) throws IOException {
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, @Nullable IOException exc) throws IOException {
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
