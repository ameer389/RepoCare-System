package com.repocare.backend.report.rules;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class UnitConversionServiceTests {

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();
    private final UnitConversionService converter = new UnitConversionService();

    @Test
    void supportsLockedCbcConversionFamiliesAndPreservesComparator() {
        assertValue("5.1", convert("CBC", "WBC", "5.1", ValueComparator.GT, "x10^9/L"));
        assertValue("5.1", convert("CBC", "WBC", "5.1", ValueComparator.EQ, "x10^3/uL"));
        assertValue("6.9", convert("CBC", "WBC", "6.9", ValueComparator.EQ, "K/mcL"));
        assertValue("5.0", convert("CBC", "RBC", "5.0", ValueComparator.EQ, "x10^6/uL"));
        assertValue("1.8", convert("CBC", "RBC", "1.8", ValueComparator.EQ, "M/mcL"));
        assertValue("5.1", convert("CBC", "WBC", "5100", ValueComparator.EQ, "/uL"));
        assertValue("5.1", convert("CBC", "WBC", "5100", ValueComparator.EQ, "cumm"));
        assertValue("5.0", convert("CBC", "RBC", "5.0", ValueComparator.EQ, "x10^12/L"));
        assertValue("258", convert("CBC", "PLT", "258000", ValueComparator.EQ, "/cmm"));
        assertValue("350.0", convert("CBC", "PLT", "3.5", ValueComparator.EQ, "lakhs/cumm"));
        assertValue("6.102", convert("CBC", "NEUT_ABS", "6102", ValueComparator.LTE, "/cmm"));
        assertValue("15", convert("CBC", "HGB", "150", ValueComparator.EQ, "g/L"));
        assertValue("42.00", convert("CBC", "HCT", "0.42", ValueComparator.EQ, "L/L"));
        assertThat(convert("CBC", "NEUT_ABS", "6102", ValueComparator.LTE, "/cmm").comparator()).isEqualTo(ValueComparator.LTE);
    }

    @Test
    void supportsLockedChemistrySpecificConversions() {
        assertValue("3.000000000000000", convert("LFT", "BILIRUBIN_TOTAL", "51.3", ValueComparator.EQ, "umol/L"));
        assertValue("6.5", convert("LFT", "ALBUMIN", "65", ValueComparator.EQ, "g/L"));
        assertValue("1.000000000000000", convert("KFT", "CREATININE", "88.4", ValueComparator.EQ, "umol/L"));
        assertValue("29.94011976047904", convert("KFT", "UREA", "5", ValueComparator.EQ, "mmol/L"));
        assertValue("14.00560224089636", convert("KFT", "BUN", "5", ValueComparator.EQ, "mmol/L"));
        assertValue("6.051945868706397", convert("KFT", "URIC_ACID", "360", ValueComparator.EQ, "umol/L"));
        assertValue("140", convert("KFT", "SODIUM", "140", ValueComparator.EQ, "mEq/L"));
        assertValue("10", convert("KFT", "CALCIUM", "2.5", ValueComparator.EQ, "mmol/L"));
        assertValue("3.095975232198142", convert("KFT", "PHOSPHORUS", "1", ValueComparator.EQ, "mmol/L"));
    }

    @Test
    void usesBiomarkerSpecificMmolConversionsAndHba1cRelationship() {
        assertValue("193.3488012374323", convert("LIPID_PROFILE", "TOTAL_CHOLESTEROL", "5.0", ValueComparator.EQ, "mmol/L"));
        assertValue("177.1479185119575", convert("LIPID_PROFILE", "TRIGLYCERIDES", "2.0", ValueComparator.EQ, "mmol/L"));
        assertValue("90.100", convert("BLOOD_GLUCOSE", "GLUCOSE_FASTING", "5.0", ValueComparator.EQ, "mmol/L"));
        assertValue("85", convert("BLOOD_GLUCOSE", "GLUCOSE_RANDOM", "85", ValueComparator.EQ, "mg%"));
        assertValue("85", convert("BLOOD_GLUCOSE", "GLUCOSE_RANDOM", "85", ValueComparator.EQ, "mg %"));
        assertValue("7.18340", convert("BLOOD_GLUCOSE", "HBA1C", "55", ValueComparator.EQ, "mmol/mol"));
        assertThat(converter.convertCanonicalHba1cPercentToIfcc(new BigDecimal("7.0")).stripTrailingZeros())
                .isEqualByComparingTo("53.01");
    }

    @Test
    void convertsReferenceBoundsWithTheSameRuleAsTheValue() {
        BiomarkerDefinition hgb = definition(DetectedReportType.CBC, "HGB");
        ReferenceRange converted = converter.normalizeReference(hgb, new ReferenceRange(
                new BigDecimal("130"),
                new BigDecimal("170"),
                ReferenceRule.RANGE,
                ReferenceSource.REPORT,
                "g/L",
                "130-170 g/L",
                null,
                null));

        assertThat(converted.minimum()).isEqualByComparingTo("13");
        assertThat(converted.maximum()).isEqualByComparingTo("17");
        assertThat(converted.unit()).isEqualTo("g/dL");

        BiomarkerDefinition wbc = definition(DetectedReportType.CBC, "WBC");
        ReferenceRange convertedWbc = converter.normalizeReference(wbc, new ReferenceRange(
                new BigDecimal("4800"),
                new BigDecimal("10800"),
                ReferenceRule.RANGE,
                ReferenceSource.REPORT,
                "cumm",
                "4,800 - 10,800",
                null,
                null));

        assertThat(convertedWbc.minimum()).isEqualByComparingTo("4.8");
        assertThat(convertedWbc.maximum()).isEqualByComparingTo("10.8");
        assertThat(convertedWbc.unit()).isEqualTo("10^3/\u00b5L");
    }

    @Test
    void rejectsUnsupportedAndIncompatibleUnitsWithoutSilentRelabeling() {
        assertThat(converter.normalize(definition(DetectedReportType.LIPID_PROFILE, "TOTAL_CHOLESTEROL"),
                measurement("5.0", ValueComparator.EQ, "mmol/mol")).supported()).isFalse();
        assertThat(converter.normalize(definition(DetectedReportType.BLOOD_GLUCOSE, "HBA1C"),
                measurement("55", ValueComparator.EQ, "%")).supported()).isTrue();
        assertThat(converter.normalize(definition(DetectedReportType.BLOOD_GLUCOSE, "HBA1C"),
                measurement("55", ValueComparator.EQ, "mg%")).supported()).isFalse();
        assertThat(converter.normalize(definition(DetectedReportType.LFT, "AG_RATIO"),
                measurement("1.2", ValueComparator.EQ, null)).measurement().unit()).isNull();
        assertThat(converter.normalize(definition(DetectedReportType.LFT, "AG_RATIO"),
                measurement("1.2", ValueComparator.EQ, "ratio")).supported()).isFalse();
        assertThat(converter.normalize(definition(DetectedReportType.BLOOD_GLUCOSE, "GLUCOSE_FASTING"),
                measurement("5,0", ValueComparator.EQ, "mmol/L")).supported()).isFalse();
    }

    private BiomarkerMeasurement convert(String panel, String code, String value, ValueComparator comparator, String unit) {
        return converter.normalize(definition(DetectedReportType.valueOf(panel), code), measurement(value, comparator, unit)).measurement();
    }

    private BiomarkerMeasurement measurement(String value, ValueComparator comparator, String unit) {
        try {
            return new BiomarkerMeasurement(new BigDecimal(value), comparator, unit);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private BiomarkerDefinition definition(DetectedReportType panelType, String code) {
        return catalog.find(panelType, code).orElseThrow();
    }

    private void assertValue(String expected, BiomarkerMeasurement measurement) {
        assertThat(measurement.value()).isEqualByComparingTo(expected);
    }
}
