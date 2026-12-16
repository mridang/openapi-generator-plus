package io.github.mridang.codegen.generators.operation;

/**
 * Which slot of a method signature one argument fills. A template reads it from {@code decided} inside the
 * argument and prints the form of that slot.
 */
public final class DecidedArgumentSlot {

    private final String kind;

    /**
     * Creates the slot.
     *
     * @param kind the kind of the argument: {@code path}, {@code body}, {@code options} or {@code server}
     */
    public DecidedArgumentSlot(String kind) {
        this.kind = kind;
    }

    /** Whether the argument is a path parameter. */
    public boolean slotPath() {
        return "path".equals(kind);
    }

    /** Whether the argument is the request body. */
    public boolean slotBody() {
        return "body".equals(kind);
    }

    /** Whether the argument is the Options object. */
    public boolean slotOptions() {
        return "options".equals(kind);
    }

    /** Whether the argument is the server selector. */
    public boolean slotServer() {
        return "server".equals(kind);
    }
}
