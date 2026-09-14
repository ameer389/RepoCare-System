package com.repocare.backend.report.structured;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.parsing.RawBiomarkerCandidate;
import com.repocare.backend.report.rules.DemographicContext;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class StageECountUnitPipelineTests {

    private final StructuredReportPipeline pipeline = new StructuredReportPipeline();

    @ParameterizedTest
    @ValueSource(strings = {"10*3/uL", "10^3/uL", "10³/µL", "10*9/L", "10^9/L", "10⁹/L"})
    void wbcEquivalentCountUnitsPreserveValueAndReference(String unit) {
        StructuredBiomarker wbc = structure(candidate("WBC", "5.20", unit, "3.77-11.70"), "WBC");

        assertThat(wbc.value()).isEqualByComparingTo("5.20");
        assertThat(wbc.unit()).isEqualTo("10^3/µL");
        assertThat(wbc.referenceMin()).isEqualByComparingTo("3.77");
        assertThat(wbc.referenceMax()).isEqualByComparingTo("11.70");
        assertThat(wbc.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(wbc.usable()).isTrue();
    }

    @Test
    void plateletStarExponentCountSurvivesWithoutScaling() {
        StructuredBiomarker platelet = structure(candidate("Platelet Count", "190", "10*3/uL", "171-357"), "PLT");

        assertThat(platelet.value()).isEqualByComparingTo("190");
        assertThat(platelet.unit()).isEqualTo("10^3/µL");
        assertThat(platelet.referenceMin()).isEqualByComparingTo("171");
        assertThat(platelet.referenceMax()).isEqualByComparingTo("357");
        assertThat(platelet.usable()).isTrue();
    }

    private StructuredBiomarker structure(RawBiomarkerCandidate candidate, String code) {
        StructuredReportResult result = pipeline.structure(List.of(candidate), Set.of(DetectedReportType.CBC),
                new DemographicContext(null, null));
        return result.biomarkers().stream()
                .filter(biomarker -> biomarker.panelType() == DetectedReportType.CBC && biomarker.code().equals(code))
                .findFirst().orElseThrow();
    }

    private RawBiomarkerCandidate candidate(String label, String value, String unit, String reference) {
        return new RawBiomarkerCandidate(DetectedReportType.CBC, label, value, ValueComparator.EQ,
                unit, reference, "", 1, 1, label + " " + value + " " + unit + " " + reference);
    }
}
