package io.github.mridang.codegen.generators.operation;

import io.github.mridang.codegen.generators.operation.DecidedOperation.Argument;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a signature puts the server selector and the Options object. The shared order already has the selector
 * ahead of an optional Options object, so the placements differ only when the Options object is required.
 */
public enum ServerPlacement {
    /**
     * The shared order, unchanged: a required Options object stays ahead of the selector. For a language that
     * cannot put an optional argument before a required one.
     */
    AFTER_REQUIRED_OPTIONS,

    /** The selector moves forward to the position directly before the Options object. */
    MOVED_BEFORE_OPTIONS,

    /**
     * The Options object moves back: to the position directly after the selector when the selector follows
     * it, to the end of the signature otherwise, so an optional body leads a required Options object.
     */
    OPTIONS_MOVED_AFTER;

    /**
     * Places the server selector of a signature.
     *
     * @param arguments the arguments in the shared order
     * @return the arguments in the order of this placement
     */
    public List<Argument> place(List<Argument> arguments) {
        List<Argument> placed = new ArrayList<>(arguments);
        int options = indexOf(placed, Argument.Role.OPTIONS);
        int server = indexOf(placed, Argument.Role.SERVER);
        if (this == MOVED_BEFORE_OPTIONS && options >= 0 && server > options) {
            placed.add(options, placed.remove(server));
        } else if (this == OPTIONS_MOVED_AFTER && options >= 0) {
            Argument moved = placed.remove(options);
            placed.add(server > options ? server : placed.size(), moved);
        }
        return placed;
    }

    private static int indexOf(List<Argument> arguments, Argument.Role role) {
        for (int i = 0; i < arguments.size(); i++) {
            if (arguments.get(i).role() == role) {
                return i;
            }
        }
        return -1;
    }
}
