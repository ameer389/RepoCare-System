package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class TrustedReferenceCatalog {

    static final String SOURCE_ID = "Mayo Clinic Laboratories";
    static final String SOURCE_VERSION = "medical-reports-v1";

    private final List<Entry> entries = List.copyOf(entries());
    private final List<CategoricalEntry> categoricalEntries = List.copyOf(categoricalEntries());

    public Optional<ReferenceRange> find(BiomarkerDefinition definition, DemographicContext demographics) {
        if (definition == null || !definition.trustedFallbackSupported()) {
            return Optional.empty();
        }
        for (Entry entry : entries) {
            if (entry.matches(definition, demographics)) {
                return Optional.of(entry.toRange());
            }
        }
        return Optional.empty();
    }

    public Optional<CategoricalReferencePolicy> findCategoricalPolicy(BiomarkerDefinition definition, DemographicContext demographics) {
        if (definition == null || !definition.trustedFallbackSupported()) {
            return Optional.empty();
        }
        for (CategoricalEntry entry : categoricalEntries) {
            if (entry.matches(definition, demographics)) {
                return Optional.of(entry.policy());
            }
        }
        return Optional.empty();
    }

    private List<Entry> entries() {
        List<Entry> entries = new ArrayList<>();
        cbc(entries);
        lft(entries);
        kft(entries);
        return entries;
    }

    private List<CategoricalEntry> categoricalEntries() {
        List<CategoricalEntry> entries = new ArrayList<>();
        lipid(entries);
        glucose(entries);
        return entries;
    }

    private void cbc(List<Entry> e) {
        sexRange(e, DetectedReportType.CBC, "RBC", "10^6/\u00b5L", "4.35", "5.65", "3.92", "5.13");
        sexRange(e, DetectedReportType.CBC, "HGB", "g/dL", "13.2", "16.6", "11.6", "15.0");
        sexRange(e, DetectedReportType.CBC, "HCT", "%", "38.3", "48.6", "35.5", "44.9");
        sexRange(e, DetectedReportType.CBC, "MCV", "fL", "78.2", "97.9", "78.2", "97.9");
        sexRange(e, DetectedReportType.CBC, "RDW_CV", "%", "11.8", "14.5", "12.2", "16.1");
        sexRange(e, DetectedReportType.CBC, "WBC", "10^3/\u00b5L", "3.4", "9.6", "3.4", "9.6");
        sexRange(e, DetectedReportType.CBC, "PLT", "10^3/\u00b5L", "135", "317", "157", "371");
        bothSexRange(e, DetectedReportType.CBC, "NEUT_ABS", "10^3/\u00b5L", "1.56", "6.45");
        bothSexRange(e, DetectedReportType.CBC, "LYMPH_ABS", "10^3/\u00b5L", "0.95", "3.07");
        bothSexRange(e, DetectedReportType.CBC, "MONO_ABS", "10^3/\u00b5L", "0.26", "0.81");
        bothSexRange(e, DetectedReportType.CBC, "EOS_ABS", "10^3/\u00b5L", "0.03", "0.48");
        bothSexRange(e, DetectedReportType.CBC, "BASO_ABS", "10^3/\u00b5L", "0.01", "0.08");
    }

    private void lft(List<Entry> e) {
        sexRange(e, DetectedReportType.LFT, "ALT", "U/L", "7", "55", "7", "45");
        sexRange(e, DetectedReportType.LFT, "AST", "U/L", "8", "48", "8", "43");
        e.add(new Entry(DetectedReportType.LFT, "ALP", "U/L", 19, null, BiologicalSex.MALE, range("40", "129")));
        e.add(new Entry(DetectedReportType.LFT, "ALP", "U/L", 17, null, BiologicalSex.FEMALE, range("35", "104")));
        sexRange(e, DetectedReportType.LFT, "GGT", "U/L", "8", "61", "5", "36");
        adultRange(e, DetectedReportType.LFT, "BILIRUBIN_TOTAL", "mg/dL", "0.0", "1.2");
        minAgeRange(e, DetectedReportType.LFT, "BILIRUBIN_DIRECT", "mg/dL", 1, "0.0", "0.3");
        minAgeRange(e, DetectedReportType.LFT, "TOTAL_PROTEIN", "g/dL", 1, "6.3", "7.9");
        minAgeRange(e, DetectedReportType.LFT, "ALBUMIN", "g/dL", 1, "3.5", "5.0");
    }

    private void kft(List<Entry> e) {
        sexRange(e, DetectedReportType.KFT, "CREATININE", "mg/dL", "0.74", "1.35", "0.59", "1.04");
        adultGte(e, DetectedReportType.KFT, "EGFR", "mL/min/1.73m\u00b2", "60");
        sexRange(e, DetectedReportType.KFT, "BUN", "mg/dL", "8", "24", "6", "21");
        sexRange(e, DetectedReportType.KFT, "URIC_ACID", "mg/dL", "3.7", "8.0", "2.7", "6.1");
        adultRange(e, DetectedReportType.KFT, "SODIUM", "mmol/L", "135", "145");
        adultRange(e, DetectedReportType.KFT, "POTASSIUM", "mmol/L", "3.6", "5.2");
        adultRange(e, DetectedReportType.KFT, "CHLORIDE", "mmol/L", "98", "107");
        adultRange(e, DetectedReportType.KFT, "BICARBONATE", "mmol/L", "22", "29");
        e.add(new Entry(DetectedReportType.KFT, "CALCIUM", "mg/dL", 18, 59, null, range("8.6", "10.0")));
        e.add(new Entry(DetectedReportType.KFT, "CALCIUM", "mg/dL", 60, null, null, range("8.8", "10.2")));
        adultRange(e, DetectedReportType.KFT, "PHOSPHORUS", "mg/dL", "2.5", "4.5");
    }

    private void lipid(List<CategoricalEntry> e) {
        adultPolicy(e, DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL", "mg/dL", List.of(
                ltBand("200", "NORMAL", InterpretationCategory.DESIRABLE),
                rangeBand("200", "239", "HIGH", InterpretationCategory.BORDERLINE_HIGH),
                gteBand("240", "HIGH", InterpretationCategory.HIGH)));
        adultPolicy(e, DetectedReportType.LIPID_PROFILE, "TRIGLYCERIDES", "mg/dL", List.of(
                ltBand("150", "NORMAL", InterpretationCategory.NORMAL),
                rangeBand("150", "199", "HIGH", InterpretationCategory.BORDERLINE_HIGH),
                rangeBand("200", "499", "HIGH", InterpretationCategory.HIGH),
                gteBand("500", "HIGH", InterpretationCategory.VERY_HIGH)));
        e.add(new CategoricalEntry(DetectedReportType.LIPID_PROFILE, "HDL_C", 18, null, BiologicalSex.MALE,
                policy("HDL_C", "mg/dL", List.of(
                        ltBand("40", "LOW", InterpretationCategory.LOW),
                        gteBand("40", "NORMAL", InterpretationCategory.ACCEPTABLE)))));
        e.add(new CategoricalEntry(DetectedReportType.LIPID_PROFILE, "HDL_C", 18, null, BiologicalSex.FEMALE,
                policy("HDL_C", "mg/dL", List.of(
                        ltBand("50", "LOW", InterpretationCategory.LOW),
                        gteBand("50", "NORMAL", InterpretationCategory.ACCEPTABLE)))));
        adultPolicy(e, DetectedReportType.LIPID_PROFILE, "LDL_C", "mg/dL", List.of(
                ltBand("100", "NORMAL", InterpretationCategory.DESIRABLE),
                rangeBand("100", "129", "HIGH", InterpretationCategory.ABOVE_DESIRABLE),
                rangeBand("130", "159", "HIGH", InterpretationCategory.BORDERLINE_HIGH),
                rangeBand("160", "189", "HIGH", InterpretationCategory.HIGH),
                gteBand("190", "HIGH", InterpretationCategory.VERY_HIGH)));
        adultPolicy(e, DetectedReportType.LIPID_PROFILE, "NON_HDL_C", "mg/dL", List.of(
                ltBand("130", "NORMAL", InterpretationCategory.DESIRABLE),
                rangeBand("130", "159", "HIGH", InterpretationCategory.ABOVE_DESIRABLE),
                rangeBand("160", "189", "HIGH", InterpretationCategory.BORDERLINE_HIGH),
                rangeBand("190", "219", "HIGH", InterpretationCategory.HIGH),
                gteBand("220", "HIGH", InterpretationCategory.VERY_HIGH)));
    }

    private void glucose(List<CategoricalEntry> e) {
        adultPolicy(e, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING", "mg/dL", List.of(
                ltBand("70", "LOW", InterpretationCategory.LOW),
                rangeBand("70", "100", "NORMAL", InterpretationCategory.NORMAL),
                rangeBand("101", "125", "HIGH", InterpretationCategory.IMPAIRED_FASTING_RANGE),
                gteBand("126", "HIGH", InterpretationCategory.DIABETES_RANGE)));
        adultPolicy(e, DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_RANDOM", "mg/dL", List.of(
                ltBand("70", "LOW", InterpretationCategory.LOW),
                rangeBand("70", "140", "NORMAL", InterpretationCategory.NORMAL),
                gtBand("140", "HIGH", InterpretationCategory.HIGH)));
        adultPolicy(e, DetectedReportType.BLOOD_GLUCOSE, "HBA1C", "%", List.of(
                ltBand("4.0", "LOW", InterpretationCategory.LOW),
                rangeBand("4.0", "5.6", "NORMAL", InterpretationCategory.NORMAL),
                rangeBand("5.7", "6.4", "HIGH", InterpretationCategory.INCREASED_RISK),
                gteBand("6.5", "HIGH", InterpretationCategory.DIABETES_RANGE)));
    }

    private void sexRange(List<Entry> e, DetectedReportType panel, String code, String unit, String maleMin, String maleMax, String femaleMin, String femaleMax) {
        e.add(new Entry(panel, code, unit, 18, null, BiologicalSex.MALE, range(maleMin, maleMax)));
        e.add(new Entry(panel, code, unit, 18, null, BiologicalSex.FEMALE, range(femaleMin, femaleMax)));
    }

    private void bothSexRange(List<Entry> e, DetectedReportType panel, String code, String unit, String min, String max) {
        e.add(new Entry(panel, code, unit, 18, null, null, range(min, max)));
    }

    private void adultRange(List<Entry> e, DetectedReportType panel, String code, String unit, String min, String max) {
        minAgeRange(e, panel, code, unit, 18, min, max);
    }

    private void minAgeRange(List<Entry> e, DetectedReportType panel, String code, String unit, int minAge, String min, String max) {
        e.add(new Entry(panel, code, unit, minAge, null, null, range(min, max)));
    }

    private void adultGte(List<Entry> e, DetectedReportType panel, String code, String unit, String min) {
        e.add(new Entry(panel, code, unit, 18, null, null, gte(min)));
    }

    private ReferenceRange range(String min, String max) {
        return new ReferenceRange(decimal(min), decimal(max), ReferenceRule.RANGE, ReferenceSource.TRUSTED_FALLBACK, null, null, SOURCE_ID, SOURCE_VERSION);
    }

    private ReferenceRange gte(String min) {
        return new ReferenceRange(decimal(min), null, ReferenceRule.GTE, ReferenceSource.TRUSTED_FALLBACK, null, null, SOURCE_ID, SOURCE_VERSION);
    }

    private BigDecimal decimal(String value) {
        return new BigDecimal(value);
    }

    private void adultPolicy(List<CategoricalEntry> e, DetectedReportType panel, String code, String unit, List<CategoricalReferenceBand> bands) {
        e.add(new CategoricalEntry(panel, code, 18, null, null, policy(code, unit, bands)));
    }

    private CategoricalReferencePolicy policy(String code, String unit, List<CategoricalReferenceBand> bands) {
        return new CategoricalReferencePolicy(code, unit, bands);
    }

    private CategoricalReferenceBand ltBand(String max, String flag, InterpretationCategory category) {
        return new CategoricalReferenceBand(null, false, decimal(max), false, flag, category, SOURCE_ID, SOURCE_VERSION);
    }

    private CategoricalReferenceBand gtBand(String min, String flag, InterpretationCategory category) {
        return new CategoricalReferenceBand(decimal(min), false, null, false, flag, category, SOURCE_ID, SOURCE_VERSION);
    }

    private CategoricalReferenceBand gteBand(String min, String flag, InterpretationCategory category) {
        return new CategoricalReferenceBand(decimal(min), true, null, false, flag, category, SOURCE_ID, SOURCE_VERSION);
    }

    private CategoricalReferenceBand rangeBand(String min, String max, String flag, InterpretationCategory category) {
        return new CategoricalReferenceBand(decimal(min), true, decimal(max), true, flag, category, SOURCE_ID, SOURCE_VERSION);
    }

    private record Entry(
            DetectedReportType panelType,
            String code,
            String unit,
            int minimumAge,
            Integer maximumAge,
            BiologicalSex sex,
            ReferenceRange range
    ) {
        boolean matches(BiomarkerDefinition definition, DemographicContext demographics) {
            return definition.panelType() == panelType
                    && definition.code().equals(code)
                    && definition.canonicalUnit().equals(unit)
                    && matchesAge(demographics == null ? null : demographics.ageYears())
                    && matchesSex(demographics == null ? null : demographics.sex());
        }

        ReferenceRange toRange() {
            return new ReferenceRange(
                    range.minimum(),
                    range.maximum(),
                    range.rule(),
                    range.source(),
                    unit,
                    null,
                    range.trustedSourceId(),
                    range.trustedSourceVersion());
        }

        private boolean matchesAge(Integer ageYears) {
            return ageYears != null
                    && ageYears >= minimumAge
                    && (maximumAge == null || ageYears <= maximumAge);
        }

        private boolean matchesSex(BiologicalSex candidate) {
            return sex == null || sex == candidate;
        }
    }

    private record CategoricalEntry(
            DetectedReportType panelType,
            String code,
            int minimumAge,
            Integer maximumAge,
            BiologicalSex sex,
            CategoricalReferencePolicy policy
    ) {
        boolean matches(BiomarkerDefinition definition, DemographicContext demographics) {
            return definition.panelType() == panelType
                    && definition.code().equals(code)
                    && definition.canonicalUnit().equals(policy.unit())
                    && matchesAge(demographics == null ? null : demographics.ageYears())
                    && matchesSex(demographics == null ? null : demographics.sex());
        }

        private boolean matchesAge(Integer ageYears) {
            return ageYears != null
                    && ageYears >= minimumAge
                    && (maximumAge == null || ageYears <= maximumAge);
        }

        private boolean matchesSex(BiologicalSex candidate) {
            return sex == null || sex == candidate;
        }
    }
}
