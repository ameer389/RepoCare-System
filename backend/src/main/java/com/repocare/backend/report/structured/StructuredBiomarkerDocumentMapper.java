package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.BiomarkerDocument;
import java.math.BigDecimal;
import java.util.List;

public final class StructuredBiomarkerDocumentMapper {

    public List<BiomarkerDocument> toDocuments(StructuredReportResult result) {
        if (result == null) {
            return List.of();
        }
        return result.biomarkers().stream()
                .map(this::toDocument)
                .toList();
    }

    private BiomarkerDocument toDocument(StructuredBiomarker biomarker) {
        return new BiomarkerDocument(
                biomarker.code(),
                biomarker.displayName(),
                biomarker.panelType(),
                doubleValue(biomarker.value()),
                biomarker.valueComparator(),
                biomarker.unit(),
                doubleValue(biomarker.referenceMin()),
                doubleValue(biomarker.referenceMax()),
                biomarker.referenceRule(),
                biomarker.referenceSource(),
                biomarker.referenceRangeRaw(),
                biomarker.flag(),
                biomarker.order());
    }

    private Double doubleValue(BigDecimal value) {
        return value == null ? null : value.doubleValue();
    }
}
