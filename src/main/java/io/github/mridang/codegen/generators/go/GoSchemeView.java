package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * What the template of one per-scheme authenticator prints, as prepared lists. The template reads
 * it as {@code go} and only loops.
 */
public final class GoSchemeView {

    private final Map<String, Object> context;
    private final UnaryOperator<String> quote;

    GoSchemeView(Map<String, Object> context, UnaryOperator<String> quote) {
        this.context = new HashMap<>(context);
        this.quote = quote;
    }

    /** One item when the API marks the scheme deprecated, which the authenticator's doc then says. */
    public List<Boolean> deprecationLines() {
        return OptionalBlock.when(isSet(context.get("schemeDeprecated")));
    }

    /** The comment that names the other errors of a constructor that can fail, when it can. */
    public List<Boolean> fallibleCommentLines() {
        return OptionalBlock.when(isSet(context.get("fallible")));
    }

    /** The error variable a constructor declares when a credential is read from the environment. */
    public List<Boolean> errVarLines() {
        return OptionalBlock.when(isSet(context.get("hasEnvVars")));
    }

    /** The constructor call that can fail, with the check that returns its error. */
    public List<Boolean> fallibleConstructorLines() {
        return OptionalBlock.when(isSet(context.get("fallible")));
    }

    /** The constructor call that cannot fail, on one line. */
    public List<Boolean> infallibleConstructorLines() {
        return OptionalBlock.when(!isSet(context.get("fallible")));
    }

    /** The metadata URL of the scheme as a Go string literal, when it declares one. */
    public List<String> metadataUrls() {
        return OptionalBlock.of(isSet(context.get("hasOAuth2MetadataUrl"))
                ? quote.apply(String.valueOf(context.get("oauth2MetadataUrl"))) : null);
    }

    /** The declared revocation URL of the scheme as a Go string literal, when it declares one. */
    public List<String> revocationUrls() {
        return OptionalBlock.of(isSet(context.get("hasRevocationUrl"))
                ? String.valueOf(context.get("revocationUrlLiteral")) : null);
    }

    /** One item when the scheme is a Bearer scheme. */
    public boolean bearers() {
        return isSet(context.get("isBearer"));
    }

    /** The words the missing-credential test adds for a Bearer scheme. */
    public String bearerErrorText() {
        return bearers() ? " and ErrInvalidBearerToken" : "";
    }

    /** The flags of the shared views this view reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this, context);
    }




    private List<?> list(String key) {
        return (List<?>) Objects.requireNonNull(context.get(key), key);
    }

    /** The parameters of the constructor, each with the separator that follows it. */
    public List<Map<String, Object>> parameters() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<?> declared = list("constructorParams");
        for (int i = 0; i < declared.size(); i++) {
            final Map<?, ?> param = (Map<?, ?>) declared.get(i);
            rows.add(Map.of("name", Objects.requireNonNull(param.get("name")),
                    "type", Objects.requireNonNull(param.get("type")),
                    "separator", i + 1 < declared.size() ? ", " : ""));
        }
        return rows;
    }

    /** The parameters that fall back to an environment variable, with the error each returns. */
    public List<Map<String, Object>> resolvedParameters() {
        final boolean bearer = isSet(context.get("isBearer"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object declared : list("constructorParams")) {
            final Map<?, ?> param = (Map<?, ?>) declared;
            final Object envName = param.get("envName");
            if (envName != null && isSet(envName)) {
                rows.add(Map.of("name", Objects.requireNonNull(param.get("name")), "envName", envName,
                        "bearerFailures", OptionalBlock.when(bearer), "plainFailures", OptionalBlock.when(!bearer)));
            }
        }
        return rows;
    }

    /** The arguments of the base constructor, each with the separator that follows it. */
    public List<Map<String, Object>> superArguments() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<?> declared = list("superArgs");
        for (int i = 0; i < declared.size(); i++) {
            rows.add(Map.of("argument", declared.get(i), "separator", i + 1 < declared.size() ? ", " : ""));
        }
        return rows;
    }
}
