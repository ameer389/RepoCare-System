package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import org.junit.jupiter.api.Test;

class AliasResolverTests {

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();

    @Test
    void normalizesCaseSpacingHyphenSlashColonAndMicroTypographyWithoutSubstringMatching() {
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "  rdw \u2013 cv  ").orElseThrow().code()).isEqualTo("RDW_CV");
        assertThat(catalog.resolveAlias(DetectedReportType.LFT, "AST : ALT Ratio").orElseThrow().code()).isEqualTo("AST_ALT_RATIO");
        assertThat(catalog.resolveAlias(DetectedReportType.LIPID_PROFILE, "HDL - C").orElseThrow().code()).isEqualTo("HDL_C");
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "Hemoglobin result")).isEmpty();
    }

    @Test
    void keepsPercentageAbsoluteAndRatioDirectionDistinct() {
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "NEUT").orElseThrow().code()).isEqualTo("NEUT_PCT");
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "NEUT#").orElseThrow().code()).isEqualTo("NEUT_ABS");
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "RDW-CV").orElseThrow().code()).isEqualTo("RDW_CV");
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "RDW-SD").orElseThrow().code()).isEqualTo("RDW_SD");
        assertThat(catalog.resolveAlias(DetectedReportType.LFT, "ALT/AST Ratio")).isEmpty();
        assertThat(catalog.resolveAlias(DetectedReportType.LIPID_PROFILE, "HDL/LDL Ratio")).isEmpty();
    }

    @Test
    void separatesGlucoseTimingAndRejectedSpecimenContexts() {
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "Glucose").orElseThrow().code()).isEqualTo("GLUCOSE_UNSPECIFIED");
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "FBS").orElseThrow().code()).isEqualTo("GLUCOSE_FASTING");
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "RBG").orElseThrow().code()).isEqualTo("GLUCOSE_RANDOM");
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "Postprandial Blood Sugar")).isEmpty();
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "Urine Glucose")).isEmpty();
    }

    @Test
    void contextIsRequiredAndShortAliasesDoNotResolveGlobally() {
        assertThat(catalog.resolveAlias(null, "TC")).isEmpty();
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "TC")).isEmpty();
        assertThat(catalog.resolveAlias(DetectedReportType.LIPID_PROFILE, "TC").orElseThrow().code()).isEqualTo("TOTAL_CHOLESTEROL");
        assertThat(catalog.resolveAlias(DetectedReportType.KFT, "Blood Urea").orElseThrow().code()).isEqualTo("UREA");
        assertThat(catalog.resolveAlias(DetectedReportType.KFT, "Blood Urea Nitrogen").orElseThrow().code()).isEqualTo("BUN");
    }
}
