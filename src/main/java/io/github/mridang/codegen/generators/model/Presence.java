package io.github.mridang.codegen.generators.model;

/**
 * The presence of a field: whether the key must be present on the wire and whether its value may
 * be null. A default is not a presence, because it changes no type text (see the shared model
 * generator design).
 */
public enum Presence {
    REQUIRED,
    REQUIRED_NULLABLE,
    OPTIONAL,
    OPTIONAL_NULLABLE;

    /** Returns the presence for the two booleans of the schema. */
    public static Presence of(boolean required, boolean nullable) {
        if (required) {
            return nullable ? REQUIRED_NULLABLE : REQUIRED;
        }
        return nullable ? OPTIONAL_NULLABLE : OPTIONAL;
    }
}
