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
     * Generates every language into a folder of its name.
     *
     * @param args the document and the folder to write to
     */
    public static void main(String[] args) {
        final Path root = Path.of(args[1]);
        final List<GenerationRun.Job> jobs = InMemoryGenerator.languages().stream()
                .map(language -> new GenerationRun.Job(language, language + "-plus", root.resolve(language),
                        Map.of("skipFormatter", "true", "generateTests", "true", "generateExamples", "true")))
                .toList();
        for (LanguageOutcome outcome : GenerationRun.run(args[0], jobs,
                new GenerationRun.Options().validateSpec(false).cleanOutput(true))) {
            if (!outcome.ok()) {
                throw new IllegalStateException(outcome.name() + ": " + outcome.firstErrorLine());
            }
        }
    }
}
