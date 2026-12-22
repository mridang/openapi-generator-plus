package io.github.mridang.codegen.generators.files;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
        final List<String> marked = new ArrayList<>(lines);
        final int[] string = enclosingMultiLineString(lines, index, directives.multiLineStringOpen());
        if (string.length == 2) {
            final String start = lines.get(string[0]);
            final String indent = start.substring(0, start.length() - start.stripLeading().length());
            final String disable = indent + directives.comment(directives.disable());
            if (string[0] > 0 && lines.get(string[0] - 1).equals(disable)) {
                return marked;
            }
            marked.add(string[1] + 1, indent + directives.comment(directives.enable()));
            marked.add(string[0], disable);
            return marked;
        }
        final String line = lines.get(index);
        final String indent = line.substring(0, line.length() - line.stripLeading().length());
        final String mark =
                insideBlockComment(lines, index)
                        ? indent + "* " + directives.ignoreNextLine()
                        : indent + directives.comment(directives.ignoreNextLine());
        if (index > 0 && lines.get(index - 1).equals(mark)) {
            return marked;
        }
        marked.add(index, mark);
        return marked;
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
                    if (cause instanceof IllegalStateException illegalStateException) {
                        throw illegalStateException;
                    }
                    if (cause instanceof UncheckedIOException uncheckedIOException) {
                        throw uncheckedIOException;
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
            if (e instanceof IllegalStateException illegalStateException) {
                throw illegalStateException;
            }
            if (e instanceof UncheckedIOException uncheckedIOException) {
                throw uncheckedIOException;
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
        List<String> current = original;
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
            current = List.copyOf(marked);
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
    private static int[] enclosingMultiLineString(List<String> lines, int index, @Nullable Pattern open) {
        if (open == null) {
            return new int[0];
        }
        int start = -1;
        Pattern close = null;
        for (int line = 0; line < lines.size(); line++) {
            if (close == null) {
                final java.util.regex.Matcher opening = open.matcher(lines.get(line));
                if (line < index && opening.find()) {
                    start = line;
                    close = Pattern.compile("^\\s*" + Pattern.quote(opening.group(1)) + "\\b");
                }
            } else if (close.matcher(lines.get(line)).find()) {
                if (line >= index) {
                    return line == index ? new int[0] : new int[] {start, line};
                }
                close = null;
            }
        }
        return new int[0];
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
