package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;

/**
 * What the logicless SDK-wide templates read, as {@code pySdk}: which optional blocks of the
 * supporting files are printed, each a list of no items or one, and the lists with their
 * separators. It reads the supporting-file data when the template asks.
 */
public final class PythonSdkView {

    private final Map<String, Object> data;
    private final UnaryOperator<String> literal;

    private final UnaryOperator<String> quotedBody;

    PythonSdkView(Map<String, Object> data, UnaryOperator<String> literal, UnaryOperator<String> quotedBody) {
        this.data = data;
        this.literal = literal;
        this.quotedBody = quotedBody;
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

    private String text(String key) {
        final Object value = data.get(key);
        return value == null ? "" : value.toString();
    }

    /** The description of the application, escaped for a manifest string, as no item or one. */
    public List<String> manifestDescriptions() {
        return OptionalBlock.of(
                has("appDescription")
                        ? quotedBody.apply(DocText.Unescape.DOUBLE_QUOTED.apply(text("appDescription")))
                        : null);
    }

    /** The project name, escaped for the manifest description that stands in for a missing one. */
    public List<String> manifestProjectNames() {
        return OptionalBlock.of(has("appDescription") ? null : quotedBody.apply(text("projectName")));
    }

    public List<Boolean> spdxLicense() {
        return when("licenseIsSpdx");
    }

    public List<Boolean> fileLicense() {
        return OptionalBlock.when(!has("licenseIsSpdx"));
    }

    public List<Boolean> authors() {
        return when("hasAuthors");
    }

    /** The authors, each with the separator that follows it. */
    public List<Map<String, Object>> authorNames() {
        return PythonOperationView.separated(list("authorsList"), ", ");
    }

    public List<Boolean> projectUrls() {
        return when("hasProjectUrls");
    }

    public List<String> repositoryUrls() {
        return url("repositoryUrl");
    }

    public List<String> homepageUrls() {
        return url("homepageUrl");
    }

    public List<String> documentationUrls() {
        return url("documentationUrl");
    }

    public List<String> issueTrackerUrls() {
        return url("issueTrackerUrl");
    }

    private List<String> url(String key) {
        return OptionalBlock.of(has(key) ? text(key) : null);
    }

    public List<Boolean> serverVariables() {
        return when("hasAnyServerVariables");
    }

    /** The servers of the document, each with its literals and its optional blocks. */
    public List<Map<String, Object>> servers() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("serverConfigs")) {
            final Map<String, Object> row = copy(item);
            row.put("pyUrl", literal.apply(String.valueOf(row.get("serverUrl"))));
            row.put("pyDescription", literalOrNone(row.get("serverDescription")));
            row.put("pyName", literalOrNone(row.get("serverName")));
            row.put("pyDescribed", OptionalBlock.when(PythonParameterView.present(row.get("serverDescription"))));
            final boolean variables = PythonParameterView.present(row.get("hasVariables"));
            row.put("pyWithVariables", OptionalBlock.when(variables));
            row.put("pyWithoutVariables", OptionalBlock.when(!variables));
            final List<Map<String, Object>> rows = new ArrayList<>();
            final Object declared = row.get("serverVariables");
            for (final Object variable : declared instanceof List ? (List<?>) declared : List.of()) {
                rows.add(serverVariable(variable));
            }
            row.put("pyVariables", rows);
            out.add(row);
        }
        return out;
    }

    private Map<String, Object> serverVariable(Object item) {
        final Map<String, Object> row = copy(item);
        row.put("pyDefault", literal.apply(String.valueOf(row.get("varDefault"))));
        row.put("pyDescription", literalOrNone(row.get("varDescription")));
        final List<Map<String, String>> values = new ArrayList<>();
        final Object declared = row.get("varEnumValues");
        final List<?> items = PythonParameterView.present(row.get("hasEnumValues")) && declared instanceof List
                ? (List<?>) declared
                : List.of();
        for (int i = 0; i < items.size(); i++) {
            values.add(Map.of(
                    "literal", literal.apply(String.valueOf(items.get(i))),
                    "separator", i == items.size() - 1 ? "" : " "));
        }
        row.put("pyEnumValues", values);
        return row;
    }

    private String literalOrNone(@Nullable Object value) {
        return value != null && PythonParameterView.present(value) ? literal.apply(value.toString()) : "None";
    }

    private static Map<String, Object> copy(Object item) {
        final Map<String, Object> row = new HashMap<>();
        ((Map<?, ?>) item).forEach((key, value) -> row.put(String.valueOf(key), value));
        return row;
    }

    /** The models with constraint checks, each with the properties that are checked. */
    public List<Map<String, Object>> constraintModels() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("constraintModels")) {
            final CodegenModel model = (CodegenModel) item;
            final Map<String, Object> row = new HashMap<>();
            row.put("classFilename", model.classFilename);
            row.put("classname", model.classname);
            final List<Map<String, Object>> properties = new ArrayList<>();
            final Object declared = model.vendorExtensions.get("constraintProps");
            for (final Object property : declared instanceof List ? (List<?>) declared : List.of()) {
                properties.add(constraintProperty(property));
            }
            row.put("pyProperties", properties);
            out.add(row);
        }
        return out;
    }

    private Map<String, Object> constraintProperty(Object item) {
        final Map<String, Object> row = copy(item);
        row.put("pyName", literal.apply(String.valueOf(row.get("name"))));
        final List<Map<String, Object>> checks = new ArrayList<>();
        final Object declared = row.get("checks");
        for (final Object check : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<String, Object> copied = copy(check);
            copied.put("pyMessage", literal.apply(String.valueOf(copied.get("message"))));
            checks.add(copied);
        }
        row.put("pyChecks", checks);
        row.put("pyNested", OptionalBlock.when(PythonParameterView.present(row.get("hasNestedModel"))));
        row.put("pyNestedItems", OptionalBlock.when(PythonParameterView.present(row.get("hasNestedItemsModel"))));
        return row;
    }

    /** The per-scheme authenticators the generated tests run over. */
    public List<Map<String, Object>> schemeEntries() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("perSchemeAuthEntries")) {
            final Map<String, Object> row = copy(item);
            row.put("pyBearer", bool(row.get("isBearer")));
            row.put("pyBasic", bool(row.get("isBasic")));
            row.put("pyApiKey", bool(row.get("isApiKey")));
            row.put("pyEnvParams", PythonOperationView.separated(row.get("envParams"), ", "));
            out.add(row);
        }
        return out;
    }

    private static String bool(@Nullable Object value) {
        return PythonParameterView.present(value) ? "True" : "False";
    }
}
