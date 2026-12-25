package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

class PendingFilesTest {

    private final PendingFiles files = new PendingFiles();

    private List<File> add(Path path, String text) {
        return files.add(path.toFile(), () -> Files.writeString(path, text));
    }

    @Test
    @DisplayName("every file is written once all of them were waited for, and they are named in the order they came")
    void writesEveryFileAtTheEnd(@TempDir Path dir) throws IOException {
        final List<File> expected = new ArrayList<>();
        for (int i = 0; i < 300; i++) {
            final Path path = dir.resolve("file" + i);
            assertTrue(add(path, "text " + i).isEmpty());
            assertTrue(files.holds(path.toFile()));
            if (i % 7 == 0) {
                files.startAll();
            }
            expected.add(path.toFile());
        }
        assertEquals(expected, files.writeAll());
        for (int i = 0; i < 300; i++) {
            assertEquals("text " + i, Files.readString(dir.resolve("file" + i)));
            assertFalse(files.holds(expected.get(i)));
        }
        assertTrue(files.writeAll().isEmpty());
    }

    @Test
    @DisplayName("the second of two files with one path is written last, whatever the case of the path")
    void theLastRequestForAPathWins(@TempDir Path dir) throws IOException {
        final Path path = dir.resolve("same");
        add(path, "first");
        assertEquals(List.of(path.toFile()), add(path, "second"));
        assertEquals("first", Files.readString(path));
        assertEquals(List.of(path.toFile()), add(dir.resolve("SAME"), "third"));
        assertEquals("second", Files.readString(path));
        assertEquals(1, files.writeAll().size());
    }

    @Test
    @Timeout(60)
    @DisplayName("a second request for a path waits for the group of the first and not for another group")
    void aRepeatedPathWaitsForItsOwnGroupOnly(@TempDir Path dir) throws IOException {
        final CountDownLatch release = new CountDownLatch(1);
        final Path other = dir.resolve("other");
        files.add(other.toFile(), () -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            Files.writeString(other, "text");
        });
        files.startAll();
        final Path path = dir.resolve("same");
        add(path, "first");
        files.startAll();
        assertEquals(List.of(path.toFile()), add(path, "second"));
        assertTrue(files.holds(other.toFile()));
        assertFalse(Files.exists(other));
        release.countDown();
        assertEquals(List.of(other.toFile(), path.toFile()), files.writeAll());
        assertEquals("second", Files.readString(path));
    }

    @Test
    @DisplayName("more files than one group holds are all written, in the order they came")
    void writesTheFilesOfSeveralGroups(@TempDir Path dir) throws IOException {
        final List<File> expected = new ArrayList<>();
        final AtomicInteger written = new AtomicInteger();
        for (int i = 0; i < 2 * PendingFiles.GROUP_SIZE + 1; i++) {
            final File file = dir.resolve("file" + i).toFile();
            files.add(file, written::incrementAndGet);
            expected.add(file);
        }
        assertEquals(expected, files.writeAll());
        assertEquals(expected.size(), written.get());
    }

    @Test
    @DisplayName("a file that is being written still counts as pending, and the caller does not wait for it")
    void startingDoesNotWait(@TempDir Path dir) throws Exception {
        final CountDownLatch release = new CountDownLatch(1);
        final Path path = dir.resolve("slow");
        files.add(path.toFile(), () -> {
            try {
                release.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            Files.writeString(path, "text");
        });
        files.startAll();
        assertTrue(files.holds(path.toFile()));
        assertFalse(Files.exists(path));
        release.countDown();
        assertEquals(List.of(path.toFile()), files.writeAll());
        assertEquals("text", Files.readString(path));
    }

    @Test
    @DisplayName("the failure of the first failing file is reported and names the file")
    void aFailureNamesItsFile(@TempDir Path dir) {
        add(dir.resolve("good"), "text");
        files.add(dir.resolve("bad").toFile(), () -> {
            throw new IllegalArgumentException("no such value");
        });
        final IllegalStateException failed = assertThrows(IllegalStateException.class, files::writeAll);
        assertTrue(String.valueOf(failed.getMessage()).endsWith("bad"), failed.getMessage());
        files.add(dir.resolve("full").toFile(), () -> {
            throw new IOException("no space");
        });
        assertThrows(UncheckedIOException.class, files::writeAll);
    }

    private void addSlow(Path path) {
        files.add(path.toFile(), () -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
            Files.writeString(path, "text");
        });
    }

    @Test
    @DisplayName("a failure is thrown once the later groups have ended, and carries their failures")
    void aFailureWaitsForTheLaterGroups(@TempDir Path dir) {
        files.add(dir.resolve("bad").toFile(), () -> {
            throw new IllegalArgumentException("first");
        });
        files.startAll();
        final Path slow = dir.resolve("slow");
        addSlow(slow);
        files.startAll();
        files.add(dir.resolve("worse").toFile(), () -> {
            throw new IOException("second");
        });
        final IllegalStateException failed = assertThrows(IllegalStateException.class, files::writeAll);
        assertTrue(Files.exists(slow));
        assertEquals(1, failed.getSuppressed().length);
        assertEquals(UncheckedIOException.class, failed.getSuppressed()[0].getClass());
        assertFalse(files.holds(slow.toFile()));
        assertTrue(files.writeAll().isEmpty());
    }

    @Test
    @DisplayName("abandoning waits for the files that were started, drops the others and keeps their failures")
    void abandoningWaitsForWhatWasStarted(@TempDir Path dir) {
        final Path slow = dir.resolve("slow");
        addSlow(slow);
        files.startAll();
        files.add(dir.resolve("bad").toFile(), () -> {
            throw new IOException("no space");
        });
        files.startAll();
        final Path dropped = dir.resolve("dropped");
        add(dropped, "text");
        final IllegalStateException cause = new IllegalStateException("the generation failed");
        files.abandon(cause);
        assertTrue(Files.exists(slow));
        assertFalse(Files.exists(dropped));
        assertFalse(files.holds(dropped.toFile()));
        assertEquals(1, cause.getSuppressed().length);
        assertTrue(files.writeAll().isEmpty());
    }
}
