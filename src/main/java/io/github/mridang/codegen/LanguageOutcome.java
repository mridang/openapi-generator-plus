package io.github.mridang.codegen;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Locale;
import javax.annotation.Nullable;

/** How the generation of one language ended: its name, whether it worked, how long it took and why it failed. */
public final class LanguageOutcome {

    private final String name;

    private final double seconds;

    private final int files;

    @Nullable private final Throwable error;

    private LanguageOutcome(String name, double seconds, int files, @Nullable Throwable error) {
        this.name = name;
        this.seconds = seconds;
        this.files = files;
        this.error = error;
    }

    /**
     * A language that was generated.
     *
     * @param name the name of the language
     * @param seconds the wall time of the language
     * @param files the number of files it wrote
     * @return the outcome
     */
    public static LanguageOutcome success(String name, double seconds, int files) {
        return new LanguageOutcome(name, seconds, files, null);
    }

    /**
     * A language that failed.
     *
     * @param name the name of the language
     * @param seconds the wall time until it failed
     * @param error what stopped it
     * @return the outcome
     */
    public static LanguageOutcome failure(String name, double seconds, Throwable error) {
        return new LanguageOutcome(name, seconds, 0, error);
    }

    /**
     * The name of the language.
     *
     * @return the name
     */
    public String name() {
        return name;
    }

    /**
     * Whether the language was generated.
     *
     * @return true when there is no error
     */
    public boolean ok() {
        return error == null;
    }

    /**
     * The wall time of the language.
     *
     * @return the seconds
     */
    public double seconds() {
        return seconds;
    }

    /**
     * The number of files the language wrote.
     *
     * @return the count, 0 for a failure
     */
    public int files() {
        return files;
    }

    /**
     * What stopped the language.
     *
     * @return the error, null when the language was generated
     */
    @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "The outcome exists to hand the failure to the caller")
    @Nullable public Throwable error() {
        return error;
    }

    /**
     * The first line of the failure as the stack trace prints it: the first {@code Caused by} line when the error has
     * a cause, otherwise the error itself. The benchmark records this line for a language that crashed, and it is the
     * line it has always taken from the log of a run of one language.
     *
     * @return the line, or an empty string for a language that was generated
     */
    public String firstErrorLine() {
        final Throwable failure = error;
        if (failure == null) {
            return "";
        }
        final Throwable cause = failure.getCause();
        if (cause != null) {
            return firstLine("Caused by: " + cause);
        }
        return firstLine("Exception in thread \"main\" " + failure);
    }

    private static String firstLine(String text) {
        final int end = text.indexOf('\n');
        return end < 0 ? text : text.substring(0, end);
    }

    /**
     * One row of the result table.
     *
     * @return the row
     */
    public String row() {
        return String.format(Locale.ROOT, "%-9s %-6s %8.1f %7d  %s", name, ok() ? "ok" : "FAILED", seconds, files,
                ok() ? "" : firstErrorLine());
    }
}
