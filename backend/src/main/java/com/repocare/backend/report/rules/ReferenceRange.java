package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import java.math.BigDecimal;

public record ReferenceRange(
        BigDecimal minimum,
        BigDecimal maximum,
        ReferenceRule rule,
        ReferenceSource source,
        String unit,
        String rawRange,
        String trustedSourceId,
        String trustedSourceVersion
) {
    public ReferenceRange {
        if (rule == null) {
            throw new IllegalArgumentException("Reference rule is required.");
        }
        if (source == null) {
            throw new IllegalArgumentException("Reference source is required.");
        }
    }

    public static ReferenceRange none() {
        return new ReferenceRange(null, null, ReferenceRule.NONE, ReferenceSource.NONE, null, null, null, null);
    }
}
