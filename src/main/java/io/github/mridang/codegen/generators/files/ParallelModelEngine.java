package io.github.mridang.codegen.generators.files;

import com.samskivert.mustache.Mustache;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.openapitools.codegen.api.TemplatingExecutor;
import org.openapitools.codegen.templating.MustacheEngineAdapter;

/**
 * The upstream Mustache engine, which renders the files of all models at once when the first of them is asked for.
 *
 * <p>Upstream renders and writes one model file after another. Once every model is processed, the text of a model
 * file depends on its own data and the template alone, so the generator hands the data of every model to {@link
 * #expect}. The first request for one of them renders them all with that template on the {@link GenerationPool}; the
 * requests that follow take the finished text. Any other request goes to the upstream engine as it is.
 *
 * <p>A model that fails while the others are rendered ahead is left out, so the request for it renders it again
 * and fails where a serial run fails.
 */
public final class ParallelModelEngine extends MustacheEngineAdapter {

    private Set<Map<String, Object>> expected = identitySet();

    /** The finished texts of each template, by the identity of the data they were rendered from. */
    private final Map<String, IdentityHashMap<Map<String, Object>, String>> finished = new HashMap<>();

    /**
     * An engine with the compiler of the one it takes the place of.
     *
     * @param compiler the compiler
     */
    public ParallelModelEngine(Mustache.Compiler compiler) {
        setCompiler(compiler);
    }

    /**
     * Announces the data of the model files that are requested next. It replaces what was announced before.
     *
     * @param models the data of each file, complete by the time the first file is requested
     */
    public void expect(Collection<? extends Map<String, Object>> models) {
        finished.clear();
        expected = identitySet();
        expected.addAll(models);
    }

    @Override
    public String compileTemplate(TemplatingExecutor executor, Map<String, Object> bundle, String templateFile)
            throws IOException {
        if (!expected.contains(bundle)) {
            return super.compileTemplate(executor, bundle, templateFile);
        }
        final IdentityHashMap<Map<String, Object>, String> texts = finished.get(templateFile);
        if (texts == null) {
            // The first file is rendered here, so the template is compiled once before the workers share it.
            final String first = super.compileTemplate(executor, bundle, templateFile);
            finished.put(templateFile, renderOthers(executor, bundle, templateFile));
            return first;
        }
        final String text = texts.remove(bundle);
        return text == null ? super.compileTemplate(executor, bundle, templateFile) : text;
    }

    private IdentityHashMap<Map<String, Object>, String> renderOthers(TemplatingExecutor executor, Map<String, Object> first,
            String templateFile) {
        final List<Map<String, Object>> others = new ArrayList<>(expected);
        others.removeIf(other -> isSame(other, first));
        final List<GenerationPool.Outcome<String>> outcomes = GenerationPool.shared()
                .mapSettled(others, other -> renderOne(executor, other, templateFile));
        final IdentityHashMap<Map<String, Object>, String> texts = new IdentityHashMap<>();
        for (int i = 0; i < others.size(); i++) {
            final String text = outcomes.get(i).value();
            if (text != null) {
                texts.put(others.get(i), text);
            }
        }
        return texts;
    }

    private String renderOne(TemplatingExecutor executor, Map<String, Object> bundle, String templateFile) {
        try {
            return super.compileTemplate(executor, bundle, templateFile);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @SuppressWarnings("ReferenceEquality")
    private static boolean isSame(@Nullable Object one, Object other) {
        return one == other;
    }

    private static Set<Map<String, Object>> identitySet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }
}
