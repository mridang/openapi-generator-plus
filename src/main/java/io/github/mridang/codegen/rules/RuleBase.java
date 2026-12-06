package io.github.mridang.codegen.rules;

/**
 * A shared base for normalization rules.
 */
public abstract class RuleBase {

    /**
     * Returns the number of rows the rule has touched.
     *
     * @return the row count
     */
    public abstract int removedCount();

    public int size() {
        return 0;
    }
}
