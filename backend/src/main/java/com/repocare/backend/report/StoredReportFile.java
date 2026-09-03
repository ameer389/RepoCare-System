package com.repocare.backend.report;

public record StoredReportFile(
        String storagePath,
        String fileName,
        String contentType,
        byte[] content
) {
}
