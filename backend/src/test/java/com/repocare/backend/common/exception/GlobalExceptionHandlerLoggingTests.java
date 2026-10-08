package com.repocare.backend.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.report.ReportFileStorageException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerLoggingTests {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void serverErrorHandlerLogsErrorWithStackTrace(CapturedOutput output) {
        handler.handleFirestorePersistence(new FirestorePersistenceException("Failed to read chat sessions."));
        handler.handleReportFileStorage(new ReportFileStorageException("Failed to load original medical report file."));

        String out = output.getOut();
        assertThat(out).containsPattern(
                "ERROR .*Request failed with 500: com.repocare.backend.firebase.FirestorePersistenceException");
        assertThat(out).containsPattern(
                "ERROR .*Request failed with 500: com.repocare.backend.report.ReportFileStorageException");
        assertThat(out).contains("\tat com.repocare.backend.common.exception.GlobalExceptionHandlerLoggingTests");
    }

    @Test
    void clientErrorHandlerLogsSingleWarnLineWithClassNameOnly(CapturedOutput output) {
        handler.handleResourceNotFound(new ResourceNotFoundException("MESSAGE-SENTINEL not found."));
        handler.handleAiChatValidation(new AiChatValidationException("content", "MESSAGE-SENTINEL content"));

        String out = output.getOut();
        assertThat(out).containsPattern(
                "WARN .*Request rejected with 404: com.repocare.backend.common.exception.ResourceNotFoundException");
        assertThat(out).containsPattern(
                "WARN .*Request rejected with 422: com.repocare.backend.aichat.AiChatValidationException");
        assertThat(out).doesNotContain("MESSAGE-SENTINEL", "\tat ");
    }

    @Test
    void aiFailureLogsReasonAndCauseTypeWithoutMessageOrStackTrace(CapturedOutput output) {
        handler.handleAiGenerationFailure(new AiProviderException(AiProviderException.Reason.INVALID_REQUEST,
                "Unable to prepare response context.", new IllegalStateException("CAUSE-SENTINEL prompt text")));
        handler.handleAiGenerationFailure(new EmbeddingProviderException(EmbeddingProviderException.Reason.NETWORK_ERROR,
                "The embedding provider could not be reached.", new RuntimeException("CAUSE-SENTINEL body")));

        String out = output.getOut();
        assertThat(out).containsPattern("ERROR .*Request failed with 500: com.repocare.backend.ai.AiProviderException "
                + "reason=INVALID_REQUEST cause=java.lang.IllegalStateException");
        assertThat(out).containsPattern("ERROR .*Request failed with 500: "
                + "com.repocare.backend.ai.embedding.EmbeddingProviderException reason=NETWORK_ERROR "
                + "cause=java.lang.RuntimeException");
        assertThat(output.getAll()).doesNotContain("CAUSE-SENTINEL", "\tat ");
    }
}
