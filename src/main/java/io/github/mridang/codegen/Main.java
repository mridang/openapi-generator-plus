package io.github.mridang.codegen;

import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;
import org.openapitools.codegen.CodegenConfig;
import org.openapitools.codegen.CodegenConfigLoader;
import org.openapitools.codegen.config.GlobalSettings;

/**
 * The entry point of the generator. It takes the arguments of the stock {@code generate} command, with a comma list
 * of languages in {@code -g} and then a parent folder in {@code -o}, and generates all the languages at the same
 * time on one pool, each into {@code <o>/<language>}. It reads and writes what a run of each language alone does.
 *
 * <p>Everything it does not own goes to the stock command line, unchanged: another command, a generator of upstream,
 * and, for one language, a flag it does not know.
 */
public final class Main {

    private static final String STOCK = "org.openapitools.codegen.OpenAPIGenerator";

    private static final String OURS = "io.github.mridang.codegen.generators.";

    private Main() {
    }

    /**
     * Runs the command and exits with its status: 0 when every language was generated, 1 when one failed, 2 for
     * arguments that cannot be run.
     *
     * @param args the arguments
     */
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    /**
     * Runs the command and returns its status instead of exiting.
     *
     * @param args the arguments
     * @param out where the result table goes
     * @param err where a refusal goes
     * @return the status
     */
    static int run(String[] args, PrintStream out, PrintStream err) {
        final GenerateArguments arguments = GenerateArguments.parse(args, Main::ours);
        switch (arguments.kind()) {
            case DELEGATE:
                return delegate(args, err);
            case ERROR:
                err.println(arguments.message());
                return 2;
            default:
                return generate(arguments, out, err);
        }
    }

    private static int generate(GenerateArguments arguments, PrintStream out, PrintStream err) {
        final long start = System.nanoTime();
        final List<LanguageOutcome> outcomes;
        try {
            outcomes = GenerationRun.run(String.valueOf(arguments.spec()), arguments.jobs(), arguments.options());
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return 2;
        }
        out.println(String.format("%-9s %-6s %8s %7s  %s", "language", "result", "seconds", "files", "error"));
        int failed = 0;
        for (LanguageOutcome outcome : outcomes) {
            out.println(outcome.row());
            if (!outcome.ok()) {
                failed++;
            }
        }
        out.println(String.format("%d languages, %d ok, %d failed, %.1f s", outcomes.size(), outcomes.size() - failed,
                failed, (System.nanoTime() - start) / 1e9));
        return failed == 0 ? 0 : 1;
    }

    /** The generator of this project that serves a name, or nothing when the name is not one of ours. */
    static Optional<String> ours(String name) {
        try {
            final CodegenConfig config = CodegenConfigLoader.forName(name);
            return config.getClass().getName().startsWith(OURS) ? Optional.of(name) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        } finally {
            GlobalSettings.reset();
        }
    }

    private static int delegate(String[] args, PrintStream err) {
        try {
            final Method main = Class.forName(STOCK).getMethod("main", String[].class);
            main.invoke(null, (Object) args);
            return 0;
        } catch (ClassNotFoundException e) {
            err.println("This command needs the stock openapi-generator command line (" + STOCK
                    + ") on the class path.");
            return 2;
        } catch (InvocationTargetException e) {
            final Throwable cause = e.getCause();
            err.println(cause == null ? e.toString() : cause.toString());
            return 1;
        } catch (ReflectiveOperationException e) {
            err.println("Cannot start " + STOCK + ": " + e);
            return 2;
        }
    }
}
