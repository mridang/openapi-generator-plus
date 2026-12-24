package org.openapitools.codegen;

import io.github.mridang.codegen.DocumentCopier;
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.swagger.v3.oas.models.OpenAPI;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import org.openapitools.codegen.utils.ModelUtils;
import org.openapitools.codegen.utils.SemVer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The document of a run of several languages after the two stages that do not depend on the language: the normaliser
 * and the resolver of inline schemas. The first language that asks runs them, on a copy of the document, and every
 * language starts from its own copy of the result.
 *
 * <p>What the two stages do is decided by the options of the normaliser and of the resolver alone. Languages whose
 * options are equal share one result, and a language with options of its own gets a result of its own.
 *
 * <p>It is in the package of the upstream generator because the resolver is package-private there.
 */
public final class PreparedDocuments {

    private static final Logger LOGGER = LoggerFactory.getLogger(PreparedDocuments.class);

    private final OpenAPI parsed;

    private final Map<Options, FutureTask<OpenAPI>> prepared = new ConcurrentHashMap<>();

    /**
     * The documents of a run.
     *
     * @param parsed the document as the parser left it; it is only read
     */
    public PreparedDocuments(OpenAPI parsed) {
        this.parsed = parsed;
    }

    /** What the two stages read from a generator, and through {@link ModelUtils} from the settings of its thread. */
    private record Options(boolean normalizes, Map<String, String> normalizer, boolean resolvesInline,
            Map<String, String> inlineNames, Map<String, String> inlineOptions, boolean closesObjects,
            boolean modelsAliases) {

        static Options of(CodegenConfig config) {
            return new Options(config.getUseOpenapiNormalizer(), new HashMap<>(config.openapiNormalizer()),
                    config.getUseInlineModelResolver(), new HashMap<>(config.inlineSchemaNameMapping()),
                    new HashMap<>(config.inlineSchemaOption()),
                    ModelUtils.isDisallowAdditionalPropertiesIfNotPresent(), ModelUtils.isGenerateAliasAsModel());
        }
    }

    /**
     * The document a language goes on with, prepared with its options.
     *
     * @param config the generator, with its options processed
     * @return a document no other language has
     */
    OpenAPI preparedFor(CodegenConfig config) {
        final Options options = Options.of(config);
        final FutureTask<OpenAPI> mine = new FutureTask<>(() -> prepare(DocumentCopier.copy(parsed), options));
        final FutureTask<OpenAPI> first = prepared.putIfAbsent(options, mine);
        if (first == null) {
            mine.run();
        }
        return DocumentCopier.copy(resultOf(first == null ? mine : first));
    }

    /** Waits for the language that prepares the document. Its failure is the failure of each that shares it. */
    private static OpenAPI resultOf(FutureTask<OpenAPI> preparing) {
        return GenerationPool.blocking(() -> {
            try {
                return preparing.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while another language prepares the document", e);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof RuntimeException failure) {
                    throw failure;
                }
                throw new IllegalStateException("The document could not be prepared", e.getCause());
            }
        });
    }

    /** The two stages as upstream runs them in {@code configureGeneratorProperties}, a failed normaliser included. */
    private static OpenAPI prepare(OpenAPI document, Options options) {
        if (options.normalizes()) {
            try {
                final Map<String, String> rules = new HashMap<>(options.normalizer());
                if (new SemVer(document.getOpenapi()).atLeast("3.1.0")) {
                    rules.put("NORMALIZE_31SPEC", "true");
                }
                OpenAPINormalizer.createNormalizer(document, rules).normalize();
            } catch (Exception e) {
                LOGGER.error("An exception occurred in OpenAPI Normalizer.", e);
            }
        }
        if (options.resolvesInline()) {
            final InlineModelResolver resolver = new InlineModelResolver();
            resolver.setInlineSchemaNameMapping(options.inlineNames());
            resolver.setInlineSchemaOptions(options.inlineOptions());
            resolver.flatten(document);
        }
        return document;
    }
}
