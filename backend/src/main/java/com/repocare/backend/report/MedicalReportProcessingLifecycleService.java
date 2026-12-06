package com.repocare.backend.report;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

@Service
public class MedicalReportProcessingLifecycleService {

    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final ReportProcessingDispatcher reportProcessingDispatcher;
    private final long busyRetryAfterSeconds;

    public MedicalReportProcessingLifecycleService(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportProcessingDispatcher reportProcessingDispatcher,
            MedicalReportAsyncProperties asyncProperties
    ) {
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.reportProcessingDispatcher = reportProcessingDispatcher;
        this.busyRetryAfterSeconds = asyncProperties.busyRetryAfter().toSeconds();
    }

    /**
     * Hands the attempt to the executor. A rejection (queue full) does not touch the report or its alerts: the caller
     * decides, because an upload is rolled back while a retry goes back to {@code FAILED}.
     */
    public void dispatchCurrentAttempt(
            String firestoreDocumentId,
            String uid,
            String reportId,
            int processingAttempt,
            Runnable processingJob
    ) {
        try {
            reportProcessingDispatcher.dispatch(reportId, processingAttempt, () -> {
                if (medicalReportWriteRepository.isCurrentProcessingAttempt(firestoreDocumentId, processingAttempt)) {
                    processingJob.run();
                }
            });
        } catch (TaskRejectedException exception) {
            throw new ReportProcessingDispatchException(busyRetryAfterSeconds, exception);
        }
    }
}
