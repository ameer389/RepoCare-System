package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.List;

public interface PanelParser {
    DetectedReportType panelType();

    List<RawBiomarkerCandidate> parse(NormalizedDocument document, PanelDetectionResult detectionResult);
}
