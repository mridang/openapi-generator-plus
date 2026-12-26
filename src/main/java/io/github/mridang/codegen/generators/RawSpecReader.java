package io.github.mridang.codegen.generators;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.mridang.codegen.DocumentCopier;
import io.github.mridang.codegen.OpenApi32ParserExtension;
import io.github.mridang.codegen.SpecDocuments;
import io.github.mridang.codegen.generators.files.GenerationPool;
import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.parser.OpenAPIV3Parser;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import org.openapitools.codegen.utils.ModelUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads the values of the document as written that the parsed model cannot carry.
 *
 * <p>swagger-models 2.2 has no field for the OpenAPI 3.2 Response Object {@code summary}, and
 * swagger-parser 2.1 drops the OpenAPI 3.1 License Object {@code identifier}. The generator reads
 * the raw tree of the specification file for those values, once per generation, and hands them to
 * the templates through the shared generator. A reference to another document is not followed.
 */
public final class RawSpecReader {

    /** A reference to a component schema as the document writes it: in quotes, the name in the group. */
    private static final Pattern COMPONENT_REFERENCE = Pattern.compile("\"#/components/schemas/([^\"]*)\"");

    /** A name every language can declare. */
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private static final Logger LOGGER = LoggerFactory.getLogger(RawSpecReader.class);

    /** The path-item fields that hold an operation object. */
    private static final String[] OPERATION_FIELDS = {
        "get", "put", "post", "delete", "options", "head", "patch", "trace", "query"
    };

    private RawSpecReader() {}

    /**
     * Returns the response summaries of every operation, keyed by {@code "METHOD path"} with the
     * path exactly as it is written in the document. Each value maps the response status code
     * (or {@code default}) to its summary, in document order. A response or a path item that is a
     * reference into this document has the summaries of its target, and a summary beside the
     * reference overrides the target's (#581). Responses without a non-blank summary are left out,
     * and an operation with none is left out.
     *
     * @param location the path or URL of the specification, or null
     * @return the summaries, empty when the location is null, unreadable or has no paths
     */
    public static Map<String, Map<String, String>> responseSummaries(@Nullable final String location) {
        final Map<String, Map<String, String>> summaries = new LinkedHashMap<>();
        final JsonNode root = read(location);
        final JsonNode paths = root == null ? null : root.get("paths");
        if (root == null || paths == null || !paths.isObject()) {
            return summaries;
        }
        final String base = OpenApi32ParserExtension.baseLocation(root, location);
        for (final Map.Entry<String, JsonNode> entry : paths.properties()) {
            final JsonNode pathItem = entry.getValue();
            // The fields beside a path item's reference win over the ones of its target.
            for (final JsonNode item : List.of(target(root, pathItem, base, false), pathItem)) {
                for (final String field : OPERATION_FIELDS) {
                    putSummaries(summaries, field, entry.getKey(), root, item.path(field), base);
                }
                for (final Map.Entry<String, JsonNode> method : item.path("additionalOperations").properties()) {
                    putSummaries(summaries, method.getKey(), entry.getKey(), root, method.getValue(),
                            base);
                }
            }
        }
        return summaries;
    }

    /** Adds the summaries of one operation under {@code "METHOD path"}, or nothing when it has none. */
    private static void putSummaries(final Map<String, Map<String, String>> summaries,
            final String method, final String path, final JsonNode root,
            final JsonNode operation, @Nullable final String base) {
        final Map<String, String> byCode = new LinkedHashMap<>();
        for (final Map.Entry<String, JsonNode> response : operation.path("responses").properties()) {
            final String own = text(response.getValue().get("summary"));
            final String summary = own != null ? own : text(target(root, response.getValue(), base, true).get("summary"));
            if (summary != null) {
                byCode.put(response.getKey(), summary);
            }
        }
        if (!byCode.isEmpty()) {
            summaries.put(method.toUpperCase(Locale.ROOT) + " " + path, byCode);
        }
    }

    /**
     * Follows a node's {@code $ref} into the same document, through a chain of references. With
     * {@code keepSummary} the chain ends at the first reference with a summary beside it, since
     * that summary overrides the one of the target. A node with no reference is returned as it is, and one that refers to
     * nothing in this document gives a missing node.
     */
    private static JsonNode target(final JsonNode root, final JsonNode node, @Nullable final String base,
            final boolean keepSummary) {
        JsonNode current = node;
        for (int hops = 0; hops < 32 && current.path("$ref").isTextual(); hops++) {
            if (keepSummary && hops > 0 && text(current.get("summary")) != null) {
                return current;
            }
            final String reference = current.get("$ref").asText();
            final String local = reference.startsWith("#") || base == null ? reference
                    : OpenApi32ParserExtension.resolveReference(reference, OpenApi32ParserExtension.locationUri(base));
            if (local == null || !local.startsWith("#/")) {
                return MissingNode.getInstance();
            }
            current = root.at(OpenApi32ParserExtension.localPointer(local));
        }
        return current;
    }

    /**
     * Returns {@code info.version} as the document writes it, or null when the document has none
     * or it is not a string (a bare {@code 1.10} is read as a number, so it is not trusted).
     *
     * @param location the path or URL of the specification, or null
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
     * @param location the path or URL of the specification, or null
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
     * swagger-models 2.2 has no field for it (OpenAPI 3.2, #87). A union written inline is a component of the parsed
     * model by now, and its default is read from the carrier the 3.2 loader left on it, which is then removed.
     *
     * @param location the path or URL of the specification, or null
     * @param openAPI the parsed document, whose carriers are removed
     * @return the default schema name per component, in document order
     */
    @SuppressWarnings("rawtypes")
    public static Map<String, String> discriminatorDefaults(@Nullable final String location, final OpenAPI openAPI) {
        final Map<String, String> defaults = discriminatorDefaults(location);
        if (openAPI.getComponents() == null || openAPI.getComponents().getSchemas() == null) {
            return defaults;
        }
        for (final Map.Entry<String, Schema> entry : openAPI.getComponents().getSchemas().entrySet()) {
            final Object value = entry.getValue() == null || entry.getValue().getExtensions() == null ? null
                    : entry.getValue().getExtensions().remove(OpenApi32ParserExtension.DEFAULT_MAPPING);
            if (value != null && !value.toString().isBlank()) {
                defaults.put(entry.getKey(), schemaName(value.toString()));
            }
        }
        return defaults;
    }

    /** The schema name a mapping value gives: the last segment of a reference, or the value itself. */
    private static String schemaName(final String value) {
        return value.trim().substring(value.trim().lastIndexOf('/') + 1);
    }

    private static Map<String, String> discriminatorDefaults(@Nullable final String location) {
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
                defaults.put(entry.getKey(), schemaName(value.asText()));
            }
        }
        return defaults;
    }

    /**
     * The OpenAPI 3.2 fields of a Security Scheme Object that swagger-models 2.2 has no field for:
     * {@code deprecated}, {@code oauth2MetadataUrl} and the device authorization flow
     * (issues 91 and 92), and the {@code x-revocation-url} extension (D954).
     *
     * @param deprecated whether the scheme is marked {@code deprecated: true}
     * @param oauth2MetadataUrl the scheme's {@code oauth2MetadataUrl} (RFC 8414), or null
     * @param deviceAuthorizationUrl the device flow's {@code deviceAuthorizationUrl}, or null
     * @param deviceTokenUrl the device flow's {@code tokenUrl}, or null
     * @param deviceRefreshUrl the device flow's {@code refreshUrl}, or null
     * @param revocationUrl the scheme's {@code x-revocation-url} (RFC 7009), or null
     */
    public record RawSecurityScheme(
            boolean deprecated,
            @Nullable String oauth2MetadataUrl,
            @Nullable String deviceAuthorizationUrl,
            @Nullable String deviceTokenUrl,
            @Nullable String deviceRefreshUrl,
            Map<String, String> deviceScopes,
            @Nullable String revocationUrl) {
        public RawSecurityScheme {
            deviceScopes = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(deviceScopes));
        }

        /** A scheme without an {@code x-revocation-url}. */
        public RawSecurityScheme(
                boolean deprecated,
                @Nullable String oauth2MetadataUrl,
                @Nullable String deviceAuthorizationUrl,
                @Nullable String deviceTokenUrl,
                @Nullable String deviceRefreshUrl,
                Map<String, String> deviceScopes) {
            this(deprecated, oauth2MetadataUrl, deviceAuthorizationUrl, deviceTokenUrl, deviceRefreshUrl,
                    deviceScopes, null);
        }

        /** Whether the scheme declares a device authorization flow with both of its URLs. */
        public boolean hasDeviceFlow() {
            return deviceAuthorizationUrl != null && deviceTokenUrl != null;
        }
    }

    /**
     * Takes back the component schemas written as {@code prefixItems} tuples that the parsed model
     * lost, each rewritten into the typed object model that {@code NormalizePrefixItemsRule} produces
     * (D188, #85). The generator's own normalisers keep every tuple. A normaliser class the caller
     * names runs the stock rewrite alone, which turns a 3.1 array into an array schema without it. A
     * component that still is a tuple stays as it is, because its inline positions have been named.
     *
     * @param schemas the component schemas of the parsed model, changed in place
     * @param location the path or URL of the specification, or null
     */
    @SuppressWarnings("rawtypes")
    public static void restoreTupleComponents(
            final Map<String, Schema> schemas, @Nullable final String location) {
        for (final Map.Entry<String, Schema<?>> tuple : tupleComponents(location).entrySet()) {
            if (!NormalizePrefixItemsRule.isTuple(schemas.get(tuple.getKey()))) {
                schemas.put(tuple.getKey(), tuple.getValue());
            }
        }
    }

    /**
     * Returns the component schemas written as {@code prefixItems} tuples, each rewritten into the
     * typed object model that {@code NormalizePrefixItemsRule} produces.
     *
     * @param location the path or URL of the specification, or null
     * @return the rewritten schemas keyed by component name, empty when there are none
     */
    static Map<String, Schema<?>> tupleComponents(@Nullable final String location) {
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
     * @param location the path or URL of the specification, or null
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
     * @param location the path or URL of the specification, or null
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
     * {@code LetterRoute}), then points that property at the new component. The tuple the inliner made
     * a component of is copied, because its own inline positions have been named; a tuple the parsed
     * model lost is read from the document as written. A tuple whose name is taken, or whose owner or property the parsed model
     * does not carry, is left as a plain list and reported at debug level.
     *
     * @param schemas the component schemas of the parsed model, changed in place
     * @param location the path or URL of the specification, or null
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
                        || !IDENTIFIER.matcher(name).matches()) {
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
                final Schema<?> parsed = parsedTuple(schemas, ownerSchema.getProperties().get(property.getKey()));
                if (parsed == null) {
                    final ObjectNode copy = ((ObjectNode) property.getValue()).deepCopy();
                    OpenApi32ParserExtension.rewritePrefixItems(copy);
                    schemas.put(name, Json.mapper().convertValue(copy, Schema.class));
                } else {
                    schemas.put(name, DocumentCopier.copy(parsed));
                }
                ownerSchema.getProperties().put(
                        property.getKey(), new Schema<>().$ref("#/components/schemas/" + name));
            }
        }
        if (replaced.isEmpty()) {
            return;
        }
        // The inliner reuses a component for equal schemas, so one that is still referred to stays. Every
        // schema is written once, however many tuples were replaced, and the pool shares the work. A schema
        // that is removed no longer counts, so a component only the removed one referred to goes as well.
        final List<String> keys = new ArrayList<>(schemas.keySet());
        final List<Set<String>> found = GenerationPool.shared().map(
                new ArrayList<Schema>(schemas.values()), RawSpecReader::referencedComponents);
        final Map<String, Set<String>> referencesOf = new HashMap<>();
        final Map<String, Integer> referrers = new HashMap<>();
        for (int i = 0; i < keys.size(); i++) {
            referencesOf.put(keys.get(i), found.get(i));
            for (final String name : found.get(i)) {
                referrers.merge(name, 1, Integer::sum);
            }
        }
        for (final String inlined : replaced) {
            if (referrers.getOrDefault(inlined, 0) == 0) {
                schemas.remove(inlined);
                for (final String name : referencesOf.getOrDefault(inlined, Set.of())) {
                    referrers.merge(name, -1, Integer::sum);
                }
            }
        }
    }

    /** The component references a schema is written with, as the names of the components. */
    @SuppressWarnings("rawtypes")
    private static Set<String> referencedComponents(final Schema schema) {
        final Set<String> names = new HashSet<>();
        final Matcher matcher = COMPONENT_REFERENCE.matcher(Json.pretty(schema));
        while (matcher.find()) {
            names.add(matcher.group(1));
        }
        return names;
    }

    /** The tuple component a property of the parsed model refers to, or null when it refers to none. */
    @Nullable
    @SuppressWarnings("rawtypes")
    private static Schema<?> parsedTuple(
            final Map<String, Schema> schemas, @Nullable final Schema<?> property) {
        final Schema<?> target = property == null || property.get$ref() == null
                ? null : schemas.get(ModelUtils.getSimpleRef(property.get$ref()));
        return NormalizePrefixItemsRule.isTuple(target) ? target : null;
    }

    /**
     * Replaces, in the parsed document, every schema that the document as written gives as a
     * {@code $ref} to a component's {@code $id} (OpenAPI 3.1 and 3.2). The parser resolves such a
     * reference and inlines a copy of the schema, so the named component is lost. The copy at the
     * same location becomes a reference to {@code #/components/schemas/<name>}. The raw tree and
     * the parsed model are walked side by side, so a location the model does not have is skipped.
     *
     * @param openAPI the parsed document, changed in place
     * @param location the path or URL of the specification, or null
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
     * @param location the path or URL of the specification, or null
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
                    java.util.Collections.unmodifiableMap(scopes),
                    text(scheme.get("x-revocation-url"))));
        }
        return out;
    }

    @Nullable private static String text(@Nullable final JsonNode node) {
        return node != null && node.isTextual() && !node.asText().isBlank() ? node.asText().trim() : null;
    }

    /** The fields of a path item that hold an operation the parser reads. */
    private static final List<String> METHODS =
            List.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

    /**
     * Reads the parameters of the document again without resolving or merging anything, so that each operation holds
     * only the parameters it declares itself (#833). Only a path item with parameters of its own can replace one of an
     * operation, so the other path items are left out, and so is everything of an operation but its parameters: a
     * large document is not parsed a second time for each language.
     *
     * @param location the path or URL of the specification, or null
     * @return the path items that declare parameters, with their operations and the reusable parameters, or null when
     *     there are none, or the location is null or cannot be read
     */
    @Nullable public static OpenAPI declaredOperations(@Nullable final String location) {
        final JsonNode root = read(location);
        if (root == null) {
            return null;
        }
        final ObjectNode reduced = JsonNodeFactory.instance.objectNode();
        final ObjectNode paths = reduced.putObject("paths");
        for (final Map.Entry<String, JsonNode> path : root.path("paths").properties()) {
            if (path.getValue().path("parameters").isEmpty()) {
                continue;
            }
            final ObjectNode item = paths.putObject(path.getKey());
            item.set("parameters", path.getValue().get("parameters"));
            for (final String method : METHODS) {
                final JsonNode operation = path.getValue().get(method);
                if (operation != null && operation.isObject()) {
                    final JsonNode parameters = operation.get("parameters");
                    final ObjectNode own = item.putObject(method);
                    if (parameters != null) {
                        own.set("parameters", parameters);
                    }
                }
            }
        }
        if (paths.isEmpty()) {
            return null;
        }
        for (final String field : List.of("openapi", "info")) {
            if (root.has(field)) {
                reduced.set(field, root.get(field));
            }
        }
        final JsonNode shared = root.path("components").get("parameters");
        if (shared != null) {
            reduced.putObject("components").set("parameters", shared);
        }
        return new OpenAPIV3Parser().readContents(reduced.toString(), null, null).getOpenAPI();
    }

    @Nullable static JsonNode read(@Nullable final String location) {
        if (location == null) {
            return null;
        }
        final JsonNode tree = SpecDocuments.treeAt(location);
        if (tree == null) {
            LOGGER.debug("Cannot read {} as the raw specification", location);
        }
        return tree;
    }
}
