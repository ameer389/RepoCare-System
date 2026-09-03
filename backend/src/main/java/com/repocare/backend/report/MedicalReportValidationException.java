package com.repocare.backend.report;

import com.repocare.backend.common.response.ApiError;
import java.util.List;

public class MedicalReportValidationException extends RuntimeException {

    private final List<ApiError> errors;

    public MedicalReportValidationException(List<ApiError> errors) {
        super("Validation failed.");
        this.errors = List.copyOf(errors);
    }

    public List<ApiError> getErrors() {
        return errors;
    }
}
