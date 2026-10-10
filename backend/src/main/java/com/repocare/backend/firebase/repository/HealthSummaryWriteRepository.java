package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthSummaryDocument;

public interface HealthSummaryWriteRepository {

    /**
     * Replaces the whole Health Summary document of {@code document.uid()} in one write.
     * Fields missing from the new snapshot are removed; nothing is merged.
     */
    void replace(HealthSummaryDocument document);
}
