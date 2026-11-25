package com.repocare.backend.report;

import com.repocare.backend.common.response.ApiError;
import java.util.List;

/** A well-formed upload field that breaks a limit (422, shared/api-contracts/medical-reports.md). */
public class MedicalReportUnprocessableException extends RuntimeException {

    private final List<ApiError> errors;

    public MedicalReportUnprocessableException(List<ApiError> errors) {
        super("Medical report request could not be processed.");
        this.errors = List.copyOf(errors);
    }

    public List<ApiError> getErrors() {
        return errors;
    }
}
