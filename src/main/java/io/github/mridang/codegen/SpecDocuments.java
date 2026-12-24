package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import io.swagger.v3.core.util.ObjectMapperFactory;
import io.swagger.v3.parser.core.models.AuthorizationValue;
import io.swagger.v3.parser.util.DeserializationUtils;
import java.io.File;
import java.io.IOException;
import java.lang.ref.SoftReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import org.yaml.snakeyaml.LoaderOptions;

/**
 * The bytes and the parsed tree of each specification file a generation reads, shared by every
 * reader of it. A generation asks for the same file from the 3.2 parser extension, from the raw
 * specification reader (about ten times) and from the benchmark runner; reading and parsing a large
 * document each time costs as much as the other readers together. Each file keeps one entry, keyed
 * by its absolute path and stamped with its modification time and size, so an edited file is read
 * again. The entries are soft, so a large document does not stay in memory after the generation.
 *
 * <p>A document read from a URL or from the class path has no file to stamp. Its entry is keyed by
 * the location and starts afresh with every {@link #remember} and {@link #offer(String, JsonNode)},
 * which the readers call each time they read the document.
 *
 * <p>The tree is shared and must only be read: a reader that changes it takes {@link
 * JsonNode#deepCopy()} first.
 */
public final class SpecDocuments {

    private static final ConcurrentMap<String, Entry> ENTRIES = new ConcurrentHashMap<>();

    private static final ConcurrentMap<String, AtomicLong> TREE_PARSES = new ConcurrentHashMap<>();

    private static final ConcurrentMap<String, Remote> REMOTES = new ConcurrentHashMap<>();

    /** The documents the caller handed over as bytes, by the location they are read under. */
    private static final ConcurrentMap<String, byte[]> GIVEN = new ConcurrentHashMap<>();

    /** The swagger-parser system property that caps the code points of one YAML document. */
    private static final String MAX_YAML_CODE_POINTS = "maxYamlCodePoints";

    /**
     * The cap the generator raises the limit to when the user has not set one: SnakeYAML's
     * default of 3 MB rejects large real specs such as the OpenAI API description (about 4 MB).
     */
    private static final String MAX_YAML_CODE_POINTS_VALUE = "50000000";

    /** One mapper per code-point limit; there is one limit in a run. */
    private static final ConcurrentMap<Integer, ObjectMapper> MAPPERS = new ConcurrentHashMap<>();

    /** The mapper a document that starts with a brace is parsed with, which is several times faster than the YAML one. */
    private static final ObjectMapper JSON = ObjectMapperFactory.createJson();

    private SpecDocuments() {}

    /**
     * Keeps a document that is in memory, so that every reader of the location reads it and none looks for a
     * file. It stays until {@link #withdraw}.
     *
     * @param location the location the document is read under, which must not be a file that exists
     * @param content the document in UTF-8
     */
    static void give(final String location, final byte[] content) {
        GIVEN.put(location, content.clone());
        REMOTES.put(location, new Remote(null));
    }

    /**
     * Forgets a document that {@link #give} kept.
     *
     * @param location the location it was given under
     */
    static void withdraw(final String location) {
        GIVEN.remove(location);
        REMOTES.remove(location);
    }

    /**
     * The bytes of a document that is in memory.
     *
     * @param location the location the document is read under
     * @return a copy of the bytes, or null when no document was given under the location
     */
    @Nullable public static byte[] given(final String location) {
        final byte[] content = GIVEN.get(location);
        return content == null ? null : content.clone();
    }

    /**
     * Parses a document as written. A document that starts with a brace is JSON and is read by the JSON parser,
     * which reads a 30 MB document in a fraction of the time SnakeYAML needs for the same text; if it cannot
     * read the document (a limit of the JSON parser, a construct only YAML has) the YAML parser reads it, as it
     * did before.
     *
     * @param content the document as written
     * @return the tree
     * @throws IOException when neither parser can read the document
     */
    static JsonNode parse(final byte[] content) throws IOException {
        if (startsWithBrace(content)) {
            try {
                return JSON.readTree(content);
            } catch (IOException | RuntimeException e) {
                // The YAML parser reads it below.
            }
        }
        return yaml().readTree(content);
    }

    private static boolean startsWithBrace(final byte[] content) {
        for (final byte b : content) {
            if (b == '{') {
                return true;
            }
            if (b != ' ' && b != '\t' && b != '\n' && b != '\r') {
                return false;
            }
        }
        return false;
    }

    /**
     * Raises the YAML code-point limit swagger-parser reads, unless the user set one already.
     * swagger-parser copies the property into a static options object once, when its
     * DeserializationUtils class loads, so a spec parsed before this runs would freeze the
     * 3 MB default. The live options object is therefore raised too, not only the property.
     */
    public static void raiseYamlCodePointLimit() {
        if (System.getProperty(MAX_YAML_CODE_POINTS) == null) {
            System.setProperty(MAX_YAML_CODE_POINTS, MAX_YAML_CODE_POINTS_VALUE);
            DeserializationUtils.getOptions().setMaxYamlCodePoints(Integer.valueOf(MAX_YAML_CODE_POINTS_VALUE));
        }
    }

    /**
     * The mapper every reader of a document as written parses it with. The shared mapper of
     * swagger-core keeps the 3 MB limit of SnakeYAML, so this one takes the limit swagger-parser
     * has, and a document the parser accepts is never refused here.
     *
     * @return the mapper for YAML and JSON documents
     */
    static ObjectMapper yaml() {
        raiseYamlCodePointLimit();
        return MAPPERS.computeIfAbsent(DeserializationUtils.getOptions().getMaxYamlCodePoints(), limit -> {
            final LoaderOptions options = new LoaderOptions();
            options.setCodePointLimit(limit);
            return ObjectMapperFactory.createYaml(YAMLFactory.builder().loaderOptions(options).build());
        });
    }

    /**
     * Returns the tree of the document at a location: a local file, a URL or a class path resource.
     *
     * @param location the location the document was read from
     * @return the tree, shared and not to be changed, or null when it cannot be read or parsed
     */
    @Nullable public static JsonNode treeAt(final String location) {
        final Path file = OpenApi32ParserExtension.localFile(location);
        return file != null ? tree(file)
                : REMOTES.computeIfAbsent(location, key -> new Remote(null)).tree(location);
    }

    /**
     * Forgets what is kept of a document that is not a local file and keeps the authorisation it
     * is read with, so the next reader reads the document again with the same authorisation.
     *
     * @param location the URL or class path resource
     * @param auth the authorisation, or null for none
     */
    public static void remember(final String location, @Nullable final List<AuthorizationValue> auth) {
        if (OpenApi32ParserExtension.localFile(location) == null) {
            REMOTES.put(location, new Remote(auth));
        }
    }

    /**
     * Keeps the tree a reader parsed from a URL or a class path resource, so the next reader does
     * not read the document again.
     *
     * @param location the location the tree was read from
     * @param tree the tree as written, before any change
     */
    public static void offer(final String location, final JsonNode tree) {
        REMOTES.computeIfAbsent(location, key -> new Remote(null)).keep(tree);
    }

    /**
     * Returns how many times this class has tried to parse the file into a tree since the JVM started.
     *
     * @param file the file
     * @return the number of parses, 0 when it was never parsed here
     */
    public static long treeParses(final Path file) {
        final AtomicLong count = TREE_PARSES.get(file.toFile().getAbsolutePath());
        return count == null ? 0 : count.get();
    }

    /**
     * Returns the bytes of the file, read once while the file is unchanged.
     *
     * @param file the file to read
     * @return the bytes, shared and not to be changed
     * @throws IOException when the file cannot be read
     */
    public static byte[] bytes(final Path file) throws IOException {
        return entry(file).bytes();
    }

    /**
     * Returns the tree of the file, parsed once while the file is unchanged.
     *
     * @param file the file to read
     * @return the tree, shared and not to be changed, or null when the file cannot be read or parsed
     */
    @Nullable public static JsonNode tree(final Path file) {
        try {
            return entry(file).tree();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Keeps a tree a reader parsed from the text of the file, so the next reader does not parse it
     * again. A file that does not start with a plain ASCII character (a byte order mark, UTF-16) is
     * not kept, because reading its text and reading its bytes can differ.
     *
     * @param file the file the tree was parsed from
     * @param tree the tree as written, before any change
     */
    public static void offer(final Path file, final JsonNode tree) {
        try {
            final Entry entry = entry(file);
            final byte[] bytes = entry.bytes();
            if (bytes.length > 0 && bytes[0] > 0) {
                entry.keep(tree);
            }
        } catch (IOException | RuntimeException e) {
            // Nothing is kept; the next reader parses the file itself.
        }
    }

    private static Entry entry(final Path file) {
        final File plain = file.toFile();
        final String path = plain.getAbsolutePath();
        final String stamp = plain.lastModified() + "|" + plain.length();
        return ENTRIES.compute(path, (key, kept) -> {
            if (kept != null && kept.stamp.equals(stamp)) {
                return kept;
            }
            return new Entry(file, stamp);
        });
    }

    /** The tree of a document that is not a local file, and the authorisation to read it with. */
    private static final class Remote {
        @Nullable private final List<AuthorizationValue> auth;
        private SoftReference<JsonNode> tree = new SoftReference<>(null);

        Remote(@Nullable final List<AuthorizationValue> auth) {
            this.auth = auth == null ? null : List.copyOf(auth);
        }

        @Nullable synchronized JsonNode tree(final String location) {
            JsonNode kept = tree.get();
            if (kept == null) {
                final String content = OpenApi32ParserExtension.readContent(location, auth);
                if (content == null) {
                    return null;
                }
                try {
                    kept = yaml().readTree(content);
                } catch (IOException | RuntimeException e) {
                    return null;
                }
                tree = new SoftReference<>(kept);
            }
            return kept;
        }

        synchronized void keep(final JsonNode parsed) {
            tree = new SoftReference<>(parsed);
        }
    }

    private static final class Entry {
        private final Path file;
        private final String stamp;
        private SoftReference<byte[]> bytes = new SoftReference<>(null);
        private SoftReference<JsonNode> tree = new SoftReference<>(null);

        /** Set when the parser refused the content, so the ten readers of one file do not each try again. */
        private boolean unparsable;

        Entry(final Path file, final String stamp) {
            this.file = file;
            this.stamp = stamp;
        }

        synchronized byte[] bytes() throws IOException {
            byte[] kept = bytes.get();
            if (kept == null) {
                kept = Files.readAllBytes(file);
                bytes = new SoftReference<>(kept);
            }
            return kept;
        }

        /** Returns the tree, or null when the unchanged file was already found not to parse. */
        @Nullable synchronized JsonNode tree() throws IOException {
            JsonNode kept = tree.get();
            if (kept == null) {
                if (unparsable) {
                    return null;
                }
                final byte[] content = bytes();
                TREE_PARSES
                        .computeIfAbsent(file.toFile().getAbsolutePath(), key -> new AtomicLong())
                        .incrementAndGet();
                try {
                    kept = parse(content);
                } catch (IOException | RuntimeException e) {
                    unparsable = true;
                    throw e;
                }
                tree = new SoftReference<>(kept);
            }
            return kept;
        }

        synchronized void keep(final JsonNode parsed) {
            if (tree.get() == null) {
                tree = new SoftReference<>(parsed);
            }
        }
    }
}
