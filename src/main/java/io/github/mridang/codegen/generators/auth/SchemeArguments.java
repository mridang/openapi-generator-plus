package io.github.mridang.codegen.generators.auth;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * The arguments a generated scheme authenticator passes to the runtime class of its kind, as a language
 * declares them: one list of patterns per {@link SchemeKind}, filled in from the scheme.
 *
 * <p>A pattern is literal text with these placeholders:
 *
 * <ul>
 *   <li>{@code {tokenUrl}}, {@code {authorizationUrl}}, {@code {openIdConnectUrl}}: the URL, through
 *       {@link Builder#literal(Function)}
 *   <li>{@code {refreshUrl}}: the refresh URL through the same function; a scheme without one drops the
 *       whole argument, or prints the text after the bar in {@code {refreshUrl|null}}
 *   <li>{@code {keyParamName}}: the API key's name, through {@link Builder#keyLiteral(UnaryOperator)}
 *   <li>{@code {location}}: the API key's location, through {@link Builder#location(Function)}
 *   <li>{@code {scopes}}: the scopes, through {@link Builder#scopes(Function)}
 *   <li>{@code {credential:field}} and {@code {env:field}}: a credential field and the environment variable
 *       it falls back to, through {@link Builder#credential(BiFunction)} and {@link Builder#env(BiFunction)}
 * </ul>
 */
public final class SchemeArguments {

    private final Map<SchemeKind, List<String>> patterns;
    private final Function<String, String> literal;
    private final Function<String, String> keyLiteral;
    private final Function<String, String> location;
    private final Function<Map<String, String>, String> scopes;
    private final BiFunction<String, Map<String, String>, String> credential;
    private final BiFunction<String, Map<String, String>, String> env;

    private SchemeArguments(Builder builder) {
        this.patterns = new EnumMap<>(builder.patterns);
        this.literal = builder.literal;
        this.keyLiteral = builder.keyLiteral;
        this.location = builder.location;
        this.scopes = builder.scopes;
        this.credential = builder.credential;
        this.env = builder.env;
    }

    /** Starts an empty table. */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * The arguments for one scheme that needs no environment variable names.
     *
     * @param spec the scheme
     * @return the filled-in patterns of the scheme's kind
     */
    public List<String> of(SchemeAuthSpec spec) {
        return of(spec, Map.of());
    }

    /**
     * The arguments for one scheme.
     *
     * @param spec the scheme
     * @param envNames the environment variable of each credential field
     * @return the filled-in patterns of the scheme's kind; empty when the table has none
     */
    public List<String> of(SchemeAuthSpec spec, Map<String, String> envNames) {
        final List<String> arguments = new ArrayList<>();
        for (final String pattern : patterns.getOrDefault(spec.kind(), List.of())) {
            final String filled = fill(pattern, spec, envNames);
            if (filled != null) {
                arguments.add(filled);
            }
        }
        return arguments;
    }

    /**
     * The arguments for one scheme as one string, for a table whose patterns carry their own separators.
     *
     * @param spec the scheme
     * @return the filled-in patterns of the scheme's kind, concatenated
     */
    public String joined(SchemeAuthSpec spec) {
        return joined(spec, Map.of());
    }

    /**
     * The arguments for one scheme as one string, for a table whose patterns carry their own separators.
     *
     * @param spec the scheme
     * @param envNames the environment variable of each credential field
     * @return the filled-in patterns of the scheme's kind, concatenated
     */
    public String joined(SchemeAuthSpec spec, Map<String, String> envNames) {
        return String.join("", of(spec, envNames));
    }

    /** One pattern filled in, or null when it names a refresh URL the scheme does not have. */
    @Nullable
    private String fill(String pattern, SchemeAuthSpec spec, Map<String, String> envNames) {
        final StringBuilder out = new StringBuilder();
        int copied = 0;
        int open = pattern.indexOf('{');
        while (open >= 0) {
            final int close = pattern.indexOf('}', open);
            if (close < 0) {
                break;
            }
            final String inner = pattern.substring(open + 1, close);
            // A brace that opens no name is text of the language, such as a Kotlin lambda.
            if (inner.isEmpty() || !Character.isLetter(inner.charAt(0))) {
                open = pattern.indexOf('{', open + 1);
                continue;
            }
            final String value = valueOf(inner, spec, envNames);
            if (value == null) {
                return null;
            }
            out.append(pattern, copied, open).append(value);
            copied = close + 1;
            open = pattern.indexOf('{', copied);
        }
        return out.append(pattern, copied, pattern.length()).toString();
    }

    /** The text of one placeholder, or null when it is a refresh URL the scheme does not have. */
    @Nullable
    private String valueOf(String placeholder, SchemeAuthSpec spec, Map<String, String> envNames) {
        final int bar = placeholder.indexOf('|');
        final String reference = bar < 0 ? placeholder : placeholder.substring(0, bar);
        final int colon = reference.indexOf(':');
        final String field = colon < 0 ? "" : reference.substring(colon + 1);
        switch (colon < 0 ? reference : reference.substring(0, colon)) {
            case "tokenUrl":
                return literal.apply(spec.tokenUrl());
            case "authorizationUrl":
                return literal.apply(spec.authorizationUrl());
            case "openIdConnectUrl":
                return literal.apply(spec.openIdConnectUrl());
            case "refreshUrl":
                if (spec.refreshUrl() != null) {
                    return literal.apply(spec.refreshUrl());
                }
                return bar < 0 ? null : placeholder.substring(bar + 1);
            case "keyParamName":
                return keyLiteral.apply(spec.keyParamName());
            case "location":
                return location.apply(spec.keyIn());
            case "scopes":
                return scopes.apply(spec.scopes());
            case "credential":
                return credential.apply(field, envNames);
            case "env":
                return env.apply(field, envNames);
            default:
                throw new IllegalArgumentException("Unknown placeholder {" + placeholder + "}");
        }
    }

    /** Builds a {@link SchemeArguments}. A function that a table never uses may be left unset. */
    public static final class Builder {
        private final Map<SchemeKind, List<String>> patterns = new EnumMap<>(SchemeKind.class);
        private Function<String, String> literal = String::valueOf;
        private Function<String, String> keyLiteral = String::valueOf;
        private Function<String, String> location = String::valueOf;
        private Function<Map<String, String>, String> scopes = String::valueOf;
        private BiFunction<String, Map<String, String>, String> credential = (field, names) -> field;
        private BiFunction<String, Map<String, String>, String> env =
                (field, names) -> Objects.requireNonNull(names.get(field), "no environment variable for " + field);

        private Builder() {
        }

        /** The arguments of one kind, in order. */
        public Builder kind(SchemeKind kind, String... arguments) {
            patterns.put(kind, List.of(arguments));
            return this;
        }

        /** How a URL is written; it receives null for a URL the scheme does not declare. */
        public Builder literal(Function<String, String> function) {
            this.literal = function;
            return this;
        }

        /** How a URL is written when it is placed between {@code open} and {@code close} unescaped. */
        public Builder literal(String open, String close) {
            return literal(url -> open + url + close);
        }

        /** How a URL is written by a function that takes no null: an absent URL is the empty string. */
        public Builder nonNullLiteral(UnaryOperator<String> function) {
            return literal(url -> function.apply(Objects.toString(url, "")));
        }

        /** How the API key's name is written; an absent name is the empty string. */
        public Builder keyLiteral(UnaryOperator<String> function) {
            this.keyLiteral = name -> function.apply(Objects.toString(name, ""));
            return this;
        }

        /** How the API key's location is written; it receives null when none is declared. */
        public Builder location(Function<String, String> function) {
            this.location = function;
            return this;
        }

        /** How the scopes are written. */
        public Builder scopes(Function<Map<String, String>, String> function) {
            this.scopes = function;
            return this;
        }

        /** How a credential field is passed on. */
        public Builder credential(BiFunction<String, Map<String, String>, String> function) {
            this.credential = function;
            return this;
        }

        /** How the environment variable of a credential field is written. */
        public Builder env(BiFunction<String, Map<String, String>, String> function) {
            this.env = function;
            return this;
        }

        /** The finished table. */
        public SchemeArguments build() {
            return new SchemeArguments(this);
        }
    }
}
