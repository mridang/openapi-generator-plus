package org.openapitools.codegen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class PreparedOperationsTest {

    private static final String SPEC = """
            openapi: 3.0.3
            info: {title: Prepared, version: 1.0.0}
            tags: [{name: Pets}, {name: Shops}]
            components: {schemas: {Pet: {type: object}}}
            paths:
              /pets/{id}:
                parameters:
                  - {name: id, in: path, required: true, schema: {type: string}}
                  - {name: trace, in: header, schema: {type: string}}
                get:
                  tags: [Pets, Shops]
                  operationId: read
                  parameters: [{name: trace, in: header, required: true, schema: {type: integer}}]
                  responses: {'200': {description: ok}}
                delete:
                  tags: [Pets]
                  operationId: read
                  responses: {'204': {description: gone}}
              /internal:
                get: {operationId: hidden, x-internal: true, responses: {'200': {description: ok}}}
              /plain:
                post: {operationId: plain, responses: {'200': {description: ok}}}
            """;

    /** A generator that counts what is built, and can fail for one operation. */
    private static class Counting extends DefaultCodegen {

        private final AtomicInteger built = new AtomicInteger();

        private final String failing;

        Counting(String failing) {
            this.failing = failing;
            PropertyCache.keepPerThread(this);
        }

        @Override
        public CodegenOperation fromOperation(String path, String method, Operation operation, List<Server> servers) {
            built.incrementAndGet();
            if (failing.equals(operation.getOperationId())) {
                throw new IllegalStateException("cannot build " + failing);
            }
            return super.fromOperation(path, method, operation, servers);
        }
    }

    private static List<String> walk(Counting codegen, boolean prepared) {
        final OpenAPI openAPI = new OpenAPIV3Parser().readContents(SPEC).getOpenAPI();
        codegen.setOpenAPI(openAPI);
        final DefaultGenerator generator = new DefaultGenerator();
        generator.opts(new ClientOptInput().openAPI(openAPI).config(codegen));
        if (prepared) {
            generator.config = new PreparedOperations(codegen, openAPI.getPaths()).asConfig();
        }
        final Map<String, List<CodegenOperation>> groups = generator.processPaths(openAPI.getPaths());
        final List<String> seen = new ArrayList<>();
        groups.forEach((tag, operations) -> operations.forEach(op -> seen.add(tag + " " + op.operationId + " " + op)));
        return seen;
    }

    @Test
    @DisplayName("the walk gives the groups upstream gives, and builds each operation once per tag")
    void givesWhatUpstreamGives() {
        final Counting serial = new Counting("");
        final Counting prepared = new Counting("");
        final List<String> expected = walk(serial, false);
        assertEquals(4, expected.size(), expected::toString);
        for (int run = 0; run < 5; run++) {
            prepared.built.set(0);
            assertEquals(expected, walk(prepared, true));
            assertEquals(serial.built.get(), prepared.built.get());
        }
    }

    @Test
    @DisplayName("an operation that cannot be built fails the walk as it does upstream")
    void failsWhereUpstreamFails() {
        final RuntimeException upstream =
                assertThrows(RuntimeException.class, () -> walk(new Counting("plain"), false));
        final RuntimeException prepared =
                assertThrows(RuntimeException.class, () -> walk(new Counting("plain"), true));
        assertEquals(upstream.getMessage(), prepared.getMessage());
        assertTrue(String.valueOf(prepared.getMessage()).contains("cannot build plain"));
    }

    @Test
    @Timeout(60)
    @DisplayName("the caller goes on while the operations are built, and waits for them when it needs them")
    void theCallerDoesNotWait() {
        final CountDownLatch released = new CountDownLatch(1);
        final Counting codegen = new Counting("") {
            @Override
            public CodegenOperation fromOperation(String path, String method, Operation operation, List<Server> servers) {
                try {
                    released.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.fromOperation(path, method, operation, servers);
            }
        };
        final OpenAPI openAPI = new OpenAPIV3Parser().readContents(SPEC).getOpenAPI();
        codegen.setOpenAPI(openAPI);
        final PreparedOperations prepared = new PreparedOperations(codegen, openAPI.getPaths());
        assertEquals(0, codegen.built.get());
        released.countDown();
        prepared.asConfig();
        assertEquals(4, codegen.built.get());
    }
}
