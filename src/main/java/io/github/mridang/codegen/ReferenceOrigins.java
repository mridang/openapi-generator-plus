package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.base.Splitter;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.util.DeserializationUtils;
import io.swagger.v3.parser.util.RemoteUrl;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import javax.annotation.Nullable;

/**
 * The origins a document may load another document from (D980). swagger-parser fetches whatever a {@code $ref} names,
 * so a document from someone else decides which hosts a run connects to. This check reads the document and every
 * document it refers to, one after the other, before the parser sees any of them, and refuses the first reference to
 * an origin that was not named; nothing is sent to that origin.
 *
 * <p>The origin of the input itself is always allowed, because the user named it: the local disk for a file, the scheme,
 * host and port for a URL. A document that came from a URL never refers to a file. A reference counts wherever it is
 * written, also in an example or an extension, because another reference can point into those. A document that cannot be
 * read here is refused, since its references are not known.
 */
@SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "A scheme and the host of a java.net.URI are ASCII")
final class ReferenceOrigins {

    private static final int MAX_REDIRECTS = 5;

    private static final int TIMEOUT_MILLIS = 30_000;

    private final Set<String> allowed;

    private ReferenceOrigins(final Collection<String> allowed) {
        this.allowed = Set.copyOf(allowed);
    }

    /**
     * Reads the value of the option.
     *
     * @param list origins separated by commas, such as {@code https://schemas.example.com}; empty for the origin of
     *     the input only
     * @return the origins
     * @throws IllegalArgumentException when an entry is not a scheme, a host and an optional port
     */
    static ReferenceOrigins of(final String list) {
        final Set<String> origins = new TreeSet<>();
        for (final String entry : Splitter.on(',').trimResults().omitEmptyStrings().split(list)) {
            final URI uri = uri(entry);
            final String origin = uri == null ? null : origin(uri);
            final String path = uri == null ? null : uri.getRawPath();
            if (uri == null || origin == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || !(path == null || path.isEmpty() || "/".equals(path))) {
                throw new IllegalArgumentException("The allowed reference origin '" + entry + "' must be a scheme"
                        + " (http or https), a host and an optional port, such as https://schemas.example.com");
            }
            origins.add(origin);
        }
        return new ReferenceOrigins(origins);
    }

    /**
     * Checks every reference that a parse of the document follows.
     *
     * @param spec the path or URL of the document
     * @param auth the authorisation the parser reads the documents with
     * @throws IllegalArgumentException when a reference names an origin that is not allowed, or a document cannot be
     *     read
     */
    void check(final String spec, final List<AuthorizationValue> auth) {
        final URI input = OpenApi32ParserExtension.locationUri(spec);
        final Set<String> origins = new HashSet<>(allowed);
        final String own = origin(input);
        if (own != null) {
            origins.add(own);
        }
        final JsonNode root = tree(OpenApi32ParserExtension.readContent(spec, auth), spec);
        new Walk(origins, auth, version(root)).run(root, input, spec);
    }

    private static String version(final JsonNode root) {
        return root.path("openapi").asText().trim();
    }

    /** The scheme, host and port of an HTTP location in one spelling, or null when it is not one. */
    @Nullable private static String origin(final URI uri) {
        final String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        final int standard = "https".equals(scheme) ? 443 : "http".equals(scheme) ? 80 : -1;
        if (standard < 0 || uri.getHost() == null) {
            return null;
        }
        return scheme + "://" + uri.getHost().toLowerCase(Locale.ROOT) + ":"
                + (uri.getPort() < 0 ? standard : uri.getPort());
    }

    /** A reference as the parser reads it: it escapes a brace and a space. Null when it is not a URI. */
    @Nullable private static URI uri(final String text) {
        try {
            return URI.create(RemoteUrl.cleanUrl(text));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The tree the parser makes of a text, read by the parser's own reader so that an alias means the same here. */
    private static JsonNode tree(@Nullable final String content, final String location) {
        JsonNode tree = null;
        if (content != null) {
            try {
                tree = DeserializationUtils.deserializeIntoTree(content, location);
            } catch (RuntimeException e) {
                throw unreadable(location, e);
            }
        }
        if (tree == null) {
            throw unreadable(location, null);
        }
        return tree;
    }

    private static IllegalArgumentException unreadable(final String location, @Nullable final Throwable cause) {
        return new IllegalArgumentException("The document " + location
                + " cannot be read, so the origins of its references cannot be checked", cause);
    }

    private static String document(final String reference) {
        final int hash = reference.indexOf('#');
        return hash < 0 ? reference : reference.substring(0, hash);
    }

    /**
     * A document that waits to be read.
     *
     * @param location its absolute location
     * @param ids the {@code $id} values around the reference to it, which OpenAPI 3.1 resolves its references with
     * @param optional whether it may be missing, because the reference can also be the name of a schema
     */
    private record Waiting(URI location, List<String> ids, boolean optional) {
    }

    /** One pass over a document and everything it refers to. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "A scheme and the host of a java.net.URI are ASCII")
    private static final class Walk {

        private final Set<String> origins;

        private final List<AuthorizationValue> auth;

        private final boolean openApi31;

        private final boolean openApi32;

        /** The absolute {@code $id} values of the input: a reference to one of them is not fetched. */
        private final Set<URI> declared = new HashSet<>();

        private final Set<Waiting> seen = new HashSet<>();

        private final Deque<Waiting> waiting = new ArrayDeque<>();

        Walk(final Set<String> origins, final List<AuthorizationValue> auth, final String version) {
            this.origins = origins;
            this.auth = auth;
            this.openApi31 = version.startsWith("3.1");
            this.openApi32 = version.startsWith("3.2");
        }

        void run(final JsonNode root, final URI input, final String spec) {
            final URI base = base(root, input, spec);
            seen.add(new Waiting(input, List.of(), false));
            seen.add(new Waiting(base, List.of(), false));
            if (openApi31) {
                declare(root, base, List.of());
            }
            visit(root, input, base, List.of());
            while (!waiting.isEmpty()) {
                final Waiting next = waiting.remove();
                final String location = next.location().toString();
                final String content = read(next);
                if (content == null && next.optional()) {
                    continue;
                }
                final JsonNode tree = tree(content, location);
                visit(tree, next.location(), base(tree, next.location(), location), next.ids());
            }
        }

        /** Where the references of a document resolve from: only the 3.2 loader reads {@code $self}. */
        private URI base(final JsonNode tree, final URI location, final String written) {
            if (!openApi32) {
                return location;
            }
            final String base = OpenApi32ParserExtension.baseLocation(tree, written);
            return base == null ? location : OpenApi32ParserExtension.locationUri(base);
        }

        private void declare(final JsonNode node, final URI base, final List<String> ids) {
            final List<String> within = within(node, ids);
            if (within.size() > ids.size()) {
                final URI id = resolve(base, within, "");
                if (id != null) {
                    declared.add(id);
                }
            }
            for (final JsonNode child : node) {
                declare(child, base, within);
            }
        }

        private static List<String> within(final JsonNode node, final List<String> ids) {
            final JsonNode id = node.path("$id");
            if (!id.isTextual() || id.asText().isBlank()) {
                return ids;
            }
            final List<String> within = new ArrayList<>(ids);
            within.add(document(id.asText()));
            return List.copyOf(within);
        }

        /** The location a reference names below the {@code $id} values around it, or null when it is not a URI. */
        @Nullable private static URI resolve(final URI base, final List<String> ids, final String reference) {
            URI at = base;
            for (final String id : ids) {
                final URI next = uri(id);
                if (next == null) {
                    return null;
                }
                at = id.isEmpty() ? at : at.resolve(next);
            }
            final URI target = uri(reference);
            return target == null ? null : reference.isEmpty() ? at : at.resolve(target).normalize();
        }

        private void visit(final JsonNode node, final URI location, final URI base, final List<String> ids) {
            final List<String> within = openApi31 ? within(node, ids) : ids;
            final JsonNode ref = node.path("$ref");
            if (ref.isTextual()) {
                follow(ref.asText(), location, base, within);
            }
            for (final JsonNode target : node.path("discriminator").path("mapping")) {
                if (target.isTextual()) {
                    follow(target.asText(), location, base, within);
                }
            }
            for (final JsonNode child : node) {
                visit(child, location, base, within);
            }
        }

        private void follow(final String reference, final URI location, final URI base, final List<String> ids) {
            final String named = document(reference.trim());
            if (named.isEmpty()) {
                return;
            }
            final URI target = resolve(base, ids, named);
            if (target == null) {
                throw new IllegalArgumentException("The reference " + reference + " in " + location
                        + " is not a URI, so its origin cannot be checked");
            }
            if (declared.contains(target) || target.equals(base.normalize())) {
                return;
            }
            refuse(target, "The reference " + reference, location);
            // A word without a slash or a scheme is the name of a schema in OpenAPI 3.0 and in a mapping.
            final Waiting next = new Waiting(target, ids, named.indexOf('/') < 0 && named.indexOf(':') < 0);
            if (seen.add(next)) {
                waiting.add(next);
            }
        }

        /** Refuses a target at an origin that is not allowed, and a file or another scheme named by a remote document. */
        private void refuse(final URI target, final String what, final URI location) {
            final String origin = origin(target);
            final boolean file = "file".equalsIgnoreCase(target.getScheme());
            final boolean local = file && "file".equals(location.getScheme())
                    && (target.getRawAuthority() == null || target.getRawAuthority().isEmpty());
            if (!local && (origin == null || !origins.contains(origin))) {
                throw new IllegalArgumentException(what + " in " + location + " names "
                        + (file ? "a file" : origin == null ? "the location " + target : "the origin " + origin)
                        + ", which --allowed-ref-origins does not allow");
            }
        }

        @Nullable private String read(final Waiting document) {
            final URI location = document.location();
            if (origin(location) == null) {
                return OpenApi32ParserExtension.readContent(Path.of(location).toString(), auth);
            }
            try {
                return fetch(location);
            } catch (IOException e) {
                if (document.optional()) {
                    return null;
                }
                throw unreadable(location.toString(), e);
            }
        }

        /** Reads a URL as the parser does, but checks the target of each redirect before it is followed. */
        private String fetch(final URI first) throws IOException {
            URI at = first;
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                final HttpURLConnection connection = connect(at);
                try {
                    final int status = connection.getResponseCode();
                    final String next = connection.getHeaderField("Location");
                    if (status < 300 || status > 399 || next == null) {
                        try (InputStream body = connection.getInputStream()) {
                            return new String(body.readAllBytes(), StandardCharsets.UTF_8);
                        }
                    }
                    final URI target = uri(next);
                    if (target == null) {
                        throw new IOException("The redirect to " + next + " is not a URI");
                    }
                    final URI from = at;
                    at = from.resolve(target);
                    refuse(at, "The redirect to " + next, from);
                } finally {
                    connection.disconnect();
                }
            }
            throw new IOException("More than " + MAX_REDIRECTS + " redirects");
        }

        @SuppressFBWarnings(
                value = "URLCONNECTION_SSRF_FD",
                justification = "The origin of the location was checked against the list of the user")
        private HttpURLConnection connect(final URI location) throws IOException {
            final StringBuilder address = new StringBuilder(document(location.toString()));
            final List<AuthorizationValue> headers = new ArrayList<>();
            for (final AuthorizationValue value : auth) {
                if (value.getUrlMatcher() == null || !value.getUrlMatcher().test(location.toURL())) {
                    continue;
                }
                if ("header".equals(value.getType())) {
                    headers.add(value);
                } else if ("query".equals(value.getType())) {
                    address.append(address.indexOf("?") < 0 ? '?' : '&')
                            .append(URLEncoder.encode(value.getKeyName(), StandardCharsets.UTF_8)).append('=')
                            .append(URLEncoder.encode(value.getValue(), StandardCharsets.UTF_8));
                }
            }
            if (!(URI.create(address.toString()).toURL().openConnection() instanceof HttpURLConnection connection)) {
                throw new IOException("Not an HTTP connection: " + location);
            }
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(TIMEOUT_MILLIS);
            connection.setReadTimeout(TIMEOUT_MILLIS);
            headers.forEach(header -> connection.setRequestProperty(header.getKeyName(), header.getValue()));
            connection.setRequestProperty("Accept", "application/json, */*");
            return connection;
        }
    }
}
