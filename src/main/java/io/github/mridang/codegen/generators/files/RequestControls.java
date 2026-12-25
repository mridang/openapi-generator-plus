package io.github.mridang.codegen.generators.files;

/**
 * The words that the request controls of a call share in the twelve SDKs: the attempt number header
 * (D962), the URL of one call (D966) and the media type of a refused compressed body (D963). A
 * template prints them from {@code requestControls} and never writes them itself.
 */
public final class RequestControls {

    /** The key the templates read the words under. */
    public static final String KEY = "requestControls";

    /** The refusal of a {@code requestUrl} that is not an absolute http or https URL. */
    public static final String REQUEST_URL_MESSAGE = "requestUrl must be an absolute http or https URL";

    private static final int UNSUPPORTED_MEDIA_TYPE = 415;

    /**
     * The header name that the documentation uses for the attempt number.
     *
     * @return the name
     */
    public String exampleAttemptHeader() {
        return "X-Attempt-Number";
    }

    /**
     * The text of the refusal of a {@code requestUrl}, the same in every SDK.
     *
     * @return the text
     */
    public String requestUrlMessage() {
        return REQUEST_URL_MESSAGE;
    }

    /**
     * The status after which a compressed request body is sent once more as it is.
     *
     * @return the status code
     */
    public int plainBodyStatus() {
        return UNSUPPORTED_MEDIA_TYPE;
    }
}
