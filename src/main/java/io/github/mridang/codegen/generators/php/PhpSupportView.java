package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.model.ModelMap;

/**
 * What the supporting-file templates of PHP print, as values and lists: the optional blocks of the
 * client, its tests and its package files are each a list that is empty when the block is left out.
 */
final class PhpSupportView {

    private final Map<String, Object> data;
    private final DocText text;
    private final UnaryOperator<String> jsonText;

    private PhpSupportView(final Map<String, Object> data, final DocText text, final UnaryOperator<String> jsonText) {
        this.data = data;
        this.text = text;
        this.jsonText = jsonText;
    }

    /**
     * The view the supporting files read as {@code phpSupport}.
     *
     * @param data the processed data of the supporting files
     * @param text the doc comment text rules of the language
     * @param jsonText writes text as the body of a double-quoted literal
     * @return the values and lists of the templates
     */
    static Map<String, Object> of(final Map<String, Object> data, final DocText text,
            final UnaryOperator<String> jsonText) {
        return new PhpSupportView(data, text, jsonText).view();
    }

    private Map<String, Object> view() {
        final Map<String, Object> out = new HashMap<>();
        final DecidedClient client = data.get("decided") instanceof DecidedClient
                ? (DecidedClient) data.get("decided")
                : null;
        out.put("digests", OptionalBlock.when(client != null && OptionalBlock.isSet(client.clientHasDigestAuth())));
        out.put("apiKeyRedirects",
                OptionalBlock.when(client != null && OptionalBlock.isSet(client.clientHasApiKeyHeaderNames())));
        out.put("deviceAuthorizations",
                OptionalBlock.when(client != null && OptionalBlock.isSet(client.clientHasOAuth2DeviceAuthorization())));
        for (final String[] scheme : new String[][] {
                {"apiKeySchemes", "apiKeyScheme"}, {"bearerSchemes", "bearerScheme"}, {"basicSchemes", "basicScheme"},
                {"authCodeSchemes", "oauthAuthCodeScheme"}, {"clientCredentialsSchemes", "oauthClientCredentialsScheme"},
                {"passwordSchemes", "oauthPasswordScheme"}, {"implicitSchemes", "oauthImplicitScheme"},
                {"deviceSchemes", "oauthDeviceAuthorizationScheme"}}) {
            out.put(scheme[0], scheme(data.get(scheme[1])));
        }
        final Object metadata = data.get("oauth2MetadataUrlSchemes");
        out.put("metadataTests", OptionalBlock.of(metadata instanceof List && !((List<?>) metadata).isEmpty()
                ? Map.of("schemes", metadata)
                : null));
        final Object errors = data.get("errorSchemas");
        out.put("firstErrorSchemas", OptionalBlock.of(OptionalBlock.isSet(data.get("hasErrorSchemas"))
                && errors instanceof List && !((List<?>) errors).isEmpty()
                ? ((List<?>) errors).get(0)
                : null));
        out.put("examples", OptionalBlock.when(OptionalBlock.isSet(data.get("generateExamples"))));
        out.put("exampleCalls", OptionalBlock.of(exampleCall()));
        out.put("noExampleCalls", OptionalBlock.when(!OptionalBlock.isSet(data.get("hasExampleOperation"))));
        final boolean unitTests = OptionalBlock.isSet(data.get("emitUnitTests"));
        out.put("unitTests", OptionalBlock.when(unitTests));
        out.put("noUnitTests", OptionalBlock.when(!unitTests));
        out.put("integrationTests", OptionalBlock.when(OptionalBlock.isSet(data.get("generateTests"))));
        final Object description = data.get("appDescription");
        out.put("descriptions", OptionalBlock.of(description == null ? null : jsonText.apply(description.toString())));
        out.put("defaultDescriptions", OptionalBlock.when(description == null));
        out.put("roundTripClasses", roundTripClasses());
        final boolean clientSchemes = client != null && OptionalBlock.isSet(client.clientHasClientSchemes());
        out.put("hostAuthenticator", clientSchemes
                ? "$authenticator ?? (array_values($schemeAuthenticators)[0] ?? null)"
                : "$authenticator");
        out.put("credentialList", clientSchemes
                ? "$authenticator, ...array_values($schemeAuthenticators)"
                : "$authenticator");
        out.put("wrapperTests", OptionalBlock.when(OptionalBlock.isSet(data.get("hasSchemeCredentials"))));
        out.put("firstSchemeCredentials", first(data.get("schemeCredentials")));
        out.put("firstGroups", firstGroup());
        final Object constrained = data.get("constraintModelsBySubtype");
        out.put("constrained", OptionalBlock.when(OptionalBlock.isSet(data.get("hasConstraintModels"))));
        out.put("unconstrained", OptionalBlock.when(!OptionalBlock.isSet(constrained)));
        out.put("servers", servers());
        return out;
    }

    private static List<?> first(@Nullable final Object rows) {
        return rows instanceof List && !((List<?>) rows).isEmpty() ? List.of(((List<?>) rows).get(0)) : List.of();
    }

    /** The operations of the first API group, which the client tests call through. */
    private List<?> firstGroup() {
        final Object info = data.get("apiInfo");
        final List<?> group = first(info instanceof Map ? ((Map<?, ?>) info).get("apis") : null);
        if (group.isEmpty()) {
            return List.of();
        }
        final Object operations = ((Map<?, ?>) group.get(0)).get("operations");
        return operations == null ? List.of() : List.of(operations);
    }


    private static List<Map<String, Object>> scheme(@Nullable final Object scheme) {
        if (!(scheme instanceof Map)) {
            return List.of();
        }
        final Map<String, Object> out = new HashMap<>();
        ((Map<?, ?>) scheme).forEach((key, value) -> out.put(String.valueOf(key), value));
        out.put("scoped", OptionalBlock.when(OptionalBlock.isSet(out.get("hasScopes"))));
        return List.of(out);
    }

    @Nullable
    private Map<String, Object> exampleCall() {
        final Object operation = data.get("exampleOperation");
        if (!OptionalBlock.isSet(data.get("hasExampleOperation")) || !(operation instanceof CodegenOperation)) {
            return null;
        }
        final Object group = data.get("exampleOperationGroup");
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        final boolean returns = ((CodegenOperation) operation).returnType != null;
        final Map<String, Object> call = new HashMap<>();
        call.put("group", Objects.toString(property, ""));
        call.put("operationId", ((CodegenOperation) operation).operationId);
        call.put("results", OptionalBlock.when(returns));
        call.put("voids", OptionalBlock.when(!returns));
        return call;
    }

    private List<String> roundTripClasses() {
        final List<String> out = new ArrayList<>();
        final Object rows = data.get("roundTripModels");
        if (rows instanceof List) {
            for (final Object row : (List<?>) rows) {
                final Map<?, ?> map = (Map<?, ?>) row;
                final Object model = map instanceof ModelMap ? ((ModelMap) map).getModel() : map.get("model");
                final boolean tuple = model instanceof org.openapitools.codegen.CodegenModel
                        && OptionalBlock.isSet(((org.openapitools.codegen.CodegenModel) model).vendorExtensions.get("isTuple"));
                if (!tuple) {
                    out.add(model instanceof org.openapitools.codegen.CodegenModel && map.get("classname") == null
                            ? ((org.openapitools.codegen.CodegenModel) model).classname
                            : String.valueOf(map.get("classname")));
                }
            }
        }
        return out;
    }

    private static String literal(@Nullable final Object value) {
        return PhpModelDescriptor.DESCRIPTOR.escapeString(Objects.toString(value, ""));
    }

    private List<Map<String, Object>> servers() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object configs = data.get("serverConfigs");
        if (!(configs instanceof List)) {
            return out;
        }
        for (final Object config : (List<?>) configs) {
            final Map<?, ?> server = (Map<?, ?>) config;
            final Object description = server.get("serverDescription");
            final Object name = server.get("serverName");
            final Map<String, Object> row = new HashMap<>();
            row.put("index", server.get("serverIndex"));
            row.put("urlDoc", text.comment(Objects.toString(server.get("serverUrl"), "")));
            row.put("urlLiteral", literal(server.get("serverUrl")));
            row.put("descriptionDocs", OptionalBlock.of(description == null ? null : text.comment(description.toString())));
            row.put("descriptions", OptionalBlock.of(description == null ? null : literal(description)));
            row.put("noDescriptions", OptionalBlock.when(description == null));
            row.put("names", OptionalBlock.of(name == null ? null : literal(name)));
            row.put("noNames", OptionalBlock.when(name == null));
            final boolean variables = OptionalBlock.isSet(server.get("hasVariables"));
            row.put("variableSets", OptionalBlock.of(variables
                    ? Map.of("variables", variables(server.get("serverVariables")))
                    : null));
            row.put("noVariables", OptionalBlock.when(!variables));
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> variables(@Nullable final Object variables) {
        final List<Map<String, Object>> out = new ArrayList<>();
        if (!(variables instanceof List)) {
            return out;
        }
        for (final Object each : (List<?>) variables) {
            final Map<?, ?> variable = (Map<?, ?>) each;
            final Object description = variable.get("varDescription");
            final boolean enumerated = OptionalBlock.isSet(variable.get("hasEnumValues"));
            final List<Map<String, Object>> values = new ArrayList<>();
            final Object declared = variable.get("varEnumValues");
            if (enumerated && declared instanceof List) {
                final List<?> list = (List<?>) declared;
                for (int i = 0; i < list.size(); i++) {
                    values.add(Map.of("literal", literal(list.get(i)), "separator", i + 1 < list.size() ? ", " : ""));
                }
            }
            final Map<String, Object> row = new HashMap<>();
            row.put("nameLiteral", literal(variable.get("varName")));
            row.put("defaultLiteral", literal(variable.get("varDefault")));
            row.put("descriptions", OptionalBlock.of(description == null ? null : literal(description)));
            row.put("noDescriptions", OptionalBlock.when(description == null));
            row.put("enums", OptionalBlock.of(enumerated ? Map.of("values", values) : null));
            row.put("noEnums", OptionalBlock.when(!enumerated));
            out.add(row);
        }
        return out;
    }
}
