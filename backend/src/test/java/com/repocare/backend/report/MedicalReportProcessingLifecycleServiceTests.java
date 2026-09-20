package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;

class MedicalReportProcessingLifecycleServiceTests {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-21T10:00:00Z"), ZoneOffset.UTC);

    private final MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
    private final ReportProcessingDispatcher dispatcher = mock(ReportProcessingDispatcher.class);
    private final MedicalReportAlertIntegrationService alertIntegrationService =
            mock(MedicalReportAlertIntegrationService.class);
    private final MedicalReportProcessingLifecycleService service =
            new MedicalReportProcessingLifecycleService(writeRepository, dispatcher, alertIntegrationService, CLOCK);

    @Test
    void dispatchedJobRunsOnlyWhenAttemptIsStillCurrent() {
        when(writeRepository.isCurrentProcessingAttempt("rep-1", 2)).thenReturn(true);
        Runnable processingJob = mock(Runnable.class);
        org.mockito.ArgumentCaptor<Runnable> scheduledJob = org.mockito.ArgumentCaptor.forClass(Runnable.class);

        service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 2, processingJob);

        verify(dispatcher).dispatch(org.mockito.ArgumentMatchers.eq("rep-1"), org.mockito.ArgumentMatchers.eq(2), scheduledJob.capture());
        scheduledJob.getValue().run();
        verify(processingJob).run();
    }

    @Test
    void staleOrDeletedAttemptDoesNotRunFutureWorkerJob() {
        when(writeRepository.isCurrentProcessingAttempt("rep-1", 1)).thenReturn(false);
        Runnable processingJob = mock(Runnable.class);
        org.mockito.ArgumentCaptor<Runnable> scheduledJob = org.mockito.ArgumentCaptor.forClass(Runnable.class);

        service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 1, processingJob);

        verify(dispatcher).dispatch(org.mockito.ArgumentMatchers.eq("rep-1"), org.mockito.ArgumentMatchers.eq(1), scheduledJob.capture());
        scheduledJob.getValue().run();
        verify(processingJob, never()).run();
    }

    @Test
    void executorRejectionFailsCurrentAttemptWithoutDeletingReportOrFile() {
        org.mockito.Mockito.doThrow(new TaskRejectedException("full"))
                .when(dispatcher)
                .dispatch(org.mockito.ArgumentMatchers.eq("rep-1"), org.mockito.ArgumentMatchers.eq(3), org.mockito.ArgumentMatchers.any());
        when(writeRepository.markFailedIfCurrentAttempt(
                "rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"))).thenReturn(true);

        assertThatThrownBy(() -> service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 3, () -> { }))
                .isInstanceOf(ReportProcessingDispatchException.class);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"));
        verify(alertIntegrationService).reconcileFailed("uid-1", "rep-1");
        verify(writeRepository, never()).deleteByFirestoreDocumentId(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void staleRejectedAttemptDoesNotGenerateFailureAlert() {
        org.mockito.Mockito.doThrow(new TaskRejectedException("full"))
                .when(dispatcher)
                .dispatch(org.mockito.ArgumentMatchers.eq("rep-1"), org.mockito.ArgumentMatchers.eq(3), org.mockito.ArgumentMatchers.any());
        when(writeRepository.markFailedIfCurrentAttempt(
                "rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"))).thenReturn(false);

        assertThatThrownBy(() -> service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 3, () -> { }))
                .isInstanceOf(ReportProcessingDispatchException.class);

        verifyNoInteractions(alertIntegrationService);
    }

    @Test
    void alertFailureDoesNotReplaceDispatchFailureOrMutateReportAgain() {
        org.mockito.Mockito.doThrow(new TaskRejectedException("full"))
                .when(dispatcher)
                .dispatch(org.mockito.ArgumentMatchers.eq("rep-1"), org.mockito.ArgumentMatchers.eq(3), org.mockito.ArgumentMatchers.any());
        when(writeRepository.markFailedIfCurrentAttempt(
                "rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"))).thenReturn(true);
        doThrow(new RuntimeException("alerts unavailable"))
                .when(alertIntegrationService).reconcileFailed("uid-1", "rep-1");

        assertThatThrownBy(() -> service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 3, () -> { }))
                .isInstanceOf(ReportProcessingDispatchException.class);

        verify(writeRepository).markFailedIfCurrentAttempt("rep-1", 3, Instant.parse("2026-06-21T10:00:00Z"));
        verify(writeRepository, never()).deleteByFirestoreDocumentId(org.mockito.ArgumentMatchers.any());
    }
}
