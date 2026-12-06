package io.github.mridang.codegen.rules;

/**
 * Names a normalization rule.
 */
public interface RuleNamed {

    /**
     * Returns the name of the rule.
     *
     * @return the rule name
     */
    default String ruleName() {
        return "rule";
    }

    default String describe() {
        return ruleName();
    }
}
