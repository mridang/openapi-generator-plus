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

    private List<Boolean> when(String key) {
        return OptionalBlock.when(is(key));
    }

    public List<Boolean> apiKeyLocation() {
        return when("needsApiKeyLocation");
    }

    public List<Boolean> deprecations() {
        return when("schemeDeprecated");
    }

    public List<Boolean> metadataUrl() {
        return when("hasOAuth2MetadataUrl");
    }

    public List<Boolean> bearer() {
        return when("isBearer");
    }

    /** The constructor parameters; a credential may be left to the environment. */
    public List<Map<String, Object>> parameters() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object parameter : RustTexts.items(scheme.get("constructorParams"))) {
            final Map<String, Object> row = RustTexts.copy(parameter);
            final boolean credential = OptionalBlock.isSet(row.get("isCredential"));
            row.put("credential", OptionalBlock.when(credential));
            row.put("typed", OptionalBlock.when(!credential));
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

    public List<Boolean> fallible() {
        return when("fallible");
    }

    public boolean infallible() {
        return !is("fallible");
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }

    public List<Boolean> tested() {
        return when("hasSchemeTests");
    }

    /** Helpers that only the common tests call are dead code in the other modules. */
    public boolean unusedHelpers() {
        return !is("commonBhvOnce");
    }

    public List<Boolean> commonTests() {
        return when("commonBhvOnce");
    }

    public List<Boolean> metadataUrlTest() {
        return when("metadataUrlTest");
    }

    public List<Boolean> explicitWinsTest() {
        return when("explicitWinsOnce");
    }

    public boolean explicitNotOverriddenTest() {
        return !is("explicitWinsOnce") && is("explicitNotOverriddenOnce");
    }

    public List<Boolean> mixedTest() {
        return when("mixedOnce");
    }

    public List<Boolean> bearerIdTests() {
        return when("bearerIdOnce");
    }

    public List<Boolean> emptyVariableTest() {
        return when("emptyVariableBhv");
    }

    public List<Boolean> basicTests() {
        return when("isBasic");
    }

    public List<Boolean> apiKeyTests() {
        return when("isApiKey");
    }

    public boolean bearerWithTests() {
        return is("isBearer") && is("bearerIdOnce");
    }

    public boolean bearerWithoutTests() {
        return is("isBearer") && !is("bearerIdOnce");
    }
}
