package io.github.mridang.codegen.generators.java;

import io.github.mridang.codegen.generators.OptionalBlock;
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
 * The lists the logicless templates of the Java README and SKILLS file loop over, read as {@code
 * javaDocs}. Every answer is read from the template data when it is asked for.
 */
public final class JavaDocsView {

    private final Map<String, Object> data;
    private final Map<String, Object> properties;
    private final DocText docText;

    JavaDocsView(Map<String, Object> data, Map<String, Object> properties, DocText docText) {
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

    private List<Object> present(String key) {
        final Object found = value(key);
        return truthy(found) ? List.of(found) : List.of();
    }

    private List<?> rows(String key) {
        final Object found = value(key);
        return found instanceof List ? (List<?>) found : List.of();
    }

    /** One item when the README opens with facts about the API. */
    public List<Boolean> info() {
        return when("hasInfoBlock");
    }

    /** The summary of the API. */
    public List<Object> summaries() {
        return present("appSummary");
    }

    /** The name of the contact. */
    public List<Object> contacts() {
        return present("infoContactName");
    }

    /** The email address of the contact. */
    public List<Object> contactEmails() {
        return present("infoContactEmail");
    }

    /** The web address of the contact. */
    public List<Object> contactUrls() {
        return present("infoContactUrl");
    }

    /** The terms of service of the API. */
    public List<Object> terms() {
        return present("infoTermsOfService");
    }

    /** The license of the API, with its address when there is one. */
    public List<Map<String, Object>> licenses() {
        final Object name = value("licenseName");
        if (!truthy(name)) {
            return List.of();
        }
        return List.of(Map.of("name", String.valueOf(name), "urls", present("licenseUrl")));
    }

    /** The repository of the package. */
    public List<Object> repositories() {
        return present("repositoryUrl");
    }

    /** The homepage of the package. */
    public List<Object> homepages() {
        return present("homepageUrl");
    }

    /** The documentation of the package. */
    public List<Object> documentation() {
        return present("documentationUrl");
    }

    /** The issue tracker of the package. */
    public List<Object> issueTrackers() {
        return present("issueTrackerUrl");
    }

    /** The authors of the package. */
    public List<Object> authors() {
        return present("authors");
    }

    /** One item when a scheme reads bearer tokens. */
    public List<Boolean> clientCredentials() {
        return when("hasOAuth2ClientCredentials");
    }

    /** One item when a scheme uses the authorization code flow. */
    public List<Boolean> authorizationCode() {
        return when("hasOAuth2AuthorizationCode");
    }

    /** One item when a scheme uses the password flow. */
    public List<Boolean> password() {
        return when("hasOAuth2Password");
    }

    /** One item when a scheme uses the implicit flow. */
    public List<Boolean> implicit() {
        return when("hasOAuth2Implicit");
    }

    /** One item when a scheme uses OpenID Connect. */
    public List<Boolean> openIdConnect() {
        return when("hasOpenIdConnect");
    }

    /** One item when a scheme uses any OAuth 2.0 flow. */
    public List<Boolean> anyOauth() {
        return when("hasAnyOAuth2");
    }

    /** One item when the document declares servers. */
    public List<Boolean> serverSection() {
        return when("hasServers");
    }

    /** One item when the security schemes are described. */
    public List<Boolean> schemeDescriptions() {
        return when("hasSecuritySchemeDescriptions");
    }

    /** The described security schemes, each description on one line. */
    public List<Map<String, Object>> describedSchemes() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Object scheme : rows("securitySchemeDescriptions")) {
            final Map<?, ?> found = (Map<?, ?>) scheme;
            final Map<String, Object> row = new HashMap<>();
            row.put("schemeId", found.get("schemeId"));
            row.put("text", docText.singleLine(String.valueOf(found.get("description"))));
            out.add(row);
        }
        return out;
    }

    private List<Map<?, ?>> groups() {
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

    private static List<?> operationsOf(Map<?, ?> group) {
        final Object operations = group.get("operation");
        return operations instanceof List ? (List<?>) operations : List.of();
    }

    private static Map<?, ?> decorators(CodegenOperation operation) {
        final Object found = operation.vendorExtensions.get("op");
        return found instanceof Map ? (Map<?, ?>) found : Map.of();
    }

    /** One row per operation of the client, with the OAuth scopes it asks for. */
    public List<Map<String, Object>> scopeRows() {
        final List<Map<String, Object>> out = new ArrayList<>();
        for (final Map<?, ?> group : groups()) {
            for (final Object item : operationsOf(group)) {
                final CodegenOperation operation = (CodegenOperation) item;
                final Map<?, ?> op = decorators(operation);
                final boolean scoped = truthy(op.get("hasScopeSummary"));
                final Map<String, Object> row = new HashMap<>();
                row.put("operationId", operation.operationId);
                row.put("httpMethod", operation.httpMethod);
                row.put("path", operation.path);
                row.put("scoped", scoped ? List.of(String.valueOf(op.get("scopeSummary"))) : List.of());
                row.put("unscoped", OptionalBlock.when(!scoped));
                out.add(row);
            }
        }
        return out;
    }

    static Map<String, Object> snippet(CodegenOperation operation, @Nullable Object property) {
        final Map<?, ?> op = decorators(operation);
        final Map<String, Object> out = new HashMap<>();
        out.put("vendorExtensions", operation.vendorExtensions);
        out.put("operationId", operation.operationId);
        out.put("group", property);
        out.put("bodyModels", operation.bodyParam != null && operation.bodyParam.isModel
                ? List.of(operation.bodyParam.dataType)
                : List.of());
        out.put("typedItems", OptionalBlock.when(truthy(op.get("streamTyped"))));
        out.put("returning", OptionalBlock.when(operation.returnType != null));
        out.put("voiding", OptionalBlock.when(operation.returnType == null));
        final List<Map<String, Object>> passed = new ArrayList<>();
        final Object signature = op.get("signatureArgsNoServer");
        for (final Object argument : signature instanceof List ? (List<?>) signature : List.of()) {
            final Map<String, Object> row = new HashMap<>();
            row.put("paramName", ((Map<?, ?>) argument).get("paramName"));
            row.put("lead", passed.isEmpty() ? "" : ", ");
            passed.add(row);
        }
        out.put("passed", passed);
        final Object paging = op.get("pagination");
        final Map<?, ?> pagination = paging instanceof Map ? (Map<?, ?>) paging : Map.of();
        final Object itemModel = pagination.get("itemModel");
        out.put("itemModels", truthy(itemModel) ? List.of(String.valueOf(itemModel)) : List.of());
        out.put("tokenPages", OptionalBlock.when(truthy(pagination.get("isToken"))));
        out.put("linkPages", OptionalBlock.when(truthy(pagination.get("isLink"))));
        return out;
    }

    private List<Map<String, Object>> example(String flag, String operationKey, String groupKey) {
        final Object found = value(operationKey);
        if (!truthy(value(flag)) || !(found instanceof CodegenOperation)) {
            return List.of();
        }
        final Object group = value(groupKey);
        final Object property = group instanceof Map ? ((Map<?, ?>) group).get("clientPropertyName") : null;
        return List.of(snippet((CodegenOperation) found, property));
    }

    /** One item when the README can show a download. */
    public List<Boolean> binary() {
        return when("hasBinaryStreamOperation");
    }

    /** The download the README shows. */
    public List<Map<String, Object>> binaryExamples() {
        return example("hasBinaryStreamOperation", "binaryStreamOperation", "binaryStreamGroup");
    }

    /** One item when the README can show a JSON Lines stream. */
    public List<Boolean> jsonLines() {
        return when("hasJsonLinesStreamOperation");
    }

    /** The JSON Lines stream the README shows. */
    public List<Map<String, Object>> jsonLinesExamples() {
        return example("hasJsonLinesStreamOperation", "jsonLinesStreamOperation", "jsonLinesStreamGroup");
    }

    /** One item when the README can show an event stream. */
    public List<Boolean> events() {
        return when("hasSseStreamOperation");
    }

    /** The event stream the README shows. */
    public List<Map<String, Object>> eventExamples() {
        return example("hasSseStreamOperation", "sseStreamOperation", "sseStreamGroup");
    }

    /** One item when the README can show a paged list. */
    public List<Boolean> paged() {
        return when("hasPagedOperation");
    }

    /** The paged list the README shows. */
    public List<Map<String, Object>> pagedExamples() {
        return example("hasPagedOperation", "pagedOperation", "pagedGroup");
    }

    /** The first operation of the first group, which the SKILLS file calls in its examples. */
    public List<Map<String, Object>> firstCalls() {
        final List<Map<?, ?>> groups = groups();
        if (groups.isEmpty() || operationsOf(groups.get(0)).isEmpty()) {
            return List.of();
        }
        final Map<?, ?> group = groups.get(0);
        return List.of(snippet((CodegenOperation) operationsOf(group).get(0), group.get("clientPropertyName")));
    }

    /** The first model and its first property, when the model is a class that has one. */
    public List<Map<String, Object>> modelExamples() {
        final List<?> models = rows("models");
        if (models.isEmpty()) {
            return List.of();
        }
        final CodegenModel model = ((ModelMap) models.get(0)).getModel();
        if (model.isEnum || model.vars.isEmpty()) {
            return List.of();
        }
        final CodegenProperty property = model.vars.get(0);
        final Map<String, Object> out = new HashMap<>();
        out.put("classname", model.classname);
        out.put("name", property.name);
        out.put("nestedTypes", property.isEnum ? List.of(String.valueOf(property.datatypeWithEnum)) : List.of());
        out.put("plainTypes", property.isEnum ? List.of() : List.of(String.valueOf(property.dataType)));
        return List.of(out);
    }
}
