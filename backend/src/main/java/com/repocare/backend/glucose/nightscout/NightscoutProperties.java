package com.repocare.backend.glucose.nightscout;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Nightscout integration settings ({@code repocare.nightscout.*}). Every value has a safe default; only the feature
 * flag and the credential encryption keys must be set to use the feature.
 *
 * @param enabled             registers the endpoints and services; off by default
 * @param trustedHostSuffixes site hosts RepoCare may contact: a host matches a suffix exactly or as a subdomain.
 *                            Default: {@code nightscoutpro.com} (Nightscout Pro hosted sites)
 * @param tokenKeys           {@code keyId:base64Key[,…]} AES-256 keys for the stored access key (separate from
 *                            Google Health's)
 * @param tokenActiveKeyId    key id used for new values
 * @param connectTimeout      upstream connect timeout
 * @param readTimeout         upstream response timeout
 * @param maxResponseBytes    upstream responses larger than this are refused
 * @param pageSize            records per history request (Nightscout's default maximum is 1000)
 * @param maxPagesPerRun      history requests per collection per run; beyond it the checkpoint holds
 * @param initialHistory      how far back the first synchronization asks for (upstream may have less)
 * @param overlap             each incremental request starts this far before the checkpoint (late uploads)
 * @param deepLookback        overlap of the periodic deep reconciliation
 * @param deepEvery           every n-th checkpoint version uses {@code deepLookback}
 * @param syncInterval        background synchronization period per user
 * @param manualSyncMinInterval minimum time between two attempts started by a user
 * @param leaseDuration       sync lease lifetime; renewed between pages
 * @param manualRunBudget     time budget of a Sync Now request
 * @param scheduledRunBudget  time budget of a background run
 * @param maxBackoff          upper bound of the retry backoff after failures
 * @param staleAfter          a newest reading older than this is reported as stale
 * @param firestoreCallTimeout deadline of connection and lease calls made by the integration
 * @param maxRunDuration      hard limit of one run, paging AND ingestion; beyond it the run stops (checkpoint held)
 * @param scheduler           background scheduler settings
 */
@ConfigurationProperties(prefix = "repocare.nightscout")
public record NightscoutProperties(
        boolean enabled,
        List<String> trustedHostSuffixes,
        String tokenKeys,
        String tokenActiveKeyId,
        Duration connectTimeout,
        Duration readTimeout,
        Long maxResponseBytes,
        Integer pageSize,
        Integer maxPagesPerRun,
        Duration initialHistory,
        Duration overlap,
        Duration deepLookback,
        Integer deepEvery,
        Duration syncInterval,
        Duration manualSyncMinInterval,
        Duration leaseDuration,
        Duration manualRunBudget,
        Duration scheduledRunBudget,
        Duration maxBackoff,
        Duration staleAfter,
        Duration firestoreCallTimeout,
        Duration maxRunDuration,
        Scheduler scheduler
) {

    /**
     * @param enabled      runs background synchronization in this process; off by default
     * @param tickInterval how often due users are looked up
     * @param batchSize    due users claimed per tick
     * @param concurrency  users synchronized in parallel
     */
    public record Scheduler(boolean enabled, Duration tickInterval, Integer batchSize, Integer concurrency) {

        public Scheduler {
            tickInterval = tickInterval == null ? Duration.ofSeconds(60) : tickInterval;
            batchSize = batchSize == null ? 25 : batchSize;
            concurrency = concurrency == null ? 4 : concurrency;
        }
    }

    public NightscoutProperties {
        trustedHostSuffixes = normalizeSuffixes(trustedHostSuffixes == null ? List.of("nightscoutpro.com")
                : trustedHostSuffixes);
        connectTimeout = orDefault(connectTimeout, Duration.ofSeconds(5));
        readTimeout = orDefault(readTimeout, Duration.ofSeconds(15));
        maxResponseBytes = maxResponseBytes == null ? 4L * 1024 * 1024 : maxResponseBytes;
        pageSize = pageSize == null ? 500 : pageSize;
        maxPagesPerRun = maxPagesPerRun == null ? 40 : maxPagesPerRun;
        initialHistory = orDefault(initialHistory, Duration.ofDays(30));
        overlap = orDefault(overlap, Duration.ofMinutes(90));
        deepLookback = orDefault(deepLookback, Duration.ofHours(26));
        deepEvery = deepEvery == null ? 72 : deepEvery;
        syncInterval = orDefault(syncInterval, Duration.ofMinutes(5));
        manualSyncMinInterval = orDefault(manualSyncMinInterval, Duration.ofSeconds(60));
        leaseDuration = orDefault(leaseDuration, Duration.ofMinutes(3));
        manualRunBudget = orDefault(manualRunBudget, Duration.ofSeconds(45));
        scheduledRunBudget = orDefault(scheduledRunBudget, Duration.ofMinutes(2));
        maxBackoff = orDefault(maxBackoff, Duration.ofMinutes(60));
        staleAfter = orDefault(staleAfter, Duration.ofMinutes(15));
        firestoreCallTimeout = orDefault(firestoreCallTimeout, Duration.ofSeconds(20));
        maxRunDuration = orDefault(maxRunDuration, Duration.ofMinutes(10));
        scheduler = scheduler == null ? new Scheduler(false, null, null, null) : scheduler;
        if (pageSize < 1 || pageSize > 1000 || maxPagesPerRun < 1 || deepEvery < 1 || maxResponseBytes < 1024
                || scheduler.batchSize() < 1 || scheduler.concurrency() < 1) {
            throw new IllegalArgumentException("Nightscout limits must be positive (page size at most 1000).");
        }
        // The lease is renewed every third of its lifetime, before every page and every bucket write. Between two
        // renewals at most one upstream request or one Firestore call runs, so the lease must outlive a renewal
        // interval plus the slower of the two, with room to spare (the safety margin).
        Duration slowestStep = readTimeout.compareTo(firestoreCallTimeout) > 0 ? readTimeout : firestoreCallTimeout;
        // (The parameter, not renewEvery(): record fields are only assigned after this constructor body.)
        if (leaseDuration.dividedBy(3).plus(slowestStep.multipliedBy(2)).compareTo(leaseDuration) >= 0) {
            throw new IllegalArgumentException("The Nightscout lease must outlive a renewal interval plus two slow "
                    + "calls; increase lease-duration or lower the timeouts.");
        }
        if (maxRunDuration.compareTo(manualRunBudget) < 0 || maxRunDuration.compareTo(scheduledRunBudget) < 0) {
            throw new IllegalArgumentException("max-run-duration must be at least the paging budgets.");
        }
    }

    /** All defaults, feature off. */
    public static NightscoutProperties defaults() {
        return new NightscoutProperties(false, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null);
    }

    /** How often a running synchronization renews its lease: a third of the lease lifetime. */
    public Duration renewEvery() {
        return leaseDuration.dividedBy(3);
    }

    /** Fails startup with the names of missing variables when the feature is enabled without its keys. */
    public void validateForUse() {
        List<String> missing = new ArrayList<>();
        if (tokenKeys == null || tokenKeys.isBlank()) {
            missing.add("REPOCARE_NIGHTSCOUT_TOKEN_KEYS");
        }
        if (tokenActiveKeyId == null || tokenActiveKeyId.isBlank()) {
            missing.add("REPOCARE_NIGHTSCOUT_TOKEN_ACTIVE_KEY_ID");
        }
        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Nightscout is enabled but these environment variables are missing: " + String.join(", ", missing));
        }
    }

    private static List<String> normalizeSuffixes(List<String> suffixes) {
        List<String> normalized = new ArrayList<>();
        for (String suffix : suffixes) {
            String value = suffix == null ? "" : suffix.trim().toLowerCase(Locale.ROOT);
            while (value.startsWith(".")) {
                value = value.substring(1);
            }
            if (!value.isEmpty()) {
                normalized.add(value);
            }
        }
        return List.copyOf(normalized);
    }

    private static Duration orDefault(Duration value, Duration fallback) {
        return value == null ? fallback : value;
    }
}
