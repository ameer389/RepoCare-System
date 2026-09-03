package com.repocare.backend.report;

public record OriginalReportFile(
        String uid,
        String reportId,
        String fileName,
        String contentType,
        byte[] content
) {
}
