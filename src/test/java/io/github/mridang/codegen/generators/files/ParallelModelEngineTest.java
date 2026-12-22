package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.samskivert.mustache.Mustache;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.api.TemplatingExecutor;
import org.openapitools.codegen.templating.MustacheEngineAdapter;

/** Covers the engine that renders the model files ahead of their requests. */
class ParallelModelEngineTest {

    private static final TemplatingExecutor TEMPLATES = new TemplatingExecutor() {
        @Override
        public String getFullTemplateContents(String name) {
            return name + ":{{name}}{{#fields}}[{{.}}]{{/fields}}{{#broken}}{{fail}}{{/broken}}";
        }

        @Override
        public Path getFullTemplatePath(String name) {
            return Path.of(name);
        }
    };

    private final AtomicInteger renders = new AtomicInteger();

    private Map<String, Object> model(int number) {
        final Map<String, Object> data = new HashMap<>();
        data.put("fields", List.of(number, number + 1));
        data.put("name", new Object() {
            @Override
            public String toString() {
                renders.incrementAndGet();
                return "Model" + number;
            }
        });
        return data;
    }

    @Test
    @DisplayName("the texts are the ones the upstream engine writes, and each model is rendered once")
    void rendersWhatTheUpstreamEngineRenders() throws IOException {
        final List<Map<String, Object>> models = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            models.add(model(i));
        }
        final MustacheEngineAdapter upstream = new MustacheEngineAdapter();
        final List<String> serial = new ArrayList<>();
        for (final Map<String, Object> model : models) {
            serial.add(upstream.compileTemplate(TEMPLATES, model, "model.mustache"));
        }
        renders.set(0);
        final ParallelModelEngine engine = new ParallelModelEngine(Mustache.compiler());
        engine.expect(models);
        final List<String> parallel = new ArrayList<>();
        for (final Map<String, Object> model : models) {
            parallel.add(engine.compileTemplate(TEMPLATES, model, "model.mustache"));
        }
        assertEquals(serial, parallel);
        assertEquals(models.size(), renders.get());
    }

    @Test
    @DisplayName("a second template and data that was not announced are rendered on their own")
    void rendersOtherRequests() throws IOException {
        final Map<String, Object> model = model(1);
        final ParallelModelEngine engine = new ParallelModelEngine(Mustache.compiler());
        engine.expect(List.of(model));
        assertEquals("a:Model1[1][2]", engine.compileTemplate(TEMPLATES, model, "a"));
        assertEquals("b:Model1[1][2]", engine.compileTemplate(TEMPLATES, model, "b"));
        assertEquals("a:Model1[1][2]", engine.compileTemplate(TEMPLATES, model, "a"));
        assertEquals("a:Model7[7][8]", engine.compileTemplate(TEMPLATES, model(7), "a"));
    }

    @Test
    @DisplayName("a model that fails fails at its own request and not at another")
    void aFailureBelongsToItsOwnFile() throws IOException {
        final Map<String, Object> good = model(1);
        final Map<String, Object> bad = model(2);
        bad.put("broken", true);
        bad.put("fail", new Object() {
            @Override
            public String toString() {
                throw new IllegalStateException("bad model");
            }
        });
        final ParallelModelEngine engine = new ParallelModelEngine(Mustache.compiler());
        engine.expect(List.of(good, bad));
        assertEquals("a:Model1[1][2]", engine.compileTemplate(TEMPLATES, good, "a"));
        assertThrows(IllegalStateException.class, () -> engine.compileTemplate(TEMPLATES, bad, "a"));
    }
}
