package io.github.mridang.codegen.generators.model;

/**
 * The shape of an enum's or a const's wire values. It is decided once per schema from the schema's type and the
 * values it holds, by {@link EnumKinds}. A template prints the result and never re-derives it from a datatype.
 */
public enum EnumValueKind {
    /** Text values, written as quoted string literals. */
    STRING,
    /** Whole-number values. */
    INTEGER,
    /** Numeric values with a fraction, or an integer schema that holds one. */
    NUMBER,
    /** The values true and false. */
    BOOLEAN
}
