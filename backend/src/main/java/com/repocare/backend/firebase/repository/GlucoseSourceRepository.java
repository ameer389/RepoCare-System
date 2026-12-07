package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.glucose.ingest.CheckpointAdvance;
import com.repocare.backend.glucose.ingest.CheckpointStatus;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseSource;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Ingestion metadata per user and glucose source ({@code glucoseSources}). Scoped to one user per call. */
public interface GlucoseSourceRepository {

    Optional<GlucoseSourceDocument> find(String uid, GlucoseSource source);

    /** Every glucose source of the user (at most a handful). */
    List<GlucoseSourceDocument> findAll(String uid);

    /**
     * In one transaction: saves {@code run} as the collection's last run, widens its coverage, and moves its checkpoint
     * if {@code advance} is given and allowed (see {@link GlucoseSourceDocument#withRun}). Creates the document on
     * first use.
     *
     * @param fence when not {@code null}, verified in the same transaction; nothing is written if it no longer holds
     * @throws ProviderSyncLease.LeaseNotHeldException when {@code fence} no longer holds
     */
    CheckpointStatus recordRun(String uid, GlucoseSource source, GlucoseCollection collection, RunSummary run,
            CheckpointAdvance advance, Instant now, GlucoseWriteFence fence);
}
