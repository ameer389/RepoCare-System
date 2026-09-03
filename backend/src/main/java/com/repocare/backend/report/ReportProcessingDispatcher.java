package com.repocare.backend.report;

public interface ReportProcessingDispatcher {

    void dispatch(String reportId, int processingAttempt, Runnable processingJob);
}
