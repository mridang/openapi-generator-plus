package io.github.mridang.codegen.generators.kotlin;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;

/**
 * Prepares what the logicless Kotlin templates of the client print: the client itself, its servers, the
 * build file, the README and the skills file.
 */
final class KotlinClientViews {

    /** The readme paragraph about the device authorization flow, printed when the client has that scheme. */
    private static final String DEVICE_AUTHORIZATION_PARAGRAPH = "The device authorization flow (RFC 8628) gets an"
            + " OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and"
            + " verification URI to show to the user, then pollForToken() to wait for the approval.";

    /** The readme paragraph about HTTP Digest, printed when the client has a digest scheme. */
    private static final String DIGEST_PARAGRAPH = "HTTP Digest schemes get a DigestAuthenticator built from a"
            + " username and a password: the first request goes without credentials, and the SDK answers the"
            + " server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because"
            + " it needs a native Kerberos library.";

    private KotlinClientViews() {}

    /**
     * The view of the files that are generated once for the client.
     *
     * @param data the data of the supporting files
     * @param singleLine writes a description on one line
     * @return the values and lists, by the name the templates use
     */
    static Map<String, Object> of(Map<String, Object> data, UnaryOperator<String> singleLine) {
        final Map<String, Object> out = new LinkedHashMap<>();
        metadata(out, data);
        buildFile(out, data);
        for (final String flag : List.of(
                "hasInfoBlock", "generateTests", "generateExamples", "hasOpenTelemetryAdapter", "hasDigestAuth",
                "hasClientSchemes", "hasBasicAuth", "hasApiKeyAuth", "hasOAuth2ClientCredentials",
                "hasOAuth2AuthorizationCode", "hasOAuth2Password", "hasOAuth2DeviceAuthorization",
                "hasOAuth2Implicit", "hasOpenIdConnect", "hasAnyOAuth2", "hasServers", "hasApiKeyHeaderNames")) {
            out.put(flag, OptionalBlock.when(OptionalBlock.isSet(data.get(flag))));
        }
        final boolean digest = OptionalBlock.isSet(data.get("hasDigestAuth"));
        out.put("digestAuthenticatorImportLines", OptionalBlock.of(digest
                ? "import " + java.util.Objects.toString(data.get("invokerPackage"), "") + ".auth.DigestAuthenticator"
                : null));
        out.put("digestParagraphs", OptionalBlock.of(digest ? DIGEST_PARAGRAPH : null));
        out.put("deviceAuthorizationParagraphs", OptionalBlock.of(
                OptionalBlock.isSet(data.get("hasOAuth2DeviceAuthorization")) ? DEVICE_AUTHORIZATION_PARAGRAPH : null));
        schemes(out, data, singleLine);
        final List<Map<String, Object>> headers = apiKeyHeaders(rows(data.get("apiKeyHeaderNames")));
        out.put("apiKeyHeaders", headers);
        out.put("firstApiKeyHeaders", headers.isEmpty() ? List.of() : List.of(headers.getFirst()));
        out.put("sensitiveWordTests", sensitiveWordTests(
                io.github.mridang.codegen.generators.SensitiveValues.SENSITIVE_HEADER_WORDS));
        final List<Map<?, ?>> errors =
                OptionalBlock.isSet(data.get("hasErrorSchemas")) ? rows(data.get("errorSchemas")) : List.of();
        out.put("firstErrorSchemas", errors.isEmpty() ? List.of() : List.of(errors.getFirst()));
        out.put("servers", servers(rows(data.get("serverConfigs"))));
        groups(out, data);
        examples(out, data);
        out.put("modelCopies", modelCopies(data.get("models")));
        return out;
    }

    private static List<Object> ofValue(@Nullable Object value) {
        return value != null && OptionalBlock.isSet(value) ? List.of(value) : List.of();
    }

    private static List<Object> ofEscaped(@Nullable Object value) {
        return value != null && OptionalBlock.isSet(value) ? List.of(escape(value)) : List.of();
    }

    private static String escape(@Nullable Object value) {
        return KotlinModelDescriptor.DESCRIPTOR.stringBody(value == null ? "" : value.toString());
    }

    /**
     * A string literal of an optional text, or the null literal when the text is not set.
     *
     * @param set whether the text is set
     * @param value the text
     * @return the quoted and escaped literal, or null
     */
    static String quotedOrNull(boolean set, @Nullable Object value) {
        return set ? "\"" + escape(value) + "\"" : "null";
    }

    static List<Map<?, ?>> rows(@Nullable Object value) {
        final List<Map<?, ?>> out = new ArrayList<>();
        if (value instanceof List) {
            for (final Object row : (List<?>) value) {
                out.add((Map<?, ?>) row);
            }
        }
        return out;
    }

    private static void metadata(Map<String, Object> out, Map<String, Object> data) {
        for (final String key : List.of(
                "appSummary", "infoContactName", "infoContactEmail", "infoContactUrl", "infoTermsOfService",
                "repositoryUrl", "homepageUrl", "documentationUrl", "issueTrackerUrl")) {
            out.put(key, ofValue(data.get(key)));
        }
        final Object license = data.get("licenseName");
        final Map<String, Object> named = new LinkedHashMap<>();
        if (license != null) {
            named.put("name", license);
            named.put("urls", ofValue(data.get("licenseUrl")));
        }
        out.put("licenses", OptionalBlock.isSet(license) ? List.of(named) : List.of());
        final List<Map<?, ?>> authors =
                OptionalBlock.isSet(data.get("hasAuthors")) ? rows(data.get("authorList")) : List.of();
        final List<Map<String, Object>> names = new ArrayList<>();
        for (final Map<?, ?> author : authors) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("separator", names.isEmpty() ? "" : ", ");
            row.put("name", author.get("name"));
            row.put("literal", escape(author.get("name")));
            names.add(row);
        }
        out.put("authors", names.isEmpty() ? List.of() : List.of(Map.of("names", names)));
    }

    private static void buildFile(Map<String, Object> out, Map<String, Object> data) {
        final boolean spdx = OptionalBlock.isSet(data.get("licenseIsSpdx"));
        out.put("licenseComment", (spdx ? "// SPDX-License-Identifier: " : "// License: ")
                + java.util.Objects.toString(data.get("licenseIdLine"), ""));
        final Object contact = data.get("infoContactName");
        final Map<String, Object> developer = new LinkedHashMap<>();
        if (contact != null) {
            developer.put("name", escape(contact));
            developer.put("urls", ofEscaped(data.get("infoContactUrl")));
        }
        out.put("contacts", OptionalBlock.isSet(contact) ? List.of(developer) : List.of());
        out.put("homepageLiterals", ofEscaped(data.get("homepageUrl")));
        out.put("repositoryLiterals", ofEscaped(data.get("repositoryUrl")));
        out.put("issueTrackerLiterals", ofEscaped(data.get("issueTrackerUrl")));
        final List<String> extra = new ArrayList<>();
        if (OptionalBlock.isSet(data.get("generateTests"))) {
            extra.add("src/test/kotlin");
            extra.add("src/spec/kotlin");
        }
        if (OptionalBlock.isSet(data.get("generateExamples"))) {
            extra.add("src/examples/kotlin");
        }
        final List<Map<String, Object>> directories = new ArrayList<>();
        for (final String path : extra) {
            directories.add(Map.of("path", path, "separator", directories.isEmpty() ? "" : ", "));
        }
        out.put("sourceDirectories", directories);
        final List<String> testSources = new ArrayList<>(List.of("\"\\\"src/test/kotlin\\\"\"", "\"\\\"src/spec/kotlin\\\"\""));
        if (OptionalBlock.isSet(data.get("generateExamples"))) {
            testSources.add("\"\\\"src/examples/kotlin\\\"\"");
        }
        out.put("testSourceLiterals", String.join(", ", testSources));
    }

    private static void schemes(
            Map<String, Object> out, Map<String, Object> data, UnaryOperator<String> singleLine) {
        final List<Map<String, Object>> schemes = new ArrayList<>();
        for (final Map<?, ?> scheme : rows(data.get("clientSchemes"))) {
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("scheme", scheme);
            row.put("literal", escape(scheme.get("schemeId")));
            row.put("separator", schemes.isEmpty() ? "" : ",");
            schemes.add(row);
        }
        out.put("schemes", schemes);
        out.put("firstSchemes", schemes.isEmpty() ? List.of() : List.of(schemes.getFirst()));
        final List<Map<String, Object>> descriptions = new ArrayList<>();
        final boolean described = OptionalBlock.isSet(data.get("hasSecuritySchemeDescriptions"));
        if (described) {
            for (final Map<?, ?> scheme : rows(data.get("securitySchemeDescriptions"))) {
                final Map<String, Object> row = new LinkedHashMap<>();
                row.put("schemeId", scheme.get("schemeId"));
                final Object description = scheme.get("description");
                row.put("text", singleLine.apply(description == null ? "" : description.toString()));
                descriptions.add(row);
            }
        }
        out.put("schemeDescriptions",
                described ? List.of(Map.of("rows", descriptions)) : List.of());
        out.put("schemeVariables", OptionalBlock.isSet(data.get("hasSecuritySchemeEnvVars"))
                ? List.of(Map.of("rows", rows(data.get("securitySchemeEnvVars")))) : List.of());
    }

    /**
     * The test that a lower-cased header name contains one of the sensitive words, joined with the logical or.
     *
     * @param words the sensitive words, in any order
     * @return the Kotlin condition text, the words sorted
     */
    static String sensitiveWordTests(java.util.Collection<String> words) {
        final List<String> sorted = new java.util.ArrayList<>(words);
        java.util.Collections.sort(sorted);
        final List<String> tests = new java.util.ArrayList<>();
        for (final String word : sorted) {
            tests.add("lower.contains(\"" + word + "\")");
        }
        return String.join(" || ", tests);
    }

    private static List<Map<String, Object>> apiKeyHeaders(List<Map<?, ?>> headers) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<?, ?> header : headers) {
            out.add(Map.of("literal", java.util.Objects.toString(header.get("nameLowerLiteral"), ""), "nameLiteral", java.util.Objects.toString(header.get("nameLiteral"), "")));
        }
        return out;
    }

    static List<Map<String, Object>> servers(List<Map<?, ?>> configs) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < configs.size(); i++) {
            final Map<?, ?> config = configs.get(i);
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("server", config);
            row.put("separator", i == configs.size() - 1 ? "" : ",");
            row.put("urlLiteral", escape(config.get("serverUrl")));
            final Object description = config.get("serverDescription");
            final boolean described = OptionalBlock.isSet(description);
            row.put("descriptions", OptionalBlock.of(
                    described ? java.util.Objects.toString(config.get("serverDescriptionDoc"), "") : null));
            row.put("descriptionArgument", quotedOrNull(described, description));
            final Object name = config.get("serverName");
            row.put("nameArgument", quotedOrNull(OptionalBlock.isSet(name), name));
            final boolean variable = OptionalBlock.isSet(config.get("hasVariables"));
            row.put("variableMaps", variable
                    ? List.of(Map.of("variables", variables(rows(config.get("serverVariables"))))) : List.of());
            row.put("emptyVariableMap", variable ? "" : "emptyMap()");
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> variables(List<Map<?, ?>> variables) {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < variables.size(); i++) {
            final Map<?, ?> variable = variables.get(i);
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("nameLiteral", escape(variable.get("varName")));
            row.put("defaultLiteral", escape(variable.get("varDefault")));
            row.put("descriptionArgument", quotedOrNull(
                    OptionalBlock.isSet(variable.get("varDescription")), variable.get("varDescription")));
            row.put("values", variable.get("varEnumValuesLiteral"));
            row.put("separator", i == variables.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    private static void groups(Map<String, Object> out, Map<String, Object> data) {
        final List<Map<?, ?>> groups = new ArrayList<>();
        final List<Map<String, Object>> operations = new ArrayList<>();
        final List<Map<String, Object>> groupMethods = new ArrayList<>();
        final List<Map<String, Object>> firstOperations = new ArrayList<>();
        final Object info = data.get("apiInfo");
        final List<Map<?, ?>> apis = info instanceof Map ? rows(((Map<?, ?>) info).get("apis")) : List.of();
        for (int i = 0; i < apis.size(); i++) {
            final Object group = apis.get(i).get("operations");
            if (!(group instanceof Map)) {
                continue;
            }
            groups.add((Map<?, ?>) group);
            final Object list = ((Map<?, ?>) group).get("operation");
            final List<?> ops = list instanceof List ? (List<?>) list : List.of();
            groupMethods.add(methods((Map<?, ?>) group, ops));
            for (int j = 0; j < ops.size(); j++) {
                final CodegenOperation op = (CodegenOperation) ops.get(j);
                operations.add(scoped(op));
                if (i == 0 && j == 0) {
                    firstOperations.add(call(op, group));
                }
            }
        }
        out.put("groups", groups);
        out.put("firstGroups",
                groups.isEmpty() || !(apis.getFirst().get("operations") instanceof Map)
                        ? List.of() : List.of(groups.getFirst()));
        out.put("operations", operations);
        out.put("groupMethods", groupMethods);
        out.put("firstOperations", firstOperations);
    }

    static Map<String, Object> methods(Map<?, ?> group, List<?> operations) {
        final List<Map<String, Object>> rows = new ArrayList<>();
        for (final Object item : operations) {
            final CodegenOperation op = (CodegenOperation) item;
            final Object call = op.vendorExtensions.get("decided");
            final boolean streamOnly = call instanceof DecidedOperationView decidedOperationView && decidedOperationView.callStreamOnly();
            final Map<String, Object> row = new LinkedHashMap<>();
            row.put("listedMethods", streamOnly
                    ? List.of(String.valueOf(decorator(op, "streamMethodName")))
                    : List.of(op.operationId, String.valueOf(decorator(op, "httpInfoName"))));
            rows.add(row);
        }
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("group", group);
        out.put("methods", rows);
        return out;
    }

    static Map<String, Object> scoped(CodegenOperation op) {
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("operation", op);
        final Object call = op.vendorExtensions.get("decided");
        final boolean scopes = call instanceof DecidedOperationView decidedOperationView
                && OptionalBlock.isSet(decidedOperationView.callScopeSummary());
        row.put("scope", scopes ? decorator(op, "scopeSummary") : "none");
        return row;
    }

    @Nullable
    private static Object decorator(CodegenOperation op, String key) {
        final Object decorators = op.vendorExtensions.get("op");
        return decorators instanceof Map ? ((Map<?, ?>) decorators).get(key) : null;
    }

    private static void examples(Map<String, Object> out, Map<String, Object> data) {
        final boolean plain = OptionalBlock.isSet(data.get("hasExampleOperation"));
        out.put("examples", example(data, plain, "exampleOperation", "exampleOperationGroup"));
        out.put("closedClientName", OptionalBlock.of(plain
                ? null : java.util.Objects.toString(data.get("clientClassName"), "")));
        out.put("binaryStreams", guarded(data, "hasBinaryStreamOperation", "binaryStream"));
        out.put("jsonLinesStreams", guarded(data, "hasJsonLinesStreamOperation", "jsonLinesStream"));
        out.put("sseStreams", guarded(data, "hasSseStreamOperation", "sseStream"));
        out.put("pagedSections", OptionalBlock.isSet(data.get("hasPagedOperation"))
                ? List.of(Map.of("calls", example(data, true, "pagedOperation", "pagedGroup"))) : List.of());
    }

    private static List<Map<String, Object>> guarded(Map<String, Object> data, String flag, String stem) {
        return OptionalBlock.isSet(data.get(flag))
                ? List.of(Map.of("calls", example(data, true, stem + "Operation", stem + "Group"))) : List.of();
    }

    private static List<Map<String, Object>> example(
            Map<String, Object> data, boolean shown, String operation, String group) {
        final Object op = data.get(operation);
        return shown && op instanceof CodegenOperation codegenOperation
                ? List.of(call(codegenOperation, data.get(group))) : List.of();
    }

    static Map<String, Object> call(CodegenOperation op, @Nullable Object group) {
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("operation", op);
        out.put("property", group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null);
        out.put("returning", OptionalBlock.when(OptionalBlock.isSet(op.returnType)));
        out.put("voidCallLines", OptionalBlock.of(OptionalBlock.isSet(op.returnType) ? null
                : "runBlocking { client." + out.get("property") + "." + op.operationId + "() }"));
        out.put("bodyModels", OptionalBlock.of(
                op.bodyParam != null && op.bodyParam.isModel ? op.bodyParam.dataType : null));
        final Object call = op.vendorExtensions.get("decided");
        final List<Map<String, Object>> arguments = new ArrayList<>();
        final List<Object> options = new ArrayList<>();
        if (call instanceof DecidedOperationView decidedOperationView) {
            for (final DecidedOperationView.Argument argument : decidedOperationView.callSignatureNoServer()) {
                final Map<String, Object> row = new LinkedHashMap<>();
                row.put("argument", argument);
                row.put("separator", arguments.isEmpty() ? "" : ", ");
                arguments.add(row);
                if (argument.argOptions()) {
                    options.add(argument);
                }
            }
        }
        out.put("arguments", arguments);
        out.put("options", options);
        final Object pagination = decorator(op, "pagination");
        final Map<?, ?> paged = pagination instanceof Map ? (Map<?, ?>) pagination : Map.of();
        out.put("itemModels", ofValue(paged.get("itemModel")));
        final boolean url = OptionalBlock.isSet(paged.get("isUrlPaged"));
        out.put("pageKeyType", url ? "Unit" : java.util.Objects.toString(paged.get("cursorType"), ""));
        return out;
    }

    static List<Map<String, Object>> modelCopies(@Nullable Object models) {
        if (!(models instanceof List) || ((List<?>) models).isEmpty()) {
            return List.of();
        }
        final CodegenModel first = ((ModelMap) ((List<?>) models).getFirst()).getModel();
        if (first.isEnum || first.vars.isEmpty()) {
            return List.of();
        }
        final CodegenProperty property = first.vars.getFirst();
        final Map<String, Object> row = new LinkedHashMap<>();
        row.put("classname", first.classname);
        row.put("property", property);
        return List.of(row);
    }
}
