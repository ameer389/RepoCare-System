package com.repocare.backend.report;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class MedicalReportProcessingLifecycleService {

    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final ReportProcessingDispatcher reportProcessingDispatcher;
    private final Clock clock;

    @Autowired
    public MedicalReportProcessingLifecycleService(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportProcessingDispatcher reportProcessingDispatcher
    ) {
        this(medicalReportWriteRepository, reportProcessingDispatcher, Clock.systemUTC());
    }

    MedicalReportProcessingLifecycleService(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportProcessingDispatcher reportProcessingDispatcher,
            Clock clock
    ) {
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.reportProcessingDispatcher = reportProcessingDispatcher;
        this.clock = clock;
    }

    public void dispatchCurrentAttempt(
            String firestoreDocumentId,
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
            medicalReportWriteRepository.markFailedIfCurrentAttempt(
                    firestoreDocumentId,
                    processingAttempt,
                    Instant.now(clock));
            throw new ReportProcessingDispatchException("Medical report processing executor rejected the job.", exception);
        }
    }
}
