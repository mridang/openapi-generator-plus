package io.github.mridang.codegen.generators.files;

import javax.annotation.Nullable;

/**
 * The number of threads the generator may use for the work that is independent per file. The option
 * {@code generationThreads} wins, then the system property {@code codegen.threads}, then the number of
 * available processors. 1 gives the old one-after-another behaviour.
 */
public final class GenerationThreads {

    /** The name of the generator option. */
    public static final String OPTION = "generationThreads";

    /** The name of the system property used when the option is not set. */
    public static final String PROPERTY = "codegen.threads";

    /** The name of the system property that says how many languages of one run are generated at the same time. */
    public static final String LANGUAGES_PROPERTY = "codegen.languages";

    private static final int DEFAULT_LANGUAGES = 2;

    private GenerationThreads() {
    }

    /**
     * How many languages of one run may be under way together. Every language holds the whole model and
     * operation graph of the document until it ends, so the number of languages at once, and not the number of
     * languages, sets the peak of the heap. The system property {@code codegen.languages} wins; without it the
     * answer is two, or the number of threads when that is smaller.
     *
     * @return a count of 1 or more
     * @throws IllegalArgumentException when the property is not a whole number of 1 or more
     */
    public static int languagesAtOnce() {
        final String text = System.getProperty(LANGUAGES_PROPERTY);
        if (text == null || text.isBlank()) {
            return Math.min(DEFAULT_LANGUAGES, resolve(null));
        }
        final int count;
        try {
            count = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    LANGUAGES_PROPERTY + " must be a whole number of 1 or more, not '" + text + "'", e);
        }
        if (count < 1) {
            throw new IllegalArgumentException(
                    LANGUAGES_PROPERTY + " must be a whole number of 1 or more, not '" + text + "'");
        }
        return count;
    }

    /**
     * Resolves the thread count.
     *
     * @param option the value of the {@code generationThreads} option, or null when it is not set
     * @return a count of 1 or more
     * @throws IllegalArgumentException when a value is not a whole number of 1 or more
     */
    public static int resolve(@Nullable Object option) {
        final String text = option != null && !String.valueOf(option).isBlank()
                ? String.valueOf(option) : System.getProperty(PROPERTY);
        if (text == null || text.isBlank()) {
            return Runtime.getRuntime().availableProcessors();
        }
        final int count;
        try {
            count = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("generationThreads must be a whole number of 1 or more, not '" + text + "'", e);
        }
        if (count < 1) {
            throw new IllegalArgumentException("generationThreads must be a whole number of 1 or more, not '" + text + "'");
        }
        return count;
    }
}
