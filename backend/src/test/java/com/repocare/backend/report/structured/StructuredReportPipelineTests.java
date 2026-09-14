package com.repocare.backend.report.structured;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.parsing.RawBiomarkerCandidate;
import com.repocare.backend.report.rules.BiologicalSex;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.rules.InterpretationCategory;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StructuredReportPipelineTests {

    private final StructuredReportPipeline pipeline = new StructuredReportPipeline();

    @Test
    void structuresAllFivePanelsWithAliasMappingConversionsReferencesFallbacksAndCategories() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "150", "g/L", "130 - 170", 1),
                        candidate(DetectedReportType.LFT, "SGPT", "31", "IU/L", "<55", 2),
                        candidate(DetectedReportType.KFT, "eGFR", ">60", "mL/min/1.73m2", "", 3),
                        candidate(DetectedReportType.LIPID_PROFILE, "TC", "182", "mg/dL", "", 4),
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "FBS", "110", "mg/dL", "", 5)),
                Set.of(DetectedReportType.BLOOD_GLUCOSE, DetectedReportType.LIPID_PROFILE, DetectedReportType.KFT,
                        DetectedReportType.LFT, DetectedReportType.CBC),
                adultMale());

        assertThat(result.detectedReportTypes()).containsExactly(
                DetectedReportType.CBC,
                DetectedReportType.LFT,
                DetectedReportType.KFT,
                DetectedReportType.LIPID_PROFILE,
                DetectedReportType.BLOOD_GLUCOSE);
        assertThat(result.biomarkers()).hasSize(61);
        assertThat(result.hasUsableSupportedEvidence()).isTrue();

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.value()).isEqualByComparingTo("15");
        assertThat(hgb.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(hgb.unit()).isEqualTo("g/dL");
        assertThat(hgb.referenceMin()).isEqualByComparingTo("13");
        assertThat(hgb.referenceMax()).isEqualByComparingTo("17");
        assertThat(hgb.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(hgb.flag()).isEqualTo("NORMAL");

        StructuredBiomarker alt = biomarker(result, DetectedReportType.LFT, "ALT");
        assertThat(alt.value()).isEqualByComparingTo("31");
        assertThat(alt.referenceRule()).isEqualTo(ReferenceRule.LT);
        assertThat(alt.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(alt.flag()).isEqualTo("NORMAL");

        StructuredBiomarker egfr = biomarker(result, DetectedReportType.KFT, "EGFR");
        assertThat(egfr.valueComparator()).isEqualTo(ValueComparator.GT);
        assertThat(egfr.referenceRule()).isEqualTo(ReferenceRule.GTE);
        assertThat(egfr.referenceSource()).isEqualTo(ReferenceSource.TRUSTED_FALLBACK);
        assertThat(egfr.flag()).isEqualTo("NORMAL");

        StructuredBiomarker totalCholesterol = biomarker(result, DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL");
        assertThat(totalCholesterol.flag()).isEqualTo("NORMAL");
        assertThat(totalCholesterol.interpretationCategory()).isEqualTo(InterpretationCategory.DESIRABLE);

        StructuredBiomarker fastingGlucose = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING");
        assertThat(fastingGlucose.flag()).isEqualTo("HIGH");
        assertThat(fastingGlucose.interpretationCategory()).isEqualTo(InterpretationCategory.IMPAIRED_FASTING_RANGE);
    }

    @Test
    void completesOnlyDetectedPanelsAndDoesNotDeriveMissingValues() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.KFT, "Urea", "26", "mg/dL", "", 1),
                        candidate(DetectedReportType.LFT, "Albumin", "4.1", "g/dL", "", 2)),
                Set.of(DetectedReportType.KFT, DetectedReportType.LFT),
                adultMale());

        assertThat(result.biomarkers()).hasSize(25);
        assertThat(result.biomarkers()).noneMatch(biomarker -> biomarker.panelType() == DetectedReportType.CBC);
        assertThat(biomarker(result, DetectedReportType.KFT, "UREA").usable()).isTrue();
        assertMissing(biomarker(result, DetectedReportType.KFT, "BUN"));
        assertMissing(biomarker(result, DetectedReportType.KFT, "EGFR"));
        assertMissing(biomarker(result, DetectedReportType.LFT, "GLOBULIN"));
        assertMissing(biomarker(result, DetectedReportType.LFT, "AG_RATIO"));
    }

    @Test
    void collapsesEquivalentDuplicatesAndDoesNotDependOnInputOrder() {
        RawBiomarkerCandidate later = candidate(DetectedReportType.CBC, "HGB", "14.20", "g/dL", "13 - 17", 8);
        RawBiomarkerCandidate earlier = candidate(DetectedReportType.CBC, "Hemoglobin", "14.2", "g/dL", "13 - 17", 3);

        StructuredReportResult first = pipeline.structure(List.of(later, earlier), Set.of(DetectedReportType.CBC), adultMale());
        StructuredReportResult second = pipeline.structure(List.of(earlier, later), Set.of(DetectedReportType.CBC), adultMale());

        assertThat(biomarker(first, DetectedReportType.CBC, "HGB")).isEqualTo(biomarker(second, DetectedReportType.CBC, "HGB"));
        assertThat(biomarker(first, DetectedReportType.CBC, "HGB").value()).isEqualByComparingTo("14.2");
    }

    @Test
    void collapsesEquivalentDuplicateMeasurementsAfterUnitNormalization() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "150", "g/L", "130 - 170", 1),
                        candidate(DetectedReportType.CBC, "Hemoglobin", "15", "g/dL", "13 - 17", 2)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.value()).isEqualByComparingTo("15");
        assertThat(hgb.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(hgb.conflicted()).isFalse();
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.REPORT);
    }

    @Test
    void collapsesConversionEquivalentLipidMeasurementsWithinReportedPrecision() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.LIPID_PROFILE, "Total Cholesterol", "221", "mg/dL", "", 1),
                        candidate(DetectedReportType.LIPID_PROFILE, "Total Cholesterol", "5.7", "mmol/L", "", 2),
                        candidate(DetectedReportType.LIPID_PROFILE, "Triglycerides", "1315", "mg/dL", "", 3),
                        candidate(DetectedReportType.LIPID_PROFILE, "Triglycerides", "14.8", "mmol/L", "", 4)),
                Set.of(DetectedReportType.LIPID_PROFILE),
                adultMale());

        StructuredBiomarker cholesterol = biomarker(result, DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL");
        StructuredBiomarker triglycerides = biomarker(result, DetectedReportType.LIPID_PROFILE, "TRIGLYCERIDES");
        assertThat(cholesterol.value()).isEqualByComparingTo("221");
        assertThat(cholesterol.conflicted()).isFalse();
        assertThat(triglycerides.value()).isEqualByComparingTo("1315");
        assertThat(triglycerides.conflicted()).isFalse();
    }

    @Test
    void materiallyDifferentConvertibleMeasurementsRemainConflicted() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.LIPID_PROFILE, "Total Cholesterol", "221", "mg/dL", "", 1),
                        candidate(DetectedReportType.LIPID_PROFILE, "Total Cholesterol", "7.2", "mmol/L", "", 2)),
                Set.of(DetectedReportType.LIPID_PROFILE),
                adultMale());

        StructuredBiomarker cholesterol = biomarker(result, DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL");
        assertThat(cholesterol.value()).isNull();
        assertThat(cholesterol.conflicted()).isTrue();
    }

    @Test
    void contradictoryCandidatesRemainUnresolvedWithoutFailingTheReport() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "g/dL", "13 - 17", 1),
                        candidate(DetectedReportType.CBC, "Hemoglobin", "10.2", "g/dL", "13 - 17", 2),
                        candidate(DetectedReportType.CBC, "WBC", "5.1", "10^3/uL", "", 3)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.value()).isNull();
        assertThat(hgb.valueComparator()).isNull();
        assertThat(hgb.flag()).isNull();
        assertThat(hgb.conflicted()).isTrue();
        assertThat(result.hasUsableSupportedEvidence()).isTrue();
        assertThat(biomarker(result, DetectedReportType.CBC, "WBC").usable()).isTrue();
    }

    @Test
    void referenceEvidenceDifferencesDoNotConflictEquivalentPatientMeasurements() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "g/dL", "13 - 17", 1),
                        candidate(DetectedReportType.CBC, "Hemoglobin", "14.20", "g/dL", "", 2),
                        candidate(DetectedReportType.CBC, "Hb", "14.200", "g/dL", "17 - 13", 3)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.value()).isEqualByComparingTo("14.2");
        assertThat(hgb.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(hgb.conflicted()).isFalse();
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(hgb.referenceMin()).isEqualByComparingTo("13");
        assertThat(hgb.referenceMax()).isEqualByComparingTo("17");
    }

    @Test
    void duplicateSameValidReportReferencesCollapseWithEquivalentPatientMeasurements() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "g/dL", "13 - 17", 1),
                        candidate(DetectedReportType.CBC, "Hemoglobin", "14.20", "g/dL", "13.0 - 17.0", 2)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.value()).isEqualByComparingTo("14.2");
        assertThat(hgb.conflicted()).isFalse();
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(hgb.referenceMin()).isEqualByComparingTo("13");
        assertThat(hgb.referenceMax()).isEqualByComparingTo("17");
    }

    @Test
    void conflictingValidReportReferencesFallBackWithoutDroppingPatientMeasurement() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "g/dL", "13 - 17", 1),
                        candidate(DetectedReportType.CBC, "Hemoglobin", "14.20", "g/dL", "12 - 16", 2)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.value()).isEqualByComparingTo("14.2");
        assertThat(hgb.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(hgb.conflicted()).isFalse();
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.TRUSTED_FALLBACK);
        assertThat(hgb.referenceMin()).isEqualByComparingTo("13.2");
    }

    @Test
    void comparatorEquivalentDuplicateMeasurementsUseComparatorEvidence() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.KFT, "eGFR", "60", ValueComparator.GT, "mL/min/1.73m2", "", 1),
                        candidate(DetectedReportType.KFT, "eGFR", ">60", ValueComparator.GT, "mL/min/1.73m2", "", 2)),
                Set.of(DetectedReportType.KFT),
                adultMale());

        StructuredBiomarker egfr = biomarker(result, DetectedReportType.KFT, "EGFR");
        assertThat(egfr.value()).isEqualByComparingTo("60");
        assertThat(egfr.valueComparator()).isEqualTo(ValueComparator.GT);
        assertThat(egfr.conflicted()).isFalse();
    }

    @Test
    void invalidNumericRowsUnsupportedUnitsAndCrossPanelAliasesAreIgnored() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14..2", "g/dL", "", 1),
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "kg", "", 2),
                        candidate(DetectedReportType.CBC, "ALT", "31", "U/L", "", 3)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        assertThat(result.hasUsableSupportedEvidence()).isFalse();
        assertMissing(biomarker(result, DetectedReportType.CBC, "HGB"));
        assertThat(result.biomarkers()).hasSize(23);
    }

    @Test
    void structuresRealCbcSmokeRowsAndLeavesMchcPercentUnsupported() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "TOTAL LEUKOCYTE COUNT", "5,100", "cumm", "4,800 - 10,800", 1),
                        candidate(DetectedReportType.CBC, "LYMPHOCYTE", "18", "%", "20 - 40", 2),
                        candidate(DetectedReportType.CBC, "MONOCYTES", "1", "%", "2 - 10", 3),
                        candidate(DetectedReportType.CBC, "HCT", "42", "%", "40 - 50", 4),
                        candidate(DetectedReportType.CBC, "MCV", "84.0", "fl", "83 - 101", 5),
                        candidate(DetectedReportType.CBC, "MCH", "30.0", "pg", "27 - 32", 6),
                        candidate(DetectedReportType.CBC, "MCHC", "35.7", "%", "31.5 - 34.5", 7)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker wbc = biomarker(result, DetectedReportType.CBC, "WBC");
        assertThat(wbc.value()).isEqualByComparingTo("5.1");
        assertThat(wbc.unit()).isEqualTo("10^3/\u00b5L");
        assertThat(wbc.referenceMin()).isEqualByComparingTo("4.8");
        assertThat(wbc.referenceMax()).isEqualByComparingTo("10.8");
        assertThat(wbc.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(wbc.flag()).isEqualTo("NORMAL");

        assertThat(biomarker(result, DetectedReportType.CBC, "LYMPH_PCT").value()).isEqualByComparingTo("18");
        assertThat(biomarker(result, DetectedReportType.CBC, "LYMPH_PCT").flag()).isEqualTo("LOW");
        assertThat(biomarker(result, DetectedReportType.CBC, "MONO_PCT").value()).isEqualByComparingTo("1");
        assertThat(biomarker(result, DetectedReportType.CBC, "MONO_PCT").flag()).isEqualTo("LOW");
        assertThat(biomarker(result, DetectedReportType.CBC, "HCT").value()).isEqualByComparingTo("42");
        assertThat(biomarker(result, DetectedReportType.CBC, "HCT").flag()).isEqualTo("NORMAL");
        assertThat(biomarker(result, DetectedReportType.CBC, "MCV").value()).isEqualByComparingTo("84");
        assertThat(biomarker(result, DetectedReportType.CBC, "MCV").flag()).isEqualTo("NORMAL");
        assertThat(biomarker(result, DetectedReportType.CBC, "MCH").value()).isEqualByComparingTo("30");
        assertThat(biomarker(result, DetectedReportType.CBC, "MCH").flag()).isEqualTo("NORMAL");
        assertMissing(biomarker(result, DetectedReportType.CBC, "MCHC"));
    }

    @Test
    void structuresRealLftSmokeRowsWithSexSpecificReportReferences() {
        StructuredReportResult male = lftSmokeResult(new DemographicContext(35, BiologicalSex.MALE));
        assertLftOneSidedReportReference(male, "ALT", "32", "45");
        assertLftOneSidedReportReference(male, "AST", "29", "40");
        assertLftOneSidedReportReference(male, "GGT", "28", "55");

        StructuredReportResult female = lftSmokeResult(new DemographicContext(35, BiologicalSex.FEMALE));
        assertLftOneSidedReportReference(female, "ALT", "32", "35");
        assertLftOneSidedReportReference(female, "AST", "29", "35");
        assertLftOneSidedReportReference(female, "GGT", "28", "38");

        StructuredBiomarker alp = biomarker(male, DetectedReportType.LFT, "ALP");
        assertThat(alp.value()).isEqualByComparingTo("94");
        assertThat(alp.referenceMin()).isEqualByComparingTo("40");
        assertThat(alp.referenceMax()).isEqualByComparingTo("129");
        assertThat(alp.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(alp.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(alp.flag()).isEqualTo("NORMAL");
    }

    @Test
    void structuresRealKftSmokeRowsWithSexSpecificRangesAndAnnotatedEgfrReference() {
        StructuredReportResult male = kftSmokeResult(new DemographicContext(35, BiologicalSex.MALE));
        assertKftRangeReportReference(male, "BICARBONATE", "25", "22", "29");
        assertKftRangeReportReference(male, "PHOSPHORUS", "3.7", "2.5", "4.5");
        assertKftRangeReportReference(male, "CREATININE", "0.9", "0.7", "1.3");
        assertKftRangeReportReference(male, "URIC_ACID", "5.4", "3.5", "7.2");
        assertKftEgfrReportReference(male);

        StructuredReportResult female = kftSmokeResult(new DemographicContext(35, BiologicalSex.FEMALE));
        assertKftRangeReportReference(female, "CREATININE", "0.9", "0.6", "1.1");
        assertKftRangeReportReference(female, "URIC_ACID", "5.4", "2.6", "6.0");

        StructuredReportResult unknown = kftSmokeResult(new DemographicContext(35, null));
        StructuredBiomarker unknownCreatinine = biomarker(unknown, DetectedReportType.KFT, "CREATININE");
        assertThat(unknownCreatinine.value()).isEqualByComparingTo("0.9");
        assertThat(unknownCreatinine.referenceRule()).isEqualTo(ReferenceRule.NONE);
        assertThat(unknownCreatinine.referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(unknownCreatinine.flag()).isNull();

        StructuredBiomarker unknownUricAcid = biomarker(unknown, DetectedReportType.KFT, "URIC_ACID");
        assertThat(unknownUricAcid.value()).isEqualByComparingTo("5.4");
        assertThat(unknownUricAcid.referenceRule()).isEqualTo(ReferenceRule.NONE);
        assertThat(unknownUricAcid.referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(unknownUricAcid.flag()).isNull();
    }

    @Test
    void structuresRealLipidSmokeBareCanonicalRatiosAndLeavesUnitlessNonHdlUnusable() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.LIPID_PROFILE, "LDL/HDL", "1.65", "", "1.5 - 3.5", 1),
                        candidate(DetectedReportType.LIPID_PROFILE, "Total Cholesterol/HDL", "3.27", "", "3.5 - 5", 2),
                        candidate(DetectedReportType.LIPID_PROFILE, "TG/HDL", "3.13", "", "", 3),
                        candidate(DetectedReportType.LIPID_PROFILE, "NON-HDL CHOLESTEROL", "125.00", "", "", 4)),
                Set.of(DetectedReportType.LIPID_PROFILE),
                adultMale());

        StructuredBiomarker ldlHdl = biomarker(result, DetectedReportType.LIPID_PROFILE, "LDL_HDL_RATIO");
        assertThat(ldlHdl.value()).isEqualByComparingTo("1.65");
        assertThat(ldlHdl.unit()).isNull();
        assertThat(ldlHdl.referenceMin()).isEqualByComparingTo("1.5");
        assertThat(ldlHdl.referenceMax()).isEqualByComparingTo("3.5");
        assertThat(ldlHdl.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(ldlHdl.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(ldlHdl.flag()).isEqualTo("NORMAL");

        StructuredBiomarker cholesterolHdl = biomarker(result, DetectedReportType.LIPID_PROFILE, "CHOL_HDL_RATIO");
        assertThat(cholesterolHdl.value()).isEqualByComparingTo("3.27");
        assertThat(cholesterolHdl.unit()).isNull();
        assertThat(cholesterolHdl.referenceMin()).isEqualByComparingTo("3.5");
        assertThat(cholesterolHdl.referenceMax()).isEqualByComparingTo("5");
        assertThat(cholesterolHdl.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(cholesterolHdl.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(cholesterolHdl.flag()).isEqualTo("LOW");

        StructuredBiomarker nonHdl = biomarker(result, DetectedReportType.LIPID_PROFILE, "NON_HDL_C");
        assertMissing(nonHdl);
        assertThat(result.biomarkers()).filteredOn(biomarker -> biomarker.usable()).extracting(StructuredBiomarker::code)
                .containsExactly("CHOL_HDL_RATIO", "LDL_HDL_RATIO");
    }

    @Test
    void structuresRealBloodGlucosePdfBoxFastingAndTwoHourPostprandialRows() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "Fasting Blood Sugar", "90", "mg/dl", "70-110", 1),
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "2-Hour Postprandial Glucose", "120", "mg/dl", "70-140", 2)),
                Set.of(DetectedReportType.BLOOD_GLUCOSE),
                adultMale());

        StructuredBiomarker fasting = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING");
        assertThat(fasting.value()).isEqualByComparingTo("90");
        assertThat(fasting.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(fasting.unit()).isEqualTo("mg/dL");
        assertThat(fasting.referenceMin()).isEqualByComparingTo("70");
        assertThat(fasting.referenceMax()).isEqualByComparingTo("110");
        assertThat(fasting.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(fasting.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(fasting.flag()).isEqualTo("NORMAL");

        StructuredBiomarker postprandial = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_POSTPRANDIAL_2H");
        assertThat(postprandial.value()).isEqualByComparingTo("120");
        assertThat(postprandial.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(postprandial.unit()).isEqualTo("mg/dL");
        assertThat(postprandial.referenceMin()).isEqualByComparingTo("70");
        assertThat(postprandial.referenceMax()).isEqualByComparingTo("140");
        assertThat(postprandial.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(postprandial.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(postprandial.flag()).isEqualTo("NORMAL");

        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM"));
        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_UNSPECIFIED"));
        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "HBA1C"));
    }

    @Test
    void bloodGlucoseMgPercentNormalizesForConcentrationWithoutChangingValueOrReference() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "Random Blood Sugar", "85", "mg %", "70 - 140", 1)),
                Set.of(DetectedReportType.BLOOD_GLUCOSE),
                adultMale());

        StructuredBiomarker random = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM");
        assertThat(random.value()).isEqualByComparingTo("85");
        assertThat(random.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(random.unit()).isEqualTo("mg/dL");
        assertThat(random.referenceMin()).isEqualByComparingTo("70");
        assertThat(random.referenceMax()).isEqualByComparingTo("140");
        assertThat(random.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(random.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(random.flag()).isEqualTo("NORMAL");

        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING"));
        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_UNSPECIFIED"));
        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "HBA1C"));
        assertMissing(biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_POSTPRANDIAL_2H"));
        assertThat(result.hasUsableSupportedEvidence()).isTrue();
    }

    @Test
    void bloodGlucoseCompactMgPercentNormalizesForConcentrationOnly() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "Random Blood Sugar", "85", "mg%", "70 - 140", 1),
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "HbA1c", "5.6", "%", "", 2)),
                Set.of(DetectedReportType.BLOOD_GLUCOSE),
                adultMale());

        StructuredBiomarker random = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM");
        assertThat(random.value()).isEqualByComparingTo("85");
        assertThat(random.unit()).isEqualTo("mg/dL");
        assertThat(random.referenceMin()).isEqualByComparingTo("70");
        assertThat(random.referenceMax()).isEqualByComparingTo("140");
        assertThat(random.referenceSource()).isEqualTo(ReferenceSource.REPORT);

        StructuredBiomarker hba1c = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "HBA1C");
        assertThat(hba1c.value()).isEqualByComparingTo("5.6");
        assertThat(hba1c.unit()).isEqualTo("%");
    }

    @Test
    void rejectsSexSpecificReportReferenceWhenSexIsUnknownWithoutGuessingBranch() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.LFT, "ALT", "32", "U/L", "Male: <45, Female: <35", 1)),
                Set.of(DetectedReportType.LFT),
                new DemographicContext(35, null));

        StructuredBiomarker alt = biomarker(result, DetectedReportType.LFT, "ALT");
        assertThat(alt.value()).isEqualByComparingTo("32");
        assertThat(alt.usable()).isTrue();
        assertThat(alt.referenceRule()).isEqualTo(ReferenceRule.NONE);
        assertThat(alt.referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(alt.flag()).isNull();
    }

    @Test
    void emptyDetectedPanelsProduceNoStructuredSchemaEvenWhenCandidatesExist() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "g/dL", "", 1)),
                Set.of(),
                adultMale());

        assertThat(result.detectedReportTypes()).isEmpty();
        assertThat(result.biomarkers()).isEmpty();
        assertThat(result.hasUsableSupportedEvidence()).isFalse();
    }

    @Test
    void invalidReportReferenceFallsBackAndValidReportReferenceBeatsFallback() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.CBC, "HGB", "14.2", "g/dL", "17 - 13", 1),
                        candidate(DetectedReportType.CBC, "WBC", "5.1", "10^3/uL", "1 - 20", 2)),
                Set.of(DetectedReportType.CBC),
                adultMale());

        StructuredBiomarker hgb = biomarker(result, DetectedReportType.CBC, "HGB");
        assertThat(hgb.referenceSource()).isEqualTo(ReferenceSource.TRUSTED_FALLBACK);
        assertThat(hgb.referenceMin()).isEqualByComparingTo("13.2");

        StructuredBiomarker wbc = biomarker(result, DetectedReportType.CBC, "WBC");
        assertThat(wbc.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(wbc.referenceMin()).isEqualByComparingTo("1");
        assertThat(wbc.referenceMax()).isEqualByComparingTo("20");
    }

    @Test
    void reportOnlyAndInsufficientDemographicFallbacksRemainWithoutReferenceOrFlag() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "Glucose", "91", "mg/dL", "", 1),
                        candidate(DetectedReportType.BLOOD_GLUCOSE, "HbA1c", "42", "mmol/mol", "", 2),
                        candidate(DetectedReportType.LIPID_PROFILE, "HDL", "51", "mg/dL", "", 3)),
                Set.of(DetectedReportType.BLOOD_GLUCOSE, DetectedReportType.LIPID_PROFILE),
                new DemographicContext(35, null));

        StructuredBiomarker unspecifiedGlucose = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_UNSPECIFIED");
        assertThat(unspecifiedGlucose.referenceRule()).isEqualTo(ReferenceRule.NONE);
        assertThat(unspecifiedGlucose.referenceSource()).isEqualTo(ReferenceSource.NONE);
        assertThat(unspecifiedGlucose.flag()).isNull();

        StructuredBiomarker hba1c = biomarker(result, DetectedReportType.BLOOD_GLUCOSE, "HBA1C");
        assertThat(hba1c.value()).isEqualByComparingTo("5.99416");
        assertThat(hba1c.flag()).isEqualTo("HIGH");
        assertThat(hba1c.interpretationCategory()).isEqualTo(InterpretationCategory.INCREASED_RISK);

        StructuredBiomarker hdl = biomarker(result, DetectedReportType.LIPID_PROFILE, "HDL_C");
        assertThat(hdl.referenceRule()).isEqualTo(ReferenceRule.NONE);
        assertThat(hdl.flag()).isNull();
    }

    @Test
    void boundedValuesProduceOnlyCertainComparatorAwareFlags() {
        StructuredReportResult result = pipeline.structure(List.of(
                        candidate(DetectedReportType.KFT, "eGFR", "<=60", "mL/min/1.73m2", "", 1),
                        candidate(DetectedReportType.LFT, "ALT", ">=55", "U/L", "<55", 2)),
                Set.of(DetectedReportType.KFT, DetectedReportType.LFT),
                adultMale());

        assertThat(biomarker(result, DetectedReportType.KFT, "EGFR").flag()).isNull();
        assertThat(biomarker(result, DetectedReportType.LFT, "ALT").flag()).isEqualTo("HIGH");
    }

    private RawBiomarkerCandidate candidate(
            DetectedReportType panelType,
            String label,
            String rawValue,
            String unit,
            String reference,
            int line
    ) {
        ValueComparator comparator = comparator(rawValue);
        return new RawBiomarkerCandidate(panelType, label, rawValue, comparator, unit, reference, "", 1, line, label + " " + rawValue);
    }

    private RawBiomarkerCandidate candidate(
            DetectedReportType panelType,
            String label,
            String rawValue,
            ValueComparator comparator,
            String unit,
            String reference,
            int line
    ) {
        return new RawBiomarkerCandidate(panelType, label, rawValue, comparator, unit, reference, "", 1, line, label + " " + rawValue);
    }

    private ValueComparator comparator(String rawValue) {
        if (rawValue.startsWith("<=")) {
            return ValueComparator.LTE;
        }
        if (rawValue.startsWith(">=")) {
            return ValueComparator.GTE;
        }
        if (rawValue.startsWith("<")) {
            return ValueComparator.LT;
        }
        if (rawValue.startsWith(">")) {
            return ValueComparator.GT;
        }
        return ValueComparator.EQ;
    }

    private StructuredBiomarker biomarker(StructuredReportResult result, DetectedReportType panelType, String code) {
        return result.biomarkers().stream()
                .filter(biomarker -> biomarker.panelType() == panelType && biomarker.code().equals(code))
                .findFirst()
                .orElseThrow();
    }

    private StructuredReportResult lftSmokeResult(DemographicContext demographics) {
        return pipeline.structure(List.of(
                        candidate(DetectedReportType.LFT, "ALT", "32", "U/L", "Male: <45, Female: <35", 1),
                        candidate(DetectedReportType.LFT, "AST", "29", "U/L", "Male: <40, Female: <35", 2),
                        candidate(DetectedReportType.LFT, "ALP", "94", "U/L", "40 - 129", 3),
                        candidate(DetectedReportType.LFT, "GGT", "28", "U/L", "Male: <55, Female: <38", 4)),
                Set.of(DetectedReportType.LFT),
                demographics);
    }

    private StructuredReportResult kftSmokeResult(DemographicContext demographics) {
        return pipeline.structure(List.of(
                        candidate(DetectedReportType.KFT, "CO2 Total", "25", "mmol/L", "22-29", 1),
                        candidate(DetectedReportType.KFT, "Inorganic Phosphate", "3.7", "mg/dL", "2.5-4.5", 2),
                        candidate(DetectedReportType.KFT, "Serum Creatinine", "0.9", "mg/dL", "Male: 0.7-1.3, Female: 0.6-1.1", 3),
                        candidate(DetectedReportType.KFT, "Serum Uric Acid", "5.4", "mg/dL", "Male: 3.5-7.2, Female: 2.6-6.0", 4),
                        candidate(DetectedReportType.KFT, "eGFR", "102", "mL/min/1.73m2", ">= 90 (Normal)", 5)),
                Set.of(DetectedReportType.KFT),
                demographics);
    }

    private void assertLftOneSidedReportReference(StructuredReportResult result, String code, String value, String maximum) {
        StructuredBiomarker biomarker = biomarker(result, DetectedReportType.LFT, code);
        assertThat(biomarker.value()).isEqualByComparingTo(value);
        assertThat(biomarker.referenceMin()).isNull();
        assertThat(biomarker.referenceMax()).isEqualByComparingTo(maximum);
        assertThat(biomarker.referenceRule()).isEqualTo(ReferenceRule.LT);
        assertThat(biomarker.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(biomarker.flag()).isEqualTo("NORMAL");
    }

    private void assertKftRangeReportReference(StructuredReportResult result, String code, String value, String minimum, String maximum) {
        StructuredBiomarker biomarker = biomarker(result, DetectedReportType.KFT, code);
        assertThat(biomarker.value()).isEqualByComparingTo(value);
        assertThat(biomarker.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(biomarker.referenceMin()).isEqualByComparingTo(minimum);
        assertThat(biomarker.referenceMax()).isEqualByComparingTo(maximum);
        assertThat(biomarker.referenceRule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(biomarker.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(biomarker.flag()).isEqualTo("NORMAL");
    }

    private void assertKftEgfrReportReference(StructuredReportResult result) {
        StructuredBiomarker egfr = biomarker(result, DetectedReportType.KFT, "EGFR");
        assertThat(egfr.value()).isEqualByComparingTo("102");
        assertThat(egfr.valueComparator()).isEqualTo(ValueComparator.EQ);
        assertThat(egfr.referenceMin()).isEqualByComparingTo("90");
        assertThat(egfr.referenceMax()).isNull();
        assertThat(egfr.referenceRule()).isEqualTo(ReferenceRule.GTE);
        assertThat(egfr.referenceSource()).isEqualTo(ReferenceSource.REPORT);
        assertThat(egfr.flag()).isEqualTo("NORMAL");
    }

    private void assertMissing(StructuredBiomarker biomarker) {
        assertThat(biomarker.value()).isNull();
        assertThat(biomarker.valueComparator()).isNull();
        assertThat(biomarker.flag()).isNull();
        assertThat(biomarker.usable()).isFalse();
    }

    private DemographicContext adultMale() {
        return new DemographicContext(35, BiologicalSex.MALE);
    }
}
