package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.MedicalReportDocument;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public interface MedicalReportReadRepository {

    /** Every API-visible report of the user, uploadedAt DESC (nulls last). Reads all of the user's reports. */
    List<MedicalReportDocument> findByUidOrderByUploadedAtDesc(String uid);

    /**
     * One API-visible report owned by the user, or empty for a missing, foreign or non-visible report. Bounded: the
     * Firestore implementation reads the report by its document ID and never reads the user's other reports.
     */
    Optional<MedicalReportDocument> findByUidAndReportId(String uid, String reportId);

    /**
     * The API-visible reports owned by the user among the given report IDs (missing, foreign and non-visible ones are
     * left out), at most one per ID, in no particular order. Bounded by the number of distinct IDs.
     */
    default List<MedicalReportDocument> findByUidAndReportIds(String uid, Collection<String> reportIds) {
        return new LinkedHashSet<>(reportIds).stream()
                .filter(Objects::nonNull)
                .map(reportId -> findByUidAndReportId(uid, reportId))
                .flatMap(Optional::stream)
                .toList();
    }

    /** True when the user owns at least one COMPLETED report. Bounded: reads at most one report. */
    default boolean existsCompletedByUid(String uid) {
        return findByUidOrderByUploadedAtDesc(uid).stream()
                .anyMatch(report -> uid.equals(report.uid()) && "COMPLETED".equals(report.status()));
    }

    Optional<MedicalReportDocument> findByFirestoreDocumentId(String firestoreDocumentId);
}
