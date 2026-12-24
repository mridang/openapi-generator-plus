package io.github.mridang.codegen.generators.files;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openapitools.codegen.config.GlobalSettings;

class GenerationPoolTest {

    private static final Duration LIMIT = Duration.ofSeconds(60);

    private GenerationPool pool;

    @BeforeEach
    void start() {
        pool = GenerationPool.create(2);
    }

    @AfterEach
    void stop() {
        pool.shutdown();
    }

    private static List<Integer> range(int count) {
        return IntStream.range(0, count).boxed().collect(Collectors.toList());
    }

    @Test
    void theResultsComeBackInTheOrderOfTheInput() {
        final List<Integer> input = range(500);
        final List<Integer> out = pool.map(input, i -> {
            if (i % 7 == 0) {
                sleep(2);
            }
            return i * 2;
        });
        assertEquals(input.stream().map(i -> i * 2).collect(Collectors.toList()), out);
    }

    @Test
    void aStartedCallRunsWithTheSettingsOfItsCallerAndGivesItsResultLater() {
        GlobalSettings.setProperty("started.probe", "caller");
        try {
            final java.util.function.Supplier<String> started = pool.start(
                    () -> Thread.currentThread().getName() + " " + GlobalSettings.getProperty("started.probe"));
            assertTrue(started.get().startsWith(GenerationPool.THREAD_PREFIX), started.get());
            assertTrue(started.get().endsWith(" caller"), started.get());
        } finally {
            GlobalSettings.clearProperty("started.probe");
        }
    }

    @Test
    void theFailureOfAStartedCallIsThrownWhereItIsWaitedFor() {
        final java.util.function.Supplier<String> started = pool.start(() -> {
            throw new IllegalStateException("late");
        });
        assertEquals("late", assertThrows(IllegalStateException.class, started::get).getMessage());
    }

    @Test
    void aRunThatAskedForOneThreadStaysOnTheCallingThreadAndLeavesOthersAlone() {
        final String caller = Thread.currentThread().getName();
        final List<Integer> order = new ArrayList<>();
        GenerationPool.serially(() -> {
            final List<String> names = pool.map(range(50), i -> {
                order.add(i);
                return String.join(" ", pool.map(range(3), inner -> Thread.currentThread().getName()));
            });
            names.forEach(name -> assertEquals(caller + " " + caller + " " + caller, name));
            final List<Integer> started = new ArrayList<>();
            final java.util.function.Supplier<Boolean> call = pool.start(() -> started.add(1));
            assertEquals(List.of(1), started);
            assertTrue(call.get());
            return null;
        });
        assertEquals(range(50), order);
        assertTrue(pool.map(List.of(1), i -> Thread.currentThread().getName()).get(0)
                .startsWith(GenerationPool.THREAD_PREFIX));
    }

    @Test
    void theFailureOfASerialRunIsTheFirstAndTheRestIsSkipped() {
        final List<Integer> ran = new ArrayList<>();
        final IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> GenerationPool.serially(() -> pool.map(range(9), i -> {
                    ran.add(i);
                    if (i >= 2) {
                        throw new IllegalStateException("failed " + i);
                    }
                    return i;
                })));
        assertEquals("failed 2", thrown.getMessage());
        assertEquals(List.of(0, 1, 2), ran);
    }

    @Test
    void anEmptyListGivesAnEmptyResult() {
        assertEquals(List.of(), pool.map(List.of(), i -> i));
        assertEquals(List.of(), pool.mapSettled(List.of(), i -> i));
    }

    @Test
    void everyElementRunsOnAWorkerOfThePoolAlsoWhenTheCallsNest() {
        final List<List<String>> names = pool.map(range(8), outer -> pool
                .map(range(8), inner -> Thread.currentThread().getName()));
        for (List<String> row : names) {
            for (String name : row) {
                assertTrue(name.startsWith(GenerationPool.THREAD_PREFIX), name);
            }
        }
    }

    @Test
    void theFailureOfTheFirstFailingElementInListOrderIsThrownWhateverTheTiming() {
        for (int round = 0; round < 20; round++) {
            final IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> pool.map(range(40), i -> {
                if (i == 3) {
                    sleep(30);
                    throw new IllegalStateException("three");
                }
                if (i == 30) {
                    throw new IllegalStateException("thirty");
                }
                return i;
            }));
            assertEquals("three", thrown.getMessage());
        }
    }

    @Test
    void aCheckedFailureIsWrappedAndAnErrorIsThrownAsItIs() {
        final IllegalStateException wrapped = assertThrows(IllegalStateException.class, () -> pool.map(List.of(1), i -> {
            throw sneaky(new IOException("disk"));
        }));
        assertInstanceOf(IOException.class, wrapped.getCause());
        assertThrows(AssertionError.class, () -> pool.map(List.of(1), i -> {
            throw new AssertionError("boom");
        }));
    }

    @Test
    void everyElementThatStartedHasEndedWhenTheFailureIsThrown() {
        final AtomicInteger running = new AtomicInteger();
        assertThrows(IllegalStateException.class, () -> pool.map(range(40), i -> {
            running.incrementAndGet();
            try {
                sleep(1);
                if (i == 0) {
                    throw new IllegalStateException("zero");
                }
                return i;
            } finally {
                running.decrementAndGet();
            }
        }));
        assertEquals(0, running.get());
    }

    @Test
    void anElementAfterAFailureIsSkippedAndTheScopeIsCancelled() {
        final AtomicInteger started = new AtomicInteger();
        final GenerationPool single = GenerationPool.create(1);
        try {
            GenerationPool.isolated("go", () -> {
                assertThrows(IllegalStateException.class, () -> single.map(range(50), i -> {
                    started.incrementAndGet();
                    if (i == 0) {
                        throw new IllegalStateException("zero");
                    }
                    sleep(1);
                    return i;
                }));
                assertTrue(GenerationPool.currentScope().isCancelled());
                assertThrows(CancellationException.class, () -> single.map(List.of(1), i -> i));
                return null;
            });
        } finally {
            single.shutdown();
        }
        assertTrue(started.get() < 50, "elements after the failure should be skipped, " + started.get() + " started");
    }

    @Test
    void theCancelFlagOfOneLanguageDoesNotReachAnother() {
        final List<GenerationPool.Outcome<Boolean>> outcomes = pool.mapSettled(List.of("a", "b"),
                language -> GenerationPool.isolated(language, () -> {
                    if (language.equals("a")) {
                        assertThrows(IllegalStateException.class, () -> pool.map(List.of(1), i -> {
                            throw new IllegalStateException("a failed");
                        }));
                        return GenerationPool.currentScope().isCancelled();
                    }
                    sleep(100);
                    return GenerationPool.currentScope().isCancelled();
                }));
        assertTrue(Boolean.TRUE.equals(outcomes.get(0).value()));
        assertFalse(Boolean.TRUE.equals(outcomes.get(1).value()));
    }

    @Test
    void mapSettledGivesTheValueOrTheFailureOfEveryElementAndRunsThemAll() {
        final AtomicInteger ran = new AtomicInteger();
        final List<GenerationPool.Outcome<Integer>> outcomes = pool.mapSettled(range(10), i -> {
            ran.incrementAndGet();
            if (i % 3 == 0) {
                throw new IllegalStateException("fail " + i);
            }
            return i;
        });
        assertEquals(10, ran.get());
        for (int i = 0; i < 10; i++) {
            final GenerationPool.Outcome<Integer> outcome = outcomes.get(i);
            assertFalse(outcome.skipped());
            if (i % 3 == 0) {
                assertTrue(outcome.failed());
                assertEquals("fail " + i, Objects.requireNonNull(outcome.error()).getMessage());
            } else {
                assertFalse(outcome.failed());
                assertEquals(i, outcome.value());
            }
        }
    }

    @Test
    void twoLanguagesWithDifferentSettingsEachReadTheirOwnInEveryUnit() {
        assertTimeoutPreemptively(LIMIT, () -> {
            final List<GenerationPool.Outcome<Integer>> outcomes = pool.mapSettled(List.of("java", "go"),
                    language -> GenerationPool.isolated(language, () -> {
                        GlobalSettings.setProperty("language", language);
                        final List<String> seen = pool.map(range(1000), i -> {
                            final String value = GlobalSettings.getProperty("language");
                            return i % 10 == 0 ? nested(value) : value;
                        });
                        return (int) seen.stream().filter(language::equals).count();
                    }));
            assertEquals(1000, outcomes.get(0).value());
            assertEquals(1000, outcomes.get(1).value());
        });
    }

    private String nested(String expected) {
        final List<String> inner = pool.map(range(5), i -> GlobalSettings.getProperty("language"));
        assertEquals(List.of(expected, expected, expected, expected, expected), inner);
        return expected;
    }

    @Test
    void aValueSetByOneLanguageIsGoneForTheNextOneOnTheSameWorkers() {
        final GenerationPool single = GenerationPool.create(1);
        try {
            single.map(List.of(1), i -> GenerationPool.isolated("first", () -> {
                GlobalSettings.setProperty("leak", "yes");
                return single.map(range(3), j -> GlobalSettings.getProperty("leak"));
            }));
            final List<String> second = single.map(List.of(1), i -> GenerationPool.isolated("second", () -> {
                return single.map(range(3), j -> GlobalSettings.getProperty("leak", "none")).get(0);
            }));
            assertEquals(List.of("none"), second);
        } finally {
            single.shutdown();
        }
    }

    @Test
    void theSettingsOfTheCallerAreBackAfterAnIsolatedCall() {
        GlobalSettings.reset();
        try {
            GlobalSettings.setProperty("caller", "mine");
            GenerationPool.isolated("go", () -> {
                assertEquals(null, GlobalSettings.getProperty("caller"));
                GlobalSettings.setProperty("caller", "other");
                return null;
            });
            assertEquals("mine", GlobalSettings.getProperty("caller"));
        } finally {
            GlobalSettings.reset();
        }
    }

    @Test
    void nestedCallsFinishOnOnePoolThreadAndOnTwo() {
        for (int threads = 1; threads <= 2; threads++) {
            final GenerationPool small = GenerationPool.create(threads);
            try {
                final int total = assertTimeoutPreemptively(LIMIT, () -> small.map(range(6), a -> small.map(range(6),
                        b -> small.map(range(6), c -> 1).stream().mapToInt(Integer::intValue).sum())
                        .stream().mapToInt(Integer::intValue).sum()).stream().mapToInt(Integer::intValue).sum());
                assertEquals(6 * 6 * 6, total);
            } finally {
                small.shutdown();
            }
        }
    }

    @Test
    void aBlockingCallLetsTheOtherElementsRunOnAPoolOfOneThread() {
        final GenerationPool single = GenerationPool.create(1);
        try {
            final CountDownLatch released = new CountDownLatch(1);
            final List<Boolean> results = assertTimeoutPreemptively(LIMIT, () -> single.map(List.of(0, 1), i -> {
                if (i == 0) {
                    return GenerationPool.blocking(() -> await(released));
                }
                released.countDown();
                return true;
            }));
            assertEquals(List.of(true, true), results);
        } finally {
            single.shutdown();
        }
    }

    @Test
    void mapSettledAtMostKeepsTheOrderAndNeverHasMoreElementsUnderWayThanTheLimit() {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger most = new AtomicInteger();
        final List<GenerationPool.Outcome<Integer>> outcomes = pool.mapSettledAtMost(range(12), 2, i -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            running.decrementAndGet();
            return i * 10;
        });
        assertEquals(12, outcomes.size());
        for (int i = 0; i < 12; i++) {
            assertEquals(i * 10, outcomes.get(i).value());
        }
        assertTrue(most.get() <= 2, "at most 2 under way, saw " + most.get());
    }

    @Test
    void aWorkerThatWaitsForItsOwnUnitsDoesNotPickUpAnElementOfTheLimitedCall() {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger most = new AtomicInteger();
        final List<GenerationPool.Outcome<Integer>> outcomes = pool.mapSettledAtMost(range(8), 2, i -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            final int inner = pool.map(range(6), j -> {
                try {
                    Thread.sleep(2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return j;
            }).size();
            running.decrementAndGet();
            return inner;
        });
        assertEquals(8, outcomes.size());
        assertTrue(most.get() <= 2, "at most 2 under way, saw " + most.get());
    }

    @Test
    void mapSettledAtMostGivesTheFailureOfEveryElementAndStillRunsThemAll() {
        final AtomicInteger ran = new AtomicInteger();
        final List<GenerationPool.Outcome<Integer>> outcomes = pool.mapSettledAtMost(range(6), 1, i -> {
            ran.incrementAndGet();
            if (i == 2) {
                throw new IllegalStateException("fail " + i);
            }
            return i;
        });
        assertEquals(6, ran.get());
        assertTrue(outcomes.get(2).failed());
        assertFalse(outcomes.get(3).failed());
        assertEquals(5, outcomes.get(5).value());
    }

    @Test
    void mapSettledAtMostRefusesALimitBelowOne() {
        assertThrows(IllegalArgumentException.class, () -> pool.mapSettledAtMost(range(2), 0, i -> i));
    }

    @Test
    void mapSettledAtMostOnARunThatAskedForOneThreadStaysOnTheCallingThread() {
        final Thread caller = Thread.currentThread();
        final List<Thread> seen = GenerationPool.serially(
                () -> pool.mapSettledAtMost(range(4), 1, i -> Thread.currentThread()).stream()
                        .map(GenerationPool.Outcome::value)
                        .collect(Collectors.toList()));
        assertEquals(List.of(caller, caller, caller, caller), seen);
    }

    @Test
    void aBlockingCallOnAThreadOutsideThePoolJustRuns() {
        assertEquals("ran", GenerationPool.blocking(() -> "ran"));
    }

    @Test
    void theSharedPoolHasOneWorkerPerProcessorUnlessThePropertySaysOtherwise() {
        if (System.getProperty(GenerationThreads.PROPERTY) == null) {
            assertEquals(Runtime.getRuntime().availableProcessors(), GenerationPool.shared().parallelism());
        }
    }

    @Test
    void aCallThatAsksForThreeThreadsNeverRunsOnMoreThanThree() {
        final AtomicInteger running = new AtomicInteger();
        final AtomicInteger most = new AtomicInteger();
        final List<Integer> results = GenerationPool.withThreads(3, () -> GenerationPool.shared().map(range(64), i -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(5);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            running.decrementAndGet();
            return i;
        }));
        assertEquals(range(64), results);
        assertTrue(most.get() <= 3, "at most 3 at once, saw " + most.get());
    }

    @Test
    void aCallThatAsksForOneThreadRunsEveryUnitOnTheCallingThread() {
        final Thread caller = Thread.currentThread();
        final List<Boolean> same = GenerationPool.withThreads(1,
                () -> GenerationPool.shared().map(range(20), i -> Thread.currentThread() == caller));
        assertEquals(Collections.nCopies(20, true), same);
    }

    @Test
    void aCallThatAsksForAnotherSizeLeavesTheSharedPoolForTheNextCall() {
        final int shared = GenerationPool.shared().parallelism();
        assertEquals(3, GenerationPool.withThreads(3, () -> GenerationPool.shared().parallelism()));
        assertEquals(shared, GenerationPool.shared().parallelism());
    }

    @Test
    void aCallThatAsksForNoThreadsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> GenerationPool.withThreads(0, () -> 1));
    }

    @Test
    void aPoolOfNoThreadsIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> GenerationPool.create(0));
    }

    /**
     * Only this class names an executor, a thread or a parallel stream. Everything else asks it for a {@code map},
     * so the rules of the pool (ordered results, the settings of the language, the failure order) hold for all
     * parallel code of the generator, and no call site needs thread code of its own.
     */
    @Test
    void noMainSourceOutsideThePoolNamesAnExecutorAThreadOrAParallelStream() throws IOException {
        final Pattern forbidden = Pattern.compile("\\bExecutors\\b|\\bExecutorService\\b|\\bForkJoin\\w*\\b"
                + "|\\bThreadPoolExecutor\\b|\\bCompletableFuture\\b|\\bnew\\s+Thread\\s*\\(|\\bnew\\s+Timer\\s*\\("
                + "|\\.parallel\\s*\\(\\)|\\bparallelStream\\s*\\(|\\bThread\\.ofVirtual\\b|\\bThread\\.ofPlatform\\b"
                + "|\\bThread\\.startVirtualThread\\b");
        final List<String> found = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(Path.of("src", "main", "java"))) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".java")).sorted().collect(Collectors.toList())) {
                if (file.getFileName().toString().equals("GenerationPool.java")) {
                    continue;
                }
                final String code = withoutCommentsAndStrings(Files.readString(file));
                final var matcher = forbidden.matcher(code);
                while (matcher.find()) {
                    found.add(file + ": " + matcher.group());
                }
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        assertEquals(List.of(), found, "use GenerationPool.shared().map(...) instead");
    }

    @Test
    void theScanSeesAForbiddenCallAndIgnoresOneInAComment() {
        assertFalse(withoutCommentsAndStrings("a /* ForkJoinPool */ b").contains("ForkJoin"));
        assertEquals("a \n b", withoutCommentsAndStrings("a // new Thread(x)\n b"));
        assertEquals("x = \"\";", withoutCommentsAndStrings("x = \"Executors\";"));
        assertTrue(withoutCommentsAndStrings("list.parallelStream()").contains("parallelStream"));
    }

    private static String withoutCommentsAndStrings(String source) {
        return source.replaceAll("(?s)/\\*.*?\\*/", " ")
                .replaceAll("//[^\\n]*", "")
                .replaceAll("\"(\\\\.|[^\"\\\\\\n])*\"", "\"\"");
    }

    private static boolean await(CountDownLatch latch) {
        try {
            return latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @SuppressWarnings("unchecked")
    private static <E extends Throwable> RuntimeException sneaky(Throwable error) throws E {
        throw (E) error;
    }
}
