package org.openapitools.codegen;

import io.github.mridang.codegen.generators.AbstractBetterCodegen;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import org.openapitools.codegen.api.TemplateProcessor;
import org.openapitools.codegen.api.TemplatingEngineAdapter;

/**
 * The upstream generator, which writes the files of our languages once. Upstream writes the rendered text and
 * hands the file to {@code postProcessFile}, where a language would read it back, clean it and write it again.
 * Here the text is cleaned before it is written.
 *
 * <p>It is in the package of the class it extends because the stages of a generation are package-private there.
 * A generator that is not one of ours runs as it does upstream.
 */
public class OnceWritingGenerator extends DefaultGenerator {

    /**
     * A generator.
     *
     * @param dryRun whether nothing is written
     */
    public OnceWritingGenerator(boolean dryRun) {
        super(dryRun);
    }

    @Override
    public Generator opts(ClientOptInput opts) {
        super.opts(opts);
        final TemplateProcessor upstream = templateProcessor;
        if (config instanceof AbstractBetterCodegen && upstream instanceof TemplateManager) {
            templateProcessor = new CleaningProcessor((TemplateManager) upstream, (AbstractBetterCodegen) config);
        }
        return this;
    }

    /** Renders a template, cleans the text, and leaves the writing to the upstream processor. */
    private static final class CleaningProcessor implements TemplateProcessor {

        private final TemplateManager upstream;

        private final AbstractBetterCodegen config;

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
            final String text = config.cleanText(target.getName(), engine.compileTemplate(upstream, data, template));
            final File written = upstream.writeToFile(target.getPath(), text);
            config.wroteClean(written);
            return written;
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
