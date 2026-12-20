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
            "issueTrackerUrl", "hasSchemeCredentials", "hasSecuritySchemeDescriptions", "hasOAuth2DeviceAuthorization",
            "hasDigestAuth", "hasBasicAuth", "hasApiKeyAuth", "hasOAuth2ClientCredentials", "hasOAuth2AuthorizationCode",
            "hasOAuth2Password", "hasOAuth2Implicit", "hasOpenIdConnect", "hasAnyOAuth2", "hasServers",
            "hasPagedOperation");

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
            out.put(section, OptionalBlock.when(PhpSupportView.truthy(data.get(section))));
        }
        final Object name = data.get("packageName");
        out.put("packageLabel", PhpSupportView.truthy(name)
                ? String.valueOf(name)
                : "openapi/" + Objects.toString(data.get("invokerPackage"), "").toLowerCase(Locale.ROOT));
        out.put("noEnvVars", OptionalBlock.when(!PhpSupportView.truthy(data.get("credentialSchemeEnvVars"))));
        out.put("schemeParams", schemeParams());
        out.put("schemeDescriptions", schemeDescriptions());
        sample(out, "example", PhpSupportView.truthy(data.get("hasExampleOperation")), "exampleOperation",
                "exampleOperationGroup");
        sample(out, "binary", PhpSupportView.truthy(data.get("hasBinaryStreamOperation")), "binaryStreamOperation",
                "binaryStreamGroup");
        sample(out, "jsonLines", PhpSupportView.truthy(data.get("hasJsonLinesStreamOperation")),
                "jsonLinesStreamOperation", "jsonLinesStreamGroup");
        sample(out, "sse", PhpSupportView.truthy(data.get("hasSseStreamOperation")), "sseStreamOperation",
                "sseStreamGroup");
        sample(out, "paged", true, "pagedOperation", "pagedGroup");
        final CodegenOperation first = firstOperation();
        out.put("firstOperations", OptionalBlock.of(first));
        out.put("firstSignature", signature(first));
        out.put("firstFields", OptionalBlock.of(firstField()));
        return out;
    }

    private void sample(final Map<String, Object> out, final String kind, final boolean wanted,
            final String operationKey, final String groupKey) {
        final Object operation = data.get(operationKey);
        final CodegenOperation found = wanted && operation instanceof CodegenOperation
                ? (CodegenOperation) operation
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
        if (!(call instanceof DecidedOperationView)) {
            return out;
        }
        for (final DecidedOperationView.Argument argument : ((DecidedOperationView) call).callSignatureNoServer()) {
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
        final Object group = ((Map<?, ?>) ((List<?>) apis).get(0)).get("operations");
        final Object operations = group instanceof Map ? ((Map<?, ?>) group).get("operation") : null;
        return operations instanceof List && !((List<?>) operations).isEmpty()
                ? (CodegenOperation) ((List<?>) operations).get(0)
                : null;
    }

    /** The first property of the first model, when that model is not an enum: the sample copies it. */
    @Nullable
    private Map<String, Object> firstField() {
        final Object models = data.get("models");
        if (!(models instanceof List) || ((List<?>) models).isEmpty()) {
            return null;
        }
        final Object row = ((List<?>) models).get(0);
        final Object model = row instanceof ModelMap ? ((ModelMap) row).getModel() : ((Map<?, ?>) row).get("model");
        if (!(model instanceof CodegenModel)) {
            return null;
        }
        final Object view = ((CodegenModel) model).vendorExtensions.get("decided");
        if (!(view instanceof DecidedModel)) {
            return null;
        }
        final DecidedModel decided = (DecidedModel) view;
        if (decided.enumeration() || decided.fields().isEmpty()) {
            return null;
        }
        final DecidedModel.Field field = decided.fields().get(0);
        return Map.of("classname", ((CodegenModel) model).classname,
                "pascalName", Objects.toString(field.pascalName(), ""),
                "name", field.name());
    }
}
