package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.util.List;

abstract class AbstractPanelParser implements PanelParser {

    private final DetectedReportType panelType;
    private final ReportRowExtractor rowExtractor;

    AbstractPanelParser(DetectedReportType panelType) {
        this.panelType = panelType;
        this.rowExtractor = new ReportRowExtractor(new BiomarkerCatalog());
    }

    @Override
    public DetectedReportType panelType() {
        return panelType;
    }

    @Override
    public List<RawBiomarkerCandidate> parse(NormalizedDocument document, PanelDetectionResult detectionResult) {
        return rowExtractor.extract(document, panelType).stream()
                .filter(row -> !row.blocked())
                .filter(row -> include(row, document))
                .map(ParsedRow::candidate)
                .toList();
    }

    protected boolean include(ParsedRow row, NormalizedDocument document) {
        return true;
    }
}
