package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record PanelDetectionResult(
        Set<DetectedReportType> detectedPanelTypes,
        Map<DetectedReportType, List<DetectionEvidence>> evidenceByPanel
) {
    public PanelDetectionResult {
        detectedPanelTypes = detectedPanelTypes == null ? Set.of() : Set.copyOf(detectedPanelTypes);
        evidenceByPanel = evidenceByPanel == null ? Map.of() : copyEvidence(evidenceByPanel);
    }

    public List<DetectionEvidence> evidenceFor(DetectedReportType panelType) {
        return evidenceByPanel.getOrDefault(panelType, List.of());
    }

    private static Map<DetectedReportType, List<DetectionEvidence>> copyEvidence(Map<DetectedReportType, List<DetectionEvidence>> source) {
        java.util.EnumMap<DetectedReportType, List<DetectionEvidence>> copy = new java.util.EnumMap<>(DetectedReportType.class);
        source.forEach((panel, evidence) -> copy.put(panel, evidence == null ? List.of() : List.copyOf(evidence)));
        return Map.copyOf(copy);
    }
}
