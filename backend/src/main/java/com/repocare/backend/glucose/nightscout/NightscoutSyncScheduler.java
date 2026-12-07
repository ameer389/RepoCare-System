package com.repocare.backend.glucose.nightscout;

import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.glucose.nightscout.NightscoutSyncService.RunOutcome;
import com.repocare.backend.glucose.nightscout.NightscoutSyncService.Trigger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-owned Nightscout background synchronization. Runs inside the backend process, so it keeps synchronizing
 * whether or not the app is open, as long as the backend and Nightscout are available. It does not promise real-time
 * delivery: readings arrive on the next tick after Nightscout has them.
 *
 * <p>Every tick looks up at most {@code batchSize} due users ({@code nextSyncAt <= now}, oldest first; one indexed
 * query) and runs them on a bounded pool. Each run takes the fenced per-user lease, so several instances, a manual
 * Sync Now and the scheduler can never synchronize one user at the same time. All state is in Firestore; a restart
 * resumes where it stopped. Logs counts and outcomes only.
 */
public class NightscoutSyncScheduler implements AutoCloseable {

    private static final Logger LOGGER = LoggerFactory.getLogger(NightscoutSyncScheduler.class);

    private final NightscoutSyncService syncService;
    private final ProviderConnectionRepository connections;
    private final BoundedCalls bounded;
    private final NightscoutProperties properties;
    private final Clock clock;
    private final RandomGenerator random;
    private final ThreadPoolExecutor workers;
    private final AtomicBoolean ticking = new AtomicBoolean();
    private ScheduledThreadPoolExecutor timer;

    public record TickSummary(boolean ran, int due, Map<RunOutcome, Integer> outcomes, int unfinished, String error) {
    }

    public NightscoutSyncScheduler(NightscoutSyncService syncService, ProviderConnectionRepository connections,
            BoundedCalls bounded, NightscoutProperties properties, Clock clock, RandomGenerator random) {
        this.syncService = syncService;
        this.connections = connections;
        this.bounded = bounded;
        this.properties = properties;
        this.clock = clock;
        this.random = random;
        int concurrency = properties.scheduler().concurrency();
        AtomicInteger threads = new AtomicInteger();
        // Bounded: at most one batch queued, so a slow upstream can never make work pile up in memory.
        this.workers = new ThreadPoolExecutor(concurrency, concurrency, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(properties.scheduler().batchSize()), runnable -> {
                    Thread thread = new Thread(runnable, "nightscout-sync-" + threads.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
    }

    /** Starts the periodic tick after a random initial delay, so instances do not tick in lockstep. */
    public synchronized void start() {
        if (timer != null) {
            return;
        }
        timer = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "nightscout-sync-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        timer.setRemoveOnCancelPolicy(true);
        long period = properties.scheduler().tickInterval().toMillis();
        // Fixed delay: the next tick starts only after the previous returned, so ticks never overlap.
        timer.scheduleWithFixedDelay(this::safeTick, (long) (period * random.nextDouble()), period,
                TimeUnit.MILLISECONDS);
        LOGGER.info("Nightscout background sync started: tick={} interval={} batch={} concurrency={}",
                properties.scheduler().tickInterval(), properties.syncInterval(), properties.scheduler().batchSize(),
                properties.scheduler().concurrency());
    }

    /** Runs one user's initial synchronization in the background (after connecting). Never blocks the caller. */
    public void startInitialSync(String uid) {
        try {
            workers.execute(() -> syncService.runScheduled(uid, Trigger.INITIAL));
        } catch (RejectedExecutionException busy) {
            // The connection is already due (nextSyncAt = now): a later tick or Sync Now picks it up.
            LOGGER.info("Nightscout initial sync deferred: workers busy");
        }
    }

    @Override
    public synchronized void close() {
        if (timer != null) {
            timer.shutdownNow();
            timer = null;
        }
        workers.shutdownNow();
    }

    private void safeTick() {
        try {
            tick();
        } catch (RuntimeException failure) {
            LOGGER.warn("Nightscout sync tick failed: {}", failure.getClass().getSimpleName());
        }
    }

    /** One scheduling pass; public for deterministic tests. */
    public TickSummary tick() {
        Map<RunOutcome, Integer> outcomes = new EnumMap<>(RunOutcome.class);
        if (!ticking.compareAndSet(false, true)) {
            return new TickSummary(false, 0, outcomes, 0, "OVERLAP");
        }
        try {
            Instant now = clock.instant();
            List<String> due;
            try {
                due = bounded.call(() -> connections.findDueSyncs(NightscoutSyncService.PROVIDER, now,
                        properties.scheduler().batchSize()));
            } catch (RuntimeException failure) {
                // Typically the composite index (provider, status, nextSyncAt) is missing. No user is touched.
                LOGGER.warn("Nightscout sync tick could not query due users: {}", failure.getClass().getSimpleName());
                return new TickSummary(true, 0, outcomes, 0, "QUERY_FAILED");
            }
            List<CompletableFuture<RunOutcome>> runs = new ArrayList<>(due.size());
            for (String uid : due) {
                try {
                    runs.add(CompletableFuture.supplyAsync(() -> syncService.runScheduled(uid, Trigger.SCHEDULED),
                            workers));
                } catch (RejectedExecutionException full) {
                    outcomes.merge(RunOutcome.SKIPPED_IN_PROGRESS, 1, Integer::sum);
                }
            }
            int unfinished = 0;
            long deadline = System.nanoTime() + properties.scheduledRunBudget().plus(Duration.ofSeconds(30)).toNanos();
            for (CompletableFuture<RunOutcome> run : runs) {
                try {
                    RunOutcome outcome = run.get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                    outcomes.merge(outcome, 1, Integer::sum);
                } catch (TimeoutException stillRunning) {
                    unfinished++;                // its lease keeps it exclusive; the tick just stops waiting
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    unfinished++;
                    break;
                } catch (Exception failed) {
                    outcomes.merge(RunOutcome.STORAGE_FAILED, 1, Integer::sum);
                }
            }
            if (!due.isEmpty()) {
                LOGGER.info("Nightscout sync tick: due={} outcomes={} unfinished={}", due.size(), outcomes, unfinished);
            }
            return new TickSummary(true, due.size(), Map.copyOf(outcomes), unfinished, null);
        } finally {
            ticking.set(false);
        }
    }
}
