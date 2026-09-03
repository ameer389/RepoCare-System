package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class CategoricalReferencePolicyTests {

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();
    private final TrustedReferenceCatalog trustedReferenceCatalog = new TrustedReferenceCatalog();

    @Test
    void evaluatesLockedTotalCholesterolBoundariesAndDecimalGap() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL", BiologicalSex.MALE);

        assertEvaluation(policy, "199.9", "NORMAL", InterpretationCategory.DESIRABLE);
        assertEvaluation(policy, "200", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertEvaluation(policy, "239", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertUnknown(policy, "239.5");
        assertEvaluation(policy, "240", "HIGH", InterpretationCategory.HIGH);
    }

    @Test
    void evaluatesLockedTriglycerideBoundariesAndDecimalGap() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.LIPID_PROFILE, "TRIGLYCERIDES", BiologicalSex.MALE);

        assertEvaluation(policy, "149.9", "NORMAL", InterpretationCategory.NORMAL);
        assertEvaluation(policy, "150", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertEvaluation(policy, "199", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertEvaluation(policy, "200", "HIGH", InterpretationCategory.HIGH);
        assertEvaluation(policy, "499", "HIGH", InterpretationCategory.HIGH);
        assertUnknown(policy, "499.5");
        assertEvaluation(policy, "500", "HIGH", InterpretationCategory.VERY_HIGH);
    }

    @Test
    void evaluatesLockedLdlBoundariesAndDecimalGaps() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.LIPID_PROFILE, "LDL_C", BiologicalSex.MALE);

        assertEvaluation(policy, "99.9", "NORMAL", InterpretationCategory.DESIRABLE);
        assertEvaluation(policy, "100", "HIGH", InterpretationCategory.ABOVE_DESIRABLE);
        assertEvaluation(policy, "129", "HIGH", InterpretationCategory.ABOVE_DESIRABLE);
        assertUnknown(policy, "129.5");
        assertEvaluation(policy, "130", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertEvaluation(policy, "159", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertUnknown(policy, "159.5");
        assertEvaluation(policy, "160", "HIGH", InterpretationCategory.HIGH);
        assertEvaluation(policy, "189", "HIGH", InterpretationCategory.HIGH);
        assertUnknown(policy, "189.5");
        assertEvaluation(policy, "190", "HIGH", InterpretationCategory.VERY_HIGH);
    }

    @Test
    void evaluatesLockedNonHdlBoundariesAndDecimalGaps() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.LIPID_PROFILE, "NON_HDL_C", BiologicalSex.MALE);

        assertEvaluation(policy, "129.9", "NORMAL", InterpretationCategory.DESIRABLE);
        assertEvaluation(policy, "130", "HIGH", InterpretationCategory.ABOVE_DESIRABLE);
        assertEvaluation(policy, "159", "HIGH", InterpretationCategory.ABOVE_DESIRABLE);
        assertUnknown(policy, "159.5");
        assertEvaluation(policy, "160", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertEvaluation(policy, "189", "HIGH", InterpretationCategory.BORDERLINE_HIGH);
        assertUnknown(policy, "189.5");
        assertEvaluation(policy, "190", "HIGH", InterpretationCategory.HIGH);
        assertEvaluation(policy, "219", "HIGH", InterpretationCategory.HIGH);
        assertUnknown(policy, "219.5");
        assertEvaluation(policy, "220", "HIGH", InterpretationCategory.VERY_HIGH);
    }

    @Test
    void evaluatesSexAwareHdlWithoutInventingHighHdlFlag() {
        CategoricalReferencePolicy male = policy(DetectedReportType.LIPID_PROFILE, "HDL_C", BiologicalSex.MALE);
        CategoricalReferencePolicy female = policy(DetectedReportType.LIPID_PROFILE, "HDL_C", BiologicalSex.FEMALE);

        assertEvaluation(male, "39.9", "LOW", InterpretationCategory.LOW);
        assertEvaluation(male, "40", "NORMAL", InterpretationCategory.ACCEPTABLE);
        assertEvaluation(male, "80", "NORMAL", InterpretationCategory.ACCEPTABLE);
        assertEvaluation(female, "49.9", "LOW", InterpretationCategory.LOW);
        assertEvaluation(female, "50", "NORMAL", InterpretationCategory.ACCEPTABLE);
        assertThat(trustedReferenceCatalog.findCategoricalPolicy(definition(DetectedReportType.LIPID_PROFILE, "HDL_C"),
                new DemographicContext(35, null))).isEmpty();
    }

    @Test
    void evaluatesLockedFastingGlucoseBoundariesAndDecimalGaps() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", BiologicalSex.MALE);

        assertEvaluation(policy, "69.9", "LOW", InterpretationCategory.LOW);
        assertEvaluation(policy, "70", "NORMAL", InterpretationCategory.NORMAL);
        assertEvaluation(policy, "100", "NORMAL", InterpretationCategory.NORMAL);
        assertUnknown(policy, "100.5");
        assertEvaluation(policy, "101", "HIGH", InterpretationCategory.IMPAIRED_FASTING_RANGE);
        assertEvaluation(policy, "125", "HIGH", InterpretationCategory.IMPAIRED_FASTING_RANGE);
        assertUnknown(policy, "125.5");
        assertEvaluation(policy, "126", "HIGH", InterpretationCategory.DIABETES_RANGE);
    }

    @Test
    void evaluatesLockedRandomGlucoseBoundaries() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM", BiologicalSex.MALE);

        assertEvaluation(policy, "69.9", "LOW", InterpretationCategory.LOW);
        assertEvaluation(policy, "70", "NORMAL", InterpretationCategory.NORMAL);
        assertEvaluation(policy, "140", "NORMAL", InterpretationCategory.NORMAL);
        assertEvaluation(policy, "140.1", "HIGH", InterpretationCategory.HIGH);
    }

    @Test
    void evaluatesLockedHba1cBoundariesAndDecimalGaps() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", BiologicalSex.MALE);

        assertEvaluation(policy, "3.9", "LOW", InterpretationCategory.LOW);
        assertEvaluation(policy, "4.0", "NORMAL", InterpretationCategory.NORMAL);
        assertEvaluation(policy, "5.6", "NORMAL", InterpretationCategory.NORMAL);
        assertUnknown(policy, "5.65");
        assertEvaluation(policy, "5.7", "HIGH", InterpretationCategory.INCREASED_RISK);
        assertEvaluation(policy, "6.4", "HIGH", InterpretationCategory.INCREASED_RISK);
        assertUnknown(policy, "6.45");
        assertEvaluation(policy, "6.5", "HIGH", InterpretationCategory.DIABETES_RANGE);
    }

    @Test
    void comparatorEvaluationReturnsOnlyCertainCategoricalResults() {
        CategoricalReferencePolicy totalCholesterol = policy(DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL", BiologicalSex.MALE);
        CategoricalReferencePolicy fastingGlucose = policy(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", BiologicalSex.MALE);

        assertEvaluation(totalCholesterol, "240", ValueComparator.GT, "HIGH", InterpretationCategory.HIGH);
        assertUnknown(totalCholesterol, "239", ValueComparator.GT);
        assertUnknown(totalCholesterol, "200", ValueComparator.LTE);
        assertEvaluation(totalCholesterol, "199", ValueComparator.LTE, "NORMAL", InterpretationCategory.DESIRABLE);
        assertEvaluation(fastingGlucose, "126", ValueComparator.GTE, "HIGH", InterpretationCategory.DIABETES_RANGE);
        assertUnknown(fastingGlucose, "125", ValueComparator.GT);
        assertUnknown(fastingGlucose, "70", ValueComparator.LTE);
        assertEvaluation(fastingGlucose, "69", ValueComparator.LTE, "LOW", InterpretationCategory.LOW);
    }

    @Test
    void categoricalPoliciesAreImmutableOrderedAndAllowGaps() {
        CategoricalReferencePolicy policy = policy(DetectedReportType.LIPID_PROFILE, "LDL_C", BiologicalSex.MALE);

        assertThat(policy.bands()).extracting(CategoricalReferenceBand::lowerBoundary)
                .containsExactly(null, bd("100"), bd("130"), bd("160"), bd("190"));
        assertThat(policy.bandFor(bd("129.5"))).isEmpty();
        assertThatThrownBy(() -> policy.bands().add(policy.bands().get(0)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void validatesOverlappingCategoricalBands() {
        CategoricalReferenceBand first = new CategoricalReferenceBand(null, false, bd("10"), true, "NORMAL",
                InterpretationCategory.NORMAL, "source", "version");
        CategoricalReferenceBand second = new CategoricalReferenceBand(bd("10"), true, null, false, "HIGH",
                InterpretationCategory.HIGH, "source", "version");

        assertThatThrownBy(() -> new CategoricalReferencePolicy("X", "mg/dL", List.of(first, second)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("non-overlapping");
    }

    private CategoricalReferencePolicy policy(DetectedReportType panelType, String code, BiologicalSex sex) {
        return trustedReferenceCatalog.findCategoricalPolicy(definition(panelType, code), new DemographicContext(35, sex))
                .orElseThrow();
    }

    private BiomarkerDefinition definition(DetectedReportType panelType, String code) {
        return catalog.find(panelType, code).orElseThrow();
    }

    private void assertEvaluation(CategoricalReferencePolicy policy, String value, String flag, InterpretationCategory category) {
        assertEvaluation(policy, value, ValueComparator.EQ, flag, category);
    }

    private void assertEvaluation(CategoricalReferencePolicy policy, String value, ValueComparator comparator, String flag, InterpretationCategory category) {
        CategoricalEvaluation evaluation = policy.evaluate(new BiomarkerMeasurement(bd(value), comparator, policy.unit()));

        assertThat(evaluation.publicFlag()).isEqualTo(flag);
        assertThat(evaluation.interpretationCategory()).isEqualTo(category);
    }

    private void assertUnknown(CategoricalReferencePolicy policy, String value) {
        assertUnknown(policy, value, ValueComparator.EQ);
    }

    private void assertUnknown(CategoricalReferencePolicy policy, String value, ValueComparator comparator) {
        CategoricalEvaluation evaluation = policy.evaluate(new BiomarkerMeasurement(bd(value), comparator, policy.unit()));

        assertThat(evaluation.publicFlag()).isNull();
        assertThat(evaluation.interpretationCategory()).isEqualTo(InterpretationCategory.UNKNOWN);
    }

    private BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}
