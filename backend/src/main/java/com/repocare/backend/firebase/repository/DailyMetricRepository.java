package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.DailyMetricDocument;
import java.time.LocalDate;
import java.util.List;

public interface DailyMetricRepository {

    /** Writes documents by their deterministic IDs (idempotent). */
    void upsertAll(List<DailyMetricDocument> metrics);

    /** Values for {@code metric} with {@code from <= date <= toInclusive}, ordered by date. */
    List<DailyMetricDocument> find(String uid, String source, String metric, LocalDate from, LocalDate toInclusive);

    int deleteBySource(String uid, String source, int limit);
}
