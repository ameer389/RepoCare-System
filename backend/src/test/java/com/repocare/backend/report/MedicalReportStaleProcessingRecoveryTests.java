package com.repocare.backend.report;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

class MedicalReportStaleProcessingRecoveryTests {

    @Test
    void startupRecoveryUsesConfiguredThresholdWithoutDispatchingProcessing() throws Exception {
        MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
        MedicalReportAsyncProperties properties = new MedicalReportAsyncProperties(
                1,
                2,
                10,
                Duration.ofMinutes(45),
                Duration.ofSeconds(30));
        MedicalReportStaleProcessingRecovery recovery = new MedicalReportStaleProcessingRecovery(
                writeRepository,
                properties,
                Clock.fixed(Instant.parse("2026-06-21T10:00:00Z"), ZoneOffset.UTC));

        recovery.run(mock(ApplicationArguments.class));

        verify(writeRepository).recoverStaleProcessing(
                Instant.parse("2026-06-21T09:15:00Z"),
                Instant.parse("2026-06-21T10:00:00Z"));
    }
}
