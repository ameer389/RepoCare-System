package com.repocare.backend.ocr.aggregation;

import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import org.springframework.stereotype.Component;

@Component
public class ExtractionAggregator {
    public BiomarkerExtractionResult aggregate(BiomarkerExtractionResult result) {
        result.setAggregated(true);
        return result;
    }
}
