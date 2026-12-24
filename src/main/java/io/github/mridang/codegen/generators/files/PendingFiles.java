package io.github.mridang.codegen.generators.files;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import javax.annotation.Nullable;

/**
 * The files whose data is complete and that are rendered and written while the generation goes on. Upstream
 * renders and writes one file after another; here the files are handed to the {@link GenerationPool}, and the
 * thread that decides the next ones does not wait for them.
 *
 * <p>A file is handed over only when nothing changes the data it reads any more. The text of a file then depends
 * on its own data and the template alone, so the files can be written in any order. Two requests for one path
 * would not have that property, so the second one waits for the group of files the first one is in.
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

    /** Files one worker writes, one after another. */
    private static final class Group {

        private final List<Pending> files = new ArrayList<>();

        /** Waits for the files, set once the group is started. */
        @Nullable private Supplier<List<File>> written;

        void start() {
            written = GenerationPool.shared().start(() -> {
                final List<File> done = new ArrayList<>(files.size());
                for (final Pending one : files) {
                    done.add(write(one));
                }
                return done;
            });
        }

        List<File> get() {
            return written == null ? List.of() : written.get();
        }
    }

    /** How many files one group holds at most, so that the many files of the models keep several workers busy. */
    static final int GROUP_SIZE = 1024;

    /** The group that takes the files that are asked for and not started. */
    private final List<Group> waiting = new ArrayList<>();

    /** The groups of files that were started, in order. */
    private final List<Group> started = new ArrayList<>();

    /** The group of each pending path in lower case, because some file systems do not tell the cases apart. */
    private final Map<String, Group> paths = new HashMap<>();

    /**
     * Adds a file to the group that {@link #startAll} starts next.
     *
     * @param file the file
     * @param writer renders and writes it, on any thread
     * @return the files that had to be waited for, because one of them has the same path; mostly none
     */
    public List<File> add(File file, Writer writer) {
        final Group before = paths.get(key(file));
        final List<File> written = before == null ? List.of() : finish(before);
        if (waiting.isEmpty() || waiting.getLast().files.size() >= GROUP_SIZE) {
            waiting.add(new Group());
        }
        waiting.getLast().files.add(new Pending(file, writer));
        paths.put(key(file), waiting.getLast());
        return written;
    }

    /** Waits for one group, whose files are pending no more. */
    private List<File> finish(Group group) {
        if (waiting.contains(group)) {
            startAll();
        }
        final List<File> written = group.get();
        started.remove(group);
        group.files.forEach(one -> paths.remove(key(one.file)));
        return written;
    }

    /**
     * Whether a file is still to be written, or being written.
     *
     * @param file the file
     * @return true until {@link #writeAll} returned
     */
    public boolean holds(File file) {
        return paths.containsKey(key(file));
    }

    /**
     * Starts the files added since the last call. Up to {@value #GROUP_SIZE} of them are written one after another by
     * one worker, so the few files of an API leave the rest of the pool free for the generation itself.
     */
    public void startAll() {
        waiting.forEach(Group::start);
        started.addAll(waiting);
        waiting.clear();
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
    public List<File> writeAll() {
        startAll();
        final Deque<Group> due = takeStarted();
        final List<File> written = new ArrayList<>();
        try {
            while (!due.isEmpty()) {
                written.addAll(due.remove().get());
            }
        } catch (RuntimeException | Error e) {
            finish(due, written, e);
            throw e;
        }
        return written;
    }

    /**
     * Ends the pending files of a generation that failed: the files that were not started are dropped, and the
     * ones that were are waited for, so nothing is written any more once this returns.
     *
     * @param cause the failure of the generation; the failures of the files are added to it as suppressed ones
     */
    public void abandon(Throwable cause) {
        waiting.clear();
        finish(takeStarted(), new ArrayList<>(), cause);
    }

    /** The groups that were started, in order; none of their files counts as pending any more. */
    private Deque<Group> takeStarted() {
        final Deque<Group> due = new ArrayDeque<>(started);
        started.clear();
        paths.clear();
        return due;
    }

    /** Adds the files of every group to {@code written}, and the failures to {@code cause} as suppressed ones. */
    private static void finish(Iterable<Group> due, List<File> written, Throwable cause) {
        for (final Group group : due) {
            try {
                written.addAll(group.get());
            } catch (RuntimeException | Error e) {
                if (e != cause) {
                    cause.addSuppressed(e);
                }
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
