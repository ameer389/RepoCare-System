package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BiomarkerCatalogTests {

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();

    @Test
    void containsExactLockedSchemaCounts() {
        assertThat(catalog.byPanel(DetectedReportType.CBC)).hasSize(23);
        assertThat(catalog.byPanel(DetectedReportType.LFT)).hasSize(12);
        assertThat(catalog.byPanel(DetectedReportType.KFT)).hasSize(13);
        assertThat(catalog.byPanel(DetectedReportType.LIPID_PROFILE)).hasSize(8);
        assertThat(catalog.byPanel(DetectedReportType.BLOOD_GLUCOSE)).hasSize(5);
        assertThat(catalog.all()).hasSize(61);
    }

    @Test
    void hasNoDuplicateCodesAndContiguousOrderPerPanel() {
        Set<String> codes = new HashSet<>();
        for (BiomarkerDefinition definition : catalog.all()) {
            assertThat(codes.add(definition.panelType() + ":" + definition.code())).isTrue();
        }
        for (DetectedReportType panelType : DetectedReportType.values()) {
            List<BiomarkerDefinition> definitions = catalog.byPanel(panelType);
            for (int i = 0; i < definitions.size(); i++) {
                assertThat(definitions.get(i).order()).isEqualTo(i + 1);
            }
        }
    }

    @Test
    void exposesExpectedCanonicalUnitsIncludingDimensionlessRatios() {
        assertThat(definition(DetectedReportType.CBC, "HGB").canonicalUnit()).isEqualTo("g/dL");
        assertThat(definition(DetectedReportType.CBC, "RBC").canonicalUnit()).isEqualTo("10^6/\u00b5L");
        assertThat(definition(DetectedReportType.LFT, "AG_RATIO").canonicalUnit()).isNull();
        assertThat(definition(DetectedReportType.KFT, "EGFR").canonicalUnit()).isEqualTo("mL/min/1.73m\u00b2");
        assertThat(definition(DetectedReportType.LIPID_PROFILE, "LDL_HDL_RATIO").canonicalUnit()).isNull();
        assertThat(definition(DetectedReportType.BLOOD_GLUCOSE, "HBA1C").canonicalUnit()).isEqualTo("%");
    }

    @Test
    void aliasCollectionsAndPanelListsAreImmutable() {
        BiomarkerDefinition hgb = definition(DetectedReportType.CBC, "HGB");

        assertThatThrownBy(() -> hgb.aliases().add("bad"))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> catalog.byPanel(DetectedReportType.CBC).add(hgb))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void representativeAliasesResolveWithinPanelContext() {
        assertThat(catalog.resolveAlias(DetectedReportType.CBC, "haemoglobin")).contains(definition(DetectedReportType.CBC, "HGB"));
        assertThat(catalog.resolveAlias(DetectedReportType.LFT, "A:G Ratio")).contains(definition(DetectedReportType.LFT, "AG_RATIO"));
        assertThat(catalog.resolveAlias(DetectedReportType.KFT, "Na+")).contains(definition(DetectedReportType.KFT, "SODIUM"));
        assertThat(catalog.resolveAlias(DetectedReportType.LIPID_PROFILE, "Non HDL")).contains(definition(DetectedReportType.LIPID_PROFILE, "NON_HDL_C"));
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "HgbA1c")).contains(definition(DetectedReportType.BLOOD_GLUCOSE, "HBA1C"));
        assertThat(catalog.resolveAlias(DetectedReportType.BLOOD_GLUCOSE, "PPBS")).contains(definition(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_POSTPRANDIAL_2H"));
    }

    @Test
    void excludedV1BiomarkersAreAbsent() {
        assertThat(catalog.find(DetectedReportType.CBC, "NLR")).isEmpty();
        assertThat(catalog.find(DetectedReportType.LIPID_PROFILE, "APOB")).isEmpty();
        assertThat(catalog.find(DetectedReportType.BLOOD_GLUCOSE, "EAG")).isEmpty();
    }

    @Test
    void fallbackCoverageMatchesLockedSchemas() {
        assertThat(catalog.all().stream().filter(BiomarkerDefinition::trustedFallbackSupported)).hasSize(38);
        assertThat(definition(DetectedReportType.CBC, "MCH").trustedFallbackSupported()).isFalse();
        assertThat(definition(DetectedReportType.LFT, "GLOBULIN").trustedFallbackSupported()).isFalse();
        assertThat(definition(DetectedReportType.KFT, "UREA").trustedFallbackSupported()).isFalse();
        assertThat(definition(DetectedReportType.LIPID_PROFILE, "VLDL_C").trustedFallbackSupported()).isFalse();
        assertThat(definition(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_UNSPECIFIED").trustedFallbackSupported()).isFalse();
    }

    private BiomarkerDefinition definition(DetectedReportType panelType, String code) {
        return catalog.find(panelType, code).orElseThrow();
    }
}
