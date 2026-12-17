package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * What the logicless SDK-wide templates read, as {@code pySdk}: which optional blocks of the
 * supporting files are printed, each a list of no items or one, and the lists with their
 * separators. It reads the supporting-file data when the template asks.
 */
public final class PythonSdkView {

    private final Map<String, Object> data;
    private final UnaryOperator<String> literal;

    PythonSdkView(Map<String, Object> data, UnaryOperator<String> literal) {
        this.data = data;
        this.literal = literal;
    }

    private boolean has(String key) {
        return PythonParameterView.present(data.get(key));
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(has(key));
    }

    private List<?> list(String key) {
        final Object value = data.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }

    public List<Boolean> tests() {
        return when("generateTests");
    }

    public List<Boolean> basicAuth() {
        return when("hasBasicAuth");
    }

    public List<Boolean> digestAuth() {
        return when("hasDigestAuth");
    }

    public List<Boolean> apiKeyAuth() {
        return when("hasApiKeyAuth");
    }

    public List<Boolean> anyOAuth2() {
        return when("hasAnyOAuth2");
    }

    public List<Boolean> oauth2ClientCredentials() {
        return when("hasOAuth2ClientCredentials");
    }

    public List<Boolean> oauth2Password() {
        return when("hasOAuth2Password");
    }

    /** The password grant in an SDK that has no client-credentials grant. */
    public List<Boolean> oauth2PasswordOnly() {
        return OptionalBlock.when(!has("hasOAuth2ClientCredentials") && has("hasOAuth2Password"));
    }

    public List<Boolean> oauth2AuthorizationCode() {
        return when("hasOAuth2AuthorizationCode");
    }

    public List<Boolean> oauth2Implicit() {
        return when("hasOAuth2Implicit");
    }

    public List<Boolean> oauth2DeviceAuthorization() {
        return when("hasOAuth2DeviceAuthorization");
    }

    public List<Boolean> openIdConnect() {
        return when("hasOpenIdConnect");
    }

    public List<Boolean> exampleCall() {
        return when("hasExampleOperation");
    }

    /** The operation the examples call, as no item or one. */
    public List<Object> exampleOperations() {
        return OptionalBlock.of(has("hasExampleOperation") ? data.get("exampleOperation") : null);
    }

    /** The API group of the operation the examples call, as no item or one. */
    public List<Object> exampleGroups() {
        return OptionalBlock.of(data.get("exampleOperationGroup"));
    }

    public List<Boolean> noExampleCall() {
        return OptionalBlock.when(!has("hasExampleOperation"));
    }

    public List<Boolean> apiKeyHeaders() {
        return when("hasApiKeyHeaderNames");
    }

    public List<Boolean> noApiKeyHeaders() {
        return OptionalBlock.when(!has("hasApiKeyHeaderNames"));
    }

    /** The API-key header names of the spec, each with the comma that separates it from the next. */
    public List<Map<String, Object>> apiKeyHeaderNames() {
        return PythonOperationView.separated(list("apiKeyHeaderNames"), ", ");
    }

    /** The API-key header names of the spec in lower case, as string literals. */
    public List<String> apiKeyHeaderLiterals() {
        final List<String> out = new ArrayList<>();
        for (final Object header : list("apiKeyHeaderNames")) {
            final Object name = header instanceof Map ? ((Map<?, ?>) header).get("nameLower") : null;
            if (name != null && !name.toString().isEmpty()) {
                out.add(literal.apply(name.toString()));
            }
        }
        return out;
    }

    /** The first declared error schema, as no item or one. */
    public List<?> firstErrorSchemas() {
        final List<?> schemas = list("errorSchemas");
        return has("hasErrorSchemas") && !schemas.isEmpty() ? List.of(schemas.get(0)) : List.of();
    }
}
