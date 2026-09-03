package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import com.repocare.backend.report.rules.ReferenceRange;
import com.repocare.backend.report.rules.ReferenceRangeValidator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class StructuredReportValidator {

    private static final Set<String> PUBLIC_FLAGS = Set.of("LOW", "NORMAL", "HIGH");

    private final BiomarkerCatalog catalog;
    private final ReferenceRangeValidator referenceRangeValidator;

    public StructuredReportValidator() {
        this(new BiomarkerCatalog(), new ReferenceRangeValidator());
    }

    StructuredReportValidator(BiomarkerCatalog catalog, ReferenceRangeValidator referenceRangeValidator) {
        this.catalog = catalog;
        this.referenceRangeValidator = referenceRangeValidator;
    }

    public void validate(StructuredReportResult result) {
        if (result == null) {
            throw new IllegalArgumentException("Structured report result is required.");
        }
        Set<DetectedReportType> detected = Set.copyOf(result.detectedReportTypes());
        Set<String> seen = new HashSet<>();
        DetectedReportType previousPanel = null;
        int previousOrder = 0;

        for (StructuredBiomarker biomarker : result.biomarkers()) {
            if (biomarker.panelType() == null || !detected.contains(biomarker.panelType())) {
                throw new IllegalArgumentException("Structured biomarker panel must be detected.");
            }
            BiomarkerDefinition definition = catalog.find(biomarker.panelType(), biomarker.code())
                    .orElseThrow(() -> new IllegalArgumentException("Structured biomarker code does not belong to its panel."));
            if (biomarker.unit() != null && definition.canonicalUnit() != null && !definition.canonicalUnit().equals(biomarker.unit())) {
                throw new IllegalArgumentException("Structured biomarker unit must match canonical unit.");
            }
            if (biomarker.value() == null != (biomarker.valueComparator() == null)) {
                throw new IllegalArgumentException("Value comparator must be null iff value is null.");
            }
            if (biomarker.flag() != null && !PUBLIC_FLAGS.contains(biomarker.flag())) {
                throw new IllegalArgumentException("Unsupported structured biomarker flag.");
            }
            ReferenceRange referenceRange = new ReferenceRange(
                    biomarker.referenceMin(),
                    biomarker.referenceMax(),
                    biomarker.referenceRule(),
                    biomarker.referenceSource(),
                    biomarker.unit(),
                    biomarker.referenceRangeRaw(),
                    null,
                    null);
            if (!referenceRangeValidator.isValid(definition, referenceRange)) {
                throw new IllegalArgumentException("Structured biomarker reference range is invalid.");
            }
            String key = biomarker.panelType() + ":" + biomarker.code();
            if (!seen.add(key)) {
                throw new IllegalArgumentException("Structured biomarker duplicates a canonical member.");
            }
            if (previousPanel != null) {
                int panelComparison = Integer.compare(previousPanel.ordinal(), biomarker.panelType().ordinal());
                if (panelComparison > 0 || (panelComparison == 0 && previousOrder > biomarker.order())) {
                    throw new IllegalArgumentException("Structured biomarkers must use stable canonical ordering.");
                }
            }
            previousPanel = biomarker.panelType();
            previousOrder = biomarker.order();
        }

        for (DetectedReportType panelType : result.detectedReportTypes()) {
            List<String> expectedCodes = catalog.byPanel(panelType).stream().map(BiomarkerDefinition::code).toList();
            List<String> actualCodes = result.biomarkers().stream()
                    .filter(biomarker -> biomarker.panelType() == panelType)
                    .map(StructuredBiomarker::code)
                    .toList();
            if (!actualCodes.equals(expectedCodes)) {
                throw new IllegalArgumentException("Structured report must complete every detected panel schema.");
            }
        }
    }
}
