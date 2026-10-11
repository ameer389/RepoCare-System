package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.firebase.document.ValueComparator;

/**
 * One Medical Reports biomarker as seen by Health Summary. {@code order} is the display order inside its panel
 * schema (it restarts at 1 in every panel); report order is panel order, then {@code order}.
 */
public record EvidenceBiomarker(
        String code,
        String displayName,
        Double value,
        ValueComparator valueComparator,
        String unit,
        String flag,
        String panelType,
        Integer order
) {

    /** Measured for status and highlights: a value is present. Flags come from Medical Reports. */
    public boolean measured() {
        return value != null;
    }

    /** The Medical Reports flag is LOW or HIGH. */
    public boolean lowOrHigh() {
        return "LOW".equals(flag) || "HIGH".equals(flag);
    }

    /** True when the value is present and finite and the unit is exactly the canonical unit. */
    boolean usable(String canonicalUnit) {
        return value != null
                && Double.isFinite(value)
                && valueComparator != null
                && canonicalUnit.equals(unit);
    }
}
