package com.repocare.backend.ocr.providers;

import org.springframework.stereotype.Component;

@Component
public class StubOcrProvider implements OcrProvider {
    @Override
    public String extractText(byte[] reportFile) {
        return "";
    }
}
