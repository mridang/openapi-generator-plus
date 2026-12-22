package io.github.mridang.codegen.generators.operation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * How a language writes the expression that finds the credential of a call: the two lookups, the collections of
 * scheme names and the map of OAuth scopes. Which lookup an operation needs is decided once, in
 * {@link DecidedOperationView#callAuthenticator}.
 */
public final class AuthenticatorSyntax {

    private final String quote;
    private String anonymous = "";
    private String unnamed = "";
    private String schemeOpen = "";
    private String schemeClose = "";
    private String requirementOpen = "";
    private String requirementClose = "";
    private String scopesOpen = "";
    private String scopesPair = "";
    private String scopesClose = "";

    private AuthenticatorSyntax(String quote) {
        this.quote = quote;
    }

    /**
     * Starts the syntax of a language.
     *
     * @param quote the quote around a string literal
     * @return the syntax, with every text empty
     */
    public static AuthenticatorSyntax quoted(String quote) {
        return new AuthenticatorSyntax(quote);
    }

    /**
     * Sets the values of an operation that names no scheme.
     *
     * @param none the value of an operation that is called without credentials
     * @param fallback the value of an operation that leaves the choice to the client
     * @return this syntax
     */
    public AuthenticatorSyntax unnamed(String none, String fallback) {
        this.anonymous = none;
        this.unnamed = fallback;
        return this;
    }

    /**
     * Sets the lookup of an operation any one of whose schemes authorises it.
     *
     * @param open the text before the first scheme name
     * @param close the text after the last one, without the end of the call
     * @return this syntax
     */
    public AuthenticatorSyntax scheme(String open, String close) {
        this.schemeOpen = open;
        this.schemeClose = close;
        return this;
    }

    /**
     * Sets the lookup of an operation that needs several schemes at once; each alternative is a list in brackets.
     *
     * @param open the text before the first alternative
     * @param close the text after the last one, without the end of the call
     * @return this syntax
     */
    public AuthenticatorSyntax requirement(String open, String close) {
        this.requirementOpen = open;
        this.requirementClose = close;
        return this;
    }

    /**
     * Sets the argument that names the scopes of each scheme.
     *
     * @param open the text before the first scheme, with the separator from the argument before it
     * @param pair the text between a scheme and its list of scopes
     * @param close the text after the last scheme
     * @return this syntax
     */
    public AuthenticatorSyntax scopes(String open, String pair, String close) {
        this.scopesOpen = open;
        this.scopesPair = pair;
        this.scopesClose = close;
        return this;
    }

    /**
     * Writes the credential expression of one operation.
     *
     * @param call the operation
     * @param scopedCalls the scopes of the operation by scheme, empty or one item
     * @param literal writes a scheme name inside a string literal
     * @return the expression on one line
     */
    String expression(DecidedOperationView call, @Nullable Object scopedCalls, UnaryOperator<String> literal) {
        if (!call.callNamesSchemes()) {
            return call.callAnonymous() ? anonymous : unnamed;
        }
        if (!call.callCombinesSchemes()) {
            return schemeOpen + names(call.callSchemeOrder(), "schemeId", literal) + schemeClose
                    + scopes(scopedCalls) + ")";
        }
        final List<String> alternatives = new ArrayList<>();
        for (final Map<?, ?> alternative : rows(call.callSecurityAlternatives())) {
            alternatives.add("[" + names(alternative.get("schemeIds"), "schemeId", literal) + "]");
        }
        return requirementOpen + String.join(", ", alternatives) + requirementClose + scopes(scopedCalls) + ")";
    }

    private String scopes(@Nullable Object scopedCalls) {
        final List<String> schemes = new ArrayList<>();
        for (final Map<?, ?> call : rows(scopedCalls)) {
            for (final Map<?, ?> scheme : rows(call.get("schemes"))) {
                schemes.add(quote + scheme.get("schemeLiteral") + quote + scopesPair + "["
                        + names(scheme.get("scopes"), "literal", UnaryOperator.identity()) + "]");
            }
        }
        return schemes.isEmpty() ? "" : scopesOpen + String.join(", ", schemes) + scopesClose;
    }

    private String names(@Nullable Object declared, String key, UnaryOperator<String> literal) {
        final List<String> names = new ArrayList<>();
        for (final Map<?, ?> row : rows(declared)) {
            names.add(quote + literal.apply(Objects.toString(row.get(key), "")) + quote);
        }
        return String.join(", ", names);
    }

    private static List<Map<?, ?>> rows(@Nullable Object declared) {
        final List<Map<?, ?>> rows = new ArrayList<>();
        for (final Object row : declared instanceof List ? (List<?>) declared : List.of()) {
            rows.add((Map<?, ?>) row);
        }
        return rows;
    }
}
