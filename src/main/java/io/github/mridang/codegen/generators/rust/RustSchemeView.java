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
        return RustTexts.given(scheme.get(key));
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
            final boolean credential = RustTexts.given(row.get("isCredential"));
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

    public List<Boolean> fallible() {
        return when("fallible");
    }

    public List<Boolean> infallible() {
        return OptionalBlock.when(!is("fallible"));
    }

    public List<Boolean> tested() {
        return when("hasSchemeTests");
    }

    /** Helpers that only the common tests call are dead code in the other modules. */
    public List<Boolean> unusedHelpers() {
        return OptionalBlock.when(!is("commonBhvOnce"));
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

    public List<Boolean> explicitNotOverriddenTest() {
        return OptionalBlock.when(!is("explicitWinsOnce") && is("explicitNotOverriddenOnce"));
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

    public List<Boolean> bearerWithTests() {
        return OptionalBlock.when(is("isBearer") && is("bearerIdOnce"));
    }

    public List<Boolean> bearerWithoutTests() {
        return OptionalBlock.when(is("isBearer") && !is("bearerIdOnce"));
    }
}
