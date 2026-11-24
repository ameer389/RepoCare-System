package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.Measurement;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.rules.BiomarkerFlagCalculator;
import com.repocare.backend.report.rules.BiomarkerMeasurement;
import com.repocare.backend.report.rules.ReferenceRange;
import java.math.BigDecimal;
import java.util.Set;

/** Read-only presentation eligibility; never assigns, returns or persists a clinical flag. */
final class BoundedResultUncertainty {
    static boolean applies(Measurement m) {
        if (!"AVAILABLE".equals(m.availability()) || !finite(m.value()) || m.storedFlag() != null
                || !Set.of("LT", "LTE", "GT", "GTE").contains(m.valueComparator() == null ? "" : m.valueComparator()))
            return false;
        String rule = m.referenceRule() == null ? "NONE" : m.referenceRule();
        boolean valid = switch (rule) {
            case "RANGE" -> finite(m.referenceMin()) && finite(m.referenceMax()) && m.referenceMin() < m.referenceMax();
            case "LT", "LTE" -> m.referenceMin() == null && finite(m.referenceMax());
            case "GT", "GTE" -> m.referenceMax() == null && finite(m.referenceMin());
            default -> false;
        };
        if (!valid) return false;
        // REPORT is an in-memory adapter for this already resolved reference, not a provenance update.
        var reference = new ReferenceRange(decimal(m.referenceMin()), decimal(m.referenceMax()),
                ReferenceRule.valueOf(rule), ReferenceSource.REPORT, m.unit(), null, null, null);
        return new BiomarkerFlagCalculator().calculate(new BiomarkerMeasurement(decimal(m.value()),
                ValueComparator.valueOf(m.valueComparator()), m.unit()), reference) == null;
    }

    /**
     * An available bounded value without a stored flag that cannot be classified: the bound straddles the reference
     * ({@link #applies}) or there is no usable reference to compare with.
     */
    static boolean indeterminate(Measurement m) {
        if (!"AVAILABLE".equals(m.availability()) || !finite(m.value()) || m.storedFlag() != null
                || !Set.of("LT", "LTE", "GT", "GTE").contains(m.valueComparator() == null ? "" : m.valueComparator()))
            return false;
        if (applies(m)) return true;
        String rule = m.referenceRule() == null ? "NONE" : m.referenceRule();
        return switch (rule) {
            case "RANGE" -> !(finite(m.referenceMin()) && finite(m.referenceMax()) && m.referenceMin() < m.referenceMax());
            case "LT", "LTE" -> !finite(m.referenceMax());
            case "GT", "GTE" -> !finite(m.referenceMin());
            default -> true;
        };
    }

    private static boolean finite(Double n) { return n != null && Double.isFinite(n); }
    private static BigDecimal decimal(Double n) { return n == null ? null : BigDecimal.valueOf(n); }
}
