package com.repocare.backend.report.rules;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public record CategoricalReferencePolicy(
        String biomarkerCode,
        String unit,
        List<CategoricalReferenceBand> bands
) {
    public CategoricalReferencePolicy {
        if (biomarkerCode == null || biomarkerCode.isBlank()) {
            throw new IllegalArgumentException("Biomarker code is required.");
        }
        if (unit == null || unit.isBlank()) {
            throw new IllegalArgumentException("Categorical policy unit is required.");
        }
        bands = List.copyOf(bands);
        if (bands.isEmpty()) {
            throw new IllegalArgumentException("Categorical policy requires at least one band.");
        }
        validateOrderedNonOverlapping(bands);
    }

    public CategoricalEvaluation evaluate(BiomarkerMeasurement measurement) {
        if (measurement == null || measurement.value() == null || measurement.comparator() == null || !unit.equals(measurement.unit())) {
            return CategoricalEvaluation.unknown();
        }
        ValueInterval interval = ValueInterval.from(measurement.value(), measurement.comparator());
        List<CategoricalReferenceBand> containingBands = bands.stream()
                .filter(band -> band.containsAll(interval))
                .toList();
        if (containingBands.size() != 1) {
            return CategoricalEvaluation.unknown();
        }
        CategoricalReferenceBand band = containingBands.get(0);
        return new CategoricalEvaluation(band.publicFlag(), band.interpretationCategory());
    }

    public Optional<CategoricalReferenceBand> bandFor(BigDecimal value) {
        return bands.stream().filter(band -> band.contains(value)).findFirst();
    }

    private static void validateOrderedNonOverlapping(List<CategoricalReferenceBand> bands) {
        for (int index = 1; index < bands.size(); index++) {
            CategoricalReferenceBand previous = bands.get(index - 1);
            CategoricalReferenceBand current = bands.get(index);
            BigDecimal previousUpper = previous.upperBoundary();
            BigDecimal currentLower = current.lowerBoundary();
            if (previousUpper == null) {
                throw new IllegalArgumentException("Only the final categorical band may be upper-unbounded.");
            }
            if (currentLower == null) {
                throw new IllegalArgumentException("Only the first categorical band may be lower-unbounded.");
            }
            int comparison = previousUpper.compareTo(currentLower);
            if (comparison > 0 || (comparison == 0 && previous.upperInclusive() && current.lowerInclusive())) {
                throw new IllegalArgumentException("Categorical bands must be ordered and non-overlapping.");
            }
        }
    }
}
