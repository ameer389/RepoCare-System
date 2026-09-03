package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class InterpretationCategoryResolverTests {

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();
    private final InterpretationCategoryResolver resolver = new InterpretationCategoryResolver();

    @Test
    void resolvesLockedLipidCategoryBoundaries() {
        assertCategory("TOTAL_CHOLESTEROL", "199.9", InterpretationCategory.DESIRABLE);
        assertCategory("TOTAL_CHOLESTEROL", "200", InterpretationCategory.BORDERLINE_HIGH);
        assertCategory("TOTAL_CHOLESTEROL", "239", InterpretationCategory.BORDERLINE_HIGH);
        assertNoCategory(DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL", "239.5", BiologicalSex.MALE);
        assertCategory("TOTAL_CHOLESTEROL", "240", InterpretationCategory.HIGH);
        assertCategory("TRIGLYCERIDES", "149.9", InterpretationCategory.NORMAL);
        assertCategory("TRIGLYCERIDES", "150", InterpretationCategory.BORDERLINE_HIGH);
        assertCategory("TRIGLYCERIDES", "199", InterpretationCategory.BORDERLINE_HIGH);
        assertCategory("TRIGLYCERIDES", "200", InterpretationCategory.HIGH);
        assertCategory("TRIGLYCERIDES", "499", InterpretationCategory.HIGH);
        assertNoCategory(DetectedReportType.LIPID_PROFILE, "TRIGLYCERIDES", "499.5", BiologicalSex.MALE);
        assertCategory("TRIGLYCERIDES", "500", InterpretationCategory.VERY_HIGH);
        assertCategory("LDL_C", "99.9", InterpretationCategory.DESIRABLE);
        assertCategory("LDL_C", "100", InterpretationCategory.ABOVE_DESIRABLE);
        assertNoCategory(DetectedReportType.LIPID_PROFILE, "LDL_C", "129.5", BiologicalSex.MALE);
        assertCategory("LDL_C", "130", InterpretationCategory.BORDERLINE_HIGH);
        assertCategory("LDL_C", "160", InterpretationCategory.HIGH);
        assertCategory("LDL_C", "190", InterpretationCategory.VERY_HIGH);
        assertCategory("NON_HDL_C", "130", InterpretationCategory.ABOVE_DESIRABLE);
        assertNoCategory(DetectedReportType.LIPID_PROFILE, "NON_HDL_C", "159.5", BiologicalSex.MALE);
        assertCategory("NON_HDL_C", "220", InterpretationCategory.VERY_HIGH);
    }

    @Test
    void resolvesSexAwareHdlAndGlucoseCategoryBoundaries() {
        assertThat(resolve(DetectedReportType.LIPID_PROFILE, "HDL_C", "39.9", BiologicalSex.MALE)).contains(InterpretationCategory.LOW);
        assertThat(resolve(DetectedReportType.LIPID_PROFILE, "HDL_C", "40", BiologicalSex.MALE)).contains(InterpretationCategory.ACCEPTABLE);
        assertThat(resolve(DetectedReportType.LIPID_PROFILE, "HDL_C", "49.9", BiologicalSex.FEMALE)).contains(InterpretationCategory.LOW);
        assertThat(resolve(DetectedReportType.LIPID_PROFILE, "HDL_C", "50", BiologicalSex.FEMALE)).contains(InterpretationCategory.ACCEPTABLE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "69.9", BiologicalSex.MALE)).contains(InterpretationCategory.LOW);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "70", BiologicalSex.MALE)).contains(InterpretationCategory.NORMAL);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "100", BiologicalSex.MALE)).contains(InterpretationCategory.NORMAL);
        assertNoCategory(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "100.5", BiologicalSex.MALE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "101", BiologicalSex.MALE)).contains(InterpretationCategory.IMPAIRED_FASTING_RANGE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "125", BiologicalSex.MALE)).contains(InterpretationCategory.IMPAIRED_FASTING_RANGE);
        assertNoCategory(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "125.5", BiologicalSex.MALE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "126", BiologicalSex.MALE)).contains(InterpretationCategory.DIABETES_RANGE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM", "140", BiologicalSex.MALE)).contains(InterpretationCategory.NORMAL);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM", "140.1", BiologicalSex.MALE)).contains(InterpretationCategory.HIGH);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "5.6", BiologicalSex.MALE)).contains(InterpretationCategory.NORMAL);
        assertNoCategory(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "5.65", BiologicalSex.MALE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "5.7", BiologicalSex.MALE)).contains(InterpretationCategory.INCREASED_RISK);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "6.4", BiologicalSex.MALE)).contains(InterpretationCategory.INCREASED_RISK);
        assertNoCategory(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "6.45", BiologicalSex.MALE);
        assertThat(resolve(DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "6.5", BiologicalSex.MALE)).contains(InterpretationCategory.DIABETES_RANGE);
    }

    @Test
    void doesNotInventCategoriesForUnapprovedBiomarkersOrUnsafeDemographics() {
        assertThat(resolve(DetectedReportType.CBC, "HGB", "14", BiologicalSex.MALE)).isEmpty();
        assertThat(resolver.resolve(definition(DetectedReportType.BLOOD_GLUCOSE, "HBA1C"),
                new BiomarkerMeasurement(new BigDecimal("6.5"), ValueComparator.EQ, "%"),
                new DemographicContext(12, BiologicalSex.FEMALE))).isEmpty();
        assertThat(resolver.resolve(definition(DetectedReportType.LIPID_PROFILE, "LDL_C"),
                new BiomarkerMeasurement(new BigDecimal("130"), ValueComparator.GT, "mg/dL"),
                new DemographicContext(35, BiologicalSex.MALE))).isEmpty();
    }

    private void assertCategory(String code, String value, InterpretationCategory category) {
        assertThat(resolve(DetectedReportType.LIPID_PROFILE, code, value, BiologicalSex.MALE)).contains(category);
    }

    private void assertNoCategory(DetectedReportType panel, String code, String value, BiologicalSex sex) {
        assertThat(resolve(panel, code, value, sex)).isEmpty();
    }

    private java.util.Optional<InterpretationCategory> resolve(DetectedReportType panel, String code, String value, BiologicalSex sex) {
        return resolver.resolve(
                definition(panel, code),
                new BiomarkerMeasurement(new BigDecimal(value), ValueComparator.EQ, definition(panel, code).canonicalUnit()),
                new DemographicContext(35, sex));
    }

    private BiomarkerDefinition definition(DetectedReportType panelType, String code) {
        return catalog.find(panelType, code).orElseThrow();
    }
}
