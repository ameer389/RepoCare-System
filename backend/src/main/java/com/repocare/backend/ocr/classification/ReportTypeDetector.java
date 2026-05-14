package com.repocare.backend.ocr.classification;

import com.repocare.backend.ocr.models.ReportType;
import org.springframework.stereotype.Component;

@Component
public class ReportTypeDetector {
    public ReportType detect(String cleanedText) {
        String lowerText = cleanedText == null ? "" : cleanedText.toLowerCase();
        if (lowerText.contains("hemoglobin") || lowerText.contains("wbc")) {
            return ReportType.CBC;
        }
        if (lowerText.contains("cholesterol") || lowerText.contains("triglycerides")) {
            return ReportType.LIPID_PROFILE;
        }
        if (lowerText.contains("glucose")) {
            return ReportType.GLUCOSE;
        }
        return ReportType.UNKNOWN;
    }
}
