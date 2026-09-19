package com.repocare.backend.trend;

import com.repocare.backend.common.response.ApiError;
import java.util.List;

public class TrendValidationException extends RuntimeException {

    private final List<ApiError> errors;

    public TrendValidationException(String field, String message) {
        super(message);
        this.errors = List.of(new ApiError(field, message));
    }

    public List<ApiError> getErrors() {
        return errors;
    }
}
