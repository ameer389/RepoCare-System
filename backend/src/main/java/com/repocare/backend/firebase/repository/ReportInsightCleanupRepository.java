package com.repocare.backend.firebase.repository;

public interface ReportInsightCleanupRepository {

    void deleteByUidAndReportId(String uid, String reportId);
}
