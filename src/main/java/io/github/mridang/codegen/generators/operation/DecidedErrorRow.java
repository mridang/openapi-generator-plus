package io.github.mridang.codegen.generators.operation;

import java.util.Map;
import javax.annotation.Nullable;

/** What a template writes for one documented error response of an operation. */
public final class DecidedErrorRow {

    private final Map<String, Object> row;

    private DecidedErrorRow(Map<String, Object> row) {
        this.row = row;
    }

    /**
     * Attaches the view to the data of one error response, under {@code decided}.
     *
     * @param row the data of the error response
     */
    public static void attach(Map<String, Object> row) {
        row.put("decided", new DecidedErrorRow(row));
    }

    /** Whether the response carries a schema, so that its body is typed. */
    public boolean errorTyped() {
        return Boolean.TRUE.equals(row.get("hasSchema"));
    }

    /** The name of the exception class that is raised for the response. */
    @Nullable
    public Object errorRaises() {
        return row.get(errorTyped() ? "schemaClassName" : "statusClassName");
    }
}
