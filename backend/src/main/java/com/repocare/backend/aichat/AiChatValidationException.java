package com.repocare.backend.aichat;

import com.repocare.backend.common.response.ApiError;
import java.util.List;

public class AiChatValidationException extends RuntimeException {

    private final List<ApiError> errors;

    public AiChatValidationException(String field, String message) {
        super(message);
        errors = List.of(new ApiError(field, message));
    }

    public List<ApiError> getErrors() {
        return errors;
    }
}
