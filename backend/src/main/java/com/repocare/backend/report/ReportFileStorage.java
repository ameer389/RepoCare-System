package com.repocare.backend.report;

public interface ReportFileStorage {

    StoredReportFile storeOriginal(OriginalReportFile file);

    StoredReportFile loadOriginal(String storagePath);

    /** Deletes the stored original; a missing object is not an error (idempotent). */
    void deleteOriginal(String storagePath);

    /** The single storage location of a report's original file (shared/domain/medical-reports.md, Storage Strategy). */
    static String originalStoragePath(String uid, String reportId) {
        return "users/%s/reports/%s/original".formatted(uid, reportId);
    }
}
