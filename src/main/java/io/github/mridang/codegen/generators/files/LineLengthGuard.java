package io.github.mridang.codegen.generators.files;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Map;
import java.util.RandomAccess;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Marks the generated lines that stay longer than a language's linter accepts, so the linter skips those lines only. */
public final class LineLengthGuard {

    private static final Logger LOGGER = LoggerFactory.getLogger(LineLengthGuard.class);

    /** How one long line is marked. */
    @FunctionalInterface
    public interface Marker {
        /**
         * Marks one line that is longer than the limit.
         *
         * @param relativePath the file's path under the output directory, with forward slashes
         * @param lines the file's lines, without their line terminators
         * @param index the zero-based index of the long line
         * @return the lines with the mark applied, or null when the file is left as it is
         */
        @Nullable
        List<String> mark(String relativePath, List<String> lines, int index);
    }

    private static final Map<String, Pattern> CLOSINGS = new ConcurrentHashMap<>();

    private LineLengthGuard() {
    }

    /**
     * Marks one long line by a language's directives: the directive on the line above, or a disable and enable pair
     * around the multi-line string that holds it.
     *
     * @param directives how the language's linter is told to skip the check
     * @param lines the file's lines
     * @param index the zero-based index of the long line
     * @return the lines with the mark, unchanged when the line already carries it
     */
    public static List<String> mark(LineLengthDirectives directives, List<String> lines, int index) {
        final Pattern open = directives.multiLineStringOpen();
        final Scanned scanned = lines instanceof Scanned ? (Scanned) lines : new Scanned(lines);
        final List<String> marked = new ArrayList<>(scanned);
        final BitSet openings = open == null ? null : (BitSet) scanned.openings(open).clone();
        final int[] string = enclosingMultiLineString(scanned, index, open);
        if (string.length == 2) {
            final String start = lines.get(string[0]);
            final String indent = start.substring(0, start.length() - start.stripLeading().length());
            final String disable = indent + directives.comment(directives.disable());
            if (string[0] > 0 && lines.get(string[0] - 1).equals(disable)) {
                return new Scanned(marked, open, openings);
            }
            insert(marked, openings, open, string[1] + 1, indent + directives.comment(directives.enable()));
            insert(marked, openings, open, string[0], disable);
            return new Scanned(marked, open, openings);
        }
        final String line = lines.get(index);
        final String indent = line.substring(0, line.length() - line.stripLeading().length());
        final String mark =
                insideBlockComment(lines, index)
                        ? indent + "* " + directives.ignoreNextLine()
                        : indent + directives.comment(directives.ignoreNextLine());
        if (index > 0 && lines.get(index - 1).equals(mark)) {
            return new Scanned(marked, open, openings);
        }
        insert(marked, openings, open, index, mark);
        return new Scanned(marked, open, openings);
    }

    /** Inserts a line and moves the recorded opening lines with it. */
    private static void insert(List<String> marked, @Nullable BitSet openings, @Nullable Pattern open, int at, String line) {
        marked.add(at, line);
        if (openings == null || open == null) {
            return;
        }
        for (int i = openings.previousSetBit(openings.length()); i >= at; i = openings.previousSetBit(i - 1)) {
            openings.clear(i);
            openings.set(i + 1);
        }
        openings.set(at, open.matcher(line).find());
    }

    /**
     * The lines of a file with the lines that open a multi-line string recorded once, so that each long line
     * of the file does not scan the file from its first line. A list made by {@link #mark} carries the record
     * on, moved with the lines it inserted.
     */
    private static final class Scanned extends AbstractList<String> implements RandomAccess {
        private final List<String> lines;
        @Nullable private Pattern pattern;
        @Nullable private BitSet openings;

        Scanned(List<String> lines) {
            this.lines = lines;
        }

        Scanned(List<String> lines, @Nullable Pattern pattern, @Nullable BitSet openings) {
            this.lines = lines;
            this.pattern = pattern;
            this.openings = openings;
        }

        @Override
        public String get(int index) {
            return lines.get(index);
        }

        @Override
        public int size() {
            return lines.size();
        }

        @Override
        public Object[] toArray() {
            return lines.toArray();
        }

        BitSet openings(Pattern open) {
            if (openings == null || pattern != open) {
                final BitSet found = new BitSet(lines.size());
                for (int line = 0; line < lines.size(); line++) {
                    if (open.matcher(lines.get(line)).find()) {
                        found.set(line);
                    }
                }
                pattern = open;
                openings = found;
            }
            return openings;
        }
    }

    /**
     * Reads every file under a directory and hands each line longer than the limit to the marker. A file that is
     * not text, or that the marker does not claim, is not rewritten.
     *
     * @param root the output directory
     * @param limit the longest line the linter accepts; nothing is done when it is zero or less
     * @param marker how a long line is marked
     */
    public static void enforce(Path root, int limit, Marker marker) {
        enforce(root, limit, marker, 1);
    }

    /**
     * Marks the long lines of every file under a directory on {@code threads} threads. Each file is read, marked and
     * written on its own and the marker is a pure function of that file, so the result does not depend on the thread
     * count; the files are handed out in sorted order and a failure is reported for the first failing file in that
     * order.
     *
     * @param root the output directory
     * @param limit the longest line the linter accepts; nothing is done when it is zero or less
     * @param marker how a long line is marked; it must not change state shared between files
     * @param threads the number of threads; 1 marks the files one after another on the calling thread
     */
    public static void enforce(Path root, int limit, Marker marker, int threads) {
        if (limit <= 0) {
            return;
        }
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).sorted().collect(Collectors.toList());
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list the generated files in " + root, e);
        }
        if (threads <= 1 || files.size() < 2) {
            for (Path file : files) {
                markOrWrap(root, file, limit, marker);
            }
            return;
        }
        final ExecutorService pool = Executors.newFixedThreadPool(Math.min(threads, files.size()));
        try {
            final List<Future<?>> pending = new ArrayList<>(files.size());
            for (Path file : files) {
                pending.add(pool.submit(() -> markOrWrap(root, file, limit, marker)));
            }
            for (Future<?> done : pending) {
                try {
                    done.get();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted while marking long lines in " + root, e);
                } catch (ExecutionException e) {
                    final Throwable cause = e.getCause();
                    if (cause instanceof IllegalStateException) {
                        throw (IllegalStateException) cause;
                    }
                    if (cause instanceof UncheckedIOException) {
                        throw (UncheckedIOException) cause;
                    }
                    throw new IllegalStateException("Cannot mark long lines in " + root, cause);
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }

    /** Marks one file; any failure other than the two documented types is wrapped, on every thread count alike. */
    private static void markOrWrap(Path root, Path file, int limit, Marker marker) {
        try {
            markLongLinesOf(root.relativize(file).toString().replace('\\', '/'), file, limit, marker);
        } catch (RuntimeException e) {
            if (e instanceof IllegalStateException) {
                throw (IllegalStateException) e;
            }
            if (e instanceof UncheckedIOException) {
                throw (UncheckedIOException) e;
            }
            throw new IllegalStateException("Cannot mark long lines in " + root, e);
        }
    }

    private static void markLongLinesOf(String relativePath, Path file, int limit, Marker marker) {
        final List<String> original;
        try {
            original = List.of(Files.readString(file, StandardCharsets.UTF_8).split("\n", -1));
        } catch (MalformedInputException e) {
            LOGGER.debug("Not marking long lines in {}: it is not UTF-8 text.", file);
            return;
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + file, e);
        }
        List<String> current = new Scanned(original);
        int i = 0;
        while (i < current.size()) {
            if (current.get(i).length() <= limit) {
                i++;
                continue;
            }
            final int before = current.size();
            final List<String> marked = marker.mark(relativePath, current, i);
            if (marked == null) {
                return;
            }
            current = marked instanceof Scanned ? marked : new Scanned(marked);
            i += current.size() - before + 1;
        }
        if (!current.equals(original)) {
            try {
                Files.writeString(file, String.join("\n", current), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException("Cannot write " + file, e);
            }
        }
    }

    /** The first and last line of the multi-line string that holds line {@code index}, or an empty array when it is in none. */
    private static int[] enclosingMultiLineString(Scanned lines, int index, @Nullable Pattern open) {
        if (open == null) {
            return new int[0];
        }
        final BitSet openings = lines.openings(open);
        int from = 0;
        while (true) {
            final int start = openings.nextSetBit(from);
            if (start < 0 || start >= index) {
                return new int[0];
            }
            final java.util.regex.Matcher opening = open.matcher(lines.get(start));
            opening.find();
            final Pattern close = closing(opening.group(1));
            int end = -1;
            for (int line = start + 1; line < lines.size(); line++) {
                if (close.matcher(lines.get(line)).find()) {
                    end = line;
                    break;
                }
            }
            if (end < 0) {
                return new int[0];
            }
            if (end >= index) {
                return end == index ? new int[0] : new int[] {start, end};
            }
            from = end + 1;
        }
    }

    /** The line that ends a multi-line string opened with the given delimiter. */
    private static Pattern closing(String delimiter) {
        return CLOSINGS.computeIfAbsent(delimiter, d -> Pattern.compile("^\\s*" + Pattern.quote(d) + "\\b"));
    }

    /**
     * Whether a line is a {@code *} line of a block comment: it starts
     * with {@code *}, and the lines above it that also start with {@code *} lead up to one that opens the
     * comment.
     */
    private static boolean insideBlockComment(List<String> lines, int index) {
        for (int line = index; line >= 0; line--) {
            final String text = lines.get(line).trim();
            if (line < index && text.startsWith("/*")) {
                return !text.contains("*/");
            }
            if (!text.startsWith("*") || text.startsWith("*/")) {
                return false;
            }
        }
        return false;
    }
}
