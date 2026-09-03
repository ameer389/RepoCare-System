package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Set;

public final class UnitConversionService {

    public static final MathContext MEDICAL_RULES_MATH_CONTEXT = new MathContext(16, RoundingMode.HALF_UP);

    private static final Set<String> CBC_ABSOLUTE_CODES = Set.of(
            "NEUT_ABS", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS");
    private static final Set<String> CHOLESTEROL_CODES = Set.of(
            "TOTAL_CHOLESTEROL", "HDL_C", "LDL_C", "VLDL_C", "NON_HDL_C");
    private static final Set<String> GLUCOSE_CONCENTRATION_CODES = Set.of(
            "GLUCOSE_FASTING", "GLUCOSE_RANDOM", "GLUCOSE_UNSPECIFIED", "GLUCOSE_POSTPRANDIAL_2H");

    public UnitConversionResult normalize(BiomarkerDefinition definition, BiomarkerMeasurement measurement) {
        if (definition == null || measurement == null || measurement.value() == null) {
            return UnitConversionResult.unsupported();
        }
        String canonicalUnit = definition.canonicalUnit();
        if (canonicalUnit == null) {
            return normalizeDimensionless(measurement);
        }
        String inputUnit = MeasurementUnitNormalizer.normalize(measurement.unit());
        String normalizedCanonical = MeasurementUnitNormalizer.normalize(canonicalUnit);
        if (inputUnit.equals(normalizedCanonical)) {
            return supported(definition, measurement.value(), measurement);
        }
        BigDecimal converted = convert(definition, measurement.value(), inputUnit);
        if (converted == null) {
            return UnitConversionResult.unsupported();
        }
        return supported(definition, converted, measurement);
    }

    public ReferenceRange normalizeReference(BiomarkerDefinition definition, ReferenceRange referenceRange) {
        if (definition == null || referenceRange == null) {
            return null;
        }
        if (referenceRange.rule() == com.repocare.backend.firebase.document.ReferenceRule.NONE) {
            return referenceRange;
        }
        BiomarkerMeasurement min = referenceRange.minimum() == null
                ? null
                : new BiomarkerMeasurement(referenceRange.minimum(), com.repocare.backend.firebase.document.ValueComparator.EQ, referenceRange.unit());
        BiomarkerMeasurement max = referenceRange.maximum() == null
                ? null
                : new BiomarkerMeasurement(referenceRange.maximum(), com.repocare.backend.firebase.document.ValueComparator.EQ, referenceRange.unit());
        BigDecimal convertedMin = null;
        BigDecimal convertedMax = null;
        if (min != null) {
            UnitConversionResult result = normalize(definition, min);
            if (!result.supported()) {
                return null;
            }
            convertedMin = result.measurement().value();
        }
        if (max != null) {
            UnitConversionResult result = normalize(definition, max);
            if (!result.supported()) {
                return null;
            }
            convertedMax = result.measurement().value();
        }
        return new ReferenceRange(
                convertedMin,
                convertedMax,
                referenceRange.rule(),
                referenceRange.source(),
                definition.canonicalUnit(),
                referenceRange.rawRange(),
                referenceRange.trustedSourceId(),
                referenceRange.trustedSourceVersion());
    }

    private UnitConversionResult normalizeDimensionless(BiomarkerMeasurement measurement) {
        String unit = measurement.unit();
        if (unit == null || unit.isBlank()) {
            return UnitConversionResult.supported(new BiomarkerMeasurement(
                    measurement.value(),
                    measurement.comparator(),
                    null));
        }
        return UnitConversionResult.unsupported();
    }

    private BigDecimal convert(BiomarkerDefinition definition, BigDecimal value, String inputUnit) {
        if (definition.panelType() == DetectedReportType.CBC) {
            return convertCbc(definition.code(), value, inputUnit);
        }
        if (definition.panelType() == DetectedReportType.LFT) {
            return convertLft(definition.code(), value, inputUnit);
        }
        if (definition.panelType() == DetectedReportType.KFT) {
            return convertKft(definition.code(), value, inputUnit);
        }
        if (definition.panelType() == DetectedReportType.LIPID_PROFILE) {
            return convertLipid(definition.code(), value, inputUnit);
        }
        if (definition.panelType() == DetectedReportType.BLOOD_GLUCOSE) {
            return convertGlucose(definition.code(), value, inputUnit);
        }
        return null;
    }

    private BigDecimal convertCbc(String code, BigDecimal value, String unit) {
        if ((code.equals("WBC") || code.equals("PLT") || CBC_ABSOLUTE_CODES.contains(code)) && unit.matches("(/ul|/cmm|/cumm|cmm|cumm)")) {
            return divide(value, "1000");
        }
        if ((code.equals("WBC") || code.equals("PLT") || CBC_ABSOLUTE_CODES.contains(code)) && (unit.equals("10^9/l") || unit.equals("x10^9/l"))) {
            return value;
        }
        if (code.equals("RBC") && (unit.equals("10^12/l") || unit.equals("x10^12/l") || unit.equals("million/cumm"))) {
            return value;
        }
        if (code.equals("PLT") && unit.equals("lakhs/cumm")) {
            return value.multiply(new BigDecimal("100"), MEDICAL_RULES_MATH_CONTEXT);
        }
        if ((code.equals("HGB") || code.equals("MCHC")) && unit.equals("g/l")) {
            return divide(value, "10");
        }
        if (code.equals("HCT") && unit.equals("l/l")) {
            return value.multiply(new BigDecimal("100"), MEDICAL_RULES_MATH_CONTEXT);
        }
        return null;
    }

    private BigDecimal convertLft(String code, BigDecimal value, String unit) {
        if (Set.of("ALT", "AST", "ALP", "GGT").contains(code) && unit.equals("iu/l")) {
            return value;
        }
        if (code.startsWith("BILIRUBIN_") && unit.equals("umol/l")) {
            return divide(value, "17.1");
        }
        if (Set.of("TOTAL_PROTEIN", "ALBUMIN", "GLOBULIN").contains(code) && unit.equals("g/l")) {
            return divide(value, "10");
        }
        return null;
    }

    private BigDecimal convertKft(String code, BigDecimal value, String unit) {
        if (code.equals("CREATININE") && unit.equals("umol/l")) {
            return divide(value, "88.4");
        }
        if (code.equals("UREA") && unit.equals("mmol/l")) {
            return divide(value, "0.167");
        }
        if (code.equals("BUN") && unit.equals("mmol/l")) {
            return divide(value, "0.357");
        }
        if (code.equals("URIC_ACID") && unit.equals("umol/l")) {
            return divide(value, "59.485");
        }
        if (Set.of("SODIUM", "POTASSIUM", "CHLORIDE", "BICARBONATE").contains(code) && unit.equals("meq/l")) {
            return value;
        }
        if (code.equals("CALCIUM") && unit.equals("mmol/l")) {
            return divide(value, "0.25");
        }
        if (code.equals("PHOSPHORUS") && unit.equals("mmol/l")) {
            return divide(value, "0.323");
        }
        return null;
    }

    private BigDecimal convertLipid(String code, BigDecimal value, String unit) {
        if (unit.equals("mg%")) {
            return value;
        }
        if (CHOLESTEROL_CODES.contains(code) && unit.equals("mmol/l")) {
            return divide(value, "0.02586");
        }
        if (code.equals("TRIGLYCERIDES") && unit.equals("mmol/l")) {
            return divide(value, "0.01129");
        }
        return null;
    }

    private BigDecimal convertGlucose(String code, BigDecimal value, String unit) {
        if (GLUCOSE_CONCENTRATION_CODES.contains(code) && unit.equals("mg%")) {
            return value;
        }
        if (GLUCOSE_CONCENTRATION_CODES.contains(code) && unit.equals("mmol/l")) {
            return value.multiply(new BigDecimal("18.02"), MEDICAL_RULES_MATH_CONTEXT);
        }
        if (code.equals("HBA1C") && unit.equals("mmol/mol")) {
            return value.multiply(new BigDecimal("0.09148"), MEDICAL_RULES_MATH_CONTEXT)
                    .add(new BigDecimal("2.152"), MEDICAL_RULES_MATH_CONTEXT);
        }
        return null;
    }

    public BigDecimal convertCanonicalHba1cPercentToIfcc(BigDecimal value) {
        return value.multiply(new BigDecimal("10.93"), MEDICAL_RULES_MATH_CONTEXT)
                .subtract(new BigDecimal("23.50"), MEDICAL_RULES_MATH_CONTEXT);
    }

    private UnitConversionResult supported(BiomarkerDefinition definition, BigDecimal value, BiomarkerMeasurement measurement) {
        return UnitConversionResult.supported(new BiomarkerMeasurement(value, measurement.comparator(), definition.canonicalUnit()));
    }

    private BigDecimal divide(BigDecimal value, String divisor) {
        return value.divide(new BigDecimal(divisor), MEDICAL_RULES_MATH_CONTEXT);
    }
}
