package com.repocare.backend.report;

public class ReportFileStorageException extends RuntimeException {

    public ReportFileStorageException(String message) {
        super(message);
    }

    public ReportFileStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
