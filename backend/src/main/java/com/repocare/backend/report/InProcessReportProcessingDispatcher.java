package com.repocare.backend.report;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

@Component
class InProcessReportProcessingDispatcher implements ReportProcessingDispatcher {

    private final ThreadPoolTaskExecutor executor;

    InProcessReportProcessingDispatcher(
            @Qualifier("medicalReportTaskExecutor") ThreadPoolTaskExecutor executor
    ) {
        this.executor = executor;
    }

    @Override
    public void dispatch(String reportId, int processingAttempt, Runnable processingJob) {
        executor.execute(processingJob);
    }
}
