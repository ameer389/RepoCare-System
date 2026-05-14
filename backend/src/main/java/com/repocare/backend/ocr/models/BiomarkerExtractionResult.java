package com.repocare.backend.ocr.models;

import java.util.ArrayList;
import java.util.List;

public class BiomarkerExtractionResult {
    private final ReportType reportType;
    private final List<CanonicalBiomarker> biomarkers = new ArrayList<>();
    private boolean normalized;
    private boolean aggregated;

    public BiomarkerExtractionResult(ReportType reportType) {
        this.reportType = reportType;
    }

    public ReportType getReportType() {
        return reportType;
    }

    public List<CanonicalBiomarker> getBiomarkers() {
        return biomarkers;
    }

    public boolean isNormalized() {
        return normalized;
    }

    public void setNormalized(boolean normalized) {
        this.normalized = normalized;
    }

    public boolean isAggregated() {
        return aggregated;
    }

    public void setAggregated(boolean aggregated) {
        this.aggregated = aggregated;
    }
}
