package com.repocare.backend.ocr.validation;

import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import org.springframework.stereotype.Component;

@Component
public class ExtractionValidator {
    public void validate(BiomarkerExtractionResult result) {
        if (result == null) {
            throw new IllegalArgumentException("Extraction result cannot be null.");
        }
    }
}
