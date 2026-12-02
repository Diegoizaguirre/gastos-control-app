package com.controlgastos.argon.presentation;

import android.os.Handler;
import android.os.Looper;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lifecycle-aware background task dispatcher (Phase 6 — P1).
 *
 * Guarantees:
 * - Heavy SQLite queries, analytics, backup KDF/AES-GCM, and CSV serialization run off the UI thread.
 * - Writes execute sequentially on a dedicated single-thread executor to preserve ordering and prevent race conditions.
 * - Per-key generation tokens automatically discard obsolete read results on tab switch, rapid typing, or Activity destruction.
 * - Optional mutation lock prevents duplicate writes from double-taps.
 */
public final class AsyncTaskDispatcher {

    public interface Callback<T> {
        void onSuccess(T result);
        void onError(Exception error);
    }

    private final ExecutorService readExecutor;
    private final ExecutorService writeExecutor;
    private final Handler mainHandler;
    private final AtomicBoolean destroyed = new AtomicBoolean(false);
    private final ConcurrentHashMap<String, AtomicLong> keyGenerations = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicBoolean> inFlightActions = new ConcurrentHashMap<>();

    public AsyncTaskDispatcher() {
        this.readExecutor = Executors.newFixedThreadPool(2, new NamedThreadFactory("argon-io-read"));
        this.writeExecutor = Executors.newSingleThreadExecutor(new NamedThreadFactory("argon-io-write"));
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    private AtomicLong generationFor(String key) {
        AtomicLong gen = keyGenerations.get(key);
        if (gen == null) {
            AtomicLong created = new AtomicLong(0L);
            AtomicLong existing = keyGenerations.putIfAbsent(key, created);
            gen = existing != null ? existing : created;
        }
        return gen;
    }

    /**
     * Cancels/invalidates any pending read result associated with the given key
     * (e.g., when leaving a tab or changing a filter).
     */
    public void cancelPending(String key) {
        if (key == null) return;
        generationFor(key).incrementAndGet();
    }

    /**
     * Runs a read/compute task on the background read pool. If a newer task with the same key
     * is submitted or {@link #shutdown()} is called before completion, the obsolete result is silently discarded.
     */
    public <T> void submitLatestRead(final String key, final Callable<T> task, final Callback<T> callback) {
        if (destroyed.get() || task == null) return;
        final String safeKey = key != null ? key : "default";
        final AtomicLong genCounter = generationFor(safeKey);
        final long myGen = genCounter.incrementAndGet();

        try {
            readExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    if (destroyed.get() || genCounter.get() != myGen) return;
                    try {
                        final T result = task.call();
                        if (destroyed.get() || genCounter.get() != myGen) return;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed.get() || genCounter.get() != myGen) return;
                                if (callback != null) callback.onSuccess(result);
                            }
                        });
                    } catch (final Exception e) {
                        if (destroyed.get() || genCounter.get() != myGen) return;
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                if (destroyed.get() || genCounter.get() != myGen) return;
                                if (callback != null) callback.onError(e);
                            }
                        });
                    }
                }
            });
        } catch (Exception ignored) {
            // Executor already shut down during Activity teardown
        }
    }

    /**
     * Runs a serialized write or cryptographic/export operation on the dedicated write thread.
     * Prevents double-tap duplication while an action with the same actionKey is still in progress.
     *
     * @return true if scheduled, false if already in flight (double-tap ignored) or destroyed.
     */
    public <T> boolean submitSerializedAction(final String actionKey, final Callable<T> task, final Callback<T> callback) {
        if (destroyed.get() || task == null) return false;
        final String safeKey = actionKey != null ? actionKey : "write";
        AtomicBoolean flag = inFlightActions.get(safeKey);
        if (flag == null) {
            AtomicBoolean created = new AtomicBoolean(false);
            AtomicBoolean existing = inFlightActions.putIfAbsent(safeKey, created);
            flag = existing != null ? existing : created;
        }
        if (!flag.compareAndSet(false, true)) {
            return false; // Duplicate tap ignored while operation is still running
        }
        final AtomicBoolean lockFlag = flag;
        try {
            writeExecutor.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        final T result = task.call();
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                lockFlag.set(false);
                                if (!destroyed.get() && callback != null) {
                                    callback.onSuccess(result);
                                }
                            }
                        });
                    } catch (final Exception e) {
                        mainHandler.post(new Runnable() {
                            @Override
                            public void run() {
                                lockFlag.set(false);
                                if (!destroyed.get() && callback != null) {
                                    callback.onError(e);
                                }
                            }
                        });
                    }
                }
            });
            return true;
        } catch (Exception e) {
            lockFlag.set(false);
            return false;
        }
    }

    public void postDelayedMain(Runnable r, long delayMs) {
        if (destroyed.get() || r == null) return;
        mainHandler.postDelayed(r, delayMs);
    }

    public void removeMainCallbacks(Runnable r) {
        if (r != null) mainHandler.removeCallbacks(r);
    }

    /**
     * Marks dispatcher destroyed, discards all pending UI callbacks, and shuts down pools cleanly.
     */
    public void shutdown() {
        if (destroyed.compareAndSet(false, true)) {
            for (Map.Entry<String, AtomicLong> e : keyGenerations.entrySet()) {
                e.getValue().incrementAndGet();
            }
            mainHandler.removeCallbacksAndMessages(null);
            readExecutor.shutdownNow();
            writeExecutor.shutdown();
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {
        private final String prefix;
        private final AtomicLong seq = new AtomicLong(1L);

        NamedThreadFactory(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, prefix + "-" + seq.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    }
}
