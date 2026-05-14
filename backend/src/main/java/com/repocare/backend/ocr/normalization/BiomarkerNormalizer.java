package com.repocare.backend.ocr.normalization;

import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import org.springframework.stereotype.Component;

@Component
public class BiomarkerNormalizer {
    public void normalize(BiomarkerExtractionResult result) {
        result.setNormalized(true);
    }
}
