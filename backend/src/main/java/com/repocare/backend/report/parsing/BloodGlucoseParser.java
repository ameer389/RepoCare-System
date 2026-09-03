package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.util.List;

public final class BloodGlucoseParser extends AbstractPanelParser {

    private final ReportRowExtractor rowExtractor = new ReportRowExtractor(new BiomarkerCatalog());

    public BloodGlucoseParser() {
        super(DetectedReportType.BLOOD_GLUCOSE);
    }

    @Override
    public List<RawBiomarkerCandidate> parse(NormalizedDocument document, PanelDetectionResult detectionResult) {
        return rowExtractor.extract(document, panelType()).stream()
                .filter(row -> !row.blocked())
                .filter(row -> include(row, document))
                .map(row -> applyTimingContext(row, document))
                .toList();
    }

    @Override
    protected boolean include(ParsedRow row, NormalizedDocument document) {
        String code = row.definition().code();
        String normalized = ReportRowExtractor.normalizeForAlias(row.line().text());
        if (normalized.contains("ogtt") || normalized.contains("oral glucose tolerance")) {
            return false;
        }
        if (code.equals("GLUCOSE_POSTPRANDIAL_2H")) {
            return normalized.startsWith("ppbs ")
                    || normalized.contains("2-hour")
                    || normalized.contains("2h ")
                    || normalized.contains("2 hours")
                    || normalized.contains("2hr");
        }
        if (code.equals("GLUCOSE_UNSPECIFIED")) {
            return ReportRowExtractor.hasBloodChemistryContext(document, row.line());
        }
        return true;
    }

    private RawBiomarkerCandidate applyTimingContext(ParsedRow row, NormalizedDocument document) {
        if (!row.definition().code().equals("GLUCOSE_UNSPECIFIED")) {
            return row.candidate();
        }
        String contextualLabel = contextualLabel(document, row.line());
        if (contextualLabel == null) {
            return row.candidate();
        }
        RawBiomarkerCandidate candidate = row.candidate();
        return new RawBiomarkerCandidate(
                candidate.candidatePanelType(),
                contextualLabel,
                candidate.rawValueText(),
                candidate.valueComparator(),
                candidate.rawUnitText(),
                candidate.rawReferenceRangeText(),
                candidate.rawLabFlag(),
                candidate.pageNumber(),
                candidate.lineNumber(),
                candidate.localRowText());
    }

    private String contextualLabel(NormalizedDocument document, NormalizedLine rowLine) {
        List<NormalizedLine> lines = document.lines();
        for (int index = lines.size() - 1; index >= 0; index--) {
            NormalizedLine candidate = lines.get(index);
            if (candidate.pageNumber() != rowLine.pageNumber() || candidate.lineNumber() >= rowLine.lineNumber()) {
                continue;
            }
            int distance = rowLine.lineNumber() - candidate.lineNumber();
            if (distance > 2) {
                return null;
            }
            String normalized = ReportRowExtractor.normalizeForAlias(candidate.text());
            if (isFastingHeading(normalized)) {
                return "Fasting Blood Sugar";
            }
            if (isTwoHourPostMealHeading(normalized)) {
                return "2-Hour Postprandial Glucose";
            }
        }
        return null;
    }

    private boolean isFastingHeading(String normalized) {
        return normalized.equals("fasting sugar") || normalized.equals("fasting blood sugar");
    }

    private boolean isTwoHourPostMealHeading(String normalized) {
        return normalized.equals("2 hrs after lunch")
                || normalized.equals("2 hr after lunch")
                || normalized.equals("2 hours after lunch");
    }
}
