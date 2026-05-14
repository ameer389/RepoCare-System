package com.repocare.backend.ocr.providers;

public interface OcrProvider {
    String extractText(byte[] reportFile);
}
