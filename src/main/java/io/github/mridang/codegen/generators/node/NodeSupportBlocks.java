package io.github.mridang.codegen.generators.node;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

/** The values and lists the logicless templates of the client and its supporting files read. */
final class NodeSupportBlocks {

    private static final List<String> CHECK_KEYWORDS = List.of("minLength", "maxLength", "pattern", "minimum",
            "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf", "minItems", "maxItems",
            "minProperties", "maxProperties");

    private final DocText doc;
    private final UnaryOperator<String> literal;

    /**
     * @param doc the doc comment rules of the language
     * @param literal how a text is written as a TypeScript string literal
     */
    NodeSupportBlocks(DocText doc, UnaryOperator<String> literal) {
        this.doc = doc;
        this.literal = literal;
    }

    private static boolean on(@Nullable Object value) {
        if (value instanceof List) {
            return !((List<?>) value).isEmpty();
        }
        return OptionalBlock.isSet(value);
    }

    private static List<Boolean> when(@Nullable Object value) {
        return OptionalBlock.when(on(value));
    }

    private static List<?> list(@Nullable Object value) {
        return value instanceof List ? (List<?>) value : List.of();
    }

    private static String text(@Nullable Object value) {
        return NodeTemplateBlocks.string(value);
    }

    /**
     * Puts the lists of every supporting file that has its decisions on the shared data.
     *
     * @param data the template data, after the shared decisions were made
     */
    void apply(Map<String, Object> data) {
        client(data);
        barrel(data);
        servers(data);
        manifest(data);
        constraints(data);
        tests(data);
    }

    /** Puts the lists of the usage example and of the generated tests. */
    void tests(Map<String, Object> data) {
        final boolean hasExample = on(data.get("hasExampleOperation"));
        final Object example = data.get("exampleOperation");
        final Object group = data.get("exampleOperationGroup");
        final List<Map<String, Object>> examples = new ArrayList<>();
        if (hasExample && example instanceof CodegenOperation op) {
            examples.add(Map.of("nickname", text(op.nickname),
                    "clientPropertyName", group instanceof Map ? text(((Map<?, ?>) group).get("clientPropertyName")) : "",
                    "returnsBlocks", OptionalBlock.when(op.returnType != null),
                    "voidBlocks", OptionalBlock.when(op.returnType == null)));
        }
        data.put("exampleCalls", examples);
        data.put("closeOnlyLines", OptionalBlock.of(hasExample ? null : "await client.close();"));

        final List<?> errors = on(data.get("hasErrorSchemas")) ? list(data.get("errorSchemas")) : List.of();
        data.put("firstErrorSchemas", errors.isEmpty() ? List.of() : List.of(errors.getFirst()));
        data.put("apiKeyHeaderBlocks", when(data.get("hasApiKeyHeaderNames")));
        data.put("apiKeyHeaderItems", NodeOperationBlocks.separated(list(data.get("apiKeyHeaderNames")), ", "));
        data.put("deviceFlowBlocks", when(data.get("hasOAuth2DeviceAuthorization")));
        data.put("schemeImportItems", NodeOperationBlocks.separated(list(data.get("perSchemeAuthImports")), ", "));
        data.put("metadataSchemeBlocks", when(data.get("oauth2MetadataUrlSchemes")));
        data.put("revocationSchemeBlocks", when(data.get("revocationUrlSchemes")));

        final Object info = data.get("apiInfo");
        final List<?> apis = info instanceof Map ? list(((Map<?, ?>) info).get("apis")) : List.of();
        final List<Map<String, Object>> first = new ArrayList<>();
        for (final Object entry : apis) {
            final Object operations = ((Map<?, ?>) entry).get("operations");
            if (!(operations instanceof Map)) {
                continue;
            }
            @SuppressWarnings("unchecked")
            final Map<String, Object> group2 = (Map<String, Object>) operations;
            final List<String> listed = new ArrayList<>();
            final List<String> members = new ArrayList<>();
            for (final Object operation : list(group2.get("operation"))) {
                final CodegenOperation op = (CodegenOperation) operation;
                final Object found = op.vendorExtensions.get("op");
                final Map<?, ?> decided = found instanceof Map ? (Map<?, ?>) found : Map.of();
                final List<String> names = new ArrayList<>(on(decided.get("streamOnly"))
                        ? List.of(text(decided.get("streamMethodName")))
                        : List.of(op.nickname, text(decided.get("httpInfoName"))));
                names.add(text(decided.get("asRequestName")));
                if (on(decided.get("hasStreamingResponse"))) {
                    names.add(text(decided.get("streamingResponseName")));
                }
                if (on(decided.get("hasPagesMethod"))) {
                    names.add(text(decided.get("pagesMethodName")));
                }
                listed.addAll(names);
                members.addAll(names);
                final Object paging = decided.get("pagination");
                if (paging instanceof Map && on(((Map<?, ?>) paging).get("isUrlPaged"))) {
                    members.add(text(decided.get("pageFetchName")));
                }
            }
            group2.put("nodeListedMethods", listed);
            group2.put("nodeClassMethods", members);
            if (first.isEmpty() && entry == apis.getFirst()) {
                final List<?> ops = list(group2.get("operation"));
                first.add(Map.of("clientPropertyName", text(group2.get("clientPropertyName")),
                        "classname", text(group2.get("classname")),
                        "apiInterfaceName", text(group2.get("apiInterfaceName")),
                        "classFilename", text(group2.get("classFilename")),
                        "nickname", ops.isEmpty() ? "" : text(((CodegenOperation) ops.getFirst()).nickname)));
            }
        }
        data.put("firstApis", first);
    }

    /** Puts the lists of the client class. */
    void client(Map<String, Object> data) {
        final List<?> schemes = list(data.get("clientSchemes"));
        data.put("firstClientSchemes", schemes.isEmpty() ? List.of() : List.of(schemes.getFirst()));
        data.put("firstSchemeArgument", firstSchemeArgument(schemes, on(data.get("hasClientSchemes"))));
    }

    /**
     * The argument of the client example that the first security scheme fills: the scheme named after its
     * parameter, then the bare authenticator when the client has no scheme of its own.
     *
     * @param schemes the client schemes
     * @param hasClientSchemes whether the client has a scheme of its own
     * @return the argument text, empty when there is neither
     */
    static String firstSchemeArgument(List<?> schemes, boolean hasClientSchemes) {
        final StringBuilder argument = new StringBuilder();
        if (!schemes.isEmpty()) {
            argument.append(text(((Map<?, ?>) schemes.getFirst()).get("paramName"))).append(": schemeAuthenticator");
        }
        if (!hasClientSchemes) {
            argument.append("authenticator");
        }
        return argument.toString();
    }

    /** Puts the lists of the package entry point. */
    void barrel(Map<String, Object> data) {
        for (final String flag : List.of("BasicAuth", "DigestAuth", "ApiKeyAuth", "OAuth2ClientCredentials",
                "OAuth2Password", "OAuth2AuthorizationCode", "OAuth2Implicit", "OAuth2DeviceAuthorization",
                "OpenIdConnect")) {
            data.put("barrel" + flag + "Blocks", when(data.get("has" + flag)));
        }
        data.put("barrelOAuth2TokenBlocks", OptionalBlock.when(Stream.of("OAuth2ClientCredentials", "OAuth2Password",
                "OAuth2AuthorizationCode", "OAuth2DeviceAuthorization", "OpenIdConnect")
                .anyMatch(flag -> on(data.get("has" + flag)))));
        data.put("barrelClientAuthMethodBlocks", OptionalBlock.when(
                on(data.get("hasOAuth2ClientCredentials")) || on(data.get("hasOAuth2Password"))));
    }

    /** Puts the lists of the servers class and of each of its servers. */
    void servers(Map<String, Object> data) {
        data.put("serverVariableImport", on(data.get("hasAnyServerVariables")) ? ", ServerVariable" : "");
        final List<Map<String, Object>> rows = new ArrayList<>();
        final List<Map<String, Object>> names = new ArrayList<>();
        final List<?> configs = list(data.get("serverConfigs"));
        for (int i = 0; i < configs.size(); i++) {
            final Map<?, ?> server = (Map<?, ?>) configs.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("serverIndex", server.get("serverIndex"));
            row.put("serverUrl", server.get("serverUrl"));
            row.put("serverUrlLiteral", server.get("serverUrlLiteral"));
            row.put("descriptionLines", NodeTemplateBlocks.text(server.get("serverDescription"), doc::line));
            row.put("descriptionValue", literalOrNull(server.get("serverDescription")));
            row.put("nameValue", literalOrNull(server.get("serverName")));
            row.put("plainBlocks", OptionalBlock.when(!on(server.get("hasVariables"))));
            final List<?> declared = list(server.get("serverVariables"));
            final List<Map<String, Object>> variables = new ArrayList<>();
            for (int j = 0; j < declared.size(); j++) {
                final Map<?, ?> variable = (Map<?, ?>) declared.get(j);
                final List<String> values = new ArrayList<>();
                if (on(variable.get("hasEnumValues"))) {
                    list(variable.get("varEnumValues")).forEach(value -> values.add(literal.apply(text(value))));
                }
                variables.add(Map.of(
                        "varNameLiteral", text(variable.get("varNameLiteral")),
                        "defaultValue", literal.apply(text(variable.get("varDefault"))),
                        "descriptionValue", literalOrNull(variable.get("varDescription")),
                        "enumValues", String.join(", ", values),
                        "separator", j + 1 < declared.size() ? "," : ""));
            }
            row.put("variableBlocks", on(server.get("hasVariables"))
                    ? List.of(Map.of("variables", variables)) : List.of());
            rows.add(row);
            names.add(Map.of("serverIndex", text(server.get("serverIndex")),
                    "separator", i + 1 < configs.size() ? ", " : ""));
        }
        data.put("serverRows", rows);
        data.put("serverNames", names);
    }

    private String literalOrNull(@Nullable Object value) {
        return on(value) ? literal.apply(text(value)) : "null";
    }

    /** Puts the lists of the package manifest. */
    void manifest(Map<String, Object> data) {
        data.put("manifestLicense", manifestLicense(on(data.get("licenseIsSpdx")), text(data.get("licenseId"))));
        for (final String key : List.of("authorsJson", "homepageUrlJson", "repositoryUrlJson", "issueTrackerUrlJson")) {
            data.put(key + "Lines", NodeTemplateBlocks.text(data.get(key), UnaryOperator.identity()));
        }
        if (!on(data.get("authorsJson"))) {
            // The contact of the document is the author when the authors option names none.
            data.put("authorsJsonLines", NodeTemplateBlocks.text(data.get("contactPersonJson"), UnaryOperator.identity()));
        }
    }

    /** Puts the lists of the constraint validator on its models, properties and checks. */
    @SuppressWarnings("unchecked")
    void constraints(Map<String, Object> data) {
        for (final Object entry : list(data.get("constraintModels"))) {
            final CodegenModel model = (CodegenModel) entry;
            model.vendorExtensions.put("nodeClassnameLiteral", literal.apply(model.classname));
            for (final Object item : list(model.vendorExtensions.get("constraintProps"))) {
                final Map<String, Object> property = (Map<String, Object>) item;
                property.put("nameLiteral", literal.apply(text(property.get("name"))));
                property.put("nestedModels", on(property.get("hasNestedModel"))
                        ? List.of(text(property.get("nestedModel"))) : List.of());
                property.put("nestedItemsModels", on(property.get("hasNestedItemsModel"))
                        ? List.of(text(property.get("nestedItemsModel"))) : List.of());
                for (final Object found : list(property.get("checks"))) {
                    check((Map<String, Object>) found);
                }
            }
        }
    }

    private void check(Map<String, Object> check) {
        for (final String keyword : CHECK_KEYWORDS) {
            check.put(keyword + "Blocks", OptionalBlock.when(keyword.equals(check.get("keyword"))));
        }
        check.put("messageLiteral", literal.apply(text(check.get("message"))));
        // An integer limit above 2^53 is a bigint: a comparison of a number or bigint with it is exact.
        final boolean exact = on(check.get("limitBeyondDouble")) && check.get("integerLimit") != null;
        check.put("limitLiteral", exact ? check.get("integerLimit") + "n" : check.get("limitDouble"));
        check.put("limitedValue", exact ? "(property as number | bigint)" : "Number(property)");
        check.put("patternLiteral", literal.apply(text(check.get("pattern"))));
    }

    /**
     * Puts the lists of a scheme authenticator class on its context.
     *
     * @param context the context of the class
     */
    static void schemeAuthenticator(Map<String, Object> context) {
        context.put("deprecatedSchemeBlocks", when(context.get("schemeDeprecated")));
        context.put("metadataUrlBlocks", when(context.get("hasOAuth2MetadataUrl")));
        context.put("revocationUrlBlocks", when(context.get("hasRevocationUrl")));
        final List<?> params = list(context.get("constructorParams"));
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < params.size(); i++) {
            final Map<?, ?> param = (Map<?, ?>) params.get(i);
            rows.add(Map.of("name", text(param.get("name")), "type", text(param.get("type")),
                    "optionalMark", NodeFileBlocks.optionalMark(on(param.get("optional"))),
                    "separator", i + 1 < params.size() ? ", " : ""));
        }
        context.put("parameterRows", rows);
        context.put("superItems", NodeOperationBlocks.separated(list(context.get("superArgs")), ", "));
    }

    /**
     * The license of the package manifest: the SPDX identifier, or the pointer to the license file when the
     * license is not an SPDX identifier.
     *
     * @param spdx whether the license is an SPDX identifier
     * @param licenseId the SPDX identifier, empty otherwise
     * @return the license text
     */
    static String manifestLicense(boolean spdx, String licenseId) {
        return spdx ? licenseId : "SEE LICENSE IN LICENSE";
    }

    /**
     * The status argument that a per-schema error passes on to its status family.
     *
     * @param familyParent whether the error extends a status family
     * @return {@code statusCode, } when it does, else empty
     */
    static String superStatusArgument(boolean familyParent) {
        return familyParent ? "statusCode, " : "";
    }
}
