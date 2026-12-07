package com.repocare.backend.glucose.model;

import java.util.Arrays;
import java.util.Locale;

/**
 * Provider-reported direction of one reading. Never inferred from neighbouring readings. The vocabulary is the one
 * CGM uploaders share (the Nightscout {@code direction} values).
 */
public enum GlucoseTrend {
    TRIPLE_UP,
    DOUBLE_UP,
    SINGLE_UP,
    FORTY_FIVE_UP,
    FLAT,
    FORTY_FIVE_DOWN,
    SINGLE_DOWN,
    DOUBLE_DOWN,
    TRIPLE_DOWN;

    /** A trend, an explicit "no trend" ({@code trend == null, recognized}), or an unknown label. */
    public record Parsed(GlucoseTrend trend, boolean recognized) {
    }

    /**
     * Accepts {@code DoubleUp}, {@code DOUBLE_UP} and {@code double-up} alike. {@code NONE}, {@code NOT COMPUTABLE}
     * and {@code RATE OUT OF RANGE} are recognized and mean "no trend".
     */
    public static Parsed parse(String sourceDirection) {
        if (sourceDirection == null || sourceDirection.isBlank()) {
            return new Parsed(null, true);
        }
        String normalized = sourceDirection.trim().replaceAll("[\\s_-]", "").toUpperCase(Locale.ROOT);
        if (normalized.equals("NONE") || normalized.equals("NOTCOMPUTABLE") || normalized.equals("RATEOUTOFRANGE")) {
            return new Parsed(null, true);
        }
        return Arrays.stream(values())
                .filter(trend -> trend.name().replace("_", "").equals(normalized))
                .findFirst()
                .map(trend -> new Parsed(trend, true))
                .orElseGet(() -> new Parsed(null, false));
    }
}
