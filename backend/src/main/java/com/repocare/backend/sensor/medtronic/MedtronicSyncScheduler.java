package com.repocare.backend.sensor.medtronic;

import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.medtronic.MedtronicGlucoseService.RunOutcome;
import com.repocare.backend.sensor.medtronic.MedtronicGlucoseService.ScheduledRun;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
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
 * Server-owned Medtronic background sync. Runs inside Spring Boot, so it keeps syncing whether or not any Flutter app
 * is open — as long as this backend process (and the CareLink bridge) keep running.
 *
 * <p>Every tick claims at most {@code batchSize} DUE users ({@code nextSyncAt <= now}, oldest first) with one indexed
 * query, and runs them on a bounded pool of {@code concurrency} workers. Each user goes through
 * {@link MedtronicGlucoseService#runScheduled}, which takes the fenced per-user lease; so several backend instances,
 * or a manual sync, can never sync the same user at the same time. All scheduling state lives in Firestore, so a
 * restart resumes where it left off; the in-memory state here is only the overlap guard.
 *
 * <p>Never logs a CareLink token, username, or glucose value: only counts, outcomes and durations.
 */
public class MedtronicSyncScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedtronicSyncScheduler.class);
    static final String PROVIDER = MedtronicSessionCodec.PROVIDER;

    private final MedtronicGlucoseService glucoseService;
    private final ProviderConnectionRepository connectionRepository;
    private final MedtronicProperties.Scheduler settings;
    private final Clock clock;
    private final RandomGenerator random;
    private final ExecutorService workers;
    private final AtomicBoolean ticking = new AtomicBoolean();
    private ScheduledExecutorService timer;

    public MedtronicSyncScheduler(
            MedtronicGlucoseService glucoseService,
            ProviderConnectionRepository connectionRepository,
            MedtronicProperties.Scheduler settings,
            Clock clock,
            RandomGenerator random
    ) {
        this.glucoseService = glucoseService;
        this.connectionRepository = connectionRepository;
        this.settings = settings;
        this.clock = clock;
        this.random = random;
        AtomicInteger threads = new AtomicInteger();
        // Bounded: never more than one batch queued, so a slow CareLink cannot make work pile up in memory.
        this.workers = new ThreadPoolExecutor(settings.concurrency(), settings.concurrency(), 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(settings.batchSize()), runnable -> {
                    Thread thread = new Thread(runnable, "medtronic-sync-" + threads.incrementAndGet());
                    thread.setDaemon(true);
                    return thread;
                });
    }

    /** What one tick did. Counts only; safe to log. */
    public record TickSummary(boolean ran, int due, Map<RunOutcome, Integer> outcomes, int unfinished,
            Duration duration, String error) {
    }

    /** Starts the periodic tick, after a random initial delay so several instances do not tick in lockstep. */
    public synchronized void start() {
        if (timer != null) {
            return;
        }
        ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(1, runnable -> {
            Thread thread = new Thread(runnable, "medtronic-sync-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        executor.setRemoveOnCancelPolicy(true);
        long periodMillis = settings.tickInterval().toMillis();
        long initialDelay = (long) (periodMillis * random.nextDouble());
        // Fixed DELAY (not rate): the next tick is scheduled only after the previous one returned, so ticks of one
        // instance never overlap even when a batch is slow.
        executor.scheduleWithFixedDelay(this::safeTick, initialDelay, periodMillis, TimeUnit.MILLISECONDS);
        timer = executor;
        LOGGER.info("Medtronic background sync started: tick={} interval={} batch={} concurrency={} lease={}",
                settings.tickInterval(), settings.syncInterval(), settings.batchSize(), settings.concurrency(),
                settings.leaseDuration());
    }

    public synchronized void stop() {
        if (timer != null) {
            timer.shutdownNow();
            timer = null;
        }
        workers.shutdownNow();
        LOGGER.info("Medtronic background sync stopped");
    }

    private void safeTick() {
        try {
            tick();
        } catch (RuntimeException exception) {
            // Never let an exception cancel the periodic task.
            LOGGER.warn("Medtronic sync tick failed: {}", exception.getClass().getSimpleName());
        }
    }

    /** One scheduling pass. Public for deterministic tests; production calls it from the timer. */
    public TickSummary tick() {
        Instant started = clock.instant();
        Map<RunOutcome, Integer> outcomes = new EnumMap<>(RunOutcome.class);
        if (!ticking.compareAndSet(false, true)) {
            return new TickSummary(false, 0, outcomes, 0, Duration.ZERO, "OVERLAP");
        }
        try {
            List<String> due;
            try {
                due = connectionRepository.findDueSyncs(PROVIDER, started, settings.batchSize());
            } catch (RuntimeException exception) {
                // Typically the composite index (provider, status, nextSyncAt) is missing. No user is touched.
                LOGGER.warn("Medtronic sync tick could not query due users: {}", exception.getClass().getSimpleName());
                return new TickSummary(true, 0, outcomes, 0, Duration.between(started, clock.instant()),
                        "QUERY_FAILED");
            }
            List<CompletableFuture<ScheduledRun>> runs = new ArrayList<>(due.size());
            for (String uid : due) {
                try {
                    runs.add(CompletableFuture.supplyAsync(() -> glucoseService.runScheduled(uid), workers));
                } catch (RejectedExecutionException rejected) {
                    // Pool and queue full: the user stays due and is picked up by a later tick.
                    increment(outcomes, RunOutcome.SKIPPED_IN_PROGRESS);
                }
            }
            int unfinished = 0;
            long deadline = System.nanoTime() + settings.runBudget().toNanos();
            for (CompletableFuture<ScheduledRun> run : runs) {
                long remaining = deadline - System.nanoTime();
                try {
                    ScheduledRun result = run.get(Math.max(0, remaining), TimeUnit.NANOSECONDS);
                    increment(outcomes, result.outcome());
                } catch (TimeoutException timeout) {
                    // Still running past the budget: its lease keeps it exclusive; the tick just stops waiting.
                    unfinished++;
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    unfinished++;
                    break;
                } catch (Exception failed) {
                    increment(outcomes, RunOutcome.FAILED);
                }
            }
            TickSummary summary = new TickSummary(true, due.size(), Map.copyOf(outcomes), unfinished,
                    Duration.between(started, clock.instant()), null);
            if (!due.isEmpty()) {
                LOGGER.info("Medtronic sync tick: due={} outcomes={} unfinished={}", due.size(), outcomes, unfinished);
            }
            return summary;
        } finally {
            ticking.set(false);
        }
    }

    private static void increment(Map<RunOutcome, Integer> outcomes, RunOutcome outcome) {
        outcomes.merge(outcome, 1, Integer::sum);
    }
}
