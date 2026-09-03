package com.repocare.backend.report.rules;

import java.util.Optional;

public record UnitConversionResult(
        BiomarkerMeasurement measurement,
        boolean supported
) {
    public static UnitConversionResult supported(BiomarkerMeasurement measurement) {
        return new UnitConversionResult(measurement, true);
    }

    public static UnitConversionResult unsupported() {
        return new UnitConversionResult(null, false);
    }

    public Optional<BiomarkerMeasurement> asOptional() {
        return supported ? Optional.of(measurement) : Optional.empty();
    }
}
