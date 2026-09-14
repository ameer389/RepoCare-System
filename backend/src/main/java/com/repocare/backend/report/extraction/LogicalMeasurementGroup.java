package com.repocare.backend.report.extraction;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** One geometrically owned measurement, with verbatim unit/header source evidence. */
public record LogicalMeasurementGroup(
        String resultText, String unitText, String interpretationText, String referenceText,
        String headerText, List<String> headerSourceIds, BoundingBox columnBounds,
        Map<LogicalLabRow.Role, List<String>> sourceIdsByRole) {
    public LogicalMeasurementGroup {
        Objects.requireNonNull(resultText);
        Objects.requireNonNull(unitText);
        Objects.requireNonNull(interpretationText);
        Objects.requireNonNull(referenceText);
        Objects.requireNonNull(headerText);
        Objects.requireNonNull(columnBounds);
        headerSourceIds = List.copyOf(headerSourceIds);
        EnumMap<LogicalLabRow.Role, List<String>> copy = new EnumMap<>(LogicalLabRow.Role.class);
        sourceIdsByRole.forEach((role, ids) -> copy.put(role, List.copyOf(ids)));
        sourceIdsByRole = Collections.unmodifiableMap(copy);
    }
}
