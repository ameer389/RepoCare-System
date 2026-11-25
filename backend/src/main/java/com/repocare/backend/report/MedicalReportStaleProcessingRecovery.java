package com.repocare.backend.report;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.RecoveredMedicalReport;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Recovers stale processing state at startup and then every {@code staleRecoveryInterval}
 * (shared/domain/medical-reports.md, Asynchronous Processing):
 * <ul>
 *   <li>{@code PROCESSING} attempts older than the threshold become {@code FAILED} with the failure alert;</li>
 *   <li>{@code UPLOADING} documents older than the threshold (an interrupted upload) are deleted with their file.</li>
 * </ul>
 * Safe with several instances: each transition is a guarded Firestore transaction, and only the instance whose
 * transition applied raises the alert or deletes the file (file deletion is idempotent anyway).
 */
@Component
@Profile("!test")
@ConditionalOnWebApplication
class MedicalReportStaleProcessingRecovery implements ApplicationRunner, DisposableBean {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportStaleProcessingRecovery.class);

    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final ReportFileStorage reportFileStorage;
    private final MedicalReportAsyncProperties asyncProperties;
    private final MedicalReportAlertIntegrationService alertIntegrationService;
    private final Clock clock;
    private final ScheduledExecutorService scheduler;

    @Autowired
    MedicalReportStaleProcessingRecovery(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportFileStorage reportFileStorage,
            MedicalReportAsyncProperties asyncProperties,
            MedicalReportAlertIntegrationService alertIntegrationService
    ) {
        this(medicalReportWriteRepository, reportFileStorage, asyncProperties, alertIntegrationService,
                Clock.systemUTC(), Executors.newSingleThreadScheduledExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "medical-report-recovery");
                    thread.setDaemon(true);
                    return thread;
                }));
    }

    MedicalReportStaleProcessingRecovery(
            MedicalReportWriteRepository medicalReportWriteRepository,
            ReportFileStorage reportFileStorage,
            MedicalReportAsyncProperties asyncProperties,
            MedicalReportAlertIntegrationService alertIntegrationService,
            Clock clock,
            ScheduledExecutorService scheduler
    ) {
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.reportFileStorage = reportFileStorage;
        this.asyncProperties = asyncProperties;
        this.alertIntegrationService = alertIntegrationService;
        this.clock = clock;
        this.scheduler = scheduler;
    }

    @Override
    public void run(ApplicationArguments args) {
        recoverSafely();
        long intervalMillis = asyncProperties.staleRecoveryInterval().toMillis();
        scheduler.scheduleWithFixedDelay(this::recoverSafely, intervalMillis, intervalMillis, TimeUnit.MILLISECONDS);
    }

    @Override
    public void destroy() {
        scheduler.shutdownNow();
    }

    /** One recovery pass; never throws, so a failed pass cannot stop the schedule. */
    void recoverSafely() {
        try {
            recoverOnce();
        } catch (RuntimeException exception) {
            LOGGER.warn("Stale medical report recovery pass failed: {}", exception.getClass().getName());
        }
    }

    void recoverOnce() {
        Instant now = Instant.now(clock);
        Instant staleBefore = now.minus(asyncProperties.staleProcessingThreshold());
        recoverStaleProcessing(staleBefore, now);
        deleteStaleUploads(staleBefore);
    }

    private void recoverStaleProcessing(Instant staleBefore, Instant now) {
        List<RecoveredMedicalReport> recovered = medicalReportWriteRepository.recoverStaleProcessing(staleBefore, now);
        for (RecoveredMedicalReport report : recovered) {
            if (!hasIdentity(report)) {
                LOGGER.warn("Skipped Health Alert integration for a recovered medical report with missing identity.");
                continue;
            }
            try {
                alertIntegrationService.reconcileFailed(report.uid(), report.reportId());
            } catch (RuntimeException exception) {
                LOGGER.warn("Health Alert integration failed after stale medical report recovery for report {}.",
                        report.reportId());
            }
        }
        if (!recovered.isEmpty()) {
            LOGGER.info("Recovered {} stale medical report processing attempt(s) to FAILED.", recovered.size());
        }
    }

    private void deleteStaleUploads(Instant staleBefore) {
        List<RecoveredMedicalReport> deleted = medicalReportWriteRepository.deleteStaleUploading(staleBefore);
        for (RecoveredMedicalReport report : deleted) {
            if (!hasIdentity(report)) {
                continue;
            }
            try {
                reportFileStorage.deleteOriginal(ReportFileStorage.originalStoragePath(report.uid(), report.reportId()));
            } catch (RuntimeException exception) {
                LOGGER.warn("Failed to delete the stored file of a stale medical report upload for report {}.",
                        report.reportId());
            }
        }
        if (!deleted.isEmpty()) {
            LOGGER.info("Deleted {} stale medical report upload(s).", deleted.size());
        }
    }

    private boolean hasIdentity(RecoveredMedicalReport report) {
        return report.uid() != null && !report.uid().isBlank()
                && report.reportId() != null && !report.reportId().isBlank();
    }
}
