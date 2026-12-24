package io.github.mridang.codegen.wasm;

import io.github.mridang.codegen.GenerationRun;
import io.github.mridang.codegen.InMemoryGenerator;
import io.github.mridang.codegen.LanguageOutcome;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Writes what the normal generator makes of a document in every language, for the browser test to compare the
 * WebAssembly build with. It runs in a JVM and is not a part of the image.
 */
public final class ReferenceOutput {

    private ReferenceOutput() {
    }

    /**
     * Generates every document in every language, into {@code <folder>/<name>/<language>}.
     *
     * @param args the folder to write to, then the name and the path of each document
     */
    public static void main(String[] args) {
        for (int i = 1; i < args.length; i += 2) {
            generate(args[i + 1], Path.of(args[0], args[i]));
        }
    }

    private static void generate(String document, Path root) {
        final List<GenerationRun.Job> jobs = InMemoryGenerator.languages().stream()
                .map(language -> new GenerationRun.Job(language, language + "-plus", root.resolve(language),
                        Map.of("skipFormatter", "true", "generateTests", "true", "generateExamples", "true")))
                .toList();
        for (LanguageOutcome outcome : GenerationRun.run(document, jobs,
                new GenerationRun.Options().validateSpec(false).cleanOutput(true))) {
            if (!outcome.ok()) {
                throw new IllegalStateException(outcome.name() + ": " + outcome.firstErrorLine());
            }
        }
    }
}
