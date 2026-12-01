package com.repocare.backend.glucose.nightscout;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.FirestoreTimeoutException;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Gives Firestore calls of the shared {@code providerConnections} repository (connection reads, leases, completion) a
 * deadline WITHOUT modifying that shared repository: the call runs on a small bounded pool and the caller stops
 * waiting after {@code timeout}. A call that is still stuck keeps one pool thread until Firestore gives up; the pool is
 * bounded, so stuck calls can never pile up. Only lease and compare-and-set calls are routed here, so a call that
 * completes remotely after the local timeout is safe: the lease expires or the next attempt re-reads the state.
 */
public class BoundedCalls implements AutoCloseable {

    private final ThreadPoolExecutor executor;
    private final Duration timeout;

    public BoundedCalls(Duration timeout, int threads) {
        this.timeout = timeout;
        AtomicInteger count = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(threads, threads, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(64),
                runnable -> {
                    Thread thread = new Thread(runnable, "nightscout-firestore-" + count.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
        this.executor.allowCoreThreadTimeOut(true);
    }

    /**
     * @throws FirestoreTimeoutException when the call does not finish in time
     * @throws FirestorePersistenceException when the pool is saturated by stuck calls
     */
    public <T> T call(Supplier<T> call) {
        Future<T> future;
        try {
            future = executor.submit(call::get);
        } catch (RejectedExecutionException saturated) {
            throw new FirestorePersistenceException("Firestore calls are saturated.");
        }
        try {
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException stalled) {
            future.cancel(true);
            throw new FirestoreTimeoutException("Timed out: provider connection call.", stalled);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            throw new FirestorePersistenceException("Interrupted: provider connection call.", interrupted);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new FirestorePersistenceException("Provider connection call failed.", failed.getCause());
        }
    }

    public void run(Runnable call) {
        call(() -> {
            call.run();
            return null;
        });
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
