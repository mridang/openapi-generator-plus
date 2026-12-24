package io.github.mridang.codegen.generators;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The one decision of how a caller sends a field or an endpoint the document does not describe
 * (D405).
 *
 * <p>Every SDK takes a {@code rawBody} on the per-call options of an operation and has a {@code
 * request} method on the client. The methods that may be sent, the three refusals with their texts
 * and the operation id the call hook sees are written here once, and every language's templates
 * and runtime read them from the template context, so the twelve SDKs cannot drift.
 */
public final class UndocumentedRequests {

    /** The HTTP methods that {@code request} accepts, upper-case. */
    public static final List<String> METHODS =
            List.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE");

    /** The operation id that the call hook sees for a {@code request} call. */
    public static final String HOOK_OPERATION_ID = "request";

    /** The refusal of a {@code rawBody} on an operation whose body is not a JSON object. */
    public static final String RAW_BODY_MESSAGE = "rawBody can only be added to a JSON object body";

    /** The refusal of a path that is neither absolute nor starts with a slash. */
    public static final String PATH_MESSAGE = "The path must start with '/' or be an absolute URL";

    /** The text before the method in the refusal of an unknown method. */
    public static final String METHOD_MESSAGE_PREFIX = "Unsupported HTTP method '";

    /** The key under which the template context holds {@link #templateValues()}. */
    public static final String KEY = "undocumented";

    private UndocumentedRequests() {}

    /**
     * Whether a method is one that {@code request} accepts.
     *
     * @param method the method as the caller wrote it, in any case
     * @return true for a method of {@link #METHODS}
     */
    public static boolean isMethod(final String method) {
        return METHODS.contains(method.toUpperCase(Locale.ROOT));
    }

    /**
     * The refusal of an unknown method.
     *
     * @param method the method as the caller wrote it
     * @return the text, which names the method
     */
    public static String methodMessage(final String method) {
        return METHOD_MESSAGE_PREFIX + method + "'";
    }

    /**
     * Whether a path is one that {@code request} accepts.
     *
     * @param path the path as the caller wrote it
     * @return true when it starts with a slash or is an absolute http or https URL
     */
    public static boolean isPath(final String path) {
        return path.startsWith("/") || path.startsWith("http://") || path.startsWith("https://");
    }

    /**
     * The text of a refusal in the lower case that Go error strings use.
     *
     * @param message one of the refusal texts
     * @return the text with its first letter in lower case
     */
    public static String lowerFirst(final String message) {
        return message.isEmpty() ? message : message.substring(0, 1).toLowerCase(Locale.ROOT) + message.substring(1);
    }

    /**
     * The methods as quoted, comma separated literals, for a list in source code.
     *
     * @return {@code "GET", "HEAD", ...}
     */
    public static String quotedMethodList() {
        return METHODS.stream().map(m -> "\"" + m + "\"").collect(java.util.stream.Collectors.joining(", "));
    }

    /**
     * The values the templates read, as {@code undocumented.*}.
     *
     * @return the methods, the refusals and the hook operation id
     */
    public static Map<String, Object> templateValues() {
        return Map.of(
                "methods", METHODS,
                "methodList", String.join(", ", METHODS),
                "quotedMethodList", quotedMethodList(),
                "hookOperationId", HOOK_OPERATION_ID,
                "rawBodyMessage", RAW_BODY_MESSAGE,
                "rawBodyMessageLower", lowerFirst(RAW_BODY_MESSAGE),
                "pathMessage", PATH_MESSAGE,
                "pathMessageLower", lowerFirst(PATH_MESSAGE),
                "methodMessagePrefix", METHOD_MESSAGE_PREFIX,
                "methodMessagePrefixLower", lowerFirst(METHOD_MESSAGE_PREFIX));
    }
}
