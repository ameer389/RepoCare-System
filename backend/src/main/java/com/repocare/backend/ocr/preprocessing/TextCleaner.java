package com.repocare.backend.ocr.preprocessing;

import org.springframework.stereotype.Component;

@Component
public class TextCleaner {
    public String clean(String rawText) {
        return rawText == null ? "" : rawText.trim();
    }
}
