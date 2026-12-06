package com.repocare.backend.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.firebase.repository.MedicalReportWriteRepository;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskRejectedException;

class MedicalReportProcessingLifecycleServiceTests {

    private final MedicalReportWriteRepository writeRepository = mock(MedicalReportWriteRepository.class);
    private final ReportProcessingDispatcher dispatcher = mock(ReportProcessingDispatcher.class);
    private final MedicalReportProcessingLifecycleService service = new MedicalReportProcessingLifecycleService(
            writeRepository, dispatcher, new MedicalReportAsyncProperties(null, null, null, null, null));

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
    void executorRejectionThrowsBusyWithDefaultRetryAfterWithoutFailingOrDeletingReport() {
        TaskRejectedException rejection = new TaskRejectedException("full");
        doThrow(rejection).when(dispatcher).dispatch(eq("rep-1"), eq(3), any());

        assertThatThrownBy(() -> service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 3, () -> { }))
                .isInstanceOfSatisfying(ReportProcessingDispatchException.class, exception -> {
                    assertThat(exception.retryAfterSeconds()).isEqualTo(30);
                    assertThat(exception.getCause()).isSameAs(rejection);
                });

        // The caller decides: an upload is rolled back, a retry goes back to FAILED. The lifecycle touches nothing.
        verify(writeRepository, never()).markFailedIfCurrentAttempt(any(), anyInt(), any());
        verify(writeRepository, never()).deleteByFirestoreDocumentId(any());
        verifyNoInteractions(writeRepository);
    }

    @Test
    void rejectedAttemptDoesNotGenerateFailureAlertAndCarriesConfiguredRetryAfter() {
        MedicalReportProcessingLifecycleService configured = new MedicalReportProcessingLifecycleService(
                writeRepository, dispatcher, new MedicalReportAsyncProperties(
                        null, null, null, null, null, null, Duration.ofSeconds(45)));
        doThrow(new TaskRejectedException("full")).when(dispatcher).dispatch(eq("rep-1"), eq(3), any());

        assertThatThrownBy(() -> configured.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 3, () -> { }))
                .isInstanceOfSatisfying(ReportProcessingDispatchException.class,
                        exception -> assertThat(exception.retryAfterSeconds()).isEqualTo(45));

        // No alert collaborator exists here any more: a rejection cannot raise a failure Health Alert from the
        // lifecycle (the rejected retry restores it in MedicalReportService; a rejected upload must not create one).
        verifyNoInteractions(writeRepository);
    }

    @Test
    void dispatchFailureIsNotReplacedOrMaskedAndOnlyRejectionMeansBusy() {
        IllegalStateException otherFailure = new IllegalStateException("dispatcher broken");
        doThrow(otherFailure).when(dispatcher).dispatch(eq("rep-1"), eq(3), any());

        // Only a full executor is "busy" (503); any other dispatch failure propagates unchanged and is not retried.
        assertThatThrownBy(() -> service.dispatchCurrentAttempt("rep-1", "uid-1", "rep-1", 3, () -> { }))
                .isSameAs(otherFailure);
        verifyNoInteractions(writeRepository);
    }
}
