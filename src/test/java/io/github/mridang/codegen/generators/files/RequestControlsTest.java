package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RequestControlsTest {

    @Test
    void theWordsOfTheRequestControlsReadAsDecided() {
        final RequestControls controls = new RequestControls();
        assertEquals("X-Attempt-Number", controls.exampleAttemptHeader());
        assertEquals("requestUrl must be an absolute http or https URL", controls.requestUrlMessage());
        assertEquals(415, controls.plainBodyStatus());
    }
}
