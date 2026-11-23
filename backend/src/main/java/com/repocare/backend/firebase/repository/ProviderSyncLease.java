package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.ProviderConnectionDocument.MetricSyncState;
import java.time.Duration;
import java.time.Instant;

/**
 * Types for the fenced, server-owned sync lease on {@code providerConnections} (Medtronic background sync).
 *
 * <p>Firestore fields (all on {@code providerConnections/{uid}_{provider}}): {@code syncLease {owner, expiresAt,
 * token}}, {@code syncLeaseSequence} (last issued token, never decremented, survives disconnect), {@code nextSyncAt},
 * {@code syncFailureCount}, {@code lastSyncAttemptAt}. Google Health's unfenced {@code acquireLease}/{@code releaseLease}
 * are separate and unchanged.
 */
public final class ProviderSyncLease {

    private ProviderSyncLease() {
    }

    public enum Status {
        /** Lease taken; {@link Attempt#token()} is the fencing token. */
        ACQUIRED,
        /** Another owner holds an unexpired lease: a sync for this user is already running. */
        HELD,
        /** The previous attempt started less than the minimum gap ago; see {@link Attempt#retryAfter()}. */
        THROTTLED,
        /** No connection, another user's document, not {@code CONNECTED}, or no session to sync with. */
        NOT_ELIGIBLE
    }

    public record Attempt(Status status, long token, Duration retryAfter) {

        public static Attempt acquired(long token) {
            return new Attempt(Status.ACQUIRED, token, Duration.ZERO);
        }

        public static Attempt of(Status status) {
            return new Attempt(status, 0, Duration.ZERO);
        }

        public static Attempt throttled(Duration retryAfter) {
            return new Attempt(Status.THROTTLED, 0, retryAfter);
        }

        public boolean acquired() {
            return status == Status.ACQUIRED;
        }
    }

    /**
     * Proof of lease ownership checked INSIDE another transaction (the glucose bucket merge). The write commits only if,
     * at commit time, the connection is {@code CONNECTED} with a session and {@code owner} still holds unexpired
     * lease {@code token}. A disconnect, reconnect, reauth or newer lease therefore always rejects a stale worker.
     *
     * @param now the caller's clock, used for the expiry check
     */
    public record Guard(String provider, String owner, long token, Instant now) {
    }

    /** The guarded write was rejected: the lease is no longer held (nothing was written). */
    public static class LeaseNotHeldException extends RuntimeException {

        public LeaseNotHeldException() {
            super("Sync lease is no longer held; the write was rejected.");
        }
    }

    /**
     * Everything a finished sync records, applied atomically together with the lease release, and only while the
     * caller still holds the lease it was issued (same owner AND token).
     *
     * @param lastSyncAt     set only on success ({@code null} keeps the previous value)
     * @param metricKey      metric checkpoint to write, for example {@code blood-glucose}
     * @param failureCount   new consecutive-failure count (0 after success)
     */
    public record Completion(
            String metricKey,
            MetricSyncState metric,
            Instant lastSyncAt,
            String lastSyncResult,
            Instant nextSyncAt,
            long failureCount,
            Instant now
    ) {
    }
}
