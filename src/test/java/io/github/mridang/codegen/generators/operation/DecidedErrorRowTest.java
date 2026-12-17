package io.github.mridang.codegen.generators.operation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.Test;

class DecidedErrorRowTest {

    private static DecidedErrorRow of(boolean schema) {
        Map<String, Object> row = new HashMap<>();
        row.put("hasSchema", schema);
        row.put("schemaClassName", "ProblemError");
        row.put("statusClassName", "NotFoundError");
        DecidedErrorRow.attach(row);
        return (DecidedErrorRow) Objects.requireNonNull(row.get("decided"));
    }

    @Test
    void aResponseWithASchemaRaisesTheSchemaException() {
        assertEquals("ProblemError", of(true).errorRaises());
    }

    @Test
    void aResponseWithoutASchemaRaisesTheStatusException() {
        assertEquals("NotFoundError", of(false).errorRaises());
    }
}
