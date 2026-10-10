package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.firebase.document.ValueComparator;

/** One Medical Reports biomarker as seen by Health Summary evidence selection. */
public record EvidenceBiomarker(
        String code,
        Double value,
        ValueComparator valueComparator,
        String unit,
        String flag,
        String panelType
) {

    /** True when the value is present and finite and the unit is exactly the canonical unit. */
    boolean usable(String canonicalUnit) {
        return value != null
                && Double.isFinite(value)
                && valueComparator != null
                && canonicalUnit.equals(unit);
    }
}
