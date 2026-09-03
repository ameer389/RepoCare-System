package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class PanelParserRegistry {

    private final Map<DetectedReportType, PanelParser> parsers;

    public PanelParserRegistry(List<PanelParser> parsers) {
        EnumMap<DetectedReportType, PanelParser> indexed = new EnumMap<>(DetectedReportType.class);
        for (PanelParser parser : parsers == null ? List.<PanelParser>of() : parsers) {
            PanelParser previous = indexed.put(parser.panelType(), parser);
            if (previous != null) {
                throw new IllegalArgumentException("Duplicate parser for panel: " + parser.panelType());
            }
        }
        this.parsers = Map.copyOf(indexed);
    }

    public static PanelParserRegistry v1Default() {
        return new PanelParserRegistry(List.of(
                new CbcReportParser(),
                new LftReportParser(),
                new KftReportParser(),
                new LipidProfileParser(),
                new BloodGlucoseParser()));
    }

    public List<RawBiomarkerCandidate> parseDetectedPanels(NormalizedDocument document, PanelDetectionResult detectionResult) {
        if (detectionResult == null || detectionResult.detectedPanelTypes().isEmpty()) {
            return List.of();
        }
        for (DetectedReportType panelType : DetectedReportType.values()) {
            if (detectionResult.detectedPanelTypes().contains(panelType) && !parsers.containsKey(panelType)) {
                throw new IllegalStateException("Missing parser for detected panel: " + panelType);
            }
        }
        List<RawBiomarkerCandidate> candidates = new ArrayList<>();
        for (DetectedReportType panelType : DetectedReportType.values()) {
            if (detectionResult.detectedPanelTypes().contains(panelType)) {
                candidates.addAll(parsers.get(panelType).parse(document, detectionResult));
            }
        }
        return List.copyOf(candidates);
    }
}
