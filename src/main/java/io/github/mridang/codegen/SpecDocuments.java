package io.github.mridang.codegen;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.core.util.Yaml;
import java.io.File;
import java.io.IOException;
import java.lang.ref.SoftReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;

/**
 * The bytes and the parsed tree of each specification file a generation reads, shared by every
 * reader of it. A generation asks for the same file from the 3.2 parser extension, from the raw
 * specification reader (about ten times) and from the benchmark runner; reading and parsing a large
 * document each time costs as much as the other readers together. Each file keeps one entry, keyed
 * by its absolute path and stamped with its modification time and size, so an edited file is read
 * again. The entries are soft, so a large document does not stay in memory after the generation.
 *
 * <p>The tree is shared and must only be read: a reader that changes it takes {@link
 * JsonNode#deepCopy()} first.
 */
public final class SpecDocuments {

    private static final ConcurrentMap<String, Entry> ENTRIES = new ConcurrentHashMap<>();

    private static final ConcurrentMap<String, AtomicLong> TREE_PARSES = new ConcurrentHashMap<>();

    private SpecDocuments() {}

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
                    kept = Yaml.mapper().readTree(content);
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
