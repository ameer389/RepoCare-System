package com.repocare.backend.report.extraction;

public record OcrRequest(
        byte[] content,
        String contentType,
        String fileName
) {
    public OcrRequest {
        content = content == null ? new byte[0] : content.clone();
    }

    @Override
    public byte[] content() {
        return content.clone();
    }
}
