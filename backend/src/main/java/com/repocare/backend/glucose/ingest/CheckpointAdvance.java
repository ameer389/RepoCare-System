package com.repocare.backend.glucose.ingest;

import java.time.Instant;
import java.util.Objects;

/**
 * A request to move a collection's synchronization checkpoint, applied only if the run stored everything.
 *
 * @param expectedVersion the checkpoint version the caller read before fetching (0 when none existed yet). The
 *                        advance is rejected if another run changed the checkpoint since (compare-and-set).
 * @param watermark       the provider cursor to resume from next time, for example the newest server modification
 *                        time covered by this run. It never moves backwards.
 */
public record CheckpointAdvance(long expectedVersion, Instant watermark) {

    public CheckpointAdvance {
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion must not be negative.");
        }
        Objects.requireNonNull(watermark, "watermark");
    }
}
