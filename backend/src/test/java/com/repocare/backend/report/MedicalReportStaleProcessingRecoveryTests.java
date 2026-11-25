package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import com.repocare.backend.firebase.repository.RecoveredMedicalReport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

class MedicalReportStaleProcessingRecoveryTests {

    private static final Instant NOW = Instant.parse("2026-06-21T10:00:00Z");
    private static final Instant DEFAULT_STALE_BEFORE = Instant.parse("2026-06-21T09:30:00Z");

    private final MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
    private final ReportFileStorage fileStorage = mock(ReportFileStorage.class);
    private final MedicalReportAlertIntegrationService alertIntegrationService =
            mock(MedicalReportAlertIntegrationService.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);

    @Test
    void startupRunsOnePassThenSchedulesThePassAtTheConfiguredInterval() throws Exception {
        MedicalReportStaleProcessingRecovery recovery = recovery(new MedicalReportAsyncProperties(
                1, 2, 10, Duration.ofMinutes(45), Duration.ofSeconds(30), Duration.ofMinutes(7)));
        when(writeRepository.recoverStaleProcessing(Instant.parse("2026-06-21T09:15:00Z"), NOW))
                .thenReturn(List.of(new RecoveredMedicalReport("uid-123", "rep-123")));

        recovery.run(mock(ApplicationArguments.class));

        verify(writeRepository).recoverStaleProcessing(Instant.parse("2026-06-21T09:15:00Z"), NOW);
        verify(writeRepository).deleteStaleUploading(Instant.parse("2026-06-21T09:15:00Z"));
        verify(alertIntegrationService).reconcileFailed("uid-123", "rep-123");
        verify(scheduler).scheduleWithFixedDelay(
                any(Runnable.class), eq(Duration.ofMinutes(7).toMillis()), eq(Duration.ofMinutes(7).toMillis()),
                eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void defaultIntervalIsTenMinutes() {
        MedicalReportStaleProcessingRecovery recovery = recovery(defaults());

        recovery.run(mock(ApplicationArguments.class));

        verify(scheduler).scheduleWithFixedDelay(
                any(Runnable.class), eq(600_000L), eq(600_000L), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void recoveredReportWithoutIdentityGetsNoAlertAndOneAlertFailureDoesNotStopTheOthers() {
        when(writeRepository.recoverStaleProcessing(DEFAULT_STALE_BEFORE, NOW)).thenReturn(List.of(
                new RecoveredMedicalReport(null, "rep-no-uid"),
                new RecoveredMedicalReport("uid-1", " "),
                new RecoveredMedicalReport("uid-1", "rep-1"),
                new RecoveredMedicalReport("uid-2", "rep-2")));
        doThrow(new IllegalStateException("alerts unavailable"))
                .when(alertIntegrationService).reconcileFailed("uid-1", "rep-1");

        recovery(defaults()).recoverOnce();

        verify(alertIntegrationService).reconcileFailed("uid-1", "rep-1");
        verify(alertIntegrationService).reconcileFailed("uid-2", "rep-2");
        verifyNoMoreInteractions(alertIntegrationService);
    }

    @Test
    void recoveryWithNothingStaleTouchesNoAlertsAndNoFiles() {
        when(writeRepository.recoverStaleProcessing(DEFAULT_STALE_BEFORE, NOW)).thenReturn(List.of());
        when(writeRepository.deleteStaleUploading(DEFAULT_STALE_BEFORE)).thenReturn(List.of());

        recovery(defaults()).recoverOnce();

        verifyNoInteractions(alertIntegrationService, fileStorage);
    }

    @Test
    void staleUploadsAreDeletedWithTheirStoredFileAndNoAlert() {
        when(writeRepository.deleteStaleUploading(DEFAULT_STALE_BEFORE)).thenReturn(List.of(
                new RecoveredMedicalReport("uid-1", "rep-1"),
                new RecoveredMedicalReport("uid-2", "rep-2"),
                new RecoveredMedicalReport(null, "rep-no-uid")));
        doThrow(new ReportFileStorageException("storage unavailable"))
                .when(fileStorage).deleteOriginal("users/uid-1/reports/rep-1/original");

        recovery(defaults()).recoverOnce();

        verify(fileStorage).deleteOriginal("users/uid-1/reports/rep-1/original");
        verify(fileStorage).deleteOriginal("users/uid-2/reports/rep-2/original");
        verifyNoMoreInteractions(fileStorage);
        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void aFailedPassIsContainedSoTheScheduleKeepsRunning() {
        when(writeRepository.recoverStaleProcessing(any(), any()))
                .thenThrow(new IllegalStateException("firestore unavailable"));
        MedicalReportStaleProcessingRecovery recovery = recovery(defaults());

        assertThatCode(recovery::recoverSafely).doesNotThrowAnyException();
        assertThatCode(() -> recovery.run(mock(ApplicationArguments.class))).doesNotThrowAnyException();

        verify(scheduler).scheduleWithFixedDelay(any(Runnable.class), anyLong(), anyLong(), any(TimeUnit.class));
        verify(writeRepository, never()).deleteStaleUploading(any());
    }

    @Test
    void shutdownStopsTheSchedule() {
        recovery(defaults()).destroy();

        verify(scheduler).shutdownNow();
    }

    private static MedicalReportAsyncProperties defaults() {
        return new MedicalReportAsyncProperties(null, null, null, null, null, null);
    }

    private MedicalReportStaleProcessingRecovery recovery(MedicalReportAsyncProperties properties) {
        return new MedicalReportStaleProcessingRecovery(
                writeRepository,
                fileStorage,
                properties,
                alertIntegrationService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                scheduler);
    }
}
