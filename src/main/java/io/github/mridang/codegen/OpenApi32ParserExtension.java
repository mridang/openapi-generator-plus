package io.github.mridang.codegen;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.swagger.v3.core.util.Json;
import io.github.mridang.codegen.rules.NormalizePrefixItemsRule;
import io.github.mridang.codegen.rules.StreamedMediaTypeRule;
import io.swagger.v3.parser.OpenAPIV3Parser;
import io.swagger.v3.parser.converter.SwaggerConverter;
import io.swagger.v3.parser.core.extensions.SwaggerParserExtension;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.core.models.ParseOptions;
import io.swagger.v3.parser.core.models.SwaggerParseResult;
import io.swagger.v3.parser.util.ClasspathHelper;
import io.swagger.v3.parser.util.RemoteUrl;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;

/**
 * Loads OpenAPI 3.2 documents, which the pinned swagger-parser rejects.
 *
 * <p>swagger-parser 2.1 returns no document for an {@code openapi} version that does not start
 * with {@code 3.0} or {@code 3.1}, and swagger-models 2.2 has no field for the 3.2 additions. The
 * parser asks every {@link SwaggerParserExtension} on the class path once its own reader gave up,
 * so this extension is reached only for a document the stock reader refused. It reads the
 * document as written, maps the 3.2 constructs the generators realise onto their 3.1 form, and
 * hands the result to the stock 3.1 reader:
 *
 * <ul>
 *   <li>an object of another document that is not a schema (a path item, a response, a parameter, a
 *       media type) is copied to where it is referenced ({@link ExternalObjects}), so its 3.2
 *       constructs are converted with the document's own;
 *   <li>{@code $self} becomes the base URI that relative references are resolved against, and a
 *       reference that points back into the document itself becomes a local one;
 *   <li>a Media Type Object referenced from {@code components.mediaTypes} is inlined where it is
 *       referenced, so it generates exactly what the inline object generates;
 *   <li>a Media Type Object's {@code itemSchema} becomes its {@code schema} when it has none, the
 *       item schema of a streamed response (D120);
 *   <li>a multipart request body whose schema is an array, a tuple or an {@code itemSchema} is a
 *       list of unnamed parts, marked with {@link #ORDERED_BODY} (D287);
 *   <li>the {@code defaultMapping} of a Discriminator Object moves to the carrier
 *       {@link #DEFAULT_MAPPING} on the schema that declares it;
 *   <li>an Example Object's {@code dataValue} becomes its {@code value}, and a
 *       {@code serializedValue} under a JSON media type becomes the parsed value when there is no
 *       data value;
 *   <li>the {@code name} of a Server Object and the {@code summary}, {@code parent} and
 *       {@code kind} of a Tag Object, which the model has no field for, move to the carriers
 *       {@link #SERVER_NAME}, {@link #TAG_SUMMARY}, {@link #TAG_PARENT} and {@link #TAG_KIND}
 *       that the shared generator reads; no template reads a carrier;
 *   <li>every other field 3.2 adds (the {@code summary} of a Response Object, the 3.2 fields of a
 *       Security Scheme Object) is removed from the parsed copy by {@link ReadableDocument}; the
 *       generator reads the ones it supports from the document as written ({@code RawSpecReader}).
 * </ul>
 *
 * <p>The parsed document keeps {@code openapi: 3.2.x} as its version. Everything else in the
 * document is read by the 3.1 reader, which reports each field no version of OpenAPI knows.
 */
@SuppressFBWarnings(
        value = {"PATH_TRAVERSAL_IN", "IMPROPER_UNICODE"},
        justification = "The location is the input specification the generator was asked to read;"
                + " scheme and media type names are ASCII")
public final class OpenApi32ParserExtension implements SwaggerParserExtension {

    /** The carrier of a Server Object's {@code name}. */
    public static final String SERVER_NAME = "x-oas32-name";

    /** The carrier of a Tag Object's {@code summary}. */
    public static final String TAG_SUMMARY = "x-oas32-summary";

    /** The carrier of a Tag Object's {@code parent}. */
    public static final String TAG_PARENT = "x-oas32-parent";

    /** The carrier of a Tag Object's {@code kind}. */
    public static final String TAG_KIND = "x-oas32-kind";

    /**
     * The carrier of the HTTP method of an operation the 3.1 model has no field for: one declared
     * under a path item's {@code query} field or in its {@code additionalOperations} map. It sits
     * on the Operation Object, which is moved into a path item of its own (see
     * {@link #resourcePath}).
     */
    public static final String OPERATION_METHOD = "x-oas32-method";

    /**
     * The carrier, on the root of the document, of the problems this loader found and left out of
     * the parsed document; {@link SpecWarnings} reports each one with its pointer. Each entry is a
     * map with a {@code pointer} and a {@code message}.
     */
    public static final String LOADER_WARNINGS = "x-oas32-warnings";

    /**
     * Carries a Discriminator Object's {@code defaultMapping} on the schema that declares the discriminator, so that it
     * follows an inline union into the component the inliner makes of it.
     */
    public static final String DEFAULT_MAPPING = "x-oas32-defaultMapping";

    /** Marks a multipart Media Type Object of a request body whose parts are ordered and unnamed (D287). */
    public static final String ORDERED_BODY = "x-oas32-ordered";

    /** Carries a Media Type Object's {@code prefixEncoding}, the encodings of the leading ordered parts (#69). */
    public static final String PREFIX_ENCODING_CARRIER = "x-oas32-prefixEncoding";

    /** Carries a Media Type Object's {@code itemEncoding}, the encoding of each remaining part (#69). */
    public static final String ITEM_ENCODING_CARRIER = "x-oas32-itemEncoding";

    private static final String PREFIX_ENCODING = "prefixEncoding";

    private static final String ITEM_ENCODING = "itemEncoding";

    /** Carries an Encoding Object's nested {@code encoding}, the encodings of a part's own multipart body (#69). */
    public static final String NESTED_ENCODING_CARRIER = "x-oas32-encoding";

    /**
     * Separates the path from the method in the key of a path item that holds one operation the
     * 3.1 model cannot place. A space is never part of a path template (D159), so the key never
     * clashes with a real path.
     */
    private static final String METHOD_SEPARATOR = " ";

    /**
     * The custom method names the SDKs can send: upper-case letters, digits and underscores,
     * starting with a letter. Ruby and Elixir write the method as a bare symbol or atom, and
     * several HTTP libraries upper-case the method they are given, so a method outside this set
     * could not be sent exactly as written in every language (D160).
     */
    private static final java.util.regex.Pattern CUSTOM_METHOD =
            java.util.regex.Pattern.compile("[A-Z][A-Z0-9_]*");

    /** What separates the words of a path. */
    private static final java.util.regex.Pattern WORD_BREAK = java.util.regex.Pattern.compile("[^A-Za-z0-9]+");

    /**
     * The carrier of a parameter's 3.2 location {@code querystring}, which the loader rewrites to
     * an exploded form-style query parameter (D161).
     */
    public static final String PARAMETER_IN = "x-oas32-in";

    /** The carrier of the Encoding Objects of a querystring parameter's content, by property name (D165). */
    public static final String QUERY_ENCODING = "x-oas32-queryEncoding";

    /**
     * The carrier of a cookie parameter's 3.2 {@code style: cookie}, which the parser's style enum
     * cannot hold (D163).
     */
    public static final String PARAMETER_STYLE = "x-oas32-style";

    /** The 3.2 cookie style. */
    public static final String COOKIE_STYLE = "cookie";

    /** The only media type a querystring parameter is read with. */
    private static final String FORM_MEDIA_TYPE = "application/x-www-form-urlencoded";

    /** The version the converted document is read as. */
    private static final String READ_AS_VERSION = "3.1.1";

    /** The reference prefix of a reusable Media Type Object. */
    private static final String MEDIA_TYPES_PREFIX = "#/components/mediaTypes/";

    /** The path-item fields that hold an operation object, the 3.2 {@code query} included. */
    private static final List<String> OPERATION_FIELD_ORDER =
            List.of("get", "put", "post", "delete", "options", "head", "patch", "trace", "query");

    /** The same fields, for membership checks. */
    private static final Set<String> OPERATION_FIELDS = Set.copyOf(OPERATION_FIELD_ORDER);

    @Override
    @Nullable public SwaggerParseResult readLocation(
            final String url, final List<AuthorizationValue> auth, final ParseOptions options) {
        final String content = readContent(url, auth);
        if (content == null) {
            return null;
        }
        final SwaggerParseResult result = read(content, url, localFile(url), auth, options);
        return result == null && SpecDocuments.given(url) != null ? readGiven(content, url, auth, options) : result;
    }

    /** Reads a document that is in memory, which the stock readers cannot find at its location, as they would. */
    private static SwaggerParseResult readGiven(
            final String content, final String location, final List<AuthorizationValue> auth, final ParseOptions options) {
        final SwaggerParseResult result = new OpenAPIV3Parser().readContents(content, auth, options, location);
        if (result.getOpenAPI() != null) {
            return result;
        }
        final SwaggerParseResult converted = new SwaggerConverter().readContents(content, auth, options);
        return converted == null || converted.getOpenAPI() == null ? result : converted;
    }

    @Override
    @Nullable public SwaggerParseResult readContents(
            final String content, final List<AuthorizationValue> auth, final ParseOptions options) {
        return read(content, null, null, auth, options);
    }

    /**
     * Whether the tree declares an OpenAPI 3.2 document.
     *
     * @param root the document as written
     * @return true when {@code openapi} is a 3.2 version
     */
    public static boolean isOpenApi32(@Nullable final JsonNode root) {
        if (root == null || !root.isObject()) {
            return false;
        }
        final JsonNode version = root.get("openapi");
        return version != null && version.isTextual() && version.asText().trim().startsWith("3.2.");
    }

    /**
     * Whether the text may declare an OpenAPI 3.2 document, decided without parsing the whole
     * text. Only a text that cannot be 3.2 is ruled out: one that holds no "3.2." at all, or whose
     * top-level {@code openapi} entry is not a 3.2 version. Anything else, including a text the
     * probe cannot read, is left to the full parse, so the answer matches {@link #isOpenApi32}.
     *
     * @param content the document as written
     * @return false when the document is certainly not a 3.2 document
     */
    static boolean mayBeOpenApi32(final String content) {
        if (!content.contains("3.2.")) {
            return false;
        }
        try (JsonParser parser = SpecDocuments.yaml().getFactory().createParser(content)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return true;
            }
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                final String name = parser.currentName();
                final JsonToken value = parser.nextToken();
                if ("openapi".equals(name)) {
                    return value == JsonToken.VALUE_STRING
                            && parser.getText().trim().startsWith("3.2.");
                }
                parser.skipChildren();
            }
        } catch (IOException | RuntimeException e) {
            return true;
        }
        return true;
    }

    @Nullable private static SwaggerParseResult read(
            final String content,
            @Nullable final String location,
            @Nullable final Path file,
            final List<AuthorizationValue> auth,
            final ParseOptions options) {
        if (!mayBeOpenApi32(content)) {
            // Not 3.2: the stock reader parses the document itself, once.
            return null;
        }
        final JsonNode tree;
        try {
            tree = SpecDocuments.yaml().readTree(content);
        } catch (IOException | RuntimeException e) {
            // Not YAML or JSON: the stock reader reports the syntax error.
            return null;
        }
        if (!isOpenApi32(tree)) {
            return null;
        }
        if (file != null) {
            // The tree is converted in place below, so the raw reader gets a copy of the original.
            SpecDocuments.offer(file, tree.deepCopy());
        } else if (location != null) {
            SpecDocuments.remember(location, auth);
            SpecDocuments.offer(location, tree.deepCopy());
        }
        final ObjectNode root = (ObjectNode) tree;
        final String version = root.get("openapi").asText().trim();
        final String base = baseLocation(root, location);
        toParsable(root, base, external -> readContent(external, auth));
        final String converted;
        try {
            converted = Json.mapper().writeValueAsString(root);
        } catch (IOException e) {
            return SwaggerParseResult.ofError("Cannot read the OpenAPI 3.2 document: " + e.getMessage());
        }
        // Every reference is local or absolute by now (toParsable), so the stock reader needs no
        // base: with one it would resolve the document's own "#/..." references against $self
        // and fetch the document from the network.
        final SwaggerParseResult result =
                new OpenAPIV3Parser().readContents(converted, auth, options, null);
        if (result != null && result.getOpenAPI() != null) {
            result.getOpenAPI().setOpenapi(version);
        }
        return result;
    }

    /**
     * Reads a 3.1 document again when the stock reader reported something in it that OpenAPI 3.1
     * allows: an operation with no {@code responses}, or a boolean schema (#598). The tree gets the
     * form {@link ReadableDocument} describes and goes through the stock reader once more, so only
     * a document the reader refused pays for the second read.
     *
     * @param location where the document was read from
     * @param auth the authorisation the document was read with, or null
     * @param options the options of the first read
     * @return the second result, or null when the document holds nothing to rewrite
     */
    @Nullable static SwaggerParseResult reread31(final String location,
            @Nullable final List<AuthorizationValue> auth, final ParseOptions options) {
        final JsonNode tree = SpecDocuments.treeAt(location);
        if (!(tree instanceof ObjectNode)) {
            return null;
        }
        final ObjectNode root = tree.deepCopy();
        ReadableDocument.adapt(root, false, null, root.arrayNode());
        if (root.equals(tree)) {
            return null;
        }
        resolveReferences(root, locationUri(location), "");
        try {
            return new OpenAPIV3Parser()
                    .readContents(Json.mapper().writeValueAsString(root), auth, options, null);
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Returns where relative references of the document resolve from: its {@code $self} resolved
     * against the location it was read from, or that location when it declares none.
     *
     * @param root the document as written
     * @param location the path or URL the document was read from, or null
     * @return the base location, or null when neither is known
     */
    @Nullable public static String baseLocation(final JsonNode root, @Nullable final String location) {
        final JsonNode self = root.get("$self");
        if (self == null || !self.isTextual() || self.asText().isBlank()) {
            return location;
        }
        final URI selfUri = URI.create(self.asText().trim());
        if (selfUri.isAbsolute()) {
            return written(selfUri, File.separatorChar);
        }
        if (location == null) {
            return null;
        }
        return written(locationUri(location).resolve(selfUri).normalize(), File.separatorChar);
    }

    /**
     * Returns an absolute URI in the form a reference has in the tree: a file is written as its path, because the
     * stock reader takes one, and as a URI where a path holds backslashes, because the stock reader reads every
     * reference as a URI and drops the schema of one that is none.
     *
     * @param uri the absolute URI
     * @param separator the character between the folders of a path
     * @return the path or the URI
     */
    static String written(final URI uri, final char separator) {
        if (!"file".equals(uri.getScheme())) {
            return uri.toString();
        }
        // One spelling, since file:/a and file:///a name one file and the locations are compared as text.
        return separator == '/' ? Paths.get(uri).toString() : "file:" + uri.getRawPath();
    }

    /** The location of the document itself in the form {@link #written} gives a reference to it. */
    @Nullable static String ownLocation(@Nullable final String location, final char separator) {
        return location == null || separator == '/' ? location : written(locationUri(location), separator);
    }

    /**
     * Rewrites a 3.2 document tree in place into the form the 3.1 reader accepts, without reading any other document.
     *
     * @param root the document as written
     * @param base the base location of the document, or null
     */
    static void toParsable(final ObjectNode root, @Nullable final String base) {
        toParsable(root, base, external -> null);
    }

    /**
     * Rewrites a 3.2 document tree in place into the form the 3.1 reader accepts. See the class
     * comment for the rules. References are resolved first, then the reusable Media Type Objects are
     * inlined, so each later step sees the object a reference stands for.
     *
     * @param root the document as written
     * @param base the base location of the document, or null
     * @param reader reads the text of another document at a location, or returns null
     */
    static void toParsable(final ObjectNode root, @Nullable final String base,
            final ExternalObjects.Reader reader) {
        root.put("openapi", READ_AS_VERSION);
        root.remove("$self");
        final ArrayNode warnings = root.arrayNode();
        final ExternalObjects externals = new ExternalObjects(reader, ownLocation(base, File.separatorChar));
        if (base != null) {
            resolveReferences(root, locationUri(base), "");
            externals.inline(root);
        }
        final JsonNode components = root.get("components");
        inlineContentReferences(root, root, false);
        inlineMediaTypes(root, components == null ? null : components.get("mediaTypes"));
        if (components instanceof ObjectNode objectNode) {
            objectNode.remove("mediaTypes");
        }
        relocateOperations(root, warnings);
        rewriteQueryStrings(root, warnings);
        orderMultipartBodies(root, externals);
        carryDefaultMappings(root);
        rewritePrefixItems(root);
        rewriteMediaTypes(root, false, "#", warnings);
        final JsonNode tags = root.get("tags");
        if (tags instanceof ArrayNode) {
            for (final JsonNode tag : tags) {
                if (tag instanceof ObjectNode objectNode) {
                    carry(objectNode, "summary", TAG_SUMMARY);
                    carry(objectNode, "parent", TAG_PARENT);
                    carry(objectNode, "kind", TAG_KIND);
                }
            }
        }
        ReadableDocument.adapt(root, true, base == null ? null : locationUri(base), warnings);
        if (!warnings.isEmpty()) {
            root.set(LOADER_WARNINGS, warnings);
        }
    }

    /**
     * Returns the path a path-item key stands for: the key itself, or, for the key of a path item
     * that holds an operation of a method the 3.1 model has no field for, the key without the
     * method.
     *
     * @param key a key of the {@code paths} map
     * @return the path template the key names
     */
    public static String resourcePath(final String key) {
        final int separator = key.indexOf(METHOD_SEPARATOR);
        return separator < 0 ? key : key.substring(0, separator);
    }

    /**
     * Returns the HTTP method an operation was declared with when the 3.1 model has no field for
     * it ({@code QUERY}, or a method of {@code additionalOperations}), or null for an operation
     * of one of the eight fields the model knows.
     *
     * @param operation the parsed operation, or null
     * @return the method exactly as declared, or null
     */
    @Nullable public static String declaredMethod(@Nullable final io.swagger.v3.oas.models.Operation operation) {
        if (operation == null || operation.getExtensions() == null) {
            return null;
        }
        final Object method = operation.getExtensions().get(OPERATION_METHOD);
        return method instanceof String string ? string : null;
    }

    /**
     * Moves every operation the 3.1 model has no field for into a path item of its own (D159,
     * D160), in {@code paths} and {@code webhooks}. A reusable path item in {@code components} is
     * only copied where it is referenced, so its own 3.2 operations are dropped. The 3.1
     * Path Item holds one operation per fixed method, and the generator reads operations from
     * those fields only, so an operation under {@code query} or in {@code additionalOperations}
     * goes into the {@code post} field of a new path item keyed {@code "<key> <METHOD>"}, right
     * after its own path item, carrying its method in
     * {@link #OPERATION_METHOD} and a copy of the path item's {@code summary},
     * {@code description}, {@code servers} and {@code parameters}. A path item that is a local
     * reference to {@code components.pathItems} or to another path contributes the operations of its
     * target, and one whose operationId is taken gets the id its path and method give. An
     * {@code additionalOperations} entry whose method is a fixed field of the path item, or is
     * not a method the SDKs can send (see {@link #CUSTOM_METHOD}), is left out and reported.
     *
     * @param root the document as written, changed in place
     * @param warnings the list the problems are added to
     */
    static void relocateOperations(final ObjectNode root, final ArrayNode warnings) {
        final Set<String> ids = new java.util.HashSet<>();
        final List<JsonNode> maps = java.util.Arrays.asList(
                root.get("paths"), root.get("webhooks"), root.path("components").get("pathItems"));
        for (final JsonNode items : maps.subList(0, 2)) {
            collectOperationIds(items, ids);
        }
        final ObjectNode paths = relocateItems(root, maps.get(0), "#/paths/", ids, warnings);
        final ObjectNode webhooks = relocateItems(root, maps.get(1), "#/webhooks/", ids, warnings);
        // A path item is read again for each reference to it, so its fields go once all are read. A
        // reusable path item is generated only where a path or webhook references it, and that
        // reference has its operations copied above. Keeping relocated copies there would repeat
        // each operationId and key them by a name the reader rejects, so they are dropped.
        for (final JsonNode items : maps) {
            if (items instanceof ObjectNode) {
                for (final JsonNode item : items) {
                    if (item instanceof ObjectNode objectNode) {
                        objectNode.remove("query");
                        objectNode.remove("additionalOperations");
                    }
                }
            }
        }
        if (paths != null) {
            root.set("paths", paths);
        }
        if (webhooks != null) {
            root.set("webhooks", webhooks);
        }
    }

    /** Adds the operationId of every operation the path items of a map declare themselves. */
    private static void collectOperationIds(@Nullable final JsonNode items, final Set<String> ids) {
        if (items == null) {
            return;
        }
        for (final JsonNode item : items) {
            final List<JsonNode> operations = new ArrayList<>();
            OPERATION_FIELD_ORDER.forEach(field -> operations.add(item.path(field)));
            item.path("additionalOperations").forEach(operations::add);
            for (final JsonNode operation : operations) {
                final JsonNode id = operation.path("operationId");
                if (id.isTextual()) {
                    ids.add(id.asText());
                }
            }
        }
    }

    /**
     * Relocates the operations of one map of path items (the {@code paths}, the {@code webhooks} or
     * {@code components.pathItems}) and returns the rebuilt map, in which each relocated operation
     * sits right after its own item.
     */
    @Nullable private static ObjectNode relocateItems(final ObjectNode root,
            @Nullable final JsonNode items, final String prefix, final Set<String> ids,
            final ArrayNode warnings) {
        if (!(items instanceof ObjectNode)) {
            return null;
        }
        final ObjectNode rebuilt = root.objectNode();
        final Iterator<Map.Entry<String, JsonNode>> entries = items.properties().iterator();
        while (entries.hasNext()) {
            final Map.Entry<String, JsonNode> entry = entries.next();
            rebuilt.set(entry.getKey(), entry.getValue());
            if (!(entry.getValue() instanceof ObjectNode)) {
                continue;
            }
            final ObjectNode item = (ObjectNode) entry.getValue();
            final ObjectNode source = referencedPathItem(root, item);
            final Map<String, ObjectNode> extras = new java.util.LinkedHashMap<>();
            if (source != null) {
                extras.putAll(extraOperations(source, refPointer(item), warnings));
                for (final Map.Entry<String, ObjectNode> copied : extras.entrySet()) {
                    final JsonNode id = copied.getValue().get("operationId");
                    if (id != null && !ids.add(id.asText())) {
                        copied.getValue().put("operationId", copiedId(entry.getKey(), copied.getKey()));
                    }
                }
            }
            extras.putAll(extraOperations(item, prefix + escape(entry.getKey()), warnings));
            for (final Map.Entry<String, ObjectNode> extra : extras.entrySet()) {
                final ObjectNode synthetic = root.objectNode();
                copyShared(source, synthetic);
                copyShared(item, synthetic);
                extra.getValue().put(OPERATION_METHOD, extra.getKey());
                synthetic.set("post", extra.getValue());
                rebuilt.set(entry.getKey() + METHOD_SEPARATOR + extra.getKey(), synthetic);
            }
        }
        return rebuilt;
    }

    /** The operationId of a copied operation: the words of its path and then its method, as in {@code findQuery}. */
    private static String copiedId(final String path, final String method) {
        final StringBuilder id = new StringBuilder();
        for (final String word : (Iterable<String>) WORD_BREAK.splitAsStream(
                path + "/" + method.toLowerCase(Locale.ROOT))::iterator) {
            if (!word.isEmpty()) {
                id.append(id.length() == 0 ? word.substring(0, 1)
                        : word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
            }
        }
        return id.toString();
    }

    /**
     * The path item at the end of a chain of local references, to {@code components.pathItems} or to another path or
     * webhook, or null when the item is no reference or the chain does not end.
     */
    @Nullable private static ObjectNode referencedPathItem(final ObjectNode root, final ObjectNode item) {
        JsonNode at = item;
        for (int hops = 0; hops < 32; hops++) {
            final JsonNode ref = at.get("$ref");
            if (ref == null) {
                return hops == 0 ? null : (ObjectNode) at;
            }
            if (!ref.asText().startsWith("#/components/pathItems/") && !ref.asText().startsWith("#/paths/")
                    && !ref.asText().startsWith("#/webhooks/")) {
                return null;
            }
            at = ExternalObjects.at(root, ref.asText().substring(1));
            if (!(at instanceof ObjectNode)) {
                return null;
            }
        }
        return null;
    }

    private static String refPointer(final ObjectNode item) {
        return item.get("$ref").asText();
    }

    /**
     * The operations of a path item that the 3.1 model has no field for, keyed by their method in
     * declaration order: {@code query} first, then each entry of {@code additionalOperations}.
     */
    private static Map<String, ObjectNode> extraOperations(
            final ObjectNode item, final String pointer, final ArrayNode warnings) {
        final Map<String, ObjectNode> extras = new java.util.LinkedHashMap<>();
        final JsonNode query = item.get("query");
        if (query instanceof ObjectNode objectNode) {
            extras.put("QUERY", objectNode.deepCopy());
        }
        final JsonNode additional = item.get("additionalOperations");
        if (additional instanceof ObjectNode) {
            final Iterator<Map.Entry<String, JsonNode>> methods = additional.properties().iterator();
            while (methods.hasNext()) {
                final Map.Entry<String, JsonNode> method = methods.next();
                final String at = pointer + "/additionalOperations/" + escape(method.getKey());
                if (!(method.getValue() instanceof ObjectNode)) {
                    continue;
                }
                if (OPERATION_FIELDS.contains(method.getKey().toLowerCase(Locale.ROOT))) {
                    warn(warnings, at, "the method '" + method.getKey() + "' has its own field in"
                            + " the path item and must not be in additionalOperations; the"
                            + " operation is ignored");
                } else if (!CUSTOM_METHOD.matcher(method.getKey()).matches()) {
                    warn(warnings, at, "the method '" + method.getKey() + "' is not supported:"
                            + " a custom method must be upper-case letters, digits and"
                            + " underscores, starting with a letter; the operation is ignored");
                } else {
                    extras.put(method.getKey(), ((ObjectNode) method.getValue()).deepCopy());
                }
            }
        }
        return extras;
    }

    /** Copies the fields a path item shares with all its operations. */
    private static void copyShared(@Nullable final ObjectNode from, final ObjectNode into) {
        if (from == null) {
            return;
        }
        for (final String field : List.of("summary", "description", "servers", "parameters")) {
            final JsonNode value = from.get(field);
            if (value != null) {
                into.set(field, value.deepCopy());
            }
        }
    }

    static void warn(final ArrayNode warnings, final String pointer, final String message) {
        warnings.addObject().put("pointer", pointer).put("message", message);
    }

    static String escape(final String segment) {
        return segment.replace("~", "~0").replace("/", "~1");
    }

    /** The name a JSON pointer segment stands for: its percent-encoding and then its escapes undone. */
    static String unescape(final String segment) {
        final String decoded = segment.indexOf('%') < 0 ? segment
                : java.net.URLDecoder.decode(segment.replace("+", "%2B"), StandardCharsets.UTF_8);
        return decoded.replace("~1", "/").replace("~0", "~");
    }

    /**
     * D188 (#85): rewrites every {@code prefixItems} tuple of the document, in place, into the
     * object model {@link io.github.mridang.codegen.rules.NormalizePrefixItemsRule} produces, before
     * the 3.0 reader turns the array into an array schema that has lost its tuple. The slots are
     * named by the same rule, and the schema carries the same generator-owned marker.
     *
     * @param node the node to rewrite, recursively
     */
    public static void rewritePrefixItems(final JsonNode node) {
        if (node instanceof ArrayNode) {
            for (final JsonNode child : node) {
                rewritePrefixItems(child);
            }
            return;
        }
        if (!(node instanceof ObjectNode object)) {
            return;
        }
        final JsonNode prefix = object.get("prefixItems");
        if (prefix instanceof ArrayNode arrayNode && !prefix.isEmpty()) {
            tupleToObject(object, arrayNode);
        }
        for (final Map.Entry<String, JsonNode> field : object.properties()) {
            if (!VALUE_KEYWORDS.contains(field.getKey())) {
                rewritePrefixItems(field.getValue());
            }
        }
    }

    /** Keys whose value is data, not a schema, so a {@code prefixItems} inside is left alone. */
    private static final Set<String> VALUE_KEYWORDS =
            Set.of("example", "examples", "default", "const", "enum");

    private static void tupleToObject(final ObjectNode schema, final ArrayNode prefix) {
        final List<String> titles = new ArrayList<>();
        for (final JsonNode item : prefix) {
            final JsonNode title = item.get("title");
            titles.add(title != null && title.isTextual() ? title.asText() : null);
        }
        final List<String> names = NormalizePrefixItemsRule.slotNames(titles);
        final ObjectNode properties = schema.objectNode();
        final ArrayNode required = schema.arrayNode();
        for (int i = 0; i < prefix.size(); i++) {
            properties.set(names.get(i), prefix.get(i));
            required.add(names.get(i));
        }
        schema.remove("prefixItems");
        schema.remove("items");
        final JsonNode type = schema.get("type");
        if (type == null || (type instanceof TextNode && "array".equals(type.asText()))) {
            schema.put("type", "object");
        } else if (type instanceof ArrayNode types) {
            for (int i = 0; i < types.size(); i++) {
                if ("array".equals(types.get(i).asText())) {
                    types.set(i, TextNode.valueOf("object"));
                }
            }
        }
        schema.set("properties", properties);
        schema.set("required", required);
        schema.put("additionalProperties", false);
        schema.put(NormalizePrefixItemsRule.X_TUPLE, true);
    }

    /**
     * Rewrites every {@code in: querystring} parameter (D161). A querystring parameter whose
     * {@code content} is {@code application/x-www-form-urlencoded} is the query string written as
     * the form pairs of its value, which is exactly an exploded form-style query parameter of the
     * same schema, so it becomes one: {@code in: query}, {@code style: form},
     * {@code explode: true}, the content's schema as its {@code schema} and its Encoding Objects in
     * {@link #QUERY_ENCODING}. A querystring parameter
     * with any other media type is left out and reported, together with every reference to it.
     * An operation whose querystring parameter sits beside a query parameter, or beside a second
     * querystring parameter, is reported, since the specification forbids both; its parameters
     * are kept.
     *
     * @param root the document as written, changed in place
     * @param warnings the list the problems are added to
     */
    static void rewriteQueryStrings(final ObjectNode root, final ArrayNode warnings) {
        final JsonNode components = root.get("components");
        final JsonNode parameters = components == null ? null : components.get("parameters");
        final Set<String> unsupported = new java.util.HashSet<>();
        if (parameters instanceof ObjectNode objectNode) {
            final Iterator<Map.Entry<String, JsonNode>> named = parameters.properties().iterator();
            while (named.hasNext()) {
                final Map.Entry<String, JsonNode> entry = named.next();
                if (entry.getValue() instanceof ObjectNode && !rewriteQueryString(
                        (ObjectNode) entry.getValue(),
                        "#/components/parameters/" + escape(entry.getKey()), warnings)) {
                    unsupported.add("#/components/parameters/" + escape(entry.getKey()));
                }
            }
            for (final String ref : unsupported) {
                objectNode.remove(
                        ref.substring("#/components/parameters/".length())
                                .replace("~1", "/").replace("~0", "~"));
            }
        }
        rewritePathItemParameters(root, root.get("paths"), "#/paths/", unsupported, warnings);
        rewritePathItemParameters(root, root.get("webhooks"), "#/webhooks/", unsupported, warnings);
        if (components != null) {
            rewritePathItemParameters(root, components.get("pathItems"), "#/components/pathItems/",
                    unsupported, warnings);
            rewriteCallbackParameters(root, components.get("callbacks"), "#/components/callbacks/",
                    unsupported, warnings);
        }
    }

    /** Rewrites the parameters of each Callback Object, which is a map of path items. */
    private static void rewriteCallbackParameters(final ObjectNode root,
            @Nullable final JsonNode callbacks, final String prefix, final Set<String> unsupported,
            final ArrayNode warnings) {
        if (callbacks instanceof ObjectNode) {
            for (final Map.Entry<String, JsonNode> callback : callbacks.properties()) {
                rewritePathItemParameters(root, callback.getValue(),
                        prefix + escape(callback.getKey()) + "/", unsupported, warnings);
            }
        }
    }

    /**
     * Rewrites the querystring parameters of every path item of one map: {@code paths},
     * {@code webhooks} or {@code components.pathItems}, at the path-item and the operation level.
     */
    private static void rewritePathItemParameters(final ObjectNode root,
            @Nullable final JsonNode items, final String prefix, final Set<String> unsupported,
            final ArrayNode warnings) {
        if (items == null) {
            return;
        }
        final Iterator<Map.Entry<String, JsonNode>> entries = items.properties().iterator();
        while (entries.hasNext()) {
            final Map.Entry<String, JsonNode> item = entries.next();
            if (!(item.getValue() instanceof ObjectNode)) {
                continue;
            }
            final String pointer = prefix + escape(item.getKey());
            final JsonNode shared = item.getValue().get("parameters");
            rewriteParameterList(shared, pointer + "/parameters", unsupported, warnings);
            for (final String field : OPERATION_FIELD_ORDER) {
                final JsonNode operation = item.getValue().get(field);
                if (operation instanceof ObjectNode) {
                    final JsonNode own = operation.get("parameters");
                    rewriteParameterList(own, pointer + "/" + field + "/parameters", unsupported,
                            warnings);
                    checkQueryStringExclusive(root, shared, own, pointer + "/" + field, warnings);
                    rewriteCallbackParameters(root, operation.get("callbacks"),
                            pointer + "/" + field + "/callbacks/", unsupported, warnings);
                }
            }
        }
    }

    /** Rewrites the querystring parameters of one list and drops the ones that are left out. */
    private static void rewriteParameterList(@Nullable final JsonNode list, final String pointer,
            final Set<String> unsupported, final ArrayNode warnings) {
        if (!(list instanceof ArrayNode array)) {
            return;
        }
        for (int i = array.size() - 1; i >= 0; i--) {
            final JsonNode parameter = array.get(i);
            final JsonNode ref = parameter.get("$ref");
            if (ref != null && ref.isTextual() && unsupported.contains(ref.asText())) {
                array.remove(i);
            } else if (parameter instanceof ObjectNode objectNode
                    && !rewriteQueryString(objectNode, pointer + "/" + i, warnings)) {
                array.remove(i);
            }
        }
    }

    /**
     * Rewrites one querystring parameter in place; returns false when it is left out. Any other
     * parameter is kept, with a {@code style: cookie} moved to {@link #PARAMETER_STYLE} (D163).
     */
    private static boolean rewriteQueryString(
            final ObjectNode parameter, final String pointer, final ArrayNode warnings) {
        final JsonNode style = parameter.get("style");
        if (style != null && COOKIE_STYLE.equals(style.asText())) {
            parameter.remove("style");
            parameter.put(PARAMETER_STYLE, COOKIE_STYLE);
        }
        final JsonNode in = parameter.get("in");
        if (in == null || !"querystring".equals(in.asText())) {
            return true;
        }
        final JsonNode content = parameter.get("content");
        final JsonNode form = content == null ? null : content.get(FORM_MEDIA_TYPE);
        if (content == null || content.size() != 1 || !(form instanceof ObjectNode)) {
            warn(warnings, pointer, "a querystring parameter is supported only with"
                    + " application/x-www-form-urlencoded content; the parameter is ignored");
            return false;
        }
        parameter.put("in", "query");
        parameter.put("style", "form");
        parameter.put("explode", true);
        parameter.remove("content");
        parameter.remove("allowReserved");
        final JsonNode schema = form.get("schema");
        parameter.set("schema", schema == null ? parameter.objectNode().put("type", "object")
                : schema.deepCopy());
        parameter.put(PARAMETER_IN, "querystring");
        if (form.path("encoding").isObject()) {
            parameter.set(QUERY_ENCODING, form.get("encoding").deepCopy());
        }
        return true;
    }

    /** Reports an operation that mixes its querystring parameter with query parameters. */
    private static void checkQueryStringExclusive(final ObjectNode root,
            @Nullable final JsonNode shared, @Nullable final JsonNode own, final String pointer,
            final ArrayNode warnings) {
        int queryStrings = 0;
        int queries = 0;
        for (final JsonNode list : java.util.Arrays.asList(shared, own)) {
            if (!(list instanceof ArrayNode)) {
                continue;
            }
            for (final JsonNode parameter : list) {
                final JsonNode resolved = resolveParameter(root, parameter);
                if (resolved == null || resolved.get("in") == null) {
                    continue;
                }
                if (resolved.has(PARAMETER_IN)) {
                    queryStrings++;
                } else if ("query".equals(resolved.get("in").asText())) {
                    queries++;
                }
            }
        }
        if (queryStrings > 1) {
            warn(warnings, pointer, "an operation has at most one querystring parameter");
        }
        if (queryStrings > 0 && queries > 0) {
            warn(warnings, pointer, "a querystring parameter must not be used together with query"
                    + " parameters; both are sent");
        }
    }

    @Nullable private static JsonNode resolveParameter(final ObjectNode root, final JsonNode parameter) {
        final JsonNode ref = parameter.get("$ref");
        final String prefix = "#/components/parameters/";
        if (ref == null || !ref.isTextual()) {
            return parameter;
        }
        if (!ref.asText().startsWith(prefix) || root.get("components") == null
                || root.get("components").get("parameters") == null) {
            return null;
        }
        return root.get("components").get("parameters").get(
                ref.asText().substring(prefix.length()).replace("~1", "/").replace("~0", "~"));
    }

    /**
     * Resolves every relative reference against the base URI of the document (D151). A reference
     * that points at the document itself becomes a local one, and any other becomes an absolute
     * location (a file path or a URL), so the stock reader loads it without a base and never
     * fetches the document's own references. The values of a discriminator's {@code mapping} are
     * resolved in the same way, except for one that is a schema name.
     *
     * @param node the tree, changed in place
     * @param base the base URI of the document the tree was read from
     * @param self the location to write before a reference into that document, empty to keep it local
     */
    static void resolveReferences(final JsonNode node, final URI base, final String self) {
        if (node instanceof ObjectNode object) {
            final JsonNode ref = object.get("$ref");
            if (ref != null && ref.isTextual()) {
                object.put("$ref", located(ref.asText(), base, self));
            }
            final JsonNode mapping = object.path("discriminator").get("mapping");
            if (mapping instanceof ObjectNode && object.path("discriminator").path("propertyName").isTextual()) {
                for (final Map.Entry<String, JsonNode> entry : mapping.properties()) {
                    final String target = entry.getValue().asText();
                    if (entry.getValue().isTextual() && target.indexOf('#') >= 0) {
                        entry.setValue(TextNode.valueOf(located(target, base, self)));
                    }
                }
            }
        }
        for (final JsonNode child : node) {
            resolveReferences(child, base, self);
        }
    }

    /** The reference as the tree carries it: resolved against the base, or as written when it is not a URI reference. */
    private static String located(final String reference, final URI base, final String self) {
        final String resolved = reference.startsWith("#") ? reference : resolveReference(reference, base);
        if (resolved == null) {
            return reference;
        }
        return resolved.startsWith("#") ? self + resolved : resolved;
    }

    /** Returns the reference resolved against the base, or null when it is not a URI reference. */
    @Nullable public static String resolveReference(final String reference, final URI base) {
        final int hash = reference.indexOf('#');
        final String document = hash < 0 ? reference : reference.substring(0, hash);
        final String fragment = hash < 0 ? "" : reference.substring(hash);
        final URI target;
        try {
            target = base.resolve(URI.create(document)).normalize();
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (sameDocument(target, base)) {
            return fragment.isEmpty() ? "#" : fragment;
        }
        return written(target, File.separatorChar) + fragment;
    }

    private static boolean sameDocument(final URI a, final URI b) {
        // By component: a resolved file URI is written file:/spec.yaml and a path's own file:///spec.yaml.
        return a.normalize().equals(b.normalize());
    }

    /**
     * Replaces every Media Type Object that refers to one outside {@code components.mediaTypes},
     * such as the media type of a reusable response, with a copy of its target. A reference that
     * points at nothing in this document is left for {@link ReadableDocument} to report.
     */
    private static void inlineContentReferences(
            final JsonNode node, final ObjectNode root, final boolean nameKeyed) {
        if (node instanceof ObjectNode) {
            final JsonNode content = nameKeyed ? null : node.get("content");
            if (content instanceof ObjectNode object) {
                for (final String mediaType : names(content)) {
                    JsonNode target = content.get(mediaType);
                    for (int hops = 0; hops < 32 && localReference(target) != null; hops++) {
                        target = root.at(localReference(target));
                    }
                    if (target instanceof ObjectNode && localReference(content.get(mediaType)) != null
                            && localReference(target) == null) {
                        object.set(mediaType, target.deepCopy());
                    }
                }
            }
            for (final Map.Entry<String, JsonNode> field : node.properties()) {
                inlineContentReferences(field.getValue(), root, !nameKeyed && isNameKeyed(field.getKey()));
            }
        } else {
            for (final JsonNode child : node) {
                inlineContentReferences(child, root, false);
            }
        }
    }

    private static List<String> names(final JsonNode object) {
        final List<String> names = new ArrayList<>();
        object.fieldNames().forEachRemaining(names::add);
        return names;
    }

    /** The JSON pointer of a reference into this document, or null for any other node. */
    @Nullable private static com.fasterxml.jackson.core.JsonPointer localReference(final JsonNode node) {
        final JsonNode ref = node.get("$ref");
        if (ref == null || !ref.isTextual() || !ref.asText().startsWith("#/")) {
            return null;
        }
        return localPointer(ref.asText());
    }

    /**
     * Returns the JSON pointer a local reference names.
     *
     * @param reference a reference that starts with {@code #/}
     * @return the pointer, its percent-encoding undone
     */
    public static com.fasterxml.jackson.core.JsonPointer localPointer(final String reference) {
        final StringBuilder pointer = new StringBuilder();
        for (final String segment : reference.substring(2).split("/", -1)) {
            pointer.append('/').append(escape(unescape(segment)));
        }
        return com.fasterxml.jackson.core.JsonPointer.compile(pointer.toString());
    }

    /** Replaces every reference to a reusable Media Type Object with a copy of it. */
    private static void inlineMediaTypes(final JsonNode node, @Nullable final JsonNode mediaTypes) {
        if (node instanceof ObjectNode objectNode) {
            final Iterator<Map.Entry<String, JsonNode>> fields = node.properties().iterator();
            final List<Map.Entry<String, JsonNode>> entries = new ArrayList<>();
            fields.forEachRemaining(entries::add);
            for (final Map.Entry<String, JsonNode> entry : entries) {
                final JsonNode target = mediaTypeTarget(entry.getValue(), mediaTypes, 0);
                if (target != null) {
                    objectNode.set(entry.getKey(), target.deepCopy());
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                final JsonNode target = mediaTypeTarget(array.get(i), mediaTypes, 0);
                if (target != null) {
                    array.set(i, target.deepCopy());
                }
            }
        }
        for (final JsonNode child : node) {
            inlineMediaTypes(child, mediaTypes);
        }
    }

    /** Follows a chain of references to {@code components.mediaTypes} to the object at its end. */
    @Nullable private static JsonNode mediaTypeTarget(
            final JsonNode node, @Nullable final JsonNode mediaTypes, final int hops) {
        if (!node.isObject() || mediaTypes == null || hops > 32) {
            return null;
        }
        final JsonNode ref = node.get("$ref");
        if (ref == null || !ref.isTextual() || !ref.asText().startsWith(MEDIA_TYPES_PREFIX)) {
            return null;
        }
        final String name = ref.asText().substring(MEDIA_TYPES_PREFIX.length())
                .replace("~1", "/").replace("~0", "~");
        final JsonNode target = mediaTypes.get(name);
        if (target == null) {
            return null;
        }
        final JsonNode further = mediaTypeTarget(target, mediaTypes, hops + 1);
        return further != null ? further : target;
    }

    /**
     * Visits every Media Type Object (the values of a {@code content} map) and every Example
     * Object under it, and rewrites their 3.2 fields.
     */
    private static void rewriteMediaTypes(
            final JsonNode node, final boolean nameKeyed, final String pointer,
            final ArrayNode warnings) {
        if (node instanceof ObjectNode object) {
            if (!nameKeyed) {
                final JsonNode content = object.get("content");
                if (content instanceof ObjectNode) {
                    final Iterator<Map.Entry<String, JsonNode>> media = content.properties().iterator();
                    while (media.hasNext()) {
                        final Map.Entry<String, JsonNode> entry = media.next();
                        if (entry.getValue() instanceof ObjectNode) {
                            rewriteMediaType(entry.getKey(), (ObjectNode) entry.getValue(),
                                    pointer + "/content/" + escape(entry.getKey()), warnings);
                        }
                    }
                }
                final JsonNode examples = object.get("examples");
                if (examples instanceof ObjectNode objectNode) {
                    rewriteExamples(objectNode, content instanceof ObjectNode && content.size() == 1
                            && isJson(content.properties().iterator().next().getKey()));
                }
            }
            final Iterator<Map.Entry<String, JsonNode>> fields = object.properties().iterator();
            while (fields.hasNext()) {
                final Map.Entry<String, JsonNode> field = fields.next();
                rewriteMediaTypes(field.getValue(), !nameKeyed && isNameKeyed(field.getKey()),
                        pointer + "/" + escape(field.getKey()), warnings);
            }
        } else if (node instanceof ArrayNode) {
            for (final JsonNode child : node) {
                rewriteMediaTypes(child, false, pointer, warnings);
            }
        }
    }

    private static boolean isNameKeyed(final String key) {
        return "properties".equals(key) || "paths".equals(key) || "schemas".equals(key)
                || "patternProperties".equals(key) || "$defs".equals(key);
    }

    private static void rewriteMediaType(
            final String mediaType, final ObjectNode object, final String pointer,
            final ArrayNode warnings) {
        if (object.has("itemSchema")) {
            final JsonNode itemSchema = object.remove("itemSchema");
            if (!isStreamed(mediaType)) {
                // One item is not the whole body, so the body has the schema it declares or is bytes.
                warn(warnings, pointer, "no SDK reads the items of the media type '" + mediaType
                        + "'; the itemSchema is ignored" + (object.has("schema") ? "" : " and the body is binary"));
                if (!object.has("schema")) {
                    object.set("schema", object.objectNode().put("type", "string").put("format", "binary"));
                }
            } else {
                object.put(StreamedMediaTypeRule.SEQUENTIAL_EXTENSION, true);
                if (object.has("schema")) {
                    warn(warnings, pointer, "the schema is ignored for streaming; the itemSchema is"
                            + " the schema of each item");
                }
                object.set("schema", itemSchema);
            }
        }
        rewritePositionalEncoding(mediaType, object, pointer, warnings);
        rewriteNestedEncoding(mediaType, object, pointer, warnings);
        final JsonNode examples = object.get("examples");
        if (examples instanceof ObjectNode objectNode) {
            rewriteExamples(objectNode, isJson(mediaType));
        }
    }

    /**
     * Carries {@code prefixEncoding} and {@code itemEncoding} (D172, #69) to their carriers and reports them. They
     * describe the unnamed, ordered parts of a multipart body, which no SDK generates yet, so the body is sent with
     * the parts it declares as before. A use on a media type that is not multipart, or beside {@code encoding}
     * (the specification makes them exclusive), is reported as such.
     */
    private static void rewritePositionalEncoding(final String mediaType, final ObjectNode object,
            final String pointer, final ArrayNode warnings) {
        if (!object.has(PREFIX_ENCODING) && !object.has(ITEM_ENCODING)) {
            return;
        }
        carry(object, PREFIX_ENCODING, PREFIX_ENCODING_CARRIER);
        carry(object, ITEM_ENCODING, ITEM_ENCODING_CARRIER);
        if (!isMultipart(mediaType)) {
            warn(warnings, pointer, "prefixEncoding and itemEncoding apply only to multipart media types;"
                    + " the media type's positional encoding is ignored");
        } else if (object.has("encoding")) {
            warn(warnings, pointer, "encoding is exclusive with prefixEncoding and itemEncoding;"
                    + " the positional encoding is ignored");
        }
    }

    /**
     * Carries the encodings a part declares for its own nested multipart body ({@code encoding},
     * {@code prefixEncoding}, {@code itemEncoding} of an Encoding Object, one level, #69). The model carries a valid
     * nested encoding and reports that no SDK sends it yet. A part whose nested keywords the spec does not allow, or
     * that nests deeper than one level, keeps them out of the model and is reported.
     */
    private static void rewriteNestedEncoding(final String mediaType, final ObjectNode object,
            final String pointer, final ArrayNode warnings) {
        if (!isMultipart(mediaType)) {
            return;
        }
        final List<JsonNode> parts = new java.util.ArrayList<>();
        final JsonNode encoding = object.get("encoding");
        if (encoding instanceof ObjectNode) {
            encoding.elements().forEachRemaining(parts::add);
        }
        final JsonNode prefix = object.get(PREFIX_ENCODING_CARRIER);
        if (prefix instanceof ArrayNode) {
            prefix.elements().forEachRemaining(parts::add);
        }
        final JsonNode item = object.get(ITEM_ENCODING_CARRIER);
        if (item != null) {
            parts.add(item);
        }
        for (final JsonNode part : parts) {
            if (part instanceof ObjectNode objectNode && hasNestedKeywords(objectNode)) {
                rewriteOnePart(objectNode, pointer, warnings);
            }
        }
    }

    /** Carries the nested keywords of one part, or reports why the part keeps them out of the model. */
    private static void rewriteOnePart(final ObjectNode part, final String pointer, final ArrayNode warnings) {
        final JsonNode contentType = part.get("contentType");
        if (contentType == null || !contentType.isTextual() || !isMultipart(contentType.asText())) {
            warn(warnings, pointer, "nested encoding needs a multipart contentType on its part;"
                    + " the nested encoding is not generated (#69)");
            return;
        }
        final boolean named = part.has("encoding");
        if (named && (part.has(PREFIX_ENCODING) || part.has(ITEM_ENCODING))) {
            warn(warnings, pointer, "a nested encoding is exclusive with the nested prefixEncoding and itemEncoding;"
                    + " the nested encoding is not generated (#69)");
            return;
        }
        if (deeperNesting(part)) {
            warn(warnings, pointer, "nested encoding is one level deep; deeper encoding is not generated (#69)");
            return;
        }
        carry(part, "encoding", NESTED_ENCODING_CARRIER);
        carry(part, PREFIX_ENCODING, PREFIX_ENCODING_CARRIER);
        carry(part, ITEM_ENCODING, ITEM_ENCODING_CARRIER);
        /* The part keeps its nested encoding, which every SDK sends as a multipart body of its own (D287). */
    }

    private static boolean hasNestedKeywords(final ObjectNode part) {
        return part.has("encoding") || part.has(PREFIX_ENCODING) || part.has(ITEM_ENCODING);
    }

    /** Whether any Encoding Object nested in the part declares its own nested keywords. */
    private static boolean deeperNesting(final ObjectNode part) {
        final List<JsonNode> inner = new java.util.ArrayList<>();
        final JsonNode named = part.get("encoding");
        if (named instanceof ObjectNode) {
            named.elements().forEachRemaining(inner::add);
        }
        final JsonNode prefix = part.get(PREFIX_ENCODING);
        if (prefix instanceof ArrayNode) {
            prefix.elements().forEachRemaining(inner::add);
        }
        final JsonNode item = part.get(ITEM_ENCODING);
        if (item != null) {
            inner.add(item);
        }
        return inner.stream().anyMatch(child -> child instanceof ObjectNode objectNode && hasNestedKeywords(objectNode));
    }

    private static boolean isMultipart(final String mediaType) {
        return mediaType.toLowerCase(Locale.ROOT).split(";", 2)[0].trim().startsWith("multipart/");
    }

    private static boolean isStreamed(final String mediaType) {
        final String base = mediaType.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
        return base.equals("text/event-stream") || StreamedMediaTypeRule.isJsonLines(base)
                || StreamedMediaTypeRule.isJsonSeq(base) || base.equals("multipart/mixed");
    }

    private static boolean isJson(final String mediaType) {
        final String base = mediaType.toLowerCase(Locale.ROOT).split(";", 2)[0].trim();
        return base.equals("application/json") || base.endsWith("+json");
    }

    private static void rewriteExamples(final ObjectNode examples, final boolean json) {
        final Iterator<Map.Entry<String, JsonNode>> entries = examples.properties().iterator();
        while (entries.hasNext()) {
            final JsonNode example = entries.next().getValue();
            if (example instanceof ObjectNode objectNode) {
                rewriteExample(objectNode, json);
            }
        }
    }

    /**
     * Rewrites one Example Object: {@code dataValue} becomes {@code value}; without one, a
     * {@code serializedValue} that parses as JSON under a JSON media type becomes the value.
     *
     * @param example the Example Object, changed in place
     * @param json whether the example belongs to a JSON media type
     */
    static void rewriteExample(final ObjectNode example, final boolean json) {
        final JsonNode dataValue = example.remove("dataValue");
        final JsonNode serializedValue = example.remove("serializedValue");
        if (example.has("value") || example.has("$ref")) {
            return;
        }
        if (dataValue != null) {
            example.set("value", dataValue);
        } else if (json && serializedValue != null && serializedValue.isTextual()) {
            try {
                example.set("value", Json.mapper().readTree(serializedValue.asText()));
            } catch (IOException e) {
                example.set("value", TextNode.valueOf(serializedValue.asText()));
            }
        }
    }

    /**
     * Makes every multipart request body with ordered parts a list, and marks it with {@link #ORDERED_BODY} (D287):
     * one whose schema is an array, written inline or behind a reference, or that declares an {@code itemSchema}. A
     * {@code prefixItems} tuple is a list too, since its parts have a position and no name. Its item type is the type
     * all its positions share, and any value when they differ.
     *
     * @param root the document, changed in place
     * @param externals reads a schema that sits in another document
     */
    static void orderMultipartBodies(final ObjectNode root, final ExternalObjects externals) {
        final List<JsonNode> bodies = new ArrayList<>();
        root.path("components").path("requestBodies").forEach(bodies::add);
        for (final JsonNode items : List.of(root.path("paths"), root.path("components").path("pathItems"))) {
            for (final JsonNode item : items) {
                OPERATION_FIELD_ORDER.forEach(field -> bodies.add(item.path(field).path("requestBody")));
            }
        }
        for (final JsonNode body : bodies) {
            for (final Map.Entry<String, JsonNode> media : body.path("content").properties()) {
                if (isMultipart(media.getKey()) && media.getValue() instanceof ObjectNode objectNode) {
                    orderMultipartBody(root, objectNode, externals);
                }
            }
        }
    }

    private static void orderMultipartBody(
            final ObjectNode root, final ObjectNode media, final ExternalObjects externals) {
        final JsonNode schema = externals.target(root, media.path("schema"));
        final JsonNode prefix = schema.path("prefixItems");
        if (prefix.isArray() && !prefix.isEmpty()) {
            final Set<JsonNode> types = new java.util.LinkedHashSet<>();
            prefix.forEach(types::add);
            if (schema.path("items").isObject()) {
                types.add(schema.get("items"));
            }
            final JsonNode item = types.size() == 1 ? types.iterator().next() : root.objectNode();
            final ObjectNode list = schema.deepCopy();
            list.remove("prefixItems");
            if (!list.has("type")) {
                list.put("type", "array");
            }
            media.set("schema", list.set("items", item.deepCopy()));
        } else if (media.has("itemSchema")) {
            media.set("schema", root.objectNode().put("type", "array").set("items", media.get("itemSchema")));
        } else if (!"array".equals(schema.path("type").asText()) && !(schema.has("items") && !schema.has("type"))) {
            return;
        }
        media.remove("itemSchema");
        media.put(ORDERED_BODY, true);
    }

    /** Moves the {@code defaultMapping} of every discriminator to {@link #DEFAULT_MAPPING} on its schema. */
    private static void carryDefaultMappings(final JsonNode node) {
        if (node instanceof ObjectNode objectNode && node.path("discriminator").path("defaultMapping").isTextual()
                && node.path("discriminator").path("propertyName").isTextual()) {
            objectNode.set(DEFAULT_MAPPING,
                    ((ObjectNode) node.get("discriminator")).remove("defaultMapping"));
        }
        for (final JsonNode child : node) {
            carryDefaultMappings(child);
        }
    }

    /** Moves a field to its carrier, replacing a carrier the document set itself. */
    static void carry(final ObjectNode object, final String field, final String carrier) {
        final JsonNode value = object.remove(field);
        if (value != null) {
            object.set(carrier, value);
        }
    }

    public static URI locationUri(final String location) {
        final String lower = location.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http:") || lower.startsWith("https:") || lower.startsWith("file:")) {
            return URI.create(location);
        }
        return Paths.get(location).toAbsolutePath().normalize().toUri();
    }

    @SuppressFBWarnings(
            value = "REC_CATCH_EXCEPTION",
            justification = "RemoteUrl.urlToString declares Exception; any failure means not read")
    @Nullable static String readContent(
            final String location, @Nullable final List<AuthorizationValue> auth) {
        try {
            final byte[] given = SpecDocuments.given(location);
            if (given != null) {
                return new String(given, StandardCharsets.UTF_8);
            }
            final String lower = location.toLowerCase(Locale.ROOT);
            if (lower.startsWith("http:") || lower.startsWith("https:")) {
                return RemoteUrl.urlToString(location, auth == null ? List.of() : auth);
            }
            final Path path = localFile(location);
            if (path != null) {
                // The bytes are shared with the raw reader; the strict decoder rejects what
                // Files.readString rejects, so a malformed file still falls to the stock reader.
                return StandardCharsets.UTF_8
                        .newDecoder()
                        .decode(java.nio.ByteBuffer.wrap(SpecDocuments.bytes(path)))
                        .toString();
            }
            return ClasspathHelper.loadFileFromClasspath(location);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Returns the file a location names when it is a local file that exists, or null for a URL, a
     * classpath resource or a missing file.
     */
    @Nullable static Path localFile(final String location) {
        try {
            final String lower = location.toLowerCase(Locale.ROOT);
            if (lower.startsWith("http:") || lower.startsWith("https:")) {
                return null;
            }
            final Path path = lower.startsWith("file:")
                    ? Paths.get(URI.create(location))
                    : Paths.get(location);
            return Files.exists(path) ? path : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
