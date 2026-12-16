package io.github.mridang.codegen.generators.auth;

import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import javax.annotation.Nullable;

/** Prints the scopes a security scheme declares as a list literal of a language. */
public final class ScopeLiterals {

    private ScopeLiterals() {
    }

    /**
     * The scopes, in declared order, as one literal.
     *
     * @param scopes the declared scopes by name, or null when the scheme declares none
     * @param empty the literal of a scheme with no scopes
     * @param open the text before the first scope
     * @param close the text after the last scope
     * @param literal prints one scope as a string of the language
     * @return the list literal
     */
    public static String list(@Nullable Map<String, String> scopes, String empty, String open, String close,
            UnaryOperator<String> literal) {
        if (scopes == null || scopes.isEmpty()) {
            return empty;
        }
        return scopes.keySet().stream().map(literal).collect(Collectors.joining(", ", open, close));
    }
}
