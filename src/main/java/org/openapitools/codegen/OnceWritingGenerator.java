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
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.api.TemplateProcessor;
import org.openapitools.codegen.api.TemplatingEngineAdapter;
import org.openapitools.codegen.config.GlobalSettings;
import org.openapitools.codegen.model.ModelMap;
import org.openapitools.codegen.model.OperationsMap;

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
        if (shared == null) {
            super.configureGeneratorProperties();
            return;
        }
        final CodegenConfig own = config;
        config = ConfigView.answering(own, Map.of(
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

    @Override
    public Generator opts(ClientOptInput opts) {
        super.opts(opts);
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
