package com.repocare.backend.ocr.parsers;

import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import com.repocare.backend.ocr.models.ReportType;
import org.springframework.stereotype.Component;

@Component
public class GlucoseParser {
    public BiomarkerExtractionResult parse(String cleanedText) {
        return new BiomarkerExtractionResult(ReportType.GLUCOSE);
    }
}
