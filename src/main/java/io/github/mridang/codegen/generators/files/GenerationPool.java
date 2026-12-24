package io.github.mridang.codegen.generators.files;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javax.annotation.Nullable;
import org.openapitools.codegen.config.GlobalSettings;

/**
 * The one pool of the generator, and the only class that names an executor, a thread or a parallel stream.
 * Everything else that runs in parallel calls {@link #map} or {@link #mapSettled} with a list and a function, and
 * works on the list it gets back, in list order.
 *
 * <p>The pool is a {@link ForkJoinPool} with one worker per available processor (see {@link GenerationThreads}).
 * Every call runs a parallel stream inside it, so calls nest: a worker that waits for the units it started runs
 * other units meanwhile, and no worker sleeps while work is left. That stays true only while a unit never waits on
 * something outside the pool; a unit that must (a container, a semaphore) wraps that part in {@link #blocking}.
 *
 * <p>The upstream {@code GlobalSettings} belong to the thread that set them. A worker serves many languages, so
 * each unit runs with the settings and the {@link Scope} of the thread that started it: the worker saves its own,
 * installs the caller's, runs the unit, and puts its own back. {@link #isolated} starts a language with fresh
 * settings and a fresh scope.
 *
 * <p>The order of the result is the order of the input. A unit never throws out of the stream: its failure is
 * caught and kept, every unit is complete before the call returns, and {@link #map} then throws the failure of the
 * first failing element in list order, the one a serial run reaches first. A unit that starts after an earlier
 * element failed is skipped, and the scope is marked as cancelled for the units that look.
 */
public final class GenerationPool {

    /** The prefix of the name of every worker thread. */
    public static final String THREAD_PREFIX = "codegen-";

    private static final String MAIN = "main";

    private static final String PROBE_KEY = "codegen.pool.probe";

    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private static final ThreadLocal<Properties> SETTINGS = settingsHolder();

    private static final AtomicInteger POOLS = new AtomicInteger();

    private static final class Shared {
        static final GenerationPool POOL = new GenerationPool(GenerationThreads.resolve(null));
    }

    /** The pool a serial scope sees. Its scope runs every unit on the calling thread, so it never starts a worker. */
    private static final class Serial {
        static final GenerationPool POOL = new GenerationPool(1, false);
    }

    private final ForkJoinPool pool;

    private GenerationPool(int threads) {
        this(threads, true);
    }

    private GenerationPool(int threads, boolean checked) {
        final int number = POOLS.incrementAndGet();
        final AtomicInteger workers = new AtomicInteger();
        this.pool = new ForkJoinPool(threads, p -> new Worker(p, THREAD_PREFIX + number + "-" + workers.incrementAndGet()),
                null, false);
        if (checked) {
            selfCheck();
        }
    }

    /**
     * Returns the pool of the JVM, made on first use with one worker per processor, or as many as the
     * {@code codegen.threads} property says. Inside {@link #withThreads} it is the pool of that call instead.
     *
     * @return the shared pool
     */
    public static GenerationPool shared() {
        final Scope scope = CURRENT.get();
        if (scope != null && scope.serial) {
            return Serial.POOL;
        }
        final GenerationPool own = scope == null ? null : scope.pool;
        return own == null ? Shared.POOL : own;
    }

    /**
     * Makes a pool of its own, for a test or an embedder that needs a size other than the shared one. It must be
     * stopped with {@link #shutdown()}.
     *
     * @param threads the number of workers, 1 or more
     * @return a new pool
     */
    public static GenerationPool create(int threads) {
        if (threads < 1) {
            throw new IllegalArgumentException("threads must be 1 or more, not " + threads);
        }
        return new GenerationPool(threads);
    }

    /** Stops the workers of a pool made by {@link #create}. */
    public void shutdown() {
        pool.shutdown();
    }

    /**
     * The number of workers the pool aims to keep running.
     *
     * @return the parallelism
     */
    public int parallelism() {
        return pool.getParallelism();
    }

    /**
     * Runs a function over a list, in the pool, and returns the results in list order. When an element fails, the
     * call throws the failure of the first failing element in list order after every element that started has
     * ended, and the elements after it that had not started are skipped.
     *
     * @param items the elements; the list is only read
     * @param function a function of one element that returns its result and writes no shared state
     * @param <T> the element type
     * @param <R> the result type
     * @return the results, in the order of {@code items}
     * @throws CancellationException when the scope of the caller was cancelled before the call
     */
    @SuppressFBWarnings(
            value = "THROWS_METHOD_THROWS_RUNTIMEEXCEPTION",
            justification = "A failed unit is rethrown to the caller as the exception a serial run would have thrown")
    public <T, R> List<R> map(List<T> items, Function<? super T, ? extends R> function) {
        final Scope scope = currentScope();
        if (scope.isCancelled()) {
            throw new CancellationException("The scope " + scope.name() + " was cancelled");
        }
        final List<Outcome<R>> outcomes = run(items, function, scope, true);
        for (Outcome<R> outcome : outcomes) {
            final Throwable error = outcome.error();
            if (error != null && !outcome.skipped()) {
                throw rethrow(error);
            }
        }
        final List<R> results = new ArrayList<>(outcomes.size());
        for (Outcome<R> outcome : outcomes) {
            results.add(outcome.value());
        }
        return results;
    }

    /**
     * Runs a function over a list, in the pool, and returns one outcome per element, in list order. It never
     * throws for a failing element and never skips one, so each element ends with a value or its own failure.
     *
     * @param items the elements; the list is only read
     * @param function a function of one element
     * @param <T> the element type
     * @param <R> the result type
     * @return one outcome per element, in the order of {@code items}
     */
    public <T, R> List<Outcome<R>> mapSettled(List<T> items, Function<? super T, ? extends R> function) {
        return run(items, function, currentScope(), false);
    }

    /**
     * Like {@link #mapSettled}, but at most {@code limit} elements are started and not yet ended at any time. The pool
     * runs units of one call inside other units, and a worker that waits for its own units picks up any unit that
     * waits in the pool, so a plain {@link #mapSettled} over twelve large jobs starts all twelve and they all hold
     * their data at the same time. Here the next element is handed to the pool only when an earlier one ended, so
     * the others cannot be picked up early. The results stay in the order of the input.
     *
     * @param items the elements; the list is only read
     * @param limit how many elements may be under way together, 1 or more
     * @param function a function of one element
     * @param <T> the element type
     * @param <R> the result type
     * @return one outcome per element, in the order of {@code items}
     */
    public <T, R> List<Outcome<R>> mapSettledAtMost(List<T> items, int limit,
            Function<? super T, ? extends R> function) {
        if (limit < 1) {
            throw new IllegalArgumentException("limit must be 1 or more, not " + limit);
        }
        final Scope scope = currentScope();
        if (limit >= items.size() || scope.serial) {
            return run(items, function, scope, false);
        }
        final Properties settings = SETTINGS.get();
        final AtomicInteger noFailure = new AtomicInteger(Integer.MAX_VALUE);
        final Semaphore gate = new Semaphore(limit);
        final List<ForkJoinTask<Outcome<R>>> tasks = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            final int index = i;
            blocking(() -> {
                gate.acquireUninterruptibly();
                return null;
            });
            tasks.add(pool.submit(() -> {
                try {
                    return unit(items.get(index), index, function, scope, settings, noFailure, false);
                } finally {
                    gate.release();
                }
            }));
        }
        final List<Outcome<R>> outcomes = new ArrayList<>(items.size());
        for (ForkJoinTask<Outcome<R>> task : tasks) {
            outcomes.add(task.join());
        }
        return Collections.unmodifiableList(outcomes);
    }

    /**
     * Starts a call on the pool and returns at once, so the caller goes on with work that does not touch what the
     * call reads. The call runs with the settings and the scope of the caller.
     *
     * @param action the call
     * @param <T> the result type
     * @return waits for the call, then gives its result or throws its failure
     */
    public <T> Supplier<T> start(Supplier<T> action) {
        final Scope scope = currentScope();
        final Properties settings = SETTINGS.get();
        final AtomicInteger noFailure = new AtomicInteger(Integer.MAX_VALUE);
        final Supplier<Outcome<T>> call = () -> unit(action, 0, Supplier::get, scope, settings, noFailure, false);
        final Supplier<Outcome<T>> ended;
        if (scope.serial) {
            final Outcome<T> now = call.get();
            ended = () -> now;
        } else {
            final ForkJoinTask<Outcome<T>> task = pool.submit(call::get);
            ended = task::join;
        }
        return () -> resultOf(ended.get());
    }

    /** The result of a call that ended, or its failure, thrown. */
    @SuppressFBWarnings(
            value = "THROWS_METHOD_THROWS_RUNTIMEEXCEPTION",
            justification = "A failed call is rethrown to the caller as the exception a serial run would have thrown")
    private static <T> T resultOf(Outcome<T> outcome) {
        final Throwable error = outcome.error();
        if (error != null) {
            throw rethrow(error);
        }
        return outcome.result();
    }

    /**
     * Runs a call that waits on something outside the pool, such as a process or a semaphore, so that the pool
     * starts a spare worker for the time and the cores stay busy. On a thread that is not a worker the call runs
     * as it is.
     *
     * @param action the call
     * @param <T> the result type
     * @return what the call returned
     */
    public static <T> T blocking(Supplier<T> action) {
        if (!(Thread.currentThread() instanceof Worker)) {
            return action.get();
        }
        final Blocker<T> blocker = new Blocker<>(action);
        try {
            ForkJoinPool.managedBlock(blocker);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting", e);
        }
        return blocker.result();
    }

    /**
     * Runs a call as one language: with {@code GlobalSettings} that start from the system properties and a scope
     * of its own, a name and a cancel flag. The settings and the scope of the thread are put back when the call
     * ends, so a worker that was serving another language carries on with that one.
     *
     * @param name the name of the language, for logs and failures
     * @param action the call
     * @param <T> the result type
     * @return what the call returned
     */
    public static <T> T isolated(String name, Supplier<T> action) {
        final Properties savedSettings = SETTINGS.get();
        final Scope savedScope = CURRENT.get();
        SETTINGS.remove();
        CURRENT.set(new Scope(name));
        try {
            return action.get();
        } finally {
            SETTINGS.set(savedSettings);
            restore(savedScope);
        }
    }

    /**
     * Runs a call as one that asked for one thread: every list it hands to a pool, and every call it starts, runs
     * on the calling thread, one after another in list order. The result is the reference a run on several
     * threads must equal. Other runs in the JVM are not affected.
     *
     * @param action the call
     * @param <T> the result type
     * @return what the call returned
     */
    public static <T> T serially(Supplier<T> action) {
        final Scope saved = CURRENT.get();
        CURRENT.set(new Scope(saved == null ? MAIN : saved.name(), true));
        try {
            return action.get();
        } finally {
            restore(saved);
        }
    }

    /**
     * Runs a call on at most the given number of threads. One thread is {@link #serially}. A count the shared pool
     * already has runs on the shared pool. Any other count runs on a pool of its own, which serves every stage of
     * the call and is stopped when the call ends. Other runs in the JVM are not affected.
     *
     * @param threads the number of threads, 1 or more
     * @param action the call
     * @param <T> the result type
     * @return what the call returned
     */
    public static <T> T withThreads(int threads, Supplier<T> action) {
        if (threads < 1) {
            throw new IllegalArgumentException("threads must be 1 or more, not " + threads);
        }
        if (threads == 1) {
            return serially(action);
        }
        if (threads == Shared.POOL.parallelism()) {
            return action.get();
        }
        final GenerationPool own = new GenerationPool(threads);
        final Scope saved = CURRENT.get();
        CURRENT.set(new Scope(saved == null ? MAIN : saved.name(), false, own));
        try {
            return action.get();
        } finally {
            restore(saved);
            own.shutdown();
        }
    }

    /**
     * The scope of the calling thread: the language it runs for, or the default scope on a thread that runs for
     * none.
     *
     * @return the scope; a thread that runs for no language gets a new, uncancelled scope on every call, so a
     *     failure there never cancels the next call
     */
    public static Scope currentScope() {
        final Scope scope = CURRENT.get();
        return scope == null ? new Scope(MAIN) : scope;
    }

    private <T, R> List<Outcome<R>> run(List<T> items, Function<? super T, ? extends R> function, Scope scope,
            boolean cancelling) {
        if (items.isEmpty()) {
            return Collections.emptyList();
        }
        final Properties settings = SETTINGS.get();
        final AtomicInteger firstFailure = new AtomicInteger(Integer.MAX_VALUE);
        if (scope.serial) {
            final List<Outcome<R>> outcomes = new ArrayList<>(items.size());
            for (int i = 0; i < items.size(); i++) {
                outcomes.add(unit(items.get(i), i, function, scope, settings, firstFailure, cancelling));
            }
            return Collections.unmodifiableList(outcomes);
        }
        final Supplier<List<Outcome<R>>> stream = () -> IntStream.range(0, items.size())
                .parallel()
                .<Outcome<R>>mapToObj(index -> unit(items.get(index), index, function, scope, settings, firstFailure, cancelling))
                .collect(Collectors.toList());
        return onPool(stream);
    }

    private <T, R> Outcome<R> unit(T item, int index, Function<? super T, ? extends R> function, Scope scope,
            Properties settings, AtomicInteger firstFailure, boolean cancelling) {
        if (cancelling && firstFailure.get() < index) {
            return Outcome.skip();
        }
        final Properties savedSettings = SETTINGS.get();
        final Scope savedScope = CURRENT.get();
        SETTINGS.set(settings);
        CURRENT.set(scope);
        try {
            return Outcome.<R>of(function.apply(item));
        } catch (Throwable e) {
            if (cancelling) {
                firstFailure.accumulateAndGet(index, Math::min);
                scope.cancel();
            }
            return Outcome.failure(e);
        } finally {
            SETTINGS.set(savedSettings);
            restore(savedScope);
        }
    }

    private <V> V onPool(Supplier<V> task) {
        final Thread thread = Thread.currentThread();
        if (thread instanceof Worker worker && worker.getPool() == pool) {
            return task.get();
        }
        return pool.submit(task::get).join();
    }

    private static void restore(@Nullable Scope saved) {
        if (saved == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(saved);
        }
    }

    private static RuntimeException rethrow(Throwable error) {
        if (error instanceof Error fatal) {
            throw fatal;
        }
        if (error instanceof RuntimeException runtimeException) {
            return runtimeException;
        }
        return new IllegalStateException(error.getMessage(), error);
    }

    /**
     * Proves at start that a value set in the settings of the calling thread is the value a worker reads, and that
     * the worker's own settings come back after the unit. It fails the start when the upstream field is not the
     * thread local this class installs, which a change of the upstream version could cause.
     */
    private void selfCheck() {
        final Properties saved = SETTINGS.get();
        final Properties probe = new Properties();
        SETTINGS.set(probe);
        try {
            GlobalSettings.setProperty(PROBE_KEY, "caller");
            if (!"caller".equals(probe.getProperty(PROBE_KEY))) {
                throw new IllegalStateException(
                        "GlobalSettings no longer keeps its values in the field this pool installs; the upstream"
                                + " class changed");
            }
            final List<Outcome<String>> seen = run(List.of(0, 1, 2, 3), i -> GlobalSettings.getProperty(PROBE_KEY),
                    new Scope(MAIN), false);
            for (Outcome<String> outcome : seen) {
                if (!"caller".equals(outcome.value())) {
                    throw new IllegalStateException("A pool worker did not see the settings of its caller");
                }
            }
        } finally {
            SETTINGS.set(saved);
        }
    }

    /** Reaches the thread local in which upstream keeps the settings of a thread. */
    @SuppressWarnings("unchecked")
    private static ThreadLocal<Properties> settingsHolder() {
        try {
            final Field field = GlobalSettings.class.getDeclaredField("properties");
            field.setAccessible(true);
            return (ThreadLocal<Properties>) field.get(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalStateException("Cannot reach the settings of the upstream GlobalSettings", e);
        }
    }

    /** What a language, or a group of units, runs under: a name for logs and a flag that says it was cancelled. */
    public static final class Scope {

        private final String name;

        private final AtomicBoolean cancelled = new AtomicBoolean();

        /** Whether the units run on the thread that asks for them, see {@link GenerationPool#serially}. */
        private final boolean serial;

        /** The pool of a call that asked for its own size, see {@link GenerationPool#withThreads}; else null. */
        @Nullable private final GenerationPool pool;

        private Scope(String name) {
            this(name, false, null);
        }

        private Scope(String name, boolean serial) {
            this(name, serial, null);
        }

        private Scope(String name, boolean serial, @Nullable GenerationPool pool) {
            this.name = name;
            this.serial = serial;
            this.pool = pool;
        }

        /**
         * The name of the scope.
         *
         * @return the language, or {@code main}
         */
        public String name() {
            return name;
        }

        /**
         * Whether a unit of this scope failed, so the units that have not started need not.
         *
         * @return true once any unit failed
         */
        public boolean isCancelled() {
            return cancelled.get();
        }

        private void cancel() {
            cancelled.set(true);
        }
    }

    /**
     * The end of one element: a value, or the failure that stopped it, or a skip.
     *
     * @param <R> the type of the value
     */
    public static final class Outcome<R> {

        @Nullable private final R value;

        @Nullable private final Throwable error;

        private final boolean skipped;

        private Outcome(@Nullable R value, @Nullable Throwable error, boolean skipped) {
            this.value = value;
            this.error = error;
            this.skipped = skipped;
        }

        private static <R> Outcome<R> of(@Nullable R value) {
            return new Outcome<>(value, null, false);
        }

        private static <R> Outcome<R> failure(Throwable error) {
            return new Outcome<>(null, error, false);
        }

        private static <R> Outcome<R> skip() {
            return new Outcome<>(null, new CancellationException("Skipped after an earlier element failed"), true);
        }

        /**
         * The value of an element that ended without a failure.
         *
         * @return the value, null for a failure or a skip
         */
        @Nullable public R value() {
            return value;
        }

        /** The value of a call that did not fail, which is whatever its own type allows, null included. */
        @SuppressWarnings("NullAway")
        private R result() {
            return value;
        }

        /**
         * The failure of an element.
         *
         * @return the failure, null for a value
         */
        @SuppressFBWarnings(value = "EI_EXPOSE_REP", justification = "The outcome exists to hand the failure to the caller")
        @Nullable public Throwable error() {
            return error;
        }

        /**
         * Whether the element failed or was skipped.
         *
         * @return true when there is no value
         */
        public boolean failed() {
            return error != null;
        }

        /**
         * Whether the element never ran because an earlier element failed.
         *
         * @return true for a skip
         */
        public boolean skipped() {
            return skipped;
        }
    }

    /** A worker thread of the pool: it has its own settings and the name of the pool. */
    private static final class Worker extends ForkJoinWorkerThread {

        Worker(ForkJoinPool pool, String name) {
            super(pool);
            setName(name);
            setDaemon(true);
        }

        @Override
        protected void onStart() {
            super.onStart();
            GlobalSettings.reset();
        }
    }

    private static final class Blocker<T> implements ForkJoinPool.ManagedBlocker {

        private final Supplier<T> action;

        private final AtomicReference<T> result = new AtomicReference<>();

        private volatile boolean done;

        Blocker(Supplier<T> action) {
            this.action = action;
        }

        /** The result of the action, which is whatever the caller's own type allows, null included. */
        @SuppressWarnings("NullAway")
        T result() {
            return result.get();
        }

        @Override
        public boolean block() {
            result.set(action.get());
            done = true;
            return true;
        }

        @Override
        public boolean isReleasable() {
            return done;
        }
    }
}
