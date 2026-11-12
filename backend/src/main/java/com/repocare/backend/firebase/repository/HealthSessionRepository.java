package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthSessionDocument;
import java.time.Instant;
import java.util.List;

public interface HealthSessionRepository {

    /**
     * Makes stored sessions of {@code sessionType} with {@code startTime} in {@code [windowStart, windowEnd)} equal to
     * {@code sessions}: writes them and deletes sessions in the window the provider no longer returns.
     */
    void replaceSessions(String uid, String source, String sessionType, Instant windowStart, Instant windowEnd,
            List<HealthSessionDocument> sessions);

    /** Sessions starting in {@code [from, to)}, newest first. */
    List<HealthSessionDocument> find(String uid, String source, String sessionType, Instant from, Instant to);

    int deleteBySource(String uid, String source, int limit);
}
