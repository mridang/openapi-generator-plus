package io.github.mridang.codegen;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.parser.OpenAPIParser;
import io.swagger.v3.parser.core.models.ParseOptions;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PerParseDereferencer31Test {

    @Test
    @DisplayName("documents read at the same time keep their own paths")
    void documentsReadAtTheSameTimeKeepTheirOwnPaths() throws Exception {
        final ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            final List<Callable<String>> reads = new ArrayList<>();
            final List<String> expected = new ArrayList<>();
            for (int i = 0; i < 400; i++) {
                final String path = "/doc" + (i % 2);
                final String document = document(path);
                expected.add(path);
                reads.add(() -> {
                    final ParseOptions options = new ParseOptions();
                    options.setResolve(true);
                    return String.join(
                            ",",
                            new OpenAPIParser()
                                    .readContents(document, null, options)
                                    .getOpenAPI()
                                    .getPaths()
                                    .keySet());
                });
            }
            final List<String> actual = new ArrayList<>();
            for (final Future<String> read : pool.invokeAll(reads)) {
                actual.add(read.get());
            }
            assertThat(actual).isEqualTo(expected);
        } finally {
            pool.shutdown();
        }
    }

    private static String document(final String path) {
        final StringBuilder yaml = new StringBuilder("openapi: 3.1.0\ninfo:\n  title: T\n  version: '1'\n");
        yaml.append("paths:\n  ")
                .append(path)
                .append(":\n    get:\n      responses:\n        '200':\n          description: ok\n");
        yaml.append("components:\n  schemas:\n");
        for (int i = 0; i < 100; i++) {
            yaml.append("    S").append(i)
                    .append(":\n      type: object\n      properties:\n        next:\n")
                    .append("          $ref: '#/components/schemas/S").append((i + 1) % 100).append("'\n");
        }
        return yaml.toString();
    }
}
