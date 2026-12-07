package com.repocare.backend.glucose.normalize;

import java.util.Locale;
import java.util.Optional;

/** Glucose units RepoCare accepts. Everything is stored in mg/dL. */
public enum GlucoseUnit {
    MG_DL("mg/dL"),
    MMOL_L("mmol/L");

    /** mg/dL per mmol/L for glucose (molar mass 180.156 g/mol). */
    public static final double MG_DL_PER_MMOL_L = 18.0156;

    private final String label;

    GlucoseUnit(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Accepts {@code mg/dL}, {@code mg/dl}, {@code mgdl}, {@code mmol/L}, {@code mmol/l}, {@code mmol}. */
    public static Optional<GlucoseUnit> parse(String unit) {
        if (unit == null) {
            return Optional.empty();
        }
        return switch (unit.trim().toLowerCase(Locale.ROOT).replace(" ", "")) {
            case "mg/dl", "mgdl" -> Optional.of(MG_DL);
            case "mmol/l", "mmol" -> Optional.of(MMOL_L);
            default -> Optional.empty();
        };
    }

    /**
     * The value in mg/dL. mmol/L is converted and rounded to one decimal, so the conversion is deterministic and the
     * original value is kept beside it.
     */
    public double toMgDl(double value) {
        if (this == MG_DL) {
            return value;
        }
        return Math.round(value * MG_DL_PER_MMOL_L * 10.0) / 10.0;
    }
}
