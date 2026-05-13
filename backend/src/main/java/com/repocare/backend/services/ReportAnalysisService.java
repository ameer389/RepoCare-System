package com.repocare.backend.services;

import com.repocare.backend.dto.ReportInsightResponse;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class ReportAnalysisService {
    public ReportInsightResponse analyzeUploadedReport() {
        return new ReportInsightResponse(
                "Report analysis workflow placeholder.",
                List.of("OCR, biomarker extraction, and AI interpretation belong in backend services."),
                "RepoCare provides educational health insights and does not replace medical advice."
        );
    }
}

