package io.github.mridang.codegen.generators.python;

import io.github.mridang.codegen.generators.model.DocText;
import io.github.mridang.codegen.generators.operation.DecidedOperationView;
import io.github.mridang.codegen.generators.OptionalBlock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;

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
        return OptionalBlock.isSet(data.get(key));
    }


    private List<?> list(String key) {
        final Object value = data.get(key);
        return value instanceof List ? (List<?>) value : List.of();
    }








    /** The password grant in an SDK that has no client-credentials grant. */
    public boolean oauth2PasswordOnly() {
        return !has("hasOAuth2ClientCredentials") && has("hasOAuth2Password");
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are set. */
    public java.util.Map<String, List<Boolean>> when() {
        return io.github.mridang.codegen.generators.DecidedFlags.when(this);
    }

    /** The flags of this view and the shared views it reads, by name, printed when they are not set. */
    public java.util.Map<String, List<Boolean>> unless() {
        return io.github.mridang.codegen.generators.DecidedFlags.unless(this);
    }






    /** The operation the examples call, as no item or one. */
    public List<Object> exampleOperations() {
        return OptionalBlock.of(has("hasExampleOperation") ? data.get("exampleOperation") : null);
    }

    /** The API group of the operation the examples call, as no item or one. */
    public List<Object> exampleGroups() {
        return OptionalBlock.of(data.get("exampleOperationGroup"));
    }

    public boolean noExampleCall() {
        return !has("hasExampleOperation");
    }


    public boolean noApiKeyHeaders() {
        return !has("hasApiKeyHeaderNames");
    }

    /** The words that say the spec declares no API-key header, or none. */
    public String noApiKeyHeadersText() {
        return noApiKeyHeaders() ? "none declared in this spec" : "";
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
    @javax.annotation.Nullable
    public String manifestProjectNames() {
        return has("appDescription") ? null : quotedBody.apply(text("projectName"));
    }

    /** The values of this view by name, as blocks of one item or none. */
    public java.util.Map<String, List<Object>> opt() {
        return io.github.mridang.codegen.generators.DecidedFlags.value(this);
    }


    public boolean fileLicense() {
        return !has("licenseIsSpdx");
    }

    /** The license line of the manifest for an SPDX identifier, or none. */
    public String licenseLine() {
        return has("licenseIsSpdx") ? "license = \"" + text("licenseId") + "\"" : "";
    }

    /** The license line of the manifest for a license file, or none. */
    public String fileLicenseLine() {
        return fileLicense() ? "license = {file = \"LICENSE\"}" : "";
    }

    /** The server-variable name that the server module imports, or none when there are no variables. */
    public String serverVariableImport() {
        return has("hasAnyServerVariables") ? ", ServerVariable" : "";
    }

    /** The test directory of the type-check target, or none when the SDK has no generated tests. */
    public String typecheckTestsText() {
        return has("generateTests")
                ? " test/ $(if $(shell find spec -name '*.py' -print -quit 2>/dev/null),spec/)"
                : "";
    }

    /** The export of the HTTP signing configuration in the package list, with its line break, or none. */
    public String httpSigningExportLine() {
        return has("hasHttpSignatureMethods") ? "'HttpSigningConfiguration',\n    " : "";
    }


    /** The authors, each with the separator that follows it. */
    public List<Map<String, Object>> authorNames() {
        return PythonOperationView.separated(list("authorsList"), ", ");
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


    /** The servers of the document, each with its literals and its optional blocks. */
    public List<Map<String, Object>> servers() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("serverConfigs")) {
            final Map<String, Object> row = copy(item);
            row.put("pyUrl", literal.apply(String.valueOf(row.get("serverUrl"))));
            optional(row, "pyDescription", row.get("serverDescription"));
            optional(row, "pyName", row.get("serverName"));
            row.put("pyDescribed", OptionalBlock.when(OptionalBlock.isSet(row.get("serverDescription"))));
            final boolean variables = OptionalBlock.isSet(row.get("hasVariables"));
            row.put("pyWithVariables", OptionalBlock.when(variables));
            row.put("pyWithoutVariables", OptionalBlock.when(!variables));
        row.put("pyWithoutVariablesText", variables ? "" : "variables={},");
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
        optional(row, "pyDescription", row.get("varDescription"));
        final List<Map<String, String>> values = new ArrayList<>();
        final Object declared = row.get("varEnumValues");
        final List<?> items = OptionalBlock.isSet(row.get("hasEnumValues")) && declared instanceof List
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

    /** Puts the literal of a value under {@code key} + "OrNone": the literal, or None when there is no value. */
    private void optional(Map<String, Object> row, String key, @Nullable Object value) {
        final boolean present = value != null && OptionalBlock.isSet(value);
        row.put(key + "OrNone", present ? literal.apply(String.valueOf(value)) : "None");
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
        row.put("pyNested", OptionalBlock.when(OptionalBlock.isSet(row.get("hasNestedModel"))));
        row.put("pyNestedItems", OptionalBlock.when(OptionalBlock.isSet(row.get("hasNestedItemsModel"))));
        return row;
    }

    /** The per-scheme authenticators the generated tests run over. */
    public List<Map<String, Object>> schemeEntries() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : list("perSchemeAuthEntries")) {
            final Map<String, Object> row = copy(item);
            flag(row, "pyBearer", row.get("isBearer"));
            flag(row, "pyBasic", row.get("isBasic"));
            flag(row, "pyApiKey", row.get("isApiKey"));
            row.put("pyEnvParams", PythonOperationView.separated(row.get("envParams"), ", "));
            out.add(row);
        }
        return out;
    }

    /** Puts the Python boolean of a flag under {@code key} + "Text", True when the flag is set. */
    private static void flag(Map<String, Object> row, String key, @Nullable Object value) {
        row.put(key + "Text", OptionalBlock.isSet(value) ? "True" : "False");
    }

    /** The API groups of the client, each with its operations as {@code pyOperations}. */
    public List<Map<String, Object>> groups() {
        final Object info = data.get("apiInfo");
        final Object apis = info instanceof Map ? ((Map<?, ?>) info).get("apis") : null;
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object api : apis instanceof List ? (List<?>) apis : List.of()) {
            final Map<String, Object> row = copy(api);
            final Object operations = row.get("operations");
            final List<Map<String, Object>> calls = new ArrayList<>();
            if (operations instanceof Map) {
                row.putAll(copy(operations));
                final Object declared = ((Map<?, ?>) operations).get("operation");
                for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
                    calls.add(operationRow((CodegenOperation) item));
                }
            }
            row.put("pyOperations", calls);
            out.add(row);
        }
        return out;
    }

    /** The first API group, as no item or one. */
    public List<Map<String, Object>> firstGroups() {
        return first(groups());
    }

    private static Map<String, Object> operationRow(CodegenOperation operation) {
        final Map<String, Object> row = new HashMap<>();
        row.put("operationId", operation.operationId);
        row.put("httpMethod", operation.httpMethod);
        row.put("path", operation.path);
        row.put("vendorExtensions", operation.vendorExtensions);
        row.put("pyOperation", List.of(operation));
        final Object call = operation.vendorExtensions.get("decided");
        final boolean streamOnly = call instanceof DecidedOperationView && ((DecidedOperationView) call).callStreamOnly();
        row.put("pyStreamOnly", OptionalBlock.when(streamOnly));
        row.put("streamSuffix", streamOnly ? "_stream" : "");
        row.put("pyNotStreamOnly", OptionalBlock.when(!streamOnly));
        final boolean scoped =
                call instanceof DecidedOperationView && OptionalBlock.isSet(((DecidedOperationView) call).callScopeSummary());
        final Object opView = operation.vendorExtensions.get("op");
        row.put("scopeOrNone", scoped && opView instanceof Map
                ? String.valueOf(((Map<?, ?>) opView).get("scopeSummary")) : "none");
        final Object view = operation.vendorExtensions.get("op");
        final Object settingsOnly = view instanceof Map ? ((Map<?, ?>) view).get("optionsCallSettingsOnly") : null;
        flag(row, "pyCallSettingsOnly", settingsOnly);
        return row;
    }


    /** The scheme credential names as prose, ": `a`, `b`", or the empty text when the client has none. */
    public String schemesNoteText() {
        final List<String> names = new ArrayList<>();
        for (final Map<String, Object> scheme : schemes()) {
            names.add("`" + Objects.toString(scheme.get("paramName"), "") + "`");
        }
        return names.isEmpty() ? "" : ": " + String.join(", ", names);
    }

    /** The scheme credential names as reStructuredText, " (``a``, ``b``)", or the empty text when the client has none. */
    public String schemesNoteRst() {
        final List<String> names = new ArrayList<>();
        for (final Map<String, Object> scheme : schemes()) {
            names.add("``" + Objects.toString(scheme.get("paramName"), "") + "``");
        }
        return names.isEmpty() ? "" : " (" + String.join(", ", names) + ")";
    }

    /** The scheme credentials of the client, each marked when another one follows it. */
    public List<Map<String, Object>> schemes() {
        final List<?> items = list("clientSchemes");
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            final Map<String, Object> row = copy(items.get(i));
            row.put("pyMore", OptionalBlock.when(i < items.size() - 1));
            out.add(row);
        }
        return out;
    }

    /** The first scheme credential, as no item or one. */
    public List<?> firstSchemes() {
        return first(list("clientSchemes"));
    }


    public List<String> recursionLimits() {
        return url("recursionLimit");
    }

    /** The exported model names, each marked when another one follows it. */
    public List<Map<String, Object>> modelExports() {
        final List<?> models = list("models");
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < models.size(); i++) {
            final CodegenModel model = (CodegenModel) ((Map<?, ?>) models.get(i)).get("model");
            out.add(Map.of(
                    "classname",
                    Objects.requireNonNull(model).classname,
                    "pyMore",
                    OptionalBlock.when(i < models.size() - 1)));
        }
        return out;
    }

    /** The models the round-trip test draws values for: every model that is not a tuple. */
    public List<String> roundTripNames() {
        final List<String> out = new ArrayList<>();
        for (final Object item : list("roundTripModels")) {
            final Object model = ((Map<?, ?>) item).get("model");
            if (model instanceof CodegenModel
                    && !OptionalBlock.isSet(((CodegenModel) model).vendorExtensions.get("isTuple"))) {
                out.add(((CodegenModel) model).classname);
            }
        }
        return out;
    }

    private static <T> List<T> first(List<T> items) {
        return items.isEmpty() ? List.of() : List.of(items.get(0));
    }
}
