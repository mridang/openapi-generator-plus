package io.github.mridang.codegen.generators.go;

import static io.github.mridang.codegen.generators.OptionalBlock.isSet;

import io.github.mridang.codegen.generators.OptionalBlock;
import io.github.mridang.codegen.generators.files.DecidedClient;
import io.github.mridang.codegen.generators.model.DocText;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;

/**
 * What the Go README and SKILLS templates print, as prepared lists. The templates read it as
 * {@code goDocs} and only loop.
 */
public final class GoDocsView {

    private static final List<String> TEXTS = List.of("appSummary", "infoContactName", "infoContactEmail",
            "infoContactUrl", "licenseName", "licenseUrl", "infoTermsOfService", "repositoryUrl", "homepageUrl",
            "documentationUrl", "issueTrackerUrl");

    private final Map<String, Object> data;
    private final DecidedClient decided;
    private final DocText doc;

    GoDocsView(Map<String, Object> data, DocText doc) {
        this.data = data;
        this.decided = DecidedClient.of(data);
        this.doc = doc;
    }

    /** The optional texts of the document, each under its own name, as a list of one item or none. */
    public Map<String, List<Object>> texts() {
        final Map<String, List<Object>> texts = new LinkedHashMap<>();
        for (final String key : TEXTS) {
            final Object value = data.get(key);
            texts.put(key, value != null && isSet(value) ? List.of(value) : List.of());
        }
        return texts;
    }

    /** The optional sections of the documents, each under its own name, as a list of one item or none. */
    public Map<String, List<Boolean>> sections() {
        final Map<String, Object> flags = new LinkedHashMap<>();
        flags.put("info", decided.clientHasInfoBlock());
        flags.put("securityDescriptions", decided.clientHasSecuritySchemeDescriptions());
        flags.put("securityVariables", decided.clientHasSecuritySchemeEnvVars());
        flags.put("basic", decided.clientHasBasicAuth());
        flags.put("apiKey", decided.clientHasApiKeyAuth());
        flags.put("clientCredentials", decided.clientHasOAuth2ClientCredentials());
        flags.put("authorizationCode", decided.clientHasOAuth2AuthorizationCode());
        flags.put("password", decided.clientHasOAuth2Password());
        flags.put("implicit", decided.clientHasOAuth2Implicit());
        flags.put("deviceAuthorization", decided.clientHasOAuth2DeviceAuthorization());
        flags.put("anyOAuth2", decided.clientHasAnyOAuth2());
        flags.put("openIdConnect", decided.clientHasOpenIdConnect());
        flags.put("digest", decided.clientHasDigestAuth());
        flags.put("servers", decided.clientHasServers());
        final Map<String, List<Boolean>> sections = new LinkedHashMap<>();
        flags.forEach((name, flag) -> sections.put(name, OptionalBlock.when(isSet(flag))));
        return sections;
    }

    private static List<Map<String, Object>> snippet(
            @Nullable Object shown, @Nullable Object operation) {
        if (shown == null || !isSet(shown) || operation == null) {
            return List.of();
        }
        return List.of(Map.of("operations", List.of(operation)));
    }

    /** The operation the binary stream snippet calls. */
    public List<Map<String, Object>> binaryStreams() {
        return snippet(decided.clientHasBinaryStreamOperation(), decided.clientBinaryStreamOperation());
    }

    /** The operation the JSON Lines snippet calls. */
    public List<Map<String, Object>> jsonLinesStreams() {
        return snippet(decided.clientHasJsonLinesStreamOperation(), decided.clientJsonLinesStreamOperation());
    }

    /** The operation the event stream snippet calls. */
    public List<Map<String, Object>> eventStreams() {
        return snippet(decided.clientHasSseStreamOperation(), decided.clientSseStreamOperation());
    }

    /** The operation the pagination snippet calls. */
    public List<Map<String, Object>> pagedLists() {
        return snippet(data.get("hasPagedOperation"), decided.clientPagedOperation());
    }

    private List<Map<?, ?>> operationGroups() {
        final List<Map<?, ?>> groups = new ArrayList<>();
        final Object apiInfo = data.get("apiInfo");
        final Object apis = apiInfo instanceof Map ? ((Map<?, ?>) apiInfo).get("apis") : null;
        for (final Object api : apis instanceof List ? (List<?>) apis : List.of()) {
            final Object operations = ((Map<?, ?>) api).get("operations");
            if (operations instanceof Map) {
                final Map<Object, Object> group = new HashMap<>((Map<?, ?>) operations);
                group.putIfAbsent("baseName", ((Map<?, ?>) api).get("baseName"));
                groups.add(group);
            }
        }
        return groups;
    }

    /**
     * The first API group, which the examples are written against: its field, its class and its
     * first operation when it has one.
     */
    public List<Map<String, Object>> firstApis() {
        final Object apiInfo = data.get("apiInfo");
        final Object apis = apiInfo instanceof Map ? ((Map<?, ?>) apiInfo).get("apis") : null;
        if (!(apis instanceof List) || ((List<?>) apis).isEmpty()
                || !(((Map<?, ?>) ((List<?>) apis).getFirst()).get("operations") instanceof Map)) {
            return List.of();
        }
        final Map<?, ?> group = operationGroups().getFirst();
        final Object operations = group.get("operation");
        final Map<String, Object> row = new HashMap<>();
        row.put("classname", group.get("classname"));
        row.put("apiInterfaceName", group.get("apiInterfaceName"));
        row.put("baseName", group.get("baseName"));
        row.put("firstOperations", operations instanceof List && !((List<?>) operations).isEmpty()
                ? List.of(Objects.requireNonNull(((List<?>) operations).getFirst())) : List.of());
        return List.of(row);
    }

    /** Every operation of every API group, in order. */
    public List<Object> operations() {
        final List<Object> all = new ArrayList<>();
        for (final Map<?, ?> group : operationGroups()) {
            final Object operations = group.get("operation");
            if (operations instanceof List) {
                all.addAll((List<?>) operations);
            }
        }
        return all;
    }

    /** The described security schemes, each with its description on one line. */
    public List<Map<String, Object>> schemeDescriptions() {
        final List<Map<String, Object>> rows = new ArrayList<>();
        final Object declared = decided.clientSecuritySchemeDescriptions();
        for (final Object item : declared instanceof List ? (List<?>) declared : List.of()) {
            final Map<?, ?> scheme = (Map<?, ?>) item;
            rows.add(Map.of("schemeId", Objects.requireNonNull(scheme.get("schemeId")),
                    "line", doc.singleLine(Objects.toString(scheme.get("description"), ""))));
        }
        return rows;
    }

    /** The authors line, when the package names its authors. */
    public List<Map<String, Object>> authorLines() {
        if (!isSet(data.get("hasAuthors"))) {
            return List.of();
        }
        final List<Map<String, Object>> names = new ArrayList<>();
        final Object declared = data.get("authorsList");
        final List<?> authors = declared instanceof List ? (List<?>) declared : List.of();
        for (int i = 0; i < authors.size(); i++) {
            names.add(Map.of("author", Objects.toString(((Map<?, ?>) authors.get(i)).get("name"), ""),
                    "separator", i + 1 < authors.size() ? ", " : ""));
        }
        return List.of(Map.of("authors", names));
    }

    /** The first model of the document, which the model example names. */
    public List<Object> firstModels() {
        final Object declared = data.get("models");
        final List<?> models = declared instanceof List ? (List<?>) declared : List.of();
        return models.isEmpty() ? List.of() : List.of(Objects.requireNonNull(((Map<?, ?>) models.getFirst()).get("model")));
    }
}
