package io.github.mridang.codegen.rules;

/**
 * Names a normalization rule.
 */
public interface RuleLabelled {

    /**
     * Returns the name of the rule.
     *
     * @return the rule name
     */
    default String ruleName() {
        return "rule";
    }

}
