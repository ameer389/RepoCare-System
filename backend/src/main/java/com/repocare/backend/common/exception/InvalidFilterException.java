package com.repocare.backend.common.exception;

import com.repocare.backend.common.response.ApiError;
import java.util.List;

public class InvalidFilterException extends RuntimeException {

    private final List<ApiError> errors;

    public InvalidFilterException(String field, String message) {
        super(message);
        this.errors = List.of(new ApiError(field, message));
    }

    public List<ApiError> getErrors() {
        return errors;
    }
}
