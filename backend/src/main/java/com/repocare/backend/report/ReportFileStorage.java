package com.repocare.backend.report;

public interface ReportFileStorage {

    StoredReportFile storeOriginal(OriginalReportFile file);

    StoredReportFile loadOriginal(String storagePath);

    void deleteOriginal(String storagePath);
}
