package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReferenceRangeResolverTests {

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();
    private final ReferenceRangeValidator validator = new ReferenceRangeValidator();
    private final ReferenceRangeResolver resolver = new ReferenceRangeResolver();

    @Test
    void validatesEveryReferenceRuleShapeAndRejectsInconsistentStructures() {
        BiomarkerDefinition hgb = definition(DetectedReportType.CBC, "HGB");
        assertThat(validator.isValid(hgb, reportRange("13", "17", ReferenceRule.RANGE, "g/dL"))).isTrue();
        assertThat(validator.isValid(hgb, reportRange(null, "17", ReferenceRule.LT, "g/dL"))).isTrue();
        assertThat(validator.isValid(hgb, reportRange(null, "17", ReferenceRule.LTE, "g/dL"))).isTrue();
        assertThat(validator.isValid(hgb, reportRange("13", null, ReferenceRule.GT, "g/dL"))).isTrue();
        assertThat(validator.isValid(hgb, reportRange("13", null, ReferenceRule.GTE, "g/dL"))).isTrue();
        assertThat(validator.isValid(hgb, ReferenceRange.none())).isTrue();

        assertThat(validator.isValid(hgb, reportRange("17", "13", ReferenceRule.RANGE, "g/dL"))).isFalse();
        assertThat(validator.isValid(hgb, reportRange("13", "13", ReferenceRule.RANGE, "g/dL"))).isFalse();
        assertThat(validator.isValid(hgb, reportRange(null, "17", ReferenceRule.RANGE, "g/dL"))).isFalse();
        assertThat(validator.isValid(hgb, reportRange("13", "17", ReferenceRule.LT, "g/dL"))).isFalse();
        assertThat(validator.isValid(hgb, reportRange("13", null, ReferenceRule.LT, "g/dL"))).isFalse();
        assertThat(validator.isValid(hgb, reportRange("13", "17", ReferenceRule.NONE, "g/dL"))).isFalse();
        assertThat(validator.isValid(hgb, reportRange("13", "17", ReferenceRule.RANGE, "mg/dL"))).isFalse();
    }

    @Test
    void validReportReferenceBeatsTrustedFallback() {
        BiomarkerDefinition hgb = definition(DetectedReportType.CBC, "HGB");
        ReferenceRange reportReference = reportRange("10", "20", ReferenceRule.RANGE, "g/dL");

        ReferenceResolution resolution = resolver.resolve(hgb, reportReference, adultMale());

        assertThat(resolution.usedReportReference()).isTrue();
        assertThat(resolution.usedCategoricalPolicy()).isFalse();
        assertThat(resolution.categoricalPolicy()).isNull();
        assertThat(resolution.referenceRange().minimum()).isEqualByComparingTo("10");
        assertThat(resolution.referenceRange().maximum()).isEqualByComparingTo("20");
        assertThat(resolution.referenceRange().source()).isEqualTo(ReferenceSource.REPORT);
    }

    @Test
    void validReportReferenceBeatsCategoricalTrustedFallback() {
        BiomarkerDefinition totalCholesterol = definition(DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL");
        ReferenceRange reportReference = reportRange("1", "999", ReferenceRule.RANGE, "mg/dL");

        ReferenceResolution resolution = resolver.resolve(totalCholesterol, reportReference, adultMale());

        assertThat(resolution.usedReportReference()).isTrue();
        assertThat(resolution.usedCategoricalPolicy()).isFalse();
        assertThat(resolution.categoricalPolicy()).isNull();
        assertThat(resolution.referenceRange().minimum()).isEqualByComparingTo("1");
        assertThat(resolution.referenceRange().maximum()).isEqualByComparingTo("999");
        assertThat(resolution.referenceRange().source()).isEqualTo(ReferenceSource.REPORT);
    }

    @Test
    void invalidReportReferenceFallsBackWhenTrustedRangeIsAvailable() {
        BiomarkerDefinition hgb = definition(DetectedReportType.CBC, "HGB");

        ReferenceResolution resolution = resolver.resolve(hgb, reportRange("20", "10", ReferenceRule.RANGE, "g/dL"), adultMale());

        assertThat(resolution.usedReportReference()).isFalse();
        assertThat(resolution.usedCategoricalPolicy()).isFalse();
        assertThat(resolution.referenceRange().minimum()).isEqualByComparingTo("13.2");
        assertThat(resolution.referenceRange().maximum()).isEqualByComparingTo("16.6");
        assertThat(resolution.referenceRange().source()).isEqualTo(ReferenceSource.TRUSTED_FALLBACK);
    }

    @Test
    void invalidReportReferenceFallsBackToCategoricalPolicyWhenAvailable() {
        BiomarkerDefinition fastingGlucose = definition(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING");

        ReferenceResolution resolution = resolver.resolve(fastingGlucose, reportRange("126", "70", ReferenceRule.RANGE, "mg/dL"), adultMale());

        assertThat(resolution.usedReportReference()).isFalse();
        assertThat(resolution.usedCategoricalPolicy()).isTrue();
        assertNone(resolution.referenceRange());
        assertThat(resolution.categoricalPolicy().biomarkerCode()).isEqualTo("GLUCOSE_FASTING");
        assertThat(resolution.categoricalPolicy().unit()).isEqualTo("mg/dL");
    }

    @Test
    void reportOnlyBiomarkersAndUnavailableDemographicsReturnNone() {
        assertNone(resolver.resolve(definition(DetectedReportType.CBC, "MCH"), null, adultMale()).referenceRange());
        assertNone(resolver.resolve(definition(DetectedReportType.KFT, "UREA"), null, adultMale()).referenceRange());
        assertNone(resolver.resolve(definition(DetectedReportType.LIPID_PROFILE, "VLDL_C"), null, adultMale()).referenceRange());
        assertNone(resolver.resolve(definition(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_UNSPECIFIED"), null, adultMale()).referenceRange());
        assertNone(resolver.resolve(definition(DetectedReportType.CBC, "HGB"), null, new DemographicContext(35, null)).referenceRange());
        assertNone(resolver.resolve(definition(DetectedReportType.KFT, "CALCIUM"), null, new DemographicContext(null, BiologicalSex.MALE)).referenceRange());
        assertNone(resolver.resolve(definition(DetectedReportType.BLOOD_GLUCOSE, "HBA1C"), null, new DemographicContext(12, BiologicalSex.FEMALE)).referenceRange());
        assertThat(resolver.resolve(definition(DetectedReportType.LIPID_PROFILE, "HDL_C"), null, new DemographicContext(35, null)).usedCategoricalPolicy()).isFalse();
        assertThat(resolver.resolve(definition(DetectedReportType.LIPID_PROFILE, "LDL_C"), null, new DemographicContext(12, BiologicalSex.MALE)).usedCategoricalPolicy()).isFalse();
        assertThat(resolver.resolve(definition(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING"), null, new DemographicContext(12, BiologicalSex.MALE)).usedCategoricalPolicy()).isFalse();
    }

    @Test
    void everyFallbackSupportedBiomarkerHasAdultFallbackAndEveryReportOnlyBiomarkerHasNone() {
        List<BiomarkerDefinition> definitions = catalog.all();
        assertThat(definitions).filteredOn(BiomarkerDefinition::trustedFallbackSupported).hasSize(38);
        assertThat(definitions).filteredOn(definition -> !definition.trustedFallbackSupported()).hasSize(23);

        for (BiomarkerDefinition definition : definitions) {
            ReferenceResolution resolution = resolver.resolve(definition, null, adultMale());
            if (definition.trustedFallbackSupported()) {
                boolean hasSimpleRange = resolution.referenceRange().source() == ReferenceSource.TRUSTED_FALLBACK;
                boolean hasCategoricalPolicy = resolution.usedCategoricalPolicy();
                assertThat(hasSimpleRange || hasCategoricalPolicy)
                        .as(definition.code())
                        .isTrue();
                if (hasSimpleRange) {
                    assertThat(resolution.referenceRange().unit()).isEqualTo(definition.canonicalUnit());
                } else {
                    assertThat(resolution.categoricalPolicy().unit()).isEqualTo(definition.canonicalUnit());
                }
            } else if (!definition.trustedFallbackSupported()) {
                assertNone(resolution.referenceRange());
                assertThat(resolution.usedCategoricalPolicy()).isFalse();
            }
        }
    }

    @Test
    void adultFallbackSplitKeepsThirtySimpleRangesAndEightCategoricalPolicies() {
        int simpleFallbacks = 0;
        int categoricalFallbacks = 0;

        for (BiomarkerDefinition definition : catalog.all()) {
            ReferenceResolution resolution = resolver.resolve(definition, null, adultMale());
            if (resolution.referenceRange().source() == ReferenceSource.TRUSTED_FALLBACK) {
                simpleFallbacks++;
            }
            if (resolution.usedCategoricalPolicy()) {
                categoricalFallbacks++;
            }
        }

        assertThat(simpleFallbacks).isEqualTo(30);
        assertThat(categoricalFallbacks).isEqualTo(8);
    }

    @Test
    void fallbackHandlesMaleFemaleDifferencesAndAgeBands() {
        assertThat(resolver.resolve(definition(DetectedReportType.CBC, "PLT"), null, adultMale()).referenceRange().maximum())
                .isEqualByComparingTo("317");
        assertThat(resolver.resolve(definition(DetectedReportType.CBC, "PLT"), null, adultFemale()).referenceRange().maximum())
                .isEqualByComparingTo("371");
        assertThat(resolver.resolve(definition(DetectedReportType.LFT, "ALP"), null, new DemographicContext(18, BiologicalSex.MALE)).referenceRange().source())
                .isEqualTo(ReferenceSource.NONE);
        assertThat(resolver.resolve(definition(DetectedReportType.LFT, "ALP"), null, new DemographicContext(18, BiologicalSex.FEMALE)).referenceRange().minimum())
                .isEqualByComparingTo("35");
        assertThat(resolver.resolve(definition(DetectedReportType.KFT, "CALCIUM"), null, new DemographicContext(35, null)).referenceRange().maximum())
                .isEqualByComparingTo("10.0");
        assertThat(resolver.resolve(definition(DetectedReportType.KFT, "CALCIUM"), null, new DemographicContext(65, null)).referenceRange().minimum())
                .isEqualByComparingTo("8.8");
        assertThat(resolver.resolve(definition(DetectedReportType.KFT, "EGFR"), null, adultMale()).referenceRange().rule())
                .isEqualTo(ReferenceRule.GTE);
    }

    private BiomarkerDefinition definition(DetectedReportType panelType, String code) {
        return catalog.find(panelType, code).orElseThrow();
    }

    private ReferenceRange reportRange(String min, String max, ReferenceRule rule, String unit) {
        return new ReferenceRange(decimal(min), decimal(max), rule, ReferenceSource.REPORT, unit, "raw", null, null);
    }

    private BigDecimal decimal(String value) {
        return value == null ? null : new BigDecimal(value);
    }

    private DemographicContext adultMale() {
        return new DemographicContext(35, BiologicalSex.MALE);
    }

    private DemographicContext adultFemale() {
        return new DemographicContext(35, BiologicalSex.FEMALE);
    }

    private void assertNone(ReferenceRange referenceRange) {
        assertThat(referenceRange.rule()).isEqualTo(ReferenceRule.NONE);
        assertThat(referenceRange.source()).isEqualTo(ReferenceSource.NONE);
        assertThat(referenceRange.minimum()).isNull();
        assertThat(referenceRange.maximum()).isNull();
    }
}
