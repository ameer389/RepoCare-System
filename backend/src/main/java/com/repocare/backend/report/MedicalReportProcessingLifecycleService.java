package com.repocare.backend.report;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

@Service
public class MedicalReportProcessingLifecycleService {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportProcessingLifecycleService.class);

    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final ReportProcessingDispatcher reportProcessingDispatcher;
    private final MedicalReportAlertIntegrationService alertIntegrationService;
    private final Clock clock;

    @Autowired
    public MedicalReportProcessingLifecycleService(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportProcessingDispatcher reportProcessingDispatcher,
            MedicalReportAlertIntegrationService alertIntegrationService
    ) {
        this(medicalReportWriteRepository, reportProcessingDispatcher, alertIntegrationService, Clock.systemUTC());
    }

    MedicalReportProcessingLifecycleService(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportProcessingDispatcher reportProcessingDispatcher,
            MedicalReportAlertIntegrationService alertIntegrationService,
            Clock clock
    ) {
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.reportProcessingDispatcher = reportProcessingDispatcher;
        this.alertIntegrationService = alertIntegrationService;
        this.clock = clock;
    }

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
            boolean applied = medicalReportWriteRepository.markFailedIfCurrentAttempt(
                    firestoreDocumentId,
                    processingAttempt,
                    Instant.now(clock));
            if (applied) {
                try {
                    alertIntegrationService.reconcileFailed(uid, reportId);
                } catch (RuntimeException alertException) {
                    LOGGER.warn("Health Alert integration failed after dispatch rejection for report {}.", reportId);
                }
            }
            throw new ReportProcessingDispatchException("Medical report processing executor rejected the job.", exception);
        }
    }
}
