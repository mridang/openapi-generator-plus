package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenParameter;

class OperationProseTest {

    @Test
    void theServerSentenceTakesTheWordForAnAbsentValue() {
        assertEquals("The server to send the request to, or nil for the default.", OperationProse.server("nil"));
    }

    @Test
    void theOptionsSentenceNamesTheParametersOnlyWhenThereAreSome() {
        assertEquals(
                "The per-call timeout, retry count, headers, raw query, raw body, omitted headers, request URL and retry decision.",
                OperationProse.options(false));
        assertEquals(
                "The query, header, form and cookie parameters, and the per-call timeout, retry count, headers, raw"
                        + " query, raw body, omitted headers, request URL and retry decision.",
                OperationProse.options(true));
        assertEquals(
                "The per-call timeout, retry count, headers, raw query, raw body, omitted headers and retry decision, sent with every"
                        + " page, and the request URL of the first page.",
                OperationProse.pageOptions(false));
    }

    @Test
    void theParameterNoteSaysWhetherItIsRequiredAndDeprecated() {
        final CodegenParameter parameter = new CodegenParameter();
        assertEquals(" (optional)", OperationProse.parameterNote(parameter));
        parameter.required = true;
        parameter.isDeprecated = true;
        assertEquals(" (required) (deprecated)", OperationProse.parameterNote(parameter));
    }

    @Test
    void theFullResultIsDescribedByTheSummaryOfTheOperation() {
        assertEquals(
                "Find an item, with its status code, headers and body.",
                OperationProse.withHttpInfo("Find an item.", "findItem"));
        assertEquals(
                "Find an item, with its status code, headers and body.",
                OperationProse.withHttpInfo(" Find an item ", "findItem"));
        assertEquals(
                "The findItem operation, with its status code, headers and body.",
                OperationProse.withHttpInfo(null, "findItem"));
    }
}
