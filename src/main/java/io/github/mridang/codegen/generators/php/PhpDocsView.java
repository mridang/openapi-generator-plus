package io.github.mridang.codegen.generators.php;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.model.ModelMap;

/**
 * What the README and the SKILLS file of a PHP SDK print beyond plain values: which of their sections
 * the document calls for, and the operations, signatures and names their code samples use.
 */
final class PhpDocsView {

    /** The values whose presence calls for a section or a line of its own. */
    private static final List<String> SECTIONS = List.of(
            "hasInfoBlock", "appSummary", "infoContactName", "infoContactEmail", "infoContactUrl", "licenseName",
            "licenseUrl", "infoTermsOfService", "authorsText", "repositoryUrl", "homepageUrl", "documentationUrl",
            "issueTrackerUrl", "hasSchemeCredentials", "hasSecuritySchemeDescriptions",
            "hasBasicAuth", "hasApiKeyAuth", "hasOAuth2ClientCredentials", "hasOAuth2AuthorizationCode",
            "hasOAuth2Password", "hasOAuth2Implicit", "hasOpenIdConnect", "hasAnyOAuth2", "hasServers",
            "hasPagedOperation");

    /** The sentence the README and the SKILLS file print when the API declares no scheme that reads a variable. */
    private static final String NO_VARIABLE_SENTENCE = "This API declares no basic, bearer, API key, OAuth 2 or"
            + " OpenID Connect scheme, so no variable is read.";

    /** The list item the SKILLS file prints for an API that declares no basic, bearer or API key scheme. */
    private static final String NO_VARIABLE_ITEM = "This API declares no basic, bearer or API key scheme, so no"
            + " variable is read.";

    /** The paragraph the README and the SKILLS file print when the API declares a device authorization scheme. */
    private static final String DEVICE_AUTHORIZATION_SENTENCE = "The device authorization flow (RFC 8628) gets an"
            + " OAuth2DeviceAuthorizationAuthenticator: call requestDeviceAuthorization() to get the user code and"
            + " verification URI to show to the user, then pollForToken() to wait for the approval.";

    /** The paragraph the README and the SKILLS file print when the API declares an HTTP Digest scheme. */
    private static final String DIGEST_SENTENCE = "HTTP Digest schemes get a DigestAuthenticator built from a"
            + " username and a password: the first request goes without credentials, and the SDK answers the"
            + " server's 401 challenge and replays the request once. The Negotiate scheme is not supported, because"
            + " it needs a native Kerberos library.";

    private final Map<String, Object> data;
    private final DocText text;

    private PhpDocsView(final Map<String, Object> data, final DocText text) {
        this.data = data;
        this.text = text;
    }

    /**
     * The view the README and the SKILLS file read as {@code phpDocs}.
     *
     * @param data the processed data of the supporting files
     * @param text the doc comment text rules of the language
     * @return the values and lists of the two templates
     */
    static Map<String, Object> of(final Map<String, Object> data, final DocText text) {
        return new PhpDocsView(data, text).view();
    }

    private Map<String, Object> view() {
        final Map<String, Object> out = new HashMap<>();
        for (final String section : SECTIONS) {
            out.put(section, OptionalBlock.when(OptionalBlock.isSet(data.get(section))));
        }
        final Object name = data.get("packageName");
        out.put("packageLabel", OptionalBlock.isSet(name)
                ? String.valueOf(name)
                : "openapi/" + Objects.toString(data.get("invokerPackage"), "").toLowerCase(Locale.ROOT));
        final boolean noVariables = !OptionalBlock.isSet(data.get("credentialSchemeEnvVars"));
        out.put("unreadVariableLines", OptionalBlock.of(noVariables ? NO_VARIABLE_SENTENCE : null));
        out.put("unreadVariableItems", OptionalBlock.of(noVariables ? NO_VARIABLE_ITEM : null));
        out.put("deviceAuthorizationLines", sentence("hasOAuth2DeviceAuthorization", DEVICE_AUTHORIZATION_SENTENCE));
        out.put("digestAuthLines", sentence("hasDigestAuth", DIGEST_SENTENCE));
        out.put("schemeCredentialLines", OptionalBlock.of(
                OptionalBlock.isSet(data.get("hasSchemeCredentials")) ? schemeCredentialSentence() : null));
        out.put("schemeParams", schemeParams());
        out.put("schemeDescriptions", schemeDescriptions());
        sample(out, "example", OptionalBlock.isSet(data.get("hasExampleOperation")), "exampleOperation",
                "exampleOperationGroup");
        sample(out, "binary", OptionalBlock.isSet(data.get("hasBinaryStreamOperation")), "binaryStreamOperation",
                "binaryStreamGroup");
        sample(out, "jsonLines", OptionalBlock.isSet(data.get("hasJsonLinesStreamOperation")),
                "jsonLinesStreamOperation", "jsonLinesStreamGroup");
        sample(out, "sse", OptionalBlock.isSet(data.get("hasSseStreamOperation")), "sseStreamOperation",
                "sseStreamGroup");
        sample(out, "paged", true, "pagedOperation", "pagedGroup");
        final CodegenOperation first = firstOperation();
        out.put("firstOperations", OptionalBlock.of(first));
        out.put("firstSignature", signature(first));
        out.put("firstFields", OptionalBlock.of(firstField()));
        return out;
    }

    /** A sentence that is printed as one paragraph while its flag is set, and as nothing otherwise. */
    private List<String> sentence(final String flag, final String paragraph) {
        return OptionalBlock.of(OptionalBlock.isSet(data.get(flag)) ? paragraph : null);
    }

    /** The paragraph that names the credential of each scheme and the client call that takes them. */
    private String schemeCredentialSentence() {
        final StringBuilder params = new StringBuilder();
        for (final Map<String, Object> row : schemeParams()) {
            params.append('`').append(row.get("param")).append('`').append(row.get("separator"));
        }
        final Object rows = data.get("schemeCredentials");
        final String firstArgument = rows instanceof List && !((List<?>) rows).isEmpty()
                ? Objects.toString(((Map<?, ?>) ((List<?>) rows).getFirst()).get("param"), "") + ": $credential"
                : "";
        return "Configure one optional credential per security scheme on the client, by name: " + params
                + " (`new " + Objects.toString(data.get("clientClassName"), "") + "(" + firstArgument
                + ")`). Each operation uses the scheme its security requirement names; there is no per-call"
                + " authenticator.";
    }

    private void sample(final Map<String, Object> out, final String kind, final boolean wanted,
            final String operationKey, final String groupKey) {
        final Object operation = data.get(operationKey);
        final CodegenOperation found = wanted && operation instanceof CodegenOperation codegenOperation
                ? codegenOperation
                : null;
        final Object group = data.get(groupKey);
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        out.put(kind + "Operations", OptionalBlock.of(found));
        out.put(kind + "Group", Objects.toString(property, ""));
        out.put(kind + "Signature", signature(found));
    }

    /** The arguments of a sample call, each with its declaration and the text before it in the call. */
    static List<Map<String, Object>> signature(@Nullable final CodegenOperation operation) {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object call = operation == null ? null : operation.vendorExtensions.get("decided");
        if (!(call instanceof DecidedOperationView decidedOperationView)) {
            return out;
        }
        for (final DecidedOperationView.Argument argument : decidedOperationView.callSignatureNoServer()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("separator", out.isEmpty() ? "" : ", ");
            row.put("paramName", argument.get("paramName"));
            row.put("declaration", argument.get("phpParameterNoDefault"));
            row.put("imports", OptionalBlock.of(argument.argOptions() ? argument.get("dataType") : null));
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> schemeParams() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object rows = data.get("schemeCredentials");
        if (rows instanceof List) {
            final List<?> list = (List<?>) rows;
            for (int i = 0; i < list.size(); i++) {
                out.add(Map.of("param", Objects.toString(((Map<?, ?>) list.get(i)).get("param"), ""),
                        "separator", i + 1 < list.size() ? ", " : ""));
            }
        }
        return out;
    }

    private List<Map<String, Object>> schemeDescriptions() {
        final List<Map<String, Object>> out = new ArrayList<>();
        final Object rows = data.get("securitySchemeDescriptions");
        if (rows instanceof List) {
            for (final Object row : (List<?>) rows) {
                final Map<?, ?> scheme = (Map<?, ?>) row;
                out.add(Map.of("schemeId", Objects.toString(scheme.get("schemeId"), ""),
                        "line", text.singleLine(Objects.toString(scheme.get("description"), ""))));
            }
        }
        return out;
    }

    @Nullable
    private CodegenOperation firstOperation() {
        final Object info = data.get("apiInfo");
        final Object apis = info instanceof Map ? ((Map<?, ?>) info).get("apis") : null;
        if (!(apis instanceof List) || ((List<?>) apis).isEmpty()) {
            return null;
        }
        final Object group = ((Map<?, ?>) ((List<?>) apis).getFirst()).get("operations");
        final Object operations = group instanceof Map ? ((Map<?, ?>) group).get("operation") : null;
        return operations instanceof List && !((List<?>) operations).isEmpty()
                ? (CodegenOperation) ((List<?>) operations).getFirst()
                : null;
    }

    /** The first property of the first model, when that model is not an enum: the sample copies it. */
    @Nullable
    private Map<String, Object> firstField() {
        final Object models = data.get("models");
        if (!(models instanceof List) || ((List<?>) models).isEmpty()) {
            return null;
        }
        final Object row = ((List<?>) models).getFirst();
        final Object model = row instanceof ModelMap modelMap ? modelMap.getModel() : ((Map<?, ?>) row).get("model");
        if (!(model instanceof CodegenModel codegenModel)) {
            return null;
        }
        final Object view = codegenModel.vendorExtensions.get("decided");
        if (!(view instanceof DecidedModel decided)) {
            return null;
        }
        if (decided.enumeration() || decided.fields().isEmpty()) {
            return null;
        }
        final DecidedModel.Field field = decided.fields().getFirst();
        return Map.of("classname", codegenModel.classname,
                "pascalName", Objects.toString(field.pascalName(), ""),
                "name", field.name());
    }
}
