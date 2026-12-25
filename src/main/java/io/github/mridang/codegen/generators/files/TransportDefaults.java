package io.github.mridang.codegen.generators.files;

/**
 * The defaults of a generated transport, decided once for the twelve SDKs. A template prints them from
 * {@code transportDefaults}, in the code and in the documentation, and never writes the number itself.
 */
public final class TransportDefaults {

    /** The key the templates read the defaults under. */
    public static final String KEY = "transportDefaults";

    private static final int MAX_RETRIES = 2;
    private static final int TIMEOUT_SECONDS = 60;
    private static final int MAX_REDIRECTS = 20;

    /** The retries after the first attempt. */
    public int maxRetries() {
        return MAX_RETRIES;
    }

    /** The request timeout and the idle timeout, in seconds. */
    public int timeoutSeconds() {
        return TIMEOUT_SECONDS;
    }

    /** The request timeout and the idle timeout, in milliseconds. */
    public String timeoutMillis() {
        return TIMEOUT_SECONDS + "000";
    }

    /** The timeout in milliseconds with the digits grouped by an underscore, for the languages that write it so. */
    public String timeoutMillisGrouped() {
        return TIMEOUT_SECONDS + "_000";
    }

    /** The redirects one call follows. */
    public int maxRedirects() {
        return MAX_REDIRECTS;
    }
}
