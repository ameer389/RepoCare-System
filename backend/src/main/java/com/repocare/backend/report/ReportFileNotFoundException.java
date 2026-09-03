package com.repocare.backend.report;

import com.repocare.backend.common.exception.ResourceNotFoundException;

public class ReportFileNotFoundException extends ResourceNotFoundException {

    public ReportFileNotFoundException() {
        super("Original report file not found.");
    }
}
