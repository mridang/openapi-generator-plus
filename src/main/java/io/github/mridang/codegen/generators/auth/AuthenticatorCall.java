package io.github.mridang.codegen.generators.auth;

import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;

/**
 * Writes the expression that looks up the authenticator of a secured operation: one lookup when any of the named
 * schemes authorises the call, another when a requirement combines several, each followed by the OAuth scopes the
 * operation asks for. The choice is the same in every language; a language gives the spelling.
 *
 * @param schemes the lookup of the first held scheme, with {@code %s} for the quoted ids and for the scopes
 * @param requirements the lookup of the first satisfied requirement, with {@code %s} for the groups and the scopes
 * @param scopes the argument that carries the scopes, with {@code %s} for the entries
 * @param entry one scheme of that argument, with {@code %s} for the quoted id and for the quoted scopes
 * @param literal the quoted string literal of a scheme id
 * @param quote the quote around a scope, whose text is escaped already
 */
public record AuthenticatorCall(String schemes, String requirements, String scopes, String entry,
        UnaryOperator<String> literal, String quote) {

    /**
     * The expression for one operation.
     *
     * @param call an operation that names the schemes it accepts
     * @return the lookup with its arguments
     */
    public String of(final DecidedOperationView call) {
        return of(call, call.callSchemeOrder());
    }

    /**
     * The expression for one operation, with the schemes that authorise it given by the language.
     *
     * @param call the operation
     * @param order the accepted schemes in order, each a row with its {@code schemeId}
     * @return the lookup with its arguments
     */
    public String of(final DecidedOperationView call, @Nullable final Object order) {
        final String asked = scopes(call.opScopedCalls());
        if (!call.callCombinesSchemes()) {
            return fill(schemes, ids(order), asked);
        }
        final List<String> groups = new ArrayList<>();
        for (final Object alternative : list(call.callSecurityAlternatives())) {
            groups.add("[" + ids(((Map<?, ?>) alternative).get("schemeIds")) + "]");
        }
        return fill(requirements, String.join(", ", groups), asked);
    }

    private String scopes(@Nullable final Object scopedCalls) {
        final List<String> entries = new ArrayList<>();
        for (final Object scoped : list(scopedCalls)) {
            for (final Object item : list(((Map<?, ?>) scoped).get("schemes"))) {
                final Map<?, ?> scheme = (Map<?, ?>) item;
                final List<String> names = new ArrayList<>();
                for (final Object scope : list(scheme.get("scopes"))) {
                    names.add(quote + ((Map<?, ?>) scope).get("literal") + quote);
                }
                entries.add(fill(entry, quote + scheme.get("schemeLiteral") + quote, String.join(", ", names)));
            }
        }
        return entries.isEmpty() ? "" : fill(scopes, String.join(", ", entries));
    }

    private String ids(@Nullable final Object rows) {
        final List<String> ids = new ArrayList<>();
        for (final Object row : list(rows)) {
            ids.add(literal.apply(String.valueOf(((Map<?, ?>) row).get("schemeId"))));
        }
        return String.join(", ", ids);
    }

    /** The pattern with each {@code %s} replaced by the next value, whose own text is never read as a pattern. */
    private static String fill(final String pattern, final String... values) {
        final StringBuilder out = new StringBuilder();
        int from = 0;
        for (final String value : values) {
            final int at = pattern.indexOf("%s", from);
            out.append(pattern, from, at).append(value);
            from = at + 2;
        }
        return out.append(pattern.substring(from)).toString();
    }

    private static List<?> list(@Nullable final Object value) {
        return value instanceof List<?> items ? items : List.of();
    }
}
