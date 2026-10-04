package com.repocare.backend.ai.retrieval;

import com.repocare.backend.aichat.AiChatValidationException;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;

public record RetrievalRequest(
        AuthenticatedFirebasePrincipal principal,
        String question,
        String contextType,
        String contextId
) {

    public RetrievalRequest {
        if (principal == null || principal.uid() == null || principal.uid().isBlank()) {
            throw new IllegalArgumentException("Authenticated principal with a UID is required.");
        }
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question is required.");
        }
        contextType = blankToNull(contextType);
        contextId = blankToNull(contextId);
        if (contextType == null && contextId != null) {
            throw new AiChatValidationException("contextType", "contextType is required when contextId is supplied.");
        }
        validateHint(contextType, contextId);
    }

    private static void validateHint(String contextType, String contextId) {
        if (contextType == null) {
            return;
        }
        switch (contextType) {
            case "MEDICAL_REPORT", "REPORT_INSIGHT" -> {
                if (contextId == null) {
                    throw new AiChatValidationException("contextId",
                            contextType + " requires a nonblank reportId contextId.");
                }
            }
            case "SENSOR_READING" -> {
                if (contextId != null) {
                    throw new AiChatValidationException("contextId",
                            "SENSOR_READING contextId is unsupported and ambiguous; only latest readings are supported.");
                }
            }
            case "HEALTH_SUMMARY", "HEALTH_ALERT", "MEAL_ANALYSIS", "DEVICE", "PROFILE", "GENERAL" -> { }
            default -> throw new AiChatValidationException("contextType", "Unknown contextType.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
