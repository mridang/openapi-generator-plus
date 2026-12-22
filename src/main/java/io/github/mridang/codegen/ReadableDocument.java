package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;

/**
 * Leaves nothing in a document tree that the stock OpenAPI 3.1 reader reports although the
 * specification allows it.
 *
 * <p>Any message of the reader ends a run that validates the document, which is the default, so a
 * construct the generators support or ignore must not reach the reader in a form it does not know.
 * This class visits every object of the document by its type, wherever the specification lets it
 * occur: under {@code paths}, {@code webhooks} and {@code components}, and in the callbacks and
 * links, which no SDK generates but which a document may still declare.
 *
 * <p>In a 3.1 and a 3.2 document an operation with no {@code responses} gets an empty map, and a
 * boolean schema in a position the reader refuses becomes the object it stands for ({@code true}
 * is {@code {}}, {@code false} is {@code {not: {}}}).
 *
 * <p>In a 3.2 document the fields that 3.2 adds are removed, or moved to the carrier the shared
 * generator reads ({@link OpenApi32ParserExtension#SERVER_NAME}); a response with no
 * {@code description}, which only 3.1 requires, gets an empty one; and a security requirement that
 * names its scheme by URI names the component instead. A field that no version of the
 * specification knows is left alone, so the reader still reports it.
 */
final class ReadableDocument {

    private static final List<String> OPERATION_FIELDS =
            List.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

    /** The schema keywords that hold a map of schemas, a list of schemas and one schema. */
    private static final List<String> SCHEMA_MAPS =
            List.of("properties", "patternProperties", "$defs", "dependentSchemas");

    private static final List<String> SCHEMA_LISTS = List.of("allOf", "anyOf", "oneOf", "prefixItems");

    private static final List<String> SCHEMA_FIELDS = List.of("items", "additionalProperties", "not", "if",
            "then", "else", "contains", "propertyNames", "contentSchema", "unevaluatedItems",
            "unevaluatedProperties");

    private static final String SECURITY_SCHEMES_PREFIX = "#/components/securitySchemes/";

    private final boolean openApi32;
    @Nullable private final URI base;
    private final JsonNode securitySchemes;
    private final ArrayNode warnings;

    private ReadableDocument(final ObjectNode root, final boolean openApi32,
            @Nullable final URI base, final ArrayNode warnings) {
        this.openApi32 = openApi32;
        this.base = base;
        this.securitySchemes = root.path("components").path("securitySchemes");
        this.warnings = warnings;
    }

    /**
     * Rewrites the tree in place.
     *
     * @param root the document
     * @param openApi32 whether the document was written as OpenAPI 3.2
     * @param base the URI relative references resolve against, or null when it is not known
     * @param warnings the list the problems are added to
     */
    static void adapt(final ObjectNode root, final boolean openApi32, @Nullable final URI base,
            final ArrayNode warnings) {
        new ReadableDocument(root, openApi32, base, warnings).document(root);
    }

    private void document(final ObjectNode root) {
        servers(root.get("servers"));
        security(root.get("security"), "#/security");
        pathItems(root.get("paths"), "#/paths");
        pathItems(root.get("webhooks"), "#/webhooks");
        final JsonNode components = root.path("components");
        final String at = "#/components";
        schemaMap(components.get("schemas"));
        each(components.get("responses"), at + "/responses", this::response);
        each(components.get("parameters"), at + "/parameters", this::parameter);
        each(components.get("examples"), at + "/examples", this::example);
        each(components.get("requestBodies"), at + "/requestBodies", this::content);
        each(components.get("headers"), at + "/headers", this::parameter);
        each(components.get("links"), at + "/links", this::link);
        each(components.get("callbacks"), at + "/callbacks", this::pathItems);
        pathItems(components.get("pathItems"), at + "/pathItems");
        if (openApi32) {
            each(components.get("securitySchemes"), at + "/securitySchemes",
                    (scheme, pointer) -> securityScheme(scheme));
        }
    }

    /** What is done to one object of a map or a list, given its JSON pointer. */
    private interface Visit {
        void accept(ObjectNode node, String pointer);
    }

    /** Visits every object value of a map, or every object element of a list. */
    private static void each(@Nullable final JsonNode container, final String pointer, final Visit visit) {
        if (container instanceof ObjectNode) {
            for (final Map.Entry<String, JsonNode> entry : container.properties()) {
                if (entry.getValue() instanceof ObjectNode) {
                    visit.accept((ObjectNode) entry.getValue(),
                            pointer + "/" + OpenApi32ParserExtension.escape(entry.getKey()));
                }
            }
        } else if (container instanceof ArrayNode) {
            for (int i = 0; i < container.size(); i++) {
                if (container.get(i) instanceof ObjectNode) {
                    visit.accept((ObjectNode) container.get(i), pointer + "/" + i);
                }
            }
        }
    }

    private void pathItems(@Nullable final JsonNode items, final String pointer) {
        if (!(items instanceof ObjectNode)) {
            return;
        }
        for (final Map.Entry<String, JsonNode> entry : items.properties()) {
            // A specification extension beside the path items holds any value, never a path item.
            if (entry.getValue() instanceof ObjectNode && !entry.getKey().startsWith("x-")) {
                pathItem((ObjectNode) entry.getValue(), pointer + "/" + OpenApi32ParserExtension.escape(
                        OpenApi32ParserExtension.resourcePath(entry.getKey())));
            }
        }
    }

    private void pathItem(final ObjectNode item, final String pointer) {
        if (openApi32) {
            // The operations the SDKs can send were relocated before this pass; the ones left here
            // belong to a callback or to a reusable path item, which generate nothing themselves.
            item.remove("query");
            item.remove("additionalOperations");
        }
        servers(item.get("servers"));
        each(item.get("parameters"), pointer + "/parameters", this::parameter);
        for (final String field : OPERATION_FIELDS) {
            if (item.get(field) instanceof ObjectNode) {
                operation((ObjectNode) item.get(field), pointer + "/" + declaredField(item.get(field), field));
            }
        }
    }

    /** The place the document declares an operation in, also when the loader relocated it. */
    private static String declaredField(final JsonNode operation, final String field) {
        final JsonNode method = operation.get(OpenApi32ParserExtension.OPERATION_METHOD);
        if (method == null) {
            return field;
        }
        return "QUERY".equals(method.asText()) ? "query" : "additionalOperations/" + method.asText();
    }

    private void operation(final ObjectNode operation, final String pointer) {
        if (!operation.has("responses")) {
            operation.putObject("responses");
        }
        servers(operation.get("servers"));
        security(operation.get("security"), pointer + "/security");
        each(operation.get("parameters"), pointer + "/parameters", this::parameter);
        if (operation.get("requestBody") instanceof ObjectNode) {
            content((ObjectNode) operation.get("requestBody"), pointer + "/requestBody");
        }
        each(operation.get("responses"), pointer + "/responses", this::response);
        each(operation.get("callbacks"), pointer + "/callbacks", this::pathItems);
    }

    /** Visits a Parameter Object or a Header Object, which hold the same schema and content. */
    private void parameter(final ObjectNode parameter, final String pointer) {
        booleanSchema(parameter, "schema");
        schema(parameter.get("schema"));
        each(parameter.get("examples"), pointer + "/examples", this::example);
        content(parameter, pointer);
    }

    private void response(final ObjectNode response, final String pointer) {
        if (openApi32) {
            // RawSpecReader reads the summary from the document as written.
            response.remove("summary");
            if (!response.has("$ref") && !response.has("description")) {
                response.put("description", "");
            }
        }
        each(response.get("headers"), pointer + "/headers", this::parameter);
        content(response, pointer);
        each(response.get("links"), pointer + "/links", this::link);
    }

    private void link(final ObjectNode link, final String pointer) {
        if (link.get("server") instanceof ObjectNode) {
            server((ObjectNode) link.get("server"));
        }
    }

    /** Visits the {@code content} of a request body, a response, a parameter or a header. */
    private void content(final ObjectNode owner, final String pointer) {
        each(owner.get("content"), pointer + "/content", this::mediaType);
    }

    private void mediaType(final ObjectNode mediaType, final String pointer) {
        booleanSchema(mediaType, "schema");
        schema(mediaType.get("schema"));
        each(mediaType.get("examples"), pointer + "/examples", this::example);
        each(mediaType.get("encoding"), pointer + "/encoding", this::encoding);
        if (openApi32) {
            final JsonNode reference = mediaType.remove("$ref");
            if (reference != null) {
                warn(pointer, "the media type refers to '" + reference.asText()
                        + "', which cannot be read; its schema is ignored");
            }
        }
    }

    private void encoding(final ObjectNode encoding, final String pointer) {
        each(encoding.get("headers"), pointer + "/headers", this::parameter);
        if (openApi32) {
            // A nested encoding the SDKs send is in its carrier by now; the loader reported any other.
            encoding.remove(List.of("encoding", "prefixEncoding", "itemEncoding"));
        }
    }

    private void example(final ObjectNode example, final String pointer) {
        if (openApi32) {
            example.remove(List.of("dataValue", "serializedValue"));
        }
    }

    private void servers(@Nullable final JsonNode servers) {
        each(servers, "", (server, pointer) -> server(server));
    }

    private void server(final ObjectNode server) {
        if (openApi32) {
            OpenApi32ParserExtension.carry(server, "name", OpenApi32ParserExtension.SERVER_NAME);
        }
    }

    /** Removes the fields {@code RawSpecReader.securitySchemes} reads from the document as written. */
    private static void securityScheme(final ObjectNode scheme) {
        scheme.remove(List.of("deprecated", "oauth2MetadataUrl"));
        if (scheme.get("flows") instanceof ObjectNode) {
            ((ObjectNode) scheme.get("flows")).remove("deviceAuthorization");
        }
    }

    /**
     * Names the component in every requirement that names its scheme by URI, which OpenAPI 3.2
     * allows. The name of a component wins over a URI, as the specification says. A key that names
     * no scheme of this document is reported, because the operation is then sent without it.
     */
    private void security(@Nullable final JsonNode requirements, final String pointer) {
        if (!openApi32) {
            return;
        }
        each(requirements, pointer, (requirement, at) -> {
            final ObjectNode named = requirement.objectNode();
            for (final Map.Entry<String, JsonNode> entry : requirement.properties()) {
                final String name = schemeName(entry.getKey());
                if (name == null) {
                    warn(at, "the security requirement '" + entry.getKey() + "' names no security"
                            + " scheme of this document; the operation is sent without it");
                }
                named.set(name == null ? entry.getKey() : name, entry.getValue());
            }
            requirement.removeAll();
            requirement.setAll(named);
        });
    }

    /** The component a key of a Security Requirement Object names, or null when it names none. */
    @Nullable private String schemeName(final String key) {
        if (securitySchemes.has(key)) {
            return key;
        }
        final String local = key.startsWith("#") || base == null
                ? key : OpenApi32ParserExtension.resolveReference(key, base);
        if (local == null || !local.startsWith(SECURITY_SCHEMES_PREFIX)) {
            return null;
        }
        final String name = OpenApi32ParserExtension.unescape(local.substring(SECURITY_SCHEMES_PREFIX.length()));
        return securitySchemes.has(name) ? name : null;
    }

    private void schemaMap(@Nullable final JsonNode schemas) {
        if (schemas instanceof ObjectNode) {
            for (final Map.Entry<String, JsonNode> entry : schemas.properties()) {
                booleanSchema((ObjectNode) schemas, entry.getKey());
                schema(entry.getValue());
            }
        }
    }

    /** Replaces a schema written as a boolean by the object it stands for. */
    private static void booleanSchema(final ObjectNode owner, final String field) {
        final JsonNode schema = owner.get(field);
        if (schema != null && schema.isBoolean()) {
            final ObjectNode object = owner.objectNode();
            if (!schema.asBoolean()) {
                object.putObject("not");
            }
            owner.set(field, object);
        }
    }

    /**
     * Visits a schema and every schema in it for the {@code nodeType} 3.2 adds to an XML Object.
     * XML bodies are not generated, so the field is only removed.
     */
    private void schema(@Nullable final JsonNode schema) {
        if (!openApi32 || !(schema instanceof ObjectNode)) {
            return;
        }
        if (schema.get("xml") instanceof ObjectNode) {
            ((ObjectNode) schema.get("xml")).remove("nodeType");
        }
        for (final String field : SCHEMA_MAPS) {
            if (schema.get(field) instanceof ObjectNode) {
                schema.get(field).forEach(this::schema);
            }
        }
        for (final String field : SCHEMA_LISTS) {
            if (schema.get(field) instanceof ArrayNode) {
                schema.get(field).forEach(this::schema);
            }
        }
        for (final String field : SCHEMA_FIELDS) {
            schema(schema.get(field));
        }
    }

    private void warn(final String pointer, final String message) {
        OpenApi32ParserExtension.warn(warnings, pointer, message);
    }
}
