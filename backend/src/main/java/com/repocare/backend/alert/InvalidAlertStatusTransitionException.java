package com.repocare.backend.alert;

import com.repocare.backend.common.response.ApiError;
import java.util.List;

/** A requested alert status change that the v1 lifecycle does not allow (400, shared/api-contracts/alerts.md). */
public class InvalidAlertStatusTransitionException extends RuntimeException {

    private final List<ApiError> errors;

    public InvalidAlertStatusTransitionException(String message) {
        super(message);
        this.errors = List.of(new ApiError("status", message));
    }

    public List<ApiError> getErrors() {
        return errors;
    }
}
