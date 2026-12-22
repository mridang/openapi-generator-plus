package io.github.mridang.codegen.generators;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.core.util.Yaml;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the values of the document as written that the parsed model cannot carry.
 *
 * <p>swagger-models 2.2 has no field for the OpenAPI 3.2 Response Object {@code summary}, and
 * swagger-parser 2.1 drops the OpenAPI 3.1 License Object {@code identifier}. The generator reads
 * the raw tree of the specification file for those values, once per generation, and hands them to
 * the templates through the shared generator. A reference that is not followed (a response or a
 * license held in {@code components} and reached through {@code $ref}) is not read.
 */
public final class RawSpecReader {

    private static final Logger LOGGER = LoggerFactory.getLogger(RawSpecReader.class);

    /** The path-item fields that hold an operation object. */
    private static final String[] OPERATION_FIELDS = {
        "get", "put", "post", "delete", "options", "head", "patch", "trace", "query"
    };

    private RawSpecReader() {}

    /**
     * Returns the response summaries of every operation, keyed by {@code "METHOD path"} with the
     * path exactly as it is written in the document. Each value maps the response status code
     * (or {@code default}) to its summary, in document order. Responses without a non-blank
     * summary are left out, and an operation with none is left out.
     *
     * @param location the path of the specification file, or null
     * @return the summaries, empty when the location is null, unreadable or has no paths
     */
    public static Map<String, Map<String, String>> responseSummaries(@Nullable final String location) {
        final Map<String, Map<String, String>> summaries = new LinkedHashMap<>();
        final JsonNode root = read(location);
        final JsonNode paths = root == null ? null : root.get("paths");
        if (paths == null || !paths.isObject()) {
            return summaries;
        }
        final Iterator<Map.Entry<String, JsonNode>> pathItems = paths.properties().iterator();
        while (pathItems.hasNext()) {
            final Map.Entry<String, JsonNode> pathItem = pathItems.next();
            if (!pathItem.getValue().isObject()) {
                continue;
            }
            for (final String field : OPERATION_FIELDS) {
                final JsonNode operation = pathItem.getValue().get(field);
                if (operation == null || !operation.isObject()) {
                    continue;
                }
                final Map<String, String> byCode = summariesOf(operation.get("responses"));
                if (!byCode.isEmpty()) {
                    summaries.put(
                            field.toUpperCase(Locale.ROOT) + " " + pathItem.getKey(), byCode);
                }
            }
            final JsonNode additional = pathItem.getValue().get("additionalOperations");
            if (additional != null && additional.isObject()) {
                final Iterator<Map.Entry<String, JsonNode>> methods = additional.properties().iterator();
                while (methods.hasNext()) {
                    final Map.Entry<String, JsonNode> method = methods.next();
                    final Map<String, String> byCode = method.getValue().isObject()
                            ? summariesOf(method.getValue().get("responses"))
                            : Map.of();
                    if (!byCode.isEmpty()) {
                        summaries.put(method.getKey().toUpperCase(Locale.ROOT) + " "
                                + pathItem.getKey(), byCode);
                    }
                }
            }
        }
        return summaries;
    }

    /**
     * Returns {@code info.version} as the document writes it, or null when the document has none
     * or it is not a string (a bare {@code 1.10} is read as a number, so it is not trusted).
     *
     * @param location the path of the specification file, or null
     * @return the version text, trimmed; null when absent or not a string
     */
    @Nullable public static String infoVersion(@Nullable final String location) {
        final JsonNode root = read(location);
        final JsonNode info = root == null ? null : root.get("info");
        final JsonNode version = info == null ? null : info.get("version");
        if (version == null || !version.isTextual() || version.asText().isBlank()) {
            return null;
        }
        return version.asText().trim();
    }

    /**
     * Returns the SPDX identifier that {@code info.license.identifier} declares, or null when the
     * document declares none or the location cannot be read.
     *
     * @param location the path of the specification file, or null
     * @return the identifier, trimmed, or null
     */
    @Nullable public static String licenseIdentifier(@Nullable final String location) {
        final JsonNode root = read(location);
        final JsonNode info = root == null ? null : root.get("info");
        final JsonNode license = info == null ? null : info.get("license");
        final JsonNode identifier = license == null ? null : license.get("identifier");
        if (identifier == null || !identifier.isTextual() || identifier.asText().isBlank()) {
            return null;
        }
        return identifier.asText().trim();
    }

    /**
     * Returns the Discriminator Object {@code defaultMapping} of every component schema that
     * declares one, keyed by the component name, as the schema name the value references (the
     * last segment of a {@code $ref} value, or the value itself when it is a bare schema name).
     * swagger-models 2.2 has no field for it (OpenAPI 3.2, #87).
     *
     * @param location the path of the specification file, or null
     * @return the default schema name per component, in document order
     */
    public static Map<String, String> discriminatorDefaults(@Nullable final String location) {
        final Map<String, String> defaults = new LinkedHashMap<>();
        final JsonNode root = read(location);
        final JsonNode components = root == null ? null : root.get("components");
        final JsonNode schemas = components == null ? null : components.get("schemas");
        if (schemas == null || !schemas.isObject()) {
            return defaults;
        }
        for (final Map.Entry<String, JsonNode> entry : schemas.properties()) {
            final JsonNode discriminator = entry.getValue().get("discriminator");
            final JsonNode value = discriminator == null ? null : discriminator.get("defaultMapping");
            if (value != null && value.isTextual() && !value.asText().isBlank()) {
                final String text = value.asText().trim();
                defaults.put(entry.getKey(), text.substring(text.lastIndexOf('/') + 1));
            }
        }
        return defaults;
    }

    /**
     * The OpenAPI 3.2 fields of a Security Scheme Object that swagger-models 2.2 has no field for:
     * {@code deprecated}, {@code oauth2MetadataUrl} and the {@code deviceAuthorization} flow
     * (issues 91 and 92).
     */
    public static final class RawSecurityScheme {
        private final boolean deprecated;
        @Nullable private final String oauth2MetadataUrl;
        @Nullable private final String deviceAuthorizationUrl;
        @Nullable private final String deviceTokenUrl;
        @Nullable private final String deviceRefreshUrl;
        private final Map<String, String> deviceScopes;

        RawSecurityScheme(boolean deprecated, @Nullable String oauth2MetadataUrl,
                @Nullable String deviceAuthorizationUrl, @Nullable String deviceTokenUrl,
                @Nullable String deviceRefreshUrl, Map<String, String> deviceScopes) {
            this.deprecated = deprecated;
            this.oauth2MetadataUrl = oauth2MetadataUrl;
            this.deviceAuthorizationUrl = deviceAuthorizationUrl;
            this.deviceTokenUrl = deviceTokenUrl;
            this.deviceRefreshUrl = deviceRefreshUrl;
            this.deviceScopes = new LinkedHashMap<>(deviceScopes);
        }

        /** Whether the scheme is marked {@code deprecated: true}. */
        public boolean deprecated() {
            return deprecated;
        }

        /** The scheme's {@code oauth2MetadataUrl} (RFC 8414), or null. */
        @Nullable public String oauth2MetadataUrl() {
            return oauth2MetadataUrl;
        }

        /** Whether the scheme declares a device authorization flow with both of its URLs. */
        public boolean hasDeviceFlow() {
            return deviceAuthorizationUrl != null && deviceTokenUrl != null;
        }

        /** The device flow's {@code deviceAuthorizationUrl}, or null. */
        @Nullable public String deviceAuthorizationUrl() {
            return deviceAuthorizationUrl;
        }

        /** The device flow's {@code tokenUrl}, or null. */
        @Nullable public String deviceTokenUrl() {
            return deviceTokenUrl;
        }

        /** The device flow's {@code refreshUrl}, or null. */
        @Nullable public String deviceRefreshUrl() {
            return deviceRefreshUrl;
        }

        /** The device flow's scopes in declaration order. */
        public Map<String, String> deviceScopes() {
            return java.util.Collections.unmodifiableMap(deviceScopes);
        }
    }

    /**
     * Returns the component schemas written as {@code prefixItems} tuples, each rewritten into the
     * typed object model that {@code NormalizePrefixItemsRule} produces (D188, #85). The generator's
     * normaliser turns a 3.1 array into an array schema before the codegen runs and drops the tuple,
     * so the codegen takes the tuple components back from the document as written.
     *
     * @param location the path of the specification file, or null
     * @return the rewritten schemas keyed by component name, empty when there are none
     */
    public static Map<String, Schema<?>> tupleComponents(@Nullable final String location) {
        final Map<String, Schema<?>> tuples = new LinkedHashMap<>();
        final JsonNode root = read(location);
        final JsonNode schemas = root == null ? null : root.path("components").path("schemas");
        if (schemas == null || !schemas.isObject()) {
            return tuples;
        }
        for (final Map.Entry<String, JsonNode> entry : schemas.properties()) {
            final JsonNode prefix = entry.getValue().get("prefixItems");
            if (!(entry.getValue() instanceof ObjectNode) || !(prefix instanceof ArrayNode)
                    || prefix.isEmpty()) {
                continue;
            }
            final ObjectNode copy = ((ObjectNode) entry.getValue()).deepCopy();
            OpenApi32ParserExtension.rewritePrefixItems(copy);
            tuples.put(entry.getKey(), Json.mapper().convertValue(copy, Schema.class));
        }
        return tuples;
    }

    /**
     * Returns the keys of the component schemas (the definitions of a Swagger 2.0 document) that
     * declare {@code items} and no {@code type}. The parser gives such a schema the type
     * {@code array}, so only the document as written tells the two apart (#412).
     *
     * @param location the path of the specification file, or null
     * @return the component schema keys, empty when the document cannot be read
     */
    public static Set<String> itemsOnlyComponents(@Nullable final String location) {
        final Set<String> names = new LinkedHashSet<>();
        final JsonNode root = read(location);
        if (root == null) {
            return names;
        }
        for (final JsonNode schemas : List.of(root.path("components").path("schemas"), root.path("definitions"))) {
            for (final Map.Entry<String, JsonNode> entry : schemas.properties()) {
                if (entry.getValue().has("items") && !entry.getValue().has("type")) {
                    names.add(entry.getKey());
                }
            }
        }
        return names;
    }

    /**
     * Returns the keys of the component schemas as the document written them, before the inliner
     * adds any (#305). A key the document wrote is never renamed to make room for a generated one.
     *
     * @param location the path of the specification file, or null
     * @return the component schema keys, empty when the document cannot be read
     */
    public static Set<String> componentNames(@Nullable final String location) {
        final Set<String> names = new LinkedHashSet<>();
        final JsonNode root = read(location);
        final JsonNode schemas = root == null ? null : root.path("components").path("schemas");
        if (schemas != null && schemas.isObject()) {
            for (final Map.Entry<String, JsonNode> entry : schemas.properties()) {
                names.add(entry.getKey());
            }
        }
        return names;
    }

    /**
     * Hoists every tuple declared inline in a component's property (D188, #85) into a component
     * named after the owner and the property (for example {@code Letter} and {@code route} give
     * {@code LetterRoute}), then points that property at the new component. The property is read
     * from the document as written, because the normaliser drops a {@code prefixItems} that sits
     * inside a property. A tuple whose name is taken, or whose owner or property the parsed model
     * does not carry, is left as a plain list and reported at debug level.
     *
     * @param schemas the component schemas of the parsed model, changed in place
     * @param location the path of the specification file, or null
     */
    @SuppressWarnings("rawtypes")
    public static void hoistInlineTuples(
            final Map<String, Schema> schemas, @Nullable final String location) {
        final JsonNode root = read(location);
        final JsonNode components = root == null ? null : root.path("components").path("schemas");
        if (components == null || !components.isObject()) {
            return;
        }
        final Set<String> replaced = new LinkedHashSet<>();
        for (final Map.Entry<String, JsonNode> owner : components.properties()) {
            final JsonNode properties = owner.getValue().path("properties");
            if (!properties.isObject()) {
                continue;
            }
            for (final Map.Entry<String, JsonNode> property : properties.properties()) {
                final JsonNode prefix = property.getValue().get("prefixItems");
                if (property.getKey().isEmpty() || !(property.getValue() instanceof ObjectNode)
                        || !(prefix instanceof ArrayNode) || prefix.isEmpty()) {
                    continue;
                }
                final Schema<?> ownerSchema = schemas.get(owner.getKey());
                final String name = owner.getKey()
                        + Character.toUpperCase(property.getKey().charAt(0))
                        + property.getKey().substring(1);
                if (ownerSchema == null || ownerSchema.getProperties() == null
                        || !ownerSchema.getProperties().containsKey(property.getKey())
                        || schemas.containsKey(name)
                        || !name.matches("[A-Za-z_][A-Za-z0-9_]*")) {
                    LOGGER.debug("Inline tuple {}.{} is kept as a list: its name is unusable or taken.",
                            owner.getKey(), property.getKey());
                    continue;
                }
                // The inliner may already have made a component of this property. The tuple
                // component replaces it, and two components would claim one model name.
                final String inlined = owner.getKey() + "_" + property.getKey();
                if (!components.has(inlined)) {
                    replaced.add(inlined);
                }
                final ObjectNode copy = ((ObjectNode) property.getValue()).deepCopy();
                OpenApi32ParserExtension.rewritePrefixItems(copy);
                schemas.put(name, Json.mapper().convertValue(copy, Schema.class));
                ownerSchema.getProperties().put(
                        property.getKey(), new Schema<>().$ref("#/components/schemas/" + name));
            }
        }
        // The inliner reuses a component for equal schemas, so one that is still referred to stays.
        for (final String inlined : replaced) {
            final String reference = "\"#/components/schemas/" + inlined + "\"";
            if (schemas.values().stream().noneMatch(schema -> Json.pretty(schema).contains(reference))) {
                schemas.remove(inlined);
            }
        }
    }

    /**
     * Replaces, in the parsed document, every schema that the document as written gives as a
     * {@code $ref} to a component's {@code $id} (OpenAPI 3.1 and 3.2). The parser resolves such a
     * reference and inlines a copy of the schema, so the named component is lost. The copy at the
     * same location becomes a reference to {@code #/components/schemas/<name>}. The raw tree and
     * the parsed model are walked side by side, so a location the model does not have is skipped.
     *
     * @param openAPI the parsed document, changed in place
     * @param location the path of the specification file, or null
     * @return the number of references restored, zero when the location is null or unreadable
     */
    @SuppressWarnings("rawtypes")
    public static int restoreSchemaIdReferences(
            @Nullable final OpenAPI openAPI, @Nullable final String location) {
        final JsonNode root = read(location);
        if (openAPI == null || root == null) {
            return 0;
        }
        final String base = OpenApi32ParserExtension.baseLocation(root, location);
        final Map<String, String> names = new HashMap<>();
        for (final Map.Entry<String, JsonNode> entry :
                root.path("components").path("schemas").properties()) {
            final JsonNode id = entry.getValue().get("$id");
            if (id != null && id.isTextual() && !id.asText().isBlank()) {
                names.putIfAbsent(identity(id.asText().trim(), base), entry.getKey());
            }
        }
        if (names.isEmpty()) {
            return 0;
        }
        final SchemaIdRestorer restorer = new SchemaIdRestorer(names, base);
        if (openAPI.getComponents() != null && openAPI.getComponents().getSchemas() != null) {
            final JsonNode rawSchemas = root.path("components").path("schemas");
            for (final Map.Entry<String, Schema> entry :
                    openAPI.getComponents().getSchemas().entrySet()) {
                entry.setValue(restorer.schema(
                        rawSchemas.get(entry.getKey()), entry.getValue()));
            }
        }
        final JsonNode rawPaths = root.path("paths");
        if (openAPI.getPaths() != null) {
            for (final Map.Entry<String, PathItem> path : openAPI.getPaths().entrySet()) {
                final PathItem item = path.getValue();
                if (item == null) {
                    continue;
                }
                final JsonNode rawItem = rawPaths.path(path.getKey());
                for (final Map.Entry<PathItem.HttpMethod, Operation> operation :
                        item.readOperationsMap().entrySet()) {
                    restorer.operation(
                            rawItem.path(operation.getKey().name().toLowerCase(Locale.ROOT)),
                            operation.getValue());
                }
            }
        }
        return restorer.count;
    }

    /** The absolute form of a URI reference, resolved against the base when one is known. */
    private static String identity(final String reference, @Nullable final String base) {
        try {
            final URI uri = URI.create(reference);
            if (uri.isAbsolute() || base == null) {
                return uri.normalize().toString();
            }
            return OpenApi32ParserExtension.locationUri(base).resolve(uri).normalize().toString();
        } catch (IllegalArgumentException e) {
            return reference;
        }
    }

    /** Walks the raw tree and the parsed model together, restoring each {@code $id} reference. */
    @SuppressWarnings({"rawtypes", "unchecked"})
    private static final class SchemaIdRestorer {

        private final Map<String, String> names;
        @Nullable private final String base;
        int count;

        SchemaIdRestorer(final Map<String, String> names, @Nullable final String base) {
            this.names = names;
            this.base = base;
        }

        @Nullable Schema schema(@Nullable final JsonNode raw, @Nullable final Schema model) {
            if (raw == null || model == null || !raw.isObject()) {
                return model;
            }
            final JsonNode ref = raw.get("$ref");
            if (ref != null && ref.isTextual()) {
                final String target = targetName(ref.asText());
                if (target == null) {
                    return model;
                }
                count++;
                return new Schema().$ref("#/components/schemas/" + target.replace("~", "~0")
                        .replace("/", "~1"));
            }
            final Map properties = model.getProperties();
            final JsonNode rawProperties = raw.get("properties");
            if (properties != null && rawProperties != null && rawProperties.isObject()) {
                for (final Map.Entry<String, JsonNode> property : rawProperties.properties()) {
                    final Schema child = (Schema) properties.get(property.getKey());
                    if (child != null) {
                        properties.put(property.getKey(), schema(property.getValue(), child));
                    }
                }
            }
            final JsonNode rawItems = raw.get("items");
            if (rawItems != null && model.getItems() != null) {
                model.setItems(schema(rawItems, model.getItems()));
            }
            final JsonNode rawAdditional = raw.get("additionalProperties");
            if (rawAdditional != null && model.getAdditionalProperties() instanceof Schema) {
                model.setAdditionalProperties(
                        schema(rawAdditional, (Schema) model.getAdditionalProperties()));
            }
            list(raw.get("allOf"), model.getAllOf());
            list(raw.get("anyOf"), model.getAnyOf());
            list(raw.get("oneOf"), model.getOneOf());
            return model;
        }

        private void list(@Nullable final JsonNode rawList, @Nullable final List<Schema> models) {
            if (rawList == null || !rawList.isArray() || models == null) {
                return;
            }
            for (int i = 0; i < Math.min(rawList.size(), models.size()); i++) {
                models.set(i, schema(rawList.get(i), models.get(i)));
            }
        }

        void operation(final JsonNode rawOperation, @Nullable final Operation operation) {
            if (operation == null || !rawOperation.isObject()) {
                return;
            }
            final JsonNode rawParameters = rawOperation.get("parameters");
            final List<Parameter> parameters = operation.getParameters();
            if (rawParameters != null && rawParameters.isArray() && parameters != null) {
                for (int i = 0; i < Math.min(rawParameters.size(), parameters.size()); i++) {
                    final Parameter parameter = parameters.get(i);
                    final JsonNode rawParameter = rawParameters.get(i);
                    parameter.setSchema(schema(rawParameter.get("schema"), parameter.getSchema()));
                    content(rawParameter.get("content"), parameter.getContent());
                }
            }
            final JsonNode rawBody = rawOperation.get("requestBody");
            if (rawBody != null && operation.getRequestBody() != null) {
                content(rawBody.get("content"), operation.getRequestBody().getContent());
            }
            final JsonNode rawResponses = rawOperation.get("responses");
            if (rawResponses != null && operation.getResponses() != null) {
                for (final Map.Entry<String, ApiResponse> response :
                        operation.getResponses().entrySet()) {
                    if (response.getValue() != null) {
                        content(rawResponses.path(response.getKey()).get("content"),
                                response.getValue().getContent());
                    }
                }
            }
        }

        private void content(@Nullable final JsonNode rawContent, @Nullable final Content content) {
            if (rawContent == null || !rawContent.isObject() || content == null) {
                return;
            }
            for (final Map.Entry<String, MediaType> media : content.entrySet()) {
                final MediaType type = media.getValue();
                if (type != null) {
                    type.setSchema(schema(
                            rawContent.path(media.getKey()).get("schema"), type.getSchema()));
                }
            }
        }

        /** The component name a reference points at, or null when it is not a schema $id. */
        @Nullable private String targetName(final String reference) {
            final int hash = reference.indexOf('#');
            if (hash >= 0 && hash < reference.length() - 1) {
                return null;
            }
            final String document = hash < 0 ? reference : reference.substring(0, hash);
            if (document.isBlank()) {
                return null;
            }
            return names.get(identity(document.trim(), base));
        }
    }

    /**
     * Returns the OpenAPI 3.2 fields of every security scheme declared inline under {@code
     * components.securitySchemes}, in document order. A scheme held behind a {@code $ref} is not
     * read.
     *
     * @param location the path of the specification file, or null
     * @return the fields per scheme name, empty when the location is null or unreadable
     */
    public static Map<String, RawSecurityScheme> securitySchemes(@Nullable final String location) {
        final Map<String, RawSecurityScheme> out = new LinkedHashMap<>();
        final JsonNode root = read(location);
        final JsonNode components = root == null ? null : root.get("components");
        final JsonNode schemes = components == null ? null : components.get("securitySchemes");
        if (schemes == null || !schemes.isObject()) {
            return out;
        }
        for (final Map.Entry<String, JsonNode> entry : schemes.properties()) {
            final JsonNode scheme = entry.getValue();
            final JsonNode deprecated = scheme.get("deprecated");
            final JsonNode flows = scheme.get("flows");
            final JsonNode device = flows == null ? null : flows.get("deviceAuthorization");
            final Map<String, String> scopes = new LinkedHashMap<>();
            final JsonNode scopeNode = device == null ? null : device.get("scopes");
            if (scopeNode != null && scopeNode.isObject()) {
                for (final Map.Entry<String, JsonNode> scope : scopeNode.properties()) {
                    scopes.put(scope.getKey(), scope.getValue().asText(""));
                }
            }
            out.put(entry.getKey(), new RawSecurityScheme(
                    deprecated != null && deprecated.asBoolean(false),
                    text(scheme.get("oauth2MetadataUrl")),
                    text(device == null ? null : device.get("deviceAuthorizationUrl")),
                    text(device == null ? null : device.get("tokenUrl")),
                    text(device == null ? null : device.get("refreshUrl")),
                    java.util.Collections.unmodifiableMap(scopes)));
        }
        return out;
    }

    @Nullable private static String text(@Nullable final JsonNode node) {
        return node != null && node.isTextual() && !node.asText().isBlank() ? node.asText().trim() : null;
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "The location is the input specification the generator was asked to read")
    @Nullable static JsonNode read(@Nullable final String location) {
        if (location == null) {
            return null;
        }
        try {
            final File file = new File(location);
            final String path = file.getAbsolutePath();
            final String stamp = file.lastModified() + "|" + file.length();
            final Cached cached = readTrees.get(path);
            if (cached != null && cached.stamp.equals(stamp)) {
                final JsonNode kept = cached.tree.get();
                if (kept != null) {
                    return kept;
                }
            }
            final JsonNode tree = Yaml.mapper().readTree(file);
            readTrees.put(path, new Cached(stamp, new java.lang.ref.SoftReference<>(tree)));
            return tree;
        } catch (IOException e) {
            LOGGER.debug("Cannot read {} as the raw specification: {}", location, e.getMessage());
            return null;
        }
    }

    /**
     * The tree of each document read, by absolute path. A generation asks for the raw document about ten times, and
     * parsing a large specification each time costs as much as the other readers together; every reader only reads the
     * tree (a change is made on a copy). Each path keeps one entry, so two specifications read in turn each stay cached,
     * and an edited file (a change in its time or size) is read again.
     */
    private static final java.util.concurrent.ConcurrentMap<String, Cached> readTrees =
            new java.util.concurrent.ConcurrentHashMap<>();

    private static final class Cached {
        private final String stamp;
        private final java.lang.ref.SoftReference<JsonNode> tree;

        Cached(final String stamp, final java.lang.ref.SoftReference<JsonNode> tree) {
            this.stamp = stamp;
            this.tree = tree;
        }
    }

    private static Map<String, String> summariesOf(@Nullable final JsonNode responses) {
        final Map<String, String> byCode = new LinkedHashMap<>();
        if (responses == null || !responses.isObject()) {
            return byCode;
        }
        final Iterator<Map.Entry<String, JsonNode>> codes = responses.properties().iterator();
        while (codes.hasNext()) {
            final Map.Entry<String, JsonNode> response = codes.next();
            if (!response.getValue().isObject()) {
                continue;
            }
            final JsonNode summary = response.getValue().get("summary");
            if (summary != null && summary.isTextual() && !summary.asText().isBlank()) {
                byCode.put(response.getKey(), summary.asText().trim());
            }
        }
        return byCode;
    }
}
