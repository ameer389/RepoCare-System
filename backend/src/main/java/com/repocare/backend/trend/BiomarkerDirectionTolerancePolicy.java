package com.repocare.backend.trend;

import java.util.Map;

final class BiomarkerDirectionTolerancePolicy {

    static final double GENERIC_TOLERANCE_PERCENT = 5.0d;

    /*
     * EFLM-informed directional noise tolerance.
     * Selected exact-code CVI values from the EFLM Biological Variation Database global meta-analysis
     * are conservative direction-noise floors, not RCV or clinical-significance thresholds.
     * Source: https://biologicalvariation.eu/
     */
    private static final Map<String, Double> BIOMARKER_CVI_PERCENT = Map.ofEntries(
            Map.entry("WBC", 11.1d),
            Map.entry("PLT", 7.3d),
            Map.entry("NEUT_ABS", 12.5d),
            Map.entry("LYMPH_ABS", 10.5d),
            Map.entry("MONO_ABS", 14.0d),
            Map.entry("EOS_ABS", 15.1d),
            Map.entry("BASO_ABS", 12.6d),
            Map.entry("PCT", 6.4d),
            Map.entry("ALT", 12.6d),
            Map.entry("AST", 8.6d),
            Map.entry("ALP", 5.1d),
            Map.entry("GGT", 8.3d),
            Map.entry("BILIRUBIN_TOTAL", 20.2d),
            Map.entry("BILIRUBIN_DIRECT", 19.5d),
            Map.entry("UREA", 13.1d),
            Map.entry("URIC_ACID", 8.3d),
            Map.entry("PHOSPHORUS", 7.7d),
            Map.entry("TOTAL_CHOLESTEROL", 5.4d),
            Map.entry("TRIGLYCERIDES", 19.8d),
            Map.entry("HDL_C", 5.7d),
            Map.entry("LDL_C", 7.4d)
    );

    private BiomarkerDirectionTolerancePolicy() {
    }

    static double effectiveTolerancePercent(String canonicalCode) {
        return Math.max(
                GENERIC_TOLERANCE_PERCENT,
                BIOMARKER_CVI_PERCENT.getOrDefault(canonicalCode, GENERIC_TOLERANCE_PERCENT)
        );
    }
}
