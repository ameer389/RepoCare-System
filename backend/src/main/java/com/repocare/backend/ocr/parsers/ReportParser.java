package com.repocare.backend.ocr.parsers;

import com.repocare.backend.ocr.models.BiomarkerExtractionResult;
import com.repocare.backend.ocr.models.ReportType;

public interface ReportParser {
    BiomarkerExtractionResult parse(String cleanedText, ReportType reportType);
}
