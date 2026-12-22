package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.swagger.v3.core.util.Yaml;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Copies the objects an OpenAPI 3.2 document references in other documents to where it references them.
 *
 * <p>The stock 3.1 reader loads every other document itself and does not know the 3.2 constructs, so a path item with a
 * {@code query} operation or a response with an {@code itemSchema} would lose them. Once the object is copied, the
 * loader converts it with the document's own. A schema is left to the stock reader, which inlines it as in a 3.1
 * document (D151). The references of a copied object are written as absolute locations, so they keep their target.
 */
@SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "The keywords of a document are ASCII")
final class ExternalObjects {

    /** Reads the text of the document at a location. */
    @FunctionalInterface
    interface Reader {
        /**
         * Reads a document.
         *
         * @param location a file path or a URL
         * @return the text, or null when it cannot be read
         */
        @Nullable String read(String location);
    }

    /** Fields that hold a schema or plain data, which are never followed. */
    private static final Set<String> NOT_FOLLOWED = Set.of(
            "schema", "itemSchema", "schemas", "example", "value", "dataValue", "default", "enum");

    /** Fields whose value is a map from a name to an object. */
    private static final Set<String> NAME_KEYED = Set.of(
            "paths", "webhooks", "pathItems", "responses", "headers", "examples", "links", "callbacks", "content",
            "encoding", "requestBodies", "mediaTypes", "securitySchemes", "additionalOperations", "variables");

    /** The maps whose objects are path items, which keep the fields written beside their reference. */
    private static final Set<String> PATH_ITEM_MAPS = Set.of("paths", "webhooks", "pathItems");

    private final Reader reader;
    @Nullable private final String self;
    private final Map<String, JsonNode> documents = new HashMap<>();

    /**
     * Creates the copier of one document.
     *
     * @param reader reads the other documents
     * @param self the location of the document itself, or null
     */
    ExternalObjects(final Reader reader, @Nullable final String self) {
        this.reader = reader;
        this.self = self;
    }

    /**
     * Replaces every reference to an object of another document that is not a schema with a copy of the object, and
     * does the same inside the copy. A reference that cannot be read, or that contains itself, stays.
     *
     * @param root the document, its references resolved to local ones or absolute locations; changed in place
     */
    void inline(final ObjectNode root) {
        walk(root, "", false, new HashSet<>());
    }

    /**
     * Returns the object a local or external reference stands for.
     *
     * @param root the document itself
     * @param node an object, possibly a reference
     * @return the object at the end of the chain of references, or the last one that can be read
     */
    JsonNode target(final JsonNode root, final JsonNode node) {
        JsonNode at = node;
        for (int hops = 0; hops < 32; hops++) {
            final String ref = at.path("$ref").asText();
            final JsonNode next = ref.startsWith("#") ? at(root, ref.substring(1))
                    : ref.isEmpty() ? null : resolve(ref);
            if (next == null) {
                return at;
            }
            at = next;
        }
        return at;
    }

    /**
     * Returns the node a JSON pointer names.
     *
     * @param root the document
     * @param fragment the pointer, possibly percent-encoded, without the leading hash sign
     * @return the node, or null when there is none
     */
    @Nullable static JsonNode at(final JsonNode root, final String fragment) {
        try {
            final JsonNode found = root.at(URLDecoder.decode(fragment.replace("+", "%2B"), StandardCharsets.UTF_8));
            return found.isMissingNode() ? null : found;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void walk(final JsonNode node, final String key, final boolean names, final Set<String> open) {
        if (node instanceof ObjectNode) {
            for (final Map.Entry<String, JsonNode> field : node.properties()) {
                if (!names && (NOT_FOLLOWED.contains(field.getKey()) || field.getKey().startsWith("x-"))) {
                    continue;
                }
                // The components' own "parameters" is a map of names; every other one is a list.
                final boolean map = !names && (NAME_KEYED.contains(field.getKey())
                        || ("parameters".equals(field.getKey()) && field.getValue().isObject()));
                field.setValue(follow(field.getValue(), names ? key : field.getKey(), map, open));
            }
        } else if (node instanceof ArrayNode) {
            for (int i = 0; i < node.size(); i++) {
                ((ArrayNode) node).set(i, follow(node.get(i), key, false, open));
            }
        }
    }

    /** Copies the object a value refers to, as long as it is a reference, walks the result and returns it. */
    private JsonNode follow(final JsonNode value, final String key, final boolean map, final Set<String> open) {
        final Set<String> followed = new HashSet<>(open);
        JsonNode at = value;
        while (!map) {
            final String ref = at.path("$ref").asText();
            final JsonNode found = ref.isEmpty() || ref.startsWith("#") || !followed.add(ref) ? null : resolve(ref);
            if (!(found instanceof ObjectNode)) {
                break;
            }
            final ObjectNode copy = ((ObjectNode) found).deepCopy();
            for (final Map.Entry<String, JsonNode> sibling : at.properties()) {
                if (!"$ref".equals(sibling.getKey()) && overrides(sibling.getKey(), key)) {
                    copy.set(sibling.getKey(), sibling.getValue());
                }
            }
            at = copy;
        }
        walk(at, key, map, followed);
        return at;
    }

    /** Whether a field beside a reference replaces the field of the object it refers to (D156). */
    private static boolean overrides(final String field, final String key) {
        return PATH_ITEM_MAPS.contains(key) || "description".equals(field)
                || ("summary".equals(field) && ("examples".equals(key) || "responses".equals(key)));
    }

    /** The object at an absolute reference, or null when its document cannot be read or does not have it. */
    @Nullable private JsonNode resolve(final String ref) {
        final int hash = ref.indexOf('#');
        final String location = hash < 0 ? ref : ref.substring(0, hash);
        final JsonNode document = documents.computeIfAbsent(location, this::load);
        return document.isMissingNode() ? null : hash < 0 ? document : at(document, ref.substring(hash + 1));
    }

    /** The document at a location with its references written as absolute ones, or a missing node. */
    private JsonNode load(final String location) {
        final String content = reader.read(location);
        final JsonNode tree;
        try {
            tree = content == null ? null : Yaml.mapper().readTree(content);
        } catch (IOException e) {
            return MissingNode.getInstance();
        }
        if (tree == null) {
            return MissingNode.getInstance();
        }
        final String base = OpenApi32ParserExtension.baseLocation(tree, location);
        OpenApi32ParserExtension.resolveReferences(
                tree, OpenApi32ParserExtension.locationUri(base == null ? location : base), location);
        if (self != null) {
            localize(tree);
        }
        return tree;
    }

    /** Makes the references of another document that point back into the document itself local again. */
    private void localize(final JsonNode node) {
        final String ref = node.path("$ref").asText();
        if (node instanceof ObjectNode && ref.startsWith(self + "#")) {
            ((ObjectNode) node).put("$ref", ref.substring(String.valueOf(self).length()));
        }
        for (final JsonNode child : node) {
            localize(child);
        }
    }
}
