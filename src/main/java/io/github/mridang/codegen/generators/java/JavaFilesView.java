package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.model.DecidedModel;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import org.openapitools.codegen.CodegenModel;
import org.openapitools.codegen.CodegenOperation;
import org.openapitools.codegen.CodegenProperty;
import org.openapitools.codegen.model.ModelMap;

/**
 * The lists the logicless templates of the Java supporting files loop over, read as {@code
 * javaFiles}. Every answer is read from the template data when it is asked for.
 */
public final class JavaFilesView {

    private final Map<String, Object> data;
    private final Map<String, Object> properties;
    private final DocText docText;

    JavaFilesView(Map<String, Object> data, Map<String, Object> properties, DocText docText) {
        this.data = data;
        this.properties = properties;
        this.docText = docText;
    }

    private @Nullable Object value(String key) {
        final Object own = data.get(key);
        return own != null ? own : properties.get(key);
    }

    private static boolean truthy(@Nullable Object value) {
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof Collection) {
            return !((Collection<?>) value).isEmpty();
        }
        return value != null && !"".equals(value);
    }

    private List<Boolean> when(String key) {
        return OptionalBlock.when(truthy(value(key)));
    }

    private List<Boolean> unless(String key) {
        return OptionalBlock.when(!truthy(value(key)));
    }

    private List<Object> present(String key) {
        final Object found = value(key);
        return truthy(found) ? List.of(found) : List.of();
    }

    private List<?> rows(String key) {
        final Object found = value(key);
        return found instanceof List ? (List<?>) found : List.of();
    }

    private static String literal(@Nullable Object text) {
        return BetterJavaCodegen.escapeForJavaString(String.valueOf(text));
    }

    private static String unescaped(@Nullable Object text) {
        return DocText.Unescape.DOUBLE_QUOTED.apply(String.valueOf(text));
    }

    /** One item when the client supports digest authentication. */
    public List<Boolean> digest() {
        return when("hasDigestAuth");
    }

    /** One item when the client supports basic authentication. */
    public List<Boolean> basic() {
        return when("hasBasicAuth");
    }

    /** One item when the client supports bearer authentication. */
    public List<Boolean> bearer() {
        return when("hasBearerAuth");
    }

    /** One item when the client supports API key authentication. */
    public List<Boolean> apiKey() {
        return when("hasApiKeyAuth");
    }

    /** One item when a scheme uses the OAuth 2.0 device authorization flow. */
    public List<Boolean> deviceAuthorization() {
        return when("hasOAuth2DeviceAuthorization");
    }

    /** The headers that carry an API key. */
    public List<?> apiKeyHeaders() {
        return rows("apiKeyHeaderNames");
    }

    /** One item when a header carries an API key, holding all of them. */
    public List<Map<String, Object>> apiKeyHeaderSets() {
        if (!truthy(value("hasApiKeyHeaderNames"))) {
            return List.of();
        }
        final List<Map<String, Object>> names = new ArrayList<>();
        for (final Object header : apiKeyHeaders()) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) header).forEach((key, item) -> row.put(String.valueOf(key), item));
            row.put("end", names.size() == apiKeyHeaders().size() - 1 ? "" : ",");
            names.add(row);
        }
        return List.of(Map.of("names", names));
    }

    /** One item when the serializer reads and writes JsonNullable. */
    public List<Boolean> nullableModule() {
        return when("openApiNullable");
    }

    /** One item when tests are generated. */
    public List<Boolean> tests() {
        return when("generateTests");
    }

    /** One item when examples are generated. */
    public List<Boolean> examples() {
        return when("generateExamples");
    }

    /** The description of the package, when the document has one. */
    public List<String> descriptions() {
        final Object description = value("appDescription");
        return truthy(description) ? List.of(unescaped(description)) : List.of();
    }

    /** One item when the document has no description. */
    public List<Boolean> undescribed() {
        return unless("appDescription");
    }

    /** The homepage, when one is configured. */
    public List<Object> homepages() {
        return present("homepageUrl");
    }

    /** The repository, when one is configured. */
    public List<Object> repositories() {
        return present("repositoryUrl");
    }

    /** The issue tracker, when one is configured. */
    public List<Object> issueTrackers() {
        return present("issueTrackerUrl");
    }

    /** The organization of the document's contact, when it names one. */
    public List<Map<String, Object>> organizations() {
        final Object name = value("infoContactName");
        if (!truthy(name)) {
            return List.of();
        }
        return List.of(Map.of("name", String.valueOf(name), "urls", present("infoContactUrl")));
    }

    /** One item when authors are configured, holding all of them. */
    public List<Map<String, Object>> developerBlocks() {
        final List<?> authors = rows("authorList");
        return authors.isEmpty() ? List.of() : List.of(Map.of("developers", authors));
    }

    private List<Map<?, ?>> groupRows() {
        final List<Map<?, ?>> out = new ArrayList<>();
        final Object info = value("apiInfo");
        if (info instanceof Map) {
            final Object apis = ((Map<?, ?>) info).get("apis");
            if (apis instanceof List) {
                for (final Object api : (List<?>) apis) {
                    final Object operations = ((Map<?, ?>) api).get("operations");
                    if (operations instanceof Map) {
                        out.add((Map<?, ?>) operations);
                    }
                }
            }
        }
        return out;
    }

    /** The API groups of the client, in order. */
    public List<Map<?, ?>> groups() {
        return groupRows();
    }

    /** The API groups of the client, each with how its interface lists every operation. */
    public List<Map<String, Object>> groupListings() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<?, ?> group : groupRows()) {
            final Map<String, Object> row = new HashMap<>();
            group.forEach((key, item) -> row.put(String.valueOf(key), item));
            final List<Map<String, Object>> listed = new ArrayList<>();
            final Object operations = group.get("operation");
            for (final Object operation : operations instanceof List ? (List<?>) operations : List.of()) {
                listed.add(listing((CodegenOperation) operation));
            }
            row.put("listings", listed);
            out.add(row);
        }
        return out;
    }

    static Map<String, Object> listing(CodegenOperation operation) {
        final Object decorators = operation.vendorExtensions.get("op");
        final Map<?, ?> op = decorators instanceof Map ? (Map<?, ?>) decorators : Map.of();
        final boolean streamOnly = truthy(op.get("streamOnly"));
        final Map<String, Object> row = new HashMap<>();
        row.put("streamed", streamOnly ? List.of(String.valueOf(op.get("streamMethodName"))) : List.of());
        row.put("called", streamOnly ? List.of() : List.of(operation.operationId));
        return row;
    }

    /** The first API group, when there is one. */
    public List<Map<?, ?>> firstGroups() {
        final List<Map<?, ?>> groups = groupRows();
        return groups.isEmpty() ? List.of() : List.of(groups.get(0));
    }

    /** The first schema error type, when the document declares one. */
    public List<?> firstErrorSchemas() {
        final List<?> schemas = rows("errorSchemas");
        return schemas.isEmpty() ? List.of() : List.of(schemas.get(0));
    }

    /** One item when a security scheme reads a credential from the environment, holding the rows. */
    public List<Map<String, Object>> environmentTables() {
        if (!truthy(value("hasSecuritySchemeEnvVars"))) {
            return List.of();
        }
        return List.of(Map.of("credentialRows", rows("securitySchemeEnvVars")));
    }

    private List<Map<String, Object>> ended(String key) {
        final List<?> found = rows(key);
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : found) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) item).forEach((name, cell) -> row.put(String.valueOf(name), cell));
            row.put("end", out.size() == found.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    /** The pieces of the document the round-trip test decodes. */
    public List<Map<String, Object>> roundTripChunks() {
        return ended("roundTripSchemaChunks");
    }

    /** The models the round-trip test covers. */
    public List<Map<String, Object>> roundTrips() {
        return ended("roundTripModels");
    }

    /** The security schemes a client holds one credential for. */
    public List<Map<String, Object>> schemes() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object scheme : rows("clientSchemes")) {
            final Map<String, Object> row = new HashMap<>();
            ((Map<?, ?>) scheme).forEach((key, item) -> row.put(String.valueOf(key), item));
            final String id = String.valueOf(row.get("schemeId"));
            row.put("schemeDoc", docText.comment(id));
            row.put("schemeLiteral", literal(id));
            out.add(row);
        }
        return out;
    }

    /** One item when the client holds credentials per scheme. */
    public List<Boolean> schemeSetters() {
        return when("hasClientSchemes");
    }

    /** The configured servers, in declaration order. */
    public List<Map<String, Object>> servers() {
        final List<?> configs = rows("serverConfigs");
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < configs.size(); i++) {
            final Map<?, ?> server = (Map<?, ?>) configs.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("serverIndex", server.get("serverIndex"));
            row.put("serverUrl", server.get("serverUrl"));
            row.put("urlLiteral", literal(server.get("serverUrl")));
            final Object description = server.get("serverDescription");
            row.put("docs", truthy(description) ? List.of(String.valueOf(server.get("serverDescriptionDoc"))) : List.of());
            row.put("described", truthy(description) ? List.of(literal(unescaped(description))) : List.of());
            row.put("undescribed", OptionalBlock.when(!truthy(description)));
            final Object name = server.get("serverName");
            row.put("named", truthy(name) ? List.of(literal(name)) : List.of());
            row.put("unnamed", OptionalBlock.when(!truthy(name)));
            final boolean variable = truthy(server.get("hasVariables"));
            row.put("withVariables", variable ? List.of(Map.of("variables", variables(server))) : List.of());
            row.put("withoutVariables", OptionalBlock.when(!variable));
            row.put("end", i == configs.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> variables(Map<?, ?> server) {
        final Object found = server.get("serverVariables");
        final List<?> variables = found instanceof List ? (List<?>) found : List.of();
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < variables.size(); i++) {
            final Map<?, ?> variable = (Map<?, ?>) variables.get(i);
            final Map<String, Object> row = new HashMap<>();
            row.put("varName", variable.get("varName"));
            row.put("defaultLiteral", literal(variable.get("varDefault")));
            final Object description = variable.get("varDescription");
            row.put("described", truthy(description) ? List.of(literal(unescaped(description))) : List.of());
            row.put("undescribed", OptionalBlock.when(!truthy(description)));
            row.put("varEnumValuesLiteral", variable.get("varEnumValuesLiteral"));
            row.put("end", i == variables.size() - 1 ? "" : ",");
            out.add(row);
        }
        return out;
    }

    /** The operation the quickstart calls, when the document has one it can call. */
    public List<Map<String, Object>> exampleCalls() {
        final Object found = value("exampleOperation");
        if (!truthy(value("hasExampleOperation")) || found == null) {
            return List.of();
        }
        final Object group = value("exampleOperationGroup");
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        final CodegenOperation operation = (CodegenOperation) found;
        final Map<String, Object> call = new HashMap<>();
        call.put("group", property);
        call.put("operationId", operation.operationId);
        call.put("returning", OptionalBlock.when(operation.returnType != null));
        call.put("voiding", OptionalBlock.when(operation.returnType == null));
        return List.of(call);
    }

    /** One item when the quickstart calls no operation. */
    public List<Boolean> noExampleCall() {
        return unless("hasExampleOperation");
    }

    /** The models registered for reflection, with the enums declared inside each. */
    public List<Map<String, Object>> reflected() {
        final List<?> models = rows("models");
        final List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < models.size(); i++) {
            final CodegenModel model = ((ModelMap) models.get(i)).getModel();
            final Object decided = model.vendorExtensions.get("decided");
            final Map<String, Object> row = new HashMap<>();
            row.put("classname", model.classname);
            row.put("enums", decided instanceof DecidedModel ? ((DecidedModel) decided).declaredEnumNames() : List.of());
            row.put("end", i == models.size() - 1 ? "" : ",\n");
            out.add(row);
        }
        return out;
    }

    /** The models whose request bodies are checked, with the checks of each property. */
    public List<Map<String, Object>> constrained() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object item : rows("constraintModels")) {
            final CodegenModel model = (CodegenModel) item;
            final List<Map<String, Object>> props = new ArrayList<>();
            final Object found = model.vendorExtensions.get("constraintProps");
            for (final Object entry : found instanceof List ? (List<?>) found : List.of()) {
                props.add(constrainedProperty((Map<?, ?>) entry));
            }
            out.add(Map.of("classname", model.classname, "properties", props));
        }
        return out;
    }

    /** The constrained models in parts, each small enough for one class and one method of the JVM. */
    public List<Map<String, Object>> constrainedParts() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final List<Map<String, Object>> part : io.github.mridang.codegen.generators.ConstraintChecks.parts(constrained())) {
            out.add(Map.of("part", out.size(), "partModels", part));
        }
        return out;
    }

    private static Map<String, Object> constrainedProperty(Map<?, ?> entry) {
        final CodegenProperty property = (CodegenProperty) java.util.Objects.requireNonNull(entry.get("prop"));
        final Map<String, Object> row = new HashMap<>();
        row.put("name", entry.get("name"));
        row.put("wireLiteral", property.vendorExtensions.get("wireLiteral"));
        final List<Map<String, Object>> checks = new ArrayList<>();
        for (final Object item : (List<?>) java.util.Objects.requireNonNull(entry.get("checks"))) {
            final Map<?, ?> check = (Map<?, ?>) item;
            final Map<String, Object> call = new HashMap<>();
            call.put("checkOpen", check.get("checkOpen"));
            call.put("checkOperand", check.get("checkOperand"));
            call.put("messageLiteral", literal(check.get("message")));
            checks.add(call);
        }
        row.put("checks", checks);
        row.put("nested", OptionalBlock.when(truthy(entry.get("hasNestedModel"))));
        row.put("nestedItems", OptionalBlock.when(truthy(entry.get("hasNestedItemsModel"))));
        return row;
    }
}
