package com.repocare.backend.common.exception;

import static org.assertj.core.api.Assertions.*;

import com.repocare.backend.ai.AiProviderException;
import com.repocare.backend.ai.embedding.EmbeddingProviderException;
import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.common.response.ApiError;
import com.repocare.backend.firebase.FirestorePersistenceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AiChatExceptionHandlerTests {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @ParameterizedTest
    @EnumSource(AiProviderException.Reason.class)
    void allGenerationReasonsAreSanitized500(AiProviderException.Reason reason) {
        var response = handler.handleAiGenerationFailure(new AiProviderException(reason, "Anthropic private body"));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("Unable to generate a response. Please try again later.");
        assertThat(response.getBody().data()).isNull();
        assertThat(response.getBody().errors()).isNull();
    }

    @ParameterizedTest
    @EnumSource(EmbeddingProviderException.Reason.class)
    void allEmbeddingReasonsAreSanitized500(EmbeddingProviderException.Reason reason) {
        var response = handler.handleAiGenerationFailure(new EmbeddingProviderException(reason, "Gemini private body"));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("Unable to generate a response. Please try again later.");
        assertThat(response.getBody().errors()).isNull();
    }

    @Test
    void businessValidationCarriesDefensiveFieldErrors() {
        var exception = new AiChatValidationException("contextId", "A report ID is required.");
        var response = handler.handleAiChatValidation(exception);
        assertThat(response.getStatusCode().value()).isEqualTo(422);
        assertThat(response.getBody().errors()).containsExactly(new ApiError("contextId", "A report ID is required."));
        assertThatThrownBy(() -> exception.getErrors().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void existingNotFoundAndPersistenceMappingsRemainUnchanged() {
        assertThat(handler.handleResourceNotFound(new ResourceNotFoundException("Chat session not found."))
                .getStatusCode().value()).isEqualTo(404);
        var response = handler.handleFirestorePersistence(new FirestorePersistenceException("private details"));
        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getBody().message()).isEqualTo("Unexpected server error.");
    }
}
