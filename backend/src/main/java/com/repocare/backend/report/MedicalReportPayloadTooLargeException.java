package com.repocare.backend.report;

public class MedicalReportPayloadTooLargeException extends RuntimeException {

    public MedicalReportPayloadTooLargeException(String message) {
        super(message);
    }
}
