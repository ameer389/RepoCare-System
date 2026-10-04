package com.repocare.backend.report;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.RecoveredMedicalReport;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
@ConditionalOnWebApplication
class MedicalReportStaleProcessingRecovery implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(MedicalReportStaleProcessingRecovery.class);

    private final MedicalReportWriteRepository medicalReportWriteRepository;
    private final MedicalReportAsyncProperties asyncProperties;
    private final MedicalReportAlertIntegrationService alertIntegrationService;
    private final Clock clock;

    @Autowired
    MedicalReportStaleProcessingRecovery(
            MedicalReportWriteRepository medicalReportWriteRepository,
            MedicalReportAsyncProperties asyncProperties,
            MedicalReportAlertIntegrationService alertIntegrationService
    ) {
        this(medicalReportWriteRepository, asyncProperties, alertIntegrationService, Clock.systemUTC());
    }

    MedicalReportStaleProcessingRecovery(
            MedicalReportWriteRepository medicalReportWriteRepository,
            MedicalReportAsyncProperties asyncProperties,
            MedicalReportAlertIntegrationService alertIntegrationService,
            Clock clock
    ) {
        this.medicalReportWriteRepository = medicalReportWriteRepository;
        this.asyncProperties = asyncProperties;
        this.alertIntegrationService = alertIntegrationService;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        Instant now = Instant.now(clock);
        Instant staleBefore = now.minus(asyncProperties.staleProcessingThreshold());
        List<RecoveredMedicalReport> recovered = medicalReportWriteRepository.recoverStaleProcessing(staleBefore, now);
        for (RecoveredMedicalReport report : recovered) {
            if (report.uid() == null || report.uid().isBlank()
                    || report.reportId() == null || report.reportId().isBlank()) {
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
}
