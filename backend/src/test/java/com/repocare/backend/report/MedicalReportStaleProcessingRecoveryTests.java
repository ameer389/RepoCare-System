package com.repocare.backend.report;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.RecoveredMedicalReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

class MedicalReportStaleProcessingRecoveryTests {

    @Test
    void startupRecoveryUsesConfiguredThresholdWithoutDispatchingProcessing() throws Exception {
        MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
        MedicalReportAlertIntegrationService alertIntegrationService = mock(MedicalReportAlertIntegrationService.class);
        MedicalReportAsyncProperties properties = new MedicalReportAsyncProperties(
                1,
                2,
                10,
                Duration.ofMinutes(45),
                Duration.ofSeconds(30));
        MedicalReportStaleProcessingRecovery recovery = new MedicalReportStaleProcessingRecovery(
                writeRepository,
                properties,
                alertIntegrationService,
                Clock.fixed(Instant.parse("2026-06-21T10:00:00Z"), ZoneOffset.UTC));
        when(writeRepository.recoverStaleProcessing(
                Instant.parse("2026-06-21T09:15:00Z"),
                Instant.parse("2026-06-21T10:00:00Z")))
                .thenReturn(List.of(new RecoveredMedicalReport("uid-123", "rep-123")));

        recovery.run(mock(ApplicationArguments.class));

        verify(writeRepository).recoverStaleProcessing(
                Instant.parse("2026-06-21T09:15:00Z"),
                Instant.parse("2026-06-21T10:00:00Z"));
        verify(alertIntegrationService).reconcileFailed("uid-123", "rep-123");
    }
}
