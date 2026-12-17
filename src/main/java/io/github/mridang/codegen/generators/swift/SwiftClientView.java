package io.github.mridang.codegen.generators.swift;

import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * What the client-wide Swift templates choose between, as lists for a logicless template. The data
 * is read when a template is rendered.
 */
public final class SwiftClientView {

    private final Map<String, Object> data;

    SwiftClientView(Map<String, Object> data) {
        this.data = data;
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(SwiftOperationView.truthy(data.get(key)));
    }

    private static List<?> listOf(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    /** One item when a scheme uses the OAuth2 device authorization grant. */
    public List<Boolean> deviceAuthorization() {
        return when("hasOAuth2DeviceAuthorization");
    }

    /** One item when a scheme uses the OAuth2 authorization code grant. */
    public List<Boolean> authorizationCode() {
        return when("hasOAuth2AuthorizationCode");
    }

    /** One item when a scheme is HTTP Digest. */
    public List<Boolean> digestAuth() {
        return when("hasDigestAuth");
    }

    /** One item when the client takes a credential per security scheme. */
    public List<Boolean> schemeBlocks() {
        return when("hasClientSchemes");
    }

    /** One item when a scheme sends an API key in a header. */
    public List<Boolean> apiKeyHeaderBlocks() {
        return when("hasApiKeyHeaderNames");
    }

    /** The headers that carry an API key, each name as the inside of a string literal. */
    public List<Map<String, String>> apiKeyHeaders() {
        final List<Map<String, String>> headers = new ArrayList<>();
        for (final Object row : listOf(data.get("apiKeyHeaderNames"))) {
            final Map<?, ?> header = (Map<?, ?>) row;
            headers.add(Map.of(
                    "literal", BetterSwiftCodegen.escapeSwiftString(Objects.toString(header.get("name"), "")),
                    "lowerLiteral", BetterSwiftCodegen.escapeSwiftString(Objects.toString(header.get("nameLower"), ""))));
        }
        return headers;
    }

    /** The declared servers, each with the separator that follows it in a list. */
    public List<SwiftOperationView.Item> serverConfigs() {
        return SwiftOperationView.items(listOf(data.get("serverConfigs")), row -> ((Map<?, ?>) row)::get);
    }

    /** The first error schema of the document, when it has one. */
    public List<Map<String, Object>> firstErrorSchemas() {
        final List<?> schemas = listOf(data.get("errorSchemas"));
        if (schemas.isEmpty() || !SwiftOperationView.truthy(data.get("hasErrorSchemas"))) {
            return List.of();
        }
        final Map<String, Object> schema = new java.util.HashMap<>();
        ((Map<?, ?>) schemas.get(0)).forEach((key, value) -> schema.put(String.valueOf(key), value));
        schema.put("familyParents", OptionalBlock.when(SwiftOperationView.truthy(schema.get("parentIsFamily"))));
        return List.of(schema);
    }

    /** The first scheme that sends an API key, when there is one. */
    public List<Object> firstApiKeySchemes() {
        final List<Object> schemes = new ArrayList<>();
        for (final Object row : listOf(data.get("perSchemeAuthEntries"))) {
            if (SwiftOperationView.truthy(((Map<?, ?>) row).get("isFirstApiKeyScheme"))) {
                schemes.add(Objects.requireNonNull(row));
            }
        }
        return schemes;
    }

    /** The operations of the Pet group, when the document has one. */
    public List<Object> petGroups() {
        return OptionalBlock.of(data.get("petGroup"));
    }
}
