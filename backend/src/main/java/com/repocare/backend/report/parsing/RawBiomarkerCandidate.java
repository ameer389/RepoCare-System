package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;

public record RawBiomarkerCandidate(
        DetectedReportType candidatePanelType,
        String rawLabel,
        String rawValueText,
        ValueComparator valueComparator,
        String rawUnitText,
        String rawReferenceRangeText,
        String rawLabFlag,
        int pageNumber,
        int lineNumber,
        String localRowText
) {
    public RawBiomarkerCandidate {
        if (candidatePanelType == null) {
            throw new IllegalArgumentException("Candidate panel type is required.");
        }
        rawLabel = rawLabel == null ? "" : rawLabel;
        rawValueText = rawValueText == null ? "" : rawValueText;
        rawUnitText = rawUnitText == null ? "" : rawUnitText;
        rawReferenceRangeText = rawReferenceRangeText == null ? "" : rawReferenceRangeText;
        rawLabFlag = rawLabFlag == null ? "" : rawLabFlag;
        if (pageNumber < 1) {
            throw new IllegalArgumentException("Page number must be one-based.");
        }
        if (lineNumber < 1) {
            throw new IllegalArgumentException("Line number must be one-based.");
        }
        localRowText = localRowText == null ? "" : localRowText;
    }
}
