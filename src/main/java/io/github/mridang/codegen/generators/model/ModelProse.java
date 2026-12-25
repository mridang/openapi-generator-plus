package io.github.mridang.codegen.generators.model;

import java.util.List;

/**
 * The sentences of the generated model documentation that say the same in every SDK (D1066), each written once.
 */
public final class ModelProse {

    /** What the documentation of a read-only property says. */
    public static final String READ_ONLY =
            "Read-only: set by the server, and still sent and received like any other property.";

    /** What the documentation of a write-only property says. */
    public static final String WRITE_ONLY =
            "Write-only: never returned by the server, and still sent and received like any other property.";

    private ModelProse() {
    }

    /**
     * The note on a read-only property as the block a template loops over.
     *
     * @param readOnly whether the property is read-only
     * @return the note, or nothing
     */
    public static List<String> readOnly(boolean readOnly) {
        return readOnly ? List.of(READ_ONLY) : List.of();
    }

    /**
     * The note on a write-only property as the block a template loops over.
     *
     * @param writeOnly whether the property is write-only
     * @return the note, or nothing
     */
    public static List<String> writeOnly(boolean writeOnly) {
        return writeOnly ? List.of(WRITE_ONLY) : List.of();
    }
}
