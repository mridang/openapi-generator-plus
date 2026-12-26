package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class CallLogFieldsTest {

    private final CallLogFields fields = new CallLogFields();

    @Test
    void theRecordOfACallHasTheAgreedFields() {
        assertEquals(
                List.of(
                        "operation.name", "operation.tags", "http.request.method", "server.address", "url.template",
                        "http.response.status_code", "http.client.request.duration", "http.request.attempts",
                        "http.request.body.size", "http.response.body.size", "http.response.content_type",
                        "error.type", "http.response.request_id", "trace_id"),
                fields.finishedFields());
    }

    @Test
    void theRecordOfARetrySaysWhyWhichAttemptAndHowLong() {
        assertEquals(
                List.of(
                        "operation.name", "http.request.method", "server.address", "url.template", "retry.reason",
                        "retry.attempt", "retry.delay", "http.response.status_code", "trace_id"),
                fields.retryFields());
    }

    @Test
    void noRecordNamesAFieldTwice() {
        Stream.of(fields.finishedFields(), fields.retryFields(), fields.headerFields())
                .forEach(names -> assertEquals(names.size(), new HashSet<>(names).size()));
    }

    @Test
    void noFieldIsNamedAfterACredentialAQueryOrAUser() {
        assertTrue(
                Stream.of(fields.finishedFields(), fields.retryFields(), fields.headerFields())
                        .flatMap(List::stream)
                        .noneMatch(name -> CallLogFields.FORBIDDEN.stream().anyMatch(name::contains)));
    }
}
