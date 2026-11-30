package com.repocare.backend.firebase.document;

import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/**
 * Ingestion metadata of one user's glucose source ({@code glucoseSources}), document ID
 * {@code {uid}_{PROVIDER}_{connectionId}}. It holds no health values, credentials or source record ids.
 *
 * <p>Credentials and the fenced sync lease of a live provider stay on {@code providerConnections} (Phase 3); this
 * document records what was ingested, how far, and how the last run went, per collection.
 */
public record GlucoseSourceDocument(
        String uid,
        GlucoseSource source,
        Map<GlucoseCollection, CollectionState> collections,
        Instant createdAt,
        Instant updatedAt
) {

    public GlucoseSourceDocument {
        collections = collections == null ? Map.of() : Map.copyOf(collections);
    }

    /**
     * @param watermark         provider cursor to resume from, or {@code null} before the first checkpoint
     * @param checkpointVersion incremented on every advance; compare-and-set token (0 = never advanced)
     * @param coverageFrom      earliest record time ever stored for this collection
     * @param coverageTo        latest record time ever stored for this collection
     * @param lastSuccessAt     end of the last run that stored everything
     */
    public record CollectionState(
            Instant watermark,
            long checkpointVersion,
            Instant checkpointUpdatedAt,
            Instant coverageFrom,
            Instant coverageTo,
            Instant lastSuccessAt,
            RunSummary lastRun
    ) {

        public static final CollectionState EMPTY = new CollectionState(null, 0, null, null, null, null, null);
    }

    public record Applied(GlucoseSourceDocument document, CheckpointStatus checkpoint) {
    }

    public CollectionState state(GlucoseCollection collection) {
        return collections.getOrDefault(collection, CollectionState.EMPTY);
    }

    public static GlucoseSourceDocument empty(String uid, GlucoseSource source, Instant now) {
        return new GlucoseSourceDocument(uid, source, Map.of(), now, now);
    }

    /**
     * This document after recording {@code run}. The checkpoint moves only when an advance was requested, the run
     * stored everything, the caller's expected version still matches, and the watermark does not go backwards.
     */
    public Applied withRun(GlucoseCollection collection, RunSummary run, CheckpointAdvance advance, Instant now) {
        CollectionState current = state(collection);
        CheckpointStatus checkpoint;
        Instant watermark = current.watermark();
        long version = current.checkpointVersion();
        Instant checkpointUpdatedAt = current.checkpointUpdatedAt();
        if (advance == null) {
            checkpoint = CheckpointStatus.NOT_REQUESTED;
        } else if (run.status() != IngestionStatus.SUCCEEDED) {
            checkpoint = CheckpointStatus.HELD_AFTER_FAILURE;
        } else if (advance.expectedVersion() != current.checkpointVersion()) {
            checkpoint = CheckpointStatus.REJECTED_STALE_VERSION;
        } else if (watermark != null && advance.watermark().isBefore(watermark)) {
            checkpoint = CheckpointStatus.REJECTED_REGRESSION;
        } else {
            checkpoint = CheckpointStatus.ADVANCED;
            watermark = advance.watermark();
            version = version + 1;
            checkpointUpdatedAt = now;
        }
        CollectionState next = new CollectionState(watermark, version, checkpointUpdatedAt,
                earliest(current.coverageFrom(), run.coverageFrom()), latest(current.coverageTo(), run.coverageTo()),
                run.status() == IngestionStatus.SUCCEEDED ? now : current.lastSuccessAt(), run);
        Map<GlucoseCollection, CollectionState> updated = new EnumMap<>(GlucoseCollection.class);
        updated.putAll(collections);
        updated.put(collection, next);
        return new Applied(new GlucoseSourceDocument(uid, source, updated, createdAt, now), checkpoint);
    }

    private static Instant earliest(Instant a, Instant b) {
        return a == null ? b : b == null ? a : a.isBefore(b) ? a : b;
    }

    private static Instant latest(Instant a, Instant b) {
        return a == null ? b : b == null ? a : a.isAfter(b) ? a : b;
    }
}
