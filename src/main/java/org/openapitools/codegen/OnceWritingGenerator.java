package org.openapitools.codegen;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import io.github.mridang.codegen.generators.files.FormSchemas;
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.generators.files.GenerationThreads;
import io.github.mridang.codegen.generators.files.PendingFiles;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Paths;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import org.openapitools.codegen.api.TemplateProcessor;
import org.openapitools.codegen.api.TemplatingEngineAdapter;
import org.openapitools.codegen.api.TemplatePathLocator;
import org.openapitools.codegen.config.GlobalSettings;
import org.openapitools.codegen.ignore.CodegenIgnoreProcessor;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.OperationsMap;
import org.openapitools.codegen.model.WebhooksMap;
import org.openapitools.codegen.templating.CommonTemplateContentLocator;
import org.openapitools.codegen.templating.GeneratorTemplateContentLocator;
import org.openapitools.codegen.templating.TemplateManagerOptions;
import org.openapitools.codegen.utils.SemVer;

/**
 * The upstream generator, which writes the files of our languages once. Upstream writes the rendered text and
 * hands the file to {@code postProcessFile}, where a language would read it back, clean it and write it again.
 * Here the text is cleaned before it is written, and the model and API files are rendered and written on the pool
 * while the generation goes on with the next stage or the next API ({@link PendingFiles}).
 *
 * <p>It is in the package of the class it extends because the stages of a generation are package-private there.
 * A generator that is not one of ours runs as it does upstream.
 */
public class OnceWritingGenerator extends DefaultGenerator {

    /** The processor of one of our languages, null for any other generator and for a dry run. */
    @Nullable
    private CleaningProcessor cleaning;

    /** The operations that are being built since the models were decided. */
    @Nullable
    private PreparedOperations started;

    /** Whether the run asked for one thread; every stage then runs as it does upstream. */
    private boolean serial;

    /** The document, while upstream looks at an empty one in its place, see {@link #hideDocument}. */
    @Nullable
    private OpenAPI hidden;

    /** The file system the files go into when it is not the disk. */
    @Nullable
    private FileSystem elsewhere;

    /** Told of each file that went elsewhere. */
    private Consumer<String> written = file -> { };

    /** Whether a failure of the normaliser ends the generation. */
    private boolean normalizesOrFails;

    /** The documents this language shares its first stages with other languages through, null when it runs alone. */
    @Nullable
    private final PreparedDocuments shared;

    /**
     * A generator.
     *
     * @param dryRun whether nothing is written
     */
    public OnceWritingGenerator(boolean dryRun) {
        this(dryRun, null);
    }

    /**
     * A generator of a run of several languages.
     *
     * @param dryRun whether nothing is written
     * @param shared the documents of the run; the generator then leaves the document it was given for one the
     *     normaliser and the resolver of inline schemas have been over
     */
    public OnceWritingGenerator(boolean dryRun, @Nullable PreparedDocuments shared) {
        super(dryRun);
        this.shared = shared;
    }

    /**
     * Upstream processes the options and then runs the normaliser and the resolver, if the generator says so. When the
     * languages share the two stages the generator says no, and hands over the finished document when it is asked.
     */
    @Override
    void configureGeneratorProperties() {
        if (shared == null && !normalizesOrFails) {
            super.configureGeneratorProperties();
            return;
        }
        final CodegenConfig own = config;
        config = ConfigView.answering(own, shared == null ? Map.of(
                "getUseOpenapiNormalizer", arguments -> false,
                // Asked right after the normaliser, and outside the block that catches its failures.
                "getUseInlineModelResolver", arguments -> {
                    normalizeOrFail(own);
                    return own.getUseInlineModelResolver();
                }) : Map.of(
                "getUseOpenapiNormalizer", arguments -> false,
                // Asked after the normaliser. Upstream logs a failure of the normaliser and goes on, so the document
                // is made here, where a failure ends the language.
                "getUseInlineModelResolver", arguments -> {
                    openAPI = shared.preparedFor(own);
                    // The generator reads its own document while it preprocesses the one it is given: one object.
                    own.setOpenAPI(openAPI);
                    return false;
                }));
        try {
            super.configureGeneratorProperties();
        } finally {
            config = own;
        }
        // Upstream notes the class of the generator it sees, which was the view.
        config.additionalProperties().put("generatorClass", config.getClass().getName());
    }

    /**
     * A generator that writes its files into a file system of the caller, such as one in memory, and nothing to the
     * disk. The output folder must be the root of that file system, and the language one of ours.
     *
     * @param files where the files go
     * @param written told the path of each file rendered from a template, right after it was written
     * @param normalizesOrFails whether a failure of the normaliser ends the generation. Upstream logs it and goes on
     *     with the document as it was, so a caller who asked for a rule and shows no log would not learn of it
     */
    public OnceWritingGenerator(FileSystem files, Consumer<String> written, boolean normalizesOrFails) {
        this(false, null);
        this.elsewhere = files;
        this.written = written;
        this.normalizesOrFails = normalizesOrFails;
    }

    /** Runs the normaliser as upstream does, except that a failure is thrown. */
    private void normalizeOrFail(CodegenConfig own) {
        if (!own.getUseOpenapiNormalizer()) {
            return;
        }
        if (new SemVer(openAPI.getOpenapi()).atLeast("3.1.0")) {
            own.openapiNormalizer().put("NORMALIZE_31SPEC", "true");
        }
        OpenAPINormalizer.createNormalizer(openAPI, own.openapiNormalizer()).normalize();
    }

    @Override
    public Generator opts(ClientOptInput opts) {
        super.opts(opts);
        if (elsewhere != null) {
            if (!(config instanceof AbstractBetterCodegen ours)) {
                throw new IllegalArgumentException(config.getName() + " can only write to the disk");
            }
            ours.writeInto(elsewhere);
            templateProcessor = new ElsewhereTemplates(ours, written);
            ignoreProcessor = new IgnoresNothing();
        }
        if (config instanceof AbstractBetterCodegen ours && templateProcessor instanceof TemplateManager upstream) {
            cleaning = new CleaningProcessor(upstream, ours);
            templateProcessor = cleaning;
            ours.whenProcessed(this::hideDocument);
            ours.whenModelsDecided(this::startOperations);
        }
        return this;
    }

    /**
     * Hands upstream an empty document from the end of {@code processOpenAPI} to the start of the models. All it
     * does with the document in between is to search it for the schemas only form bodies use, in a time that is
     * quadratic in their number; {@link FormSchemas} gives the same answer when the models start.
     */
    private void hideDocument() {
        hidden = openAPI;
        openAPI = new OpenAPI();
    }

    /** Starts to build the operations while the finished models are decorated. */
    private void startOperations() {
        if (!serial && openAPI.getPaths() != null && GlobalSettings.getProperty(CodegenConstants.MODELS) == null
                && cleaning != null && cleaning.config.readyForParallelBuilding()) {
            started = new PreparedOperations(cleaning.config, openAPI.getPaths());
        }
    }

    /** A run that asked for one thread runs every stage on the calling thread; any other count sizes its pool. */
    @Override
    public List<File> generate() {
        final int threads = config == null ? 0
                : GenerationThreads.resolve(config.additionalProperties().get(GenerationThreads.OPTION));
        serial = threads == 1;
        return threads == 0 ? generateAndJoin() : GenerationPool.withThreads(threads, this::generateAndJoin);
    }

    /** A stage that fails leaves files on the pool; they are waited for, so none is written after the failure. */
    private List<File> generateAndJoin() {
        try {
            return super.generate();
        } catch (RuntimeException | Error e) {
            if (cleaning != null) {
                cleaning.config.abandonPendingFiles(e);
            }
            throw e;
        }
    }

    /** The model files are complete when the models are; they are written while the operations are decided. */
    @Override
    void generateModels(List<File> files, List<ModelMap> allModels, List<String> unusedModels,
            List<ModelMap> aliasModels) {
        if (cleaning == null) {
            super.generateModels(files, allModels, unusedModels, aliasModels);
            return;
        }
        cleaning.inBackground = true;
        List<String> onlyInForms = unusedModels;
        if (hidden != null) {
            openAPI = hidden;
            hidden = null;
            onlyInForms = FormSchemas.usedOnlyInForms(openAPI);
        }
        final CodegenConfig own = config;
        if (!serial && buildsEveryModel() && cleaning.config.readyForParallelBuilding()) {
            final String skip = GlobalSettings.getProperty(CodegenConstants.SKIP_FORM_MODEL);
            final boolean leftOut = skip == null || Boolean.parseBoolean(skip);
            final PreparedModels prepared = new PreparedModels(own, openAPI, leftOut ? onlyInForms : List.of());
            config = prepared.asConfig();
            if (prepared.isComplete()) {
                cleaning.config.startFinalModels();
            }
        }
        try {
            super.generateModels(files, allModels, onlyInForms, aliasModels);
        } finally {
            config = own;
        }
        cleaning.config.startPendingFiles();
    }

    /** False when the run names the models or the APIs it wants; upstream decides then. */
    private static boolean buildsEveryModel() {
        final String named = GlobalSettings.getProperty(CodegenConstants.MODELS);
        return (named == null || named.isEmpty())
                && GlobalSettings.getProperty(CodegenConstants.APIS) == null;
    }

    /** The files of an API are written while the next API is decided; what follows waits for them all. */
    @Override
    void generateApis(List<File> files, List<OperationsMap> allOperations, List<ModelMap> allModels) {
        if (cleaning == null) {
            super.generateApis(files, allOperations, allModels);
            return;
        }
        cleaning.config.startRoundTrips(allModels);
        cleaning.startEach = true;
        cleaning.config.writeSideFilesInBackground(true);
        super.generateApis(files, allOperations, allModels);
        cleaning.config.writeSideFilesInBackground(false);
        cleaning.startEach = false;
        cleaning.inBackground = false;
        cleaning.config.finishPendingFiles();
    }

    /** Builds the operations on the pool first when the language can, then walks the paths as upstream does. */
    @Override
    public Map<String, List<CodegenOperation>> processPaths(Paths paths) {
        if (paths == null || cleaning == null || !cleaning.config.readyForParallelBuilding()) {
            return super.processPaths(paths);
        }
        final CodegenConfig own = config;
        final PreparedOperations early = started;
        started = null;
        config = (early == null ? new PreparedOperations(own, paths) : early).asConfig();
        try {
            return super.processPaths(paths);
        } finally {
            config = own;
        }
    }

    /**
     * Upstream makes the folder of every supporting file on the disk itself. A file that carries its folder in its
     * name leaves it nothing to make, and is written to the same path.
     */
    @Override
    Map<String, Object> buildSupportFileBundle(List<OperationsMap> allOperations, List<ModelMap> allModels,
            List<ModelMap> aliasModels, List<WebhooksMap> allWebhooks) {
        final Map<String, Object> bundle =
                super.buildSupportFileBundle(allOperations, allModels, aliasModels, allWebhooks);
        if (elsewhere != null) {
            config.supportingFiles().replaceAll(file -> file.getFolder().isEmpty() ? file
                    : new SupportingFile(file.getTemplateFile(), file.getFolder() + "/" + file.getDestinationFilename()));
        }
        return bundle;
    }

    /** Reads the templates as upstream does and writes the files where the language keeps its output. */
    private static final class ElsewhereTemplates extends TemplateManager {

        private final AbstractBetterCodegen config;

        private final Consumer<String> written;

        ElsewhereTemplates(AbstractBetterCodegen config, Consumer<String> written) {
            super(new TemplateManagerOptions(false, false), config.getTemplatingEngine(), new TemplatePathLocator[] {
                    new GeneratorTemplateContentLocator(config), new CommonTemplateContentLocator()});
            this.config = config;
            this.written = written;
        }

        @Override
        public File writeToFile(String filename, byte[] contents) throws IOException {
            final Path target = config.outputPath(filename);
            final Path folder = target.getParent();
            if (folder != null) {
                Files.createDirectories(folder);
            }
            Files.write(target, contents);
            written.accept(filename);
            return Path.of(filename).toFile();
        }
    }

    /** No file is ignored, because an ignore file would be on the disk. */
    private static final class IgnoresNothing extends CodegenIgnoreProcessor {

        IgnoresNothing() {
            super(new File("no-ignore-file/.openapi-generator-ignore"));
        }

        @Override
        public boolean allowsFile(File targetFile) {
            return true;
        }
    }

    /** Renders a template, cleans the text, and leaves the writing to the upstream processor. */
    private static final class CleaningProcessor implements TemplateProcessor {

        private final TemplateManager upstream;

        private final AbstractBetterCodegen config;

        /** Whether the files asked for now are written on the pool. */
        private boolean inBackground;

        /** Whether each of them is started at once, and not with the others of its stage. */
        private boolean startEach;

        CleaningProcessor(TemplateManager upstream, AbstractBetterCodegen config) {
            this.upstream = upstream;
            this.config = config;
        }

        @Override
        public File write(Map<String, Object> data, String template, File target) throws IOException {
            final TemplatingEngineAdapter engine = config.getTemplatingEngine();
            final boolean kept = config.isSkipOverwrite() && target.exists();
            if (kept || !config.isEnablePostProcessFile() || !engine.handlesFile(template)) {
                return upstream.write(data, template, target);
            }
            if (inBackground) {
                config.addPendingFile(target, () -> render(data, template, target));
                if (startEach) {
                    config.startPendingFiles();
                }
                return target;
            }
            final File written = render(data, template, target);
            config.wroteClean(written);
            return written;
        }

        private File render(Map<String, Object> data, String template, File target) throws IOException {
            final String text = config.getTemplatingEngine().compileTemplate(upstream, data, template);
            return upstream.writeToFile(target.getPath(), config.cleanText(target.getName(), text));
        }

        @Override
        public File writeToFile(String filename, byte[] contents) throws IOException {
            return upstream.writeToFile(filename, contents);
        }

        @Override
        public void ignore(Path path, String context) {
            upstream.ignore(path, context);
        }

        @Override
        public void skip(Path path, String context) {
            upstream.skip(path, context);
        }

        @Override
        public void error(Path path, String context) {
            upstream.error(path, context);
        }
    }
}
