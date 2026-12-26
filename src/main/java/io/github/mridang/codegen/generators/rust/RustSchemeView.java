package io.github.mridang.codegen.generators.rust;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * What the logicless templates of a per-scheme authenticator and of its tests loop over, as {@code
 * rust}. It reads the template data of one scheme; a list of booleans has one item when its text is
 * printed and none otherwise.
 */
public final class RustSchemeView {

    private final Map<String, Object> scheme;

    RustSchemeView(Map<String, Object> scheme) {
        this.scheme = scheme;
    }

    private boolean is(String key) {
        return OptionalBlock.isSet(scheme.get(key));
    }

    private boolean when(String key) {
        return is(key);
    }


    public boolean deprecations() {
        return when("schemeDeprecated");
    }



    /** The constructor parameters; a credential may be left to the environment. */
    public List<Map<String, Object>> parameters() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object parameter : RustTexts.items(scheme.get("constructorParams"))) {
            final Map<String, Object> row = RustTexts.copy(parameter);
            final boolean credential = OptionalBlock.isSet(row.get("isCredential"));
            row.put("paramType", credential ? "Option<&str>" : RustTexts.text(row.get("type")));
            rows.add(row);
        }
        return rows;
    }

    /** The arguments the wrapped authenticator is built with. */
    public String superArguments() {
        final StringBuilder arguments = new StringBuilder();
        for (final Object argument : RustTexts.items(scheme.get("superArgs"))) {
            arguments.append(arguments.length() == 0 ? "" : ", ").append(argument);
        }
        return arguments.toString();
    }

    /** The arguments of a call that passes every credential. */
    public List<Map<String, Object>> explicitArguments() {
        return arguments(Integer.MAX_VALUE);
    }

    /** The arguments of a call that leaves every credential to the environment. */
    public List<Map<String, Object>> bareArguments() {
        return arguments(0);
    }

    /** The arguments of a call that passes the first credential and leaves the others unset. */
    public List<Map<String, Object>> mixedArguments() {
        return arguments(1);
    }

    private List<Map<String, Object>> arguments(int passed) {
        final List<Map<String, Object>> rows = RustTexts.separated(scheme.get("credentialParams"));
        int credentials = 0;
        for (final Map<String, Object> row : rows) {
            final boolean credential = OptionalBlock.isSet(row.get("isCredential"));
            final boolean host = "host".equals(row.get("name"));
            row.put("explicitly", OptionalBlock.when(credential && credentials < passed));
            row.put("unset", OptionalBlock.when(credential && credentials >= passed));
            row.put("hostUrl", OptionalBlock.when(!credential && host));
            row.put("callbackUrl", OptionalBlock.when(!credential && !host));
            credentials += credential ? 1 : 0;
        }
        return rows;
    }

    /** The arguments of a call that passes every credential, as the text the call prints. */
    public String explicitArgumentText() {
        return argumentText(explicitArguments());
    }

    /** The arguments of a call that leaves every credential to the environment, as the text the call prints. */
    public String bareArgumentText() {
        return argumentText(bareArguments());
    }

    /** The arguments of a call that passes the first credential, as the text the call prints. */
    public String mixedArgumentText() {
        return argumentText(mixedArguments());
    }

    /** One argument per row, each followed by its separator: the list between the brackets of a call. */
    private static String argumentText(List<Map<String, Object>> rows) {
        final StringBuilder text = new StringBuilder();
        for (final Map<String, Object> row : rows) {
            text.append(argumentOf(row)).append(java.util.Objects.toString(row.get("separator"), ""));
        }
        return text.toString();
    }

    /** The literal of one argument: a passed credential, an unset one, or the host or callback URL. */
    private static String argumentOf(Map<String, Object> row) {
        if (OptionalBlock.isSet(row.get("explicitly"))) {
            return "Some(\"explicit-" + java.util.Objects.toString(row.get("name"), "") + "\")";
        }
        if (OptionalBlock.isSet(row.get("unset"))) {
            return "None";
        }
        if (OptionalBlock.isSet(row.get("hostUrl"))) {
            return "\"https://api.example.com\"";
        }
        if (OptionalBlock.isSet(row.get("callbackUrl"))) {
            return "\"https://app.example.com/callback\"";
        }
        return "";
    }

    /** The dead-code allowance of the helpers that only the common tests call, none where those tests are. */
    public List<String> deadCodeAllowances() {
        return OptionalBlock.of(unusedHelpers() ? "#[allow(dead_code)]" : null);
    }


    /** The line that builds the wrapped authenticator, unless the scheme declares a revocation URL. */
    public List<String> plainConstruction() {
        return OptionalBlock.of(is("hasRevocationUrl") ? null : superConstruction());
    }

    /** The line that builds the wrapped authenticator and wraps it. */
    public String superConstruction() {
        return "Ok(Self(" + construction() + "))";
    }

    /** The wrapped authenticator and the {@code x-revocation-url} it is given, when the scheme declares one. */
    public List<Map<String, String>> revocableConstruction() {
        return OptionalBlock.of(is("hasRevocationUrl")
                ? Map.of("construction", construction(), "literal", RustTexts.text(scheme.get("revocationUrlLiteral")))
                : null);
    }

    /** The expression that builds the wrapped authenticator, which is fallible when its constructor is. */
    private String construction() {
        final String call = RustTexts.text(scheme.get("baseClass")) + "::new(" + superArguments() + ")";
        return is("fallible") ? call + "?" : call;
    }

    /** The import of the API key location, printed only when the scheme needs it. */
    public List<String> apiKeyLocationImportLines() {
        return OptionalBlock.of(is("needsApiKeyLocation") ? "use super::ApiKeyLocation;" : null);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this, (java.util.function.Function<String, Object>) key -> is(key));
    }


    /** Helpers that only the common tests call are dead code in the other modules. */
    public boolean unusedHelpers() {
        return !is("commonBhvOnce");
    }




    public boolean explicitNotOverriddenTest() {
        return !is("explicitWinsOnce") && is("explicitNotOverriddenOnce");
    }






    public boolean bearerWithTests() {
        return is("isBearer") && is("bearerIdOnce");
    }

    /** One item when a bearer scheme has no tests of its own, which prints the blank lines after it. */
    public List<Boolean> blankLinesAfterBearer() {
        return OptionalBlock.when(is("isBearer") && !is("bearerIdOnce"));
    }
}
