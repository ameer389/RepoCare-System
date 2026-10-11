package com.repocare.backend.healthsummary.evidence;

import com.repocare.backend.firebase.document.ValueComparator;
import java.util.List;
import java.util.Optional;

/**
 * Heart Health Score band tables from {@code shared/domain/health-summary.md} (REPOCARE_HS_V1).
 * The single place for BMI, lipid and glucose band boundaries and their points. Each table covers all values.
 */
public final class ScoreBands {

    /** BMI, kg/m². Below 18.5 is not scored (no underweight penalty in V1). */
    public static final List<ScoreBand> BMI = List.of(
            new ScoreBand(null, 18.5, null),
            new ScoreBand(18.5, 25.0, 100),
            new ScoreBand(25.0, 30.0, 70),
            new ScoreBand(30.0, 35.0, 30),
            new ScoreBand(35.0, 40.0, 15),
            new ScoreBand(40.0, null, 0));

    /** Non-HDL cholesterol, mg/dL. */
    public static final List<ScoreBand> NON_HDL_C = List.of(
            new ScoreBand(null, 130.0, 100),
            new ScoreBand(130.0, 160.0, 60),
            new ScoreBand(160.0, 190.0, 40),
            new ScoreBand(190.0, 220.0, 20),
            new ScoreBand(220.0, null, 0));

    /** HbA1c, %, user without known diabetes. 6.5 and above is the diagnostic range and cannot be scored. */
    public static final List<ScoreBand> HBA1C_WITHOUT_KNOWN_DIABETES = List.of(
            new ScoreBand(null, 5.7, 100),
            new ScoreBand(5.7, 6.5, 60),
            new ScoreBand(6.5, null, null));

    /** Fasting glucose, mg/dL, user without known diabetes. 126 and above is the diagnostic range and cannot be scored. */
    public static final List<ScoreBand> GLUCOSE_FASTING_WITHOUT_KNOWN_DIABETES = List.of(
            new ScoreBand(null, 100.0, 100),
            new ScoreBand(100.0, 126.0, 60),
            new ScoreBand(126.0, null, null));

    /** HbA1c, %, user with known diabetes. */
    public static final List<ScoreBand> HBA1C_WITH_KNOWN_DIABETES = List.of(
            new ScoreBand(null, 7.0, 40),
            new ScoreBand(7.0, 8.0, 30),
            new ScoreBand(8.0, 9.0, 20),
            new ScoreBand(9.0, 10.0, 10),
            new ScoreBand(10.0, null, 0));

    private ScoreBands() {
    }

    /**
     * The scorable band that contains the whole interval described by {@code value} and {@code comparator};
     * empty when the interval crosses a band boundary or lies in a band that cannot be scored.
     * EQ is the point itself; LT is (-inf, v), LTE (-inf, v], GT (v, +inf), GTE [v, +inf).
     */
    public static Optional<ScoreBand> singleBand(List<ScoreBand> table, double value, ValueComparator comparator) {
        if (comparator == null || !Double.isFinite(value)) {
            return Optional.empty();
        }
        return table.stream()
                .filter(band -> contains(band, value, comparator))
                .findFirst()
                .filter(ScoreBand::scorable);
    }

    private static boolean contains(ScoreBand band, double value, ValueComparator comparator) {
        Double lower = band.lowerInclusive();
        Double upper = band.upperExclusive();
        return switch (comparator) {
            case EQ -> (lower == null || value >= lower) && (upper == null || value < upper);
            case LT -> lower == null && (upper == null || value <= upper);
            case LTE -> lower == null && (upper == null || value < upper);
            case GT, GTE -> upper == null && (lower == null || value >= lower);
        };
    }
}
