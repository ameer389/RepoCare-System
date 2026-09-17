package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.*;

import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class SendChatMessageRequestTests {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  \n"})
    void requiresContent(String content) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(new SendChatMessageRequest(content, null, null)))
                    .anyMatch(v -> v.getPropertyPath().toString().equals("content"));
        }
    }

    @Test
    void enforcesRawJavaCharacterLimit() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertThat(validator.validate(new SendChatMessageRequest("é".repeat(4000), null, null))).isEmpty();
            assertThat(validator.validate(new SendChatMessageRequest("x".repeat(4001), null, null))).hasSize(1);
        }
        assertThat(SendChatMessageRequest.class.getRecordComponents()).extracting(java.lang.reflect.RecordComponent::getName)
                .containsExactly("content", "contextType", "contextId");
    }
}
