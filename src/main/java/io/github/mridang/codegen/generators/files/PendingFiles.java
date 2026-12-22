package io.github.mridang.codegen.generators.files;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The files whose data is complete and that are rendered and written while the generation goes on. Upstream
 * renders and writes one file after another; here the files are handed to the {@link GenerationPool}, and the
 * thread that decides the next ones does not wait for them.
 *
 * <p>A file is handed over only when nothing changes the data it reads any more. The text of a file then depends
 * on its own data and the template alone, so the files can be written in any order. Two requests for one path
 * would not have that property, so the second one waits for the files before it.
 */
public final class PendingFiles {

    /** Renders a file and writes it. */
    @FunctionalInterface
    public interface Writer {

        /**
         * Renders the text and writes it.
         *
         * @throws IOException when the file cannot be written
         */
        void write() throws IOException;
    }

    private static final class Pending {

        private final File file;

        private final Writer writer;

        Pending(File file, Writer writer) {
            this.file = file;
            this.writer = writer;
        }
    }

    /** The files that were asked for and not started. */
    private final List<Pending> waiting = new ArrayList<>();

    /** The groups of files that were started, in order. */
    private final List<Supplier<List<File>>> started = new ArrayList<>();

    /** The paths of the pending files in lower case, because some file systems do not tell the cases apart. */
    private final Set<String> paths = new HashSet<>();

    /**
     * Adds a file to the group that {@link #startAll} starts next.
     *
     * @param file the file
     * @param writer renders and writes it, on any thread
     * @return the files that had to be waited for, because one of them has the same path; mostly none
     */
    public List<File> add(File file, Writer writer) {
        final List<File> written = holds(file) ? writeAll() : List.of();
        waiting.add(new Pending(file, writer));
        paths.add(key(file));
        return written;
    }

    /**
     * Whether a file is still to be written, or being written.
     *
     * @param file the file
     * @return true until {@link #writeAll} returned
     */
    public boolean holds(File file) {
        return paths.contains(key(file));
    }

    /**
     * Starts the files added since the last call, one after another on one worker. The rest of the pool, and the
     * core of the calling thread, stay free for the generation itself.
     */
    public void startAll() {
        if (waiting.isEmpty()) {
            return;
        }
        final List<Pending> group = new ArrayList<>(waiting);
        waiting.clear();
        started.add(GenerationPool.shared().start(() -> {
            final List<File> written = new ArrayList<>(group.size());
            for (final Pending one : group) {
                written.add(write(one));
            }
            return written;
        }));
    }

    /**
     * Starts what is waiting and waits until every pending file is written. A failure is thrown only after every
     * group has ended, so nothing is written any more once this returns or throws.
     *
     * @return the files, in the order they were added
     * @throws UncheckedIOException when a file cannot be written
     * @throws IllegalStateException when a file cannot be rendered; it names the first such file in order, and
     *     the failures of the later groups are its suppressed ones
     */
    @SuppressFBWarnings(
            value = "THROWS_METHOD_THROWS_RUNTIMEEXCEPTION",
            justification = "A failed group is rethrown as the exception its writer ended with")
    public List<File> writeAll() {
        startAll();
        final List<File> written = new ArrayList<>();
        final List<Throwable> failures = join(written);
        if (failures.isEmpty()) {
            return written;
        }
        final Throwable first = failures.get(0);
        suppress(first, failures);
        if (first instanceof Error fatal) {
            throw fatal;
        }
        throw (RuntimeException) first;
    }

    /**
     * Ends the pending files of a generation that failed: the files that were not started are dropped, and the
     * ones that were are waited for, so nothing is written any more once this returns.
     *
     * @param cause the failure of the generation; the failures of the files are added to it as suppressed ones
     */
    public void abandon(Throwable cause) {
        waiting.clear();
        suppress(cause, join(new ArrayList<>()));
    }

    /** Waits for every started group, adds its files to {@code written}, and returns the failures in order. */
    private List<Throwable> join(List<File> written) {
        final List<Supplier<List<File>>> due = new ArrayList<>(started);
        started.clear();
        paths.clear();
        final List<Throwable> failures = new ArrayList<>();
        for (final Supplier<List<File>> group : due) {
            try {
                written.addAll(group.get());
            } catch (RuntimeException | Error e) {
                failures.add(e);
            }
        }
        return failures;
    }

    private static void suppress(Throwable cause, List<Throwable> failures) {
        for (final Throwable failure : failures) {
            if (failure != cause) {
                cause.addSuppressed(failure);
            }
        }
    }

    private static File write(Pending one) {
        try {
            one.writer.write();
            return one.file;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write " + one.file, e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Could not generate " + one.file, e);
        }
    }

    private static String key(File file) {
        return file.getPath().toLowerCase(Locale.ROOT);
    }
}
