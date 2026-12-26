package io.github.mridang.codegen.generators.files;

import java.util.List;
import java.util.Set;

/**
 * The words of the records that the logging call hook writes, the same in the twelve SDKs (D1123).
 * A template prints them from {@code callLog} and never writes them itself.
 *
 * <p>The record is an allow-list: a hook writes the fields named here and nothing else, so there is
 * nothing to mask. A name that the span of the OpenTelemetry hook also has (D141) is spelled the
 * same, so a log and a trace of one call are searched with the same words.
 */
public final class CallLogFields {

    /** The key the templates read the words under. */
    public static final String KEY = "callLog";

    /** Words that name what a record never holds, in any field and at any level. */
    static final Set<String> FORBIDDEN =
            Set.of("url.full", "url.query", "authorization", "cookie", "token", "secret", "password", "user");

    /**
     * The message of the one record of a call.
     *
     * @return the text
     */
    public String finishedMessage() {
        return "HTTP call finished";
    }

    /**
     * The message of the record of one retry.
     *
     * @return the text
     */
    public String retryMessage() {
        return "HTTP call will be retried";
    }

    /**
     * The message of the record of the header names.
     *
     * @return the text
     */
    public String headersMessage() {
        return "HTTP call headers";
    }

    /**
     * The operation id exactly as the specification writes it.
     *
     * @return the field name
     */
    public String operation() {
        return "operation.name";
    }

    /**
     * The tags of the operation, joined with commas; absent when it has none.
     *
     * @return the field name
     */
    public String tags() {
        return "operation.tags";
    }

    /**
     * The upper-case HTTP method.
     *
     * @return the field name
     */
    public String method() {
        return "http.request.method";
    }

    /**
     * The host of the request.
     *
     * @return the field name
     */
    public String host() {
        return "server.address";
    }

    /**
     * The path template of the operation, never the URL that was sent.
     *
     * @return the field name
     */
    public String template() {
        return "url.template";
    }

    /**
     * The status code, absent when no response arrived.
     *
     * @return the field name
     */
    public String status() {
        return "http.response.status_code";
    }

    /**
     * The time of the whole call in seconds.
     *
     * @return the field name
     */
    public String duration() {
        return "http.client.request.duration";
    }

    /**
     * The number of attempts, one more than the number of retries.
     *
     * @return the field name
     */
    public String attempts() {
        return "http.request.attempts";
    }

    /**
     * The size of the encoded request body in bytes, absent when it is not known before the send.
     *
     * @return the field name
     */
    public String requestSize() {
        return "http.request.body.size";
    }

    /**
     * The {@code Content-Length} of the response in bytes, absent when the server sent none.
     *
     * @return the field name
     */
    public String responseSize() {
        return "http.response.body.size";
    }

    /**
     * The media type of the response without its parameters.
     *
     * @return the field name
     */
    public String contentType() {
        return "http.response.content_type";
    }

    /**
     * The request id the server sent.
     *
     * @return the field name
     */
    public String requestId() {
        return "http.response.request_id";
    }

    /**
     * What went wrong, in the words of the span (D141); absent on success.
     *
     * @return the field name
     */
    public String errorType() {
        return "error.type";
    }

    /**
     * The trace id of the {@code traceparent} the call sends, absent when it sends none.
     *
     * @return the field name
     */
    public String traceId() {
        return "trace_id";
    }

    /**
     * Why an attempt is sent again: one of the four reasons below.
     *
     * @return the field name
     */
    public String retryReason() {
        return "retry.reason";
    }

    /**
     * The number of the attempt that failed.
     *
     * @return the field name
     */
    public String retryAttempt() {
        return "retry.attempt";
    }

    /**
     * The wait before the next attempt in seconds.
     *
     * @return the field name
     */
    public String retryDelay() {
        return "retry.delay";
    }

    /**
     * The names of the request headers, sorted and joined with commas.
     *
     * @return the field name
     */
    public String requestHeaderNames() {
        return "http.request.header_names";
    }

    /**
     * The names of the response headers, sorted and joined with commas.
     *
     * @return the field name
     */
    public String responseHeaderNames() {
        return "http.response.header_names";
    }

    /**
     * The reason of a retry after an attempt that ran out of time.
     *
     * @return the value
     */
    public String reasonTimeout() {
        return "timeout";
    }

    /**
     * The reason of a retry after a 429.
     *
     * @return the value
     */
    public String reasonRateLimit() {
        return "rate_limit";
    }

    /**
     * The reason of a retry after any other status.
     *
     * @return the value
     */
    public String reasonStatus() {
        return "status";
    }

    /**
     * The reason of a retry after an attempt that got no response.
     *
     * @return the value
     */
    public String reasonNetwork() {
        return "network_error";
    }

    /**
     * The fields of the record of a finished call, in the order they are written.
     *
     * @return the field names
     */
    public List<String> finishedFields() {
        return List.of(
                operation(), tags(), method(), host(), template(), status(), duration(), attempts(), requestSize(),
                responseSize(), contentType(), errorType(), requestId(), traceId());
    }

    /**
     * {@link #finishedFields()} joined with commas, for the generated tests.
     *
     * @return the text
     */
    public String finishedFieldsText() {
        return String.join(",", finishedFields());
    }

    /**
     * {@link #retryFields()} joined with commas, for the generated tests.
     *
     * @return the text
     */
    public String retryFieldsText() {
        return String.join(",", retryFields());
    }

    /**
     * The fields of the record of a retry, in the order they are written.
     *
     * @return the field names
     */
    public List<String> retryFields() {
        return List.of(
                operation(), method(), host(), template(), retryReason(), retryAttempt(), retryDelay(), status(),
                traceId());
    }

    /**
     * The fields of the record of the header names, in the order they are written.
     *
     * @return the field names
     */
    public List<String> headerFields() {
        return List.of(operation(), requestHeaderNames(), responseHeaderNames());
    }
}
