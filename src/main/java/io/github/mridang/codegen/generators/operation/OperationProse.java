package io.github.mridang.codegen.generators.operation;

import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenParameter;

/**
 * The sentences of the generated operation documentation that say the same in every SDK (D1065). Each is
 * written once here, and a language supplies only the words it spells its own way, such as {@code nil}.
 */
public final class OperationProse {

    private OperationProse() {
    }

    /**
     * Describes the argument that selects a server of the operation.
     *
     * @param none how the language writes an absent value
     * @return the sentence
     */
    public static String server(String none) {
        return "The server to send the request to, or " + none + " for the default.";
    }

    /** Describes the argument that holds the parameters only, where the per-call settings are an argument of their own. */
    public static final String PARAMETERS = "The query, header, form and cookie parameters.";

    /** Describes that same argument on an operation that has no such parameter. */
    public static final String NO_PARAMETERS =
            "The operation has no query, header, form or cookie parameters, so pass nil.";

    /**
     * Describes the options argument.
     *
     * @param parameters whether the operation has parameters that travel in it
     * @return the sentence
     */
    public static String options(boolean parameters) {
        return "The " + (parameters ? "query, header, form and cookie parameters, and the " : "")
                + "per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.";
    }

    /**
     * Describes the options argument of a method that reads a list page by page.
     *
     * @param parameters whether the operation has parameters that travel in it
     * @return the sentence
     */
    public static String pageOptions(boolean parameters) {
        return "The " + (parameters ? "query, header, form and cookie parameters, and the " : "")
                + "per-call timeout, retry count, headers, raw query, raw body, omitted headers and retry decision, sent with every"
                + " page, and the request URL of the first page.";
    }

    /**
     * What follows the description of a parameter: whether the caller must give it, and that it is deprecated.
     *
     * @param parameter the parameter
     * @return the words in brackets, with a space before each bracket
     */
    public static String parameterNote(CodegenParameter parameter) {
        return (parameter.required ? " (required)" : " (optional)")
                + (parameter.isDeprecated ? " (deprecated)" : "");
    }

    /**
     * The summary of the method that returns the full result.
     *
     * @param summary the summary of the operation, or null when it has none
     * @param operationId the name of the method that returns the body only
     * @return the summary of the operation, and that the status code, headers and body come with it
     */
    public static String withHttpInfo(@Nullable String summary, String operationId) {
        final String text = summary == null ? "" : summary.strip();
        final String subject = text.isEmpty() ? "The " + operationId + " operation"
                : text.endsWith(".") ? text.substring(0, text.length() - 1) : text;
        return subject + ", with its status code, headers and body.";
    }
}
