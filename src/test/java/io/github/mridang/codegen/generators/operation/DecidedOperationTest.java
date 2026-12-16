package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.mridang.codegen.generators.operation.DecidedOperation.Http;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.CodegenOperation;
import java.util.Map;
import java.util.Set;

class DecidedOperationTest {

    private static Http http(String method) {
        return new Http(method, "/", false);
    }

    @Test
    void readMethodsAndQueryAreSafeAndIdempotent() {
        for (String method : List.of("GET", "HEAD", "OPTIONS", "TRACE", "QUERY", "query")) {
            assertTrue(http(method).safe(), method);
            assertTrue(http(method).idempotent(), method);
        }
    }

    @Test
    void putAndDeleteAreIdempotentAndNotSafe() {
        for (String method : List.of("PUT", "DELETE")) {
            assertFalse(http(method).safe(), method);
            assertTrue(http(method).idempotent(), method);
        }
    }

    @Test
    void anyOtherMethodIsNeither() {
        for (String method : List.of("POST", "PATCH", "PURGE")) {
            assertFalse(http(method).safe(), method);
            assertFalse(http(method).idempotent(), method);
        }
        assertFalse(new Http(null, null, false).safe());
        assertFalse(new Http(null, null, false).idempotent());
    }

    @Test
    void theListsATransportPrintsAreSorted() {
        assertEquals(List.of("GET", "HEAD", "OPTIONS", "QUERY", "TRACE"), Http.safeMethods());
        assertEquals(List.of("DELETE", "GET", "HEAD", "OPTIONS", "PUT", "QUERY", "TRACE"), Http.idempotentMethods());
    }

    @Test
    void theTypeNamesOfAnOperationShareOneStem() {
        DecidedOperation decided = new DecidedOperation(
                "get_pet", "GetPet", http("GET"), new DecidedOperation.Docs(null, null, null));
        assertEquals("GetPetOptions", decided.optionsClassName());
        assertEquals("GetPetServer", decided.serverClassName());
        assertEquals("GetPetApi", decided.apiClassName());
    }

    @Test
    void theBodyStreamAndPagingAreKeptWhenTheSignatureAndModelsFollow() {
        CodegenOperation op = new CodegenOperation();
        DecidedBody body = DecidedBody.of(op, "application/json");
        DecidedStream stream = DecidedStream.of(op, body);
        DecidedPagination paged = new DecidedPagination(Map.of("style", "token"));
        DecidedOperation decided = new DecidedOperation(
                        "get_pet", "GetPet", http("GET"), new DecidedOperation.Docs(null, null, null))
                .withStream(body, stream)
                .withPagination(paged)
                .withSignature(List.of(), null)
                .withModels(Set.of("Pet"));
        assertSame(body, decided.body());
        assertSame(stream, decided.stream());
        assertSame(paged, decided.pagination());
        assertNull(decided.withPagination(null).pagination());
    }
}
