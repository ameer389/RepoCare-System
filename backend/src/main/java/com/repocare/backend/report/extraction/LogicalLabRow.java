package com.repocare.backend.report.extraction;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Structural shadow evidence only. No medical identity or interpretation is assigned. */
public record LogicalLabRow(
        String rowId, int pageNumber, String regionId, int readingOrder,
        String labelRegionText, String resultText, String unitText,
        String interpretationText, String referenceText,
        Map<Role, List<String>> sourceIdsByRole,
        AssociationStatus associationStatus, List<String> ambiguityReasons,
        List<LogicalMeasurementGroup> measurementGroups
) {
    public LogicalLabRow(String rowId, int pageNumber, String regionId, int readingOrder,
            String labelRegionText, String resultText, String unitText, String interpretationText,
            String referenceText, Map<Role, List<String>> sourceIdsByRole,
            AssociationStatus associationStatus, List<String> ambiguityReasons) {
        this(rowId, pageNumber, regionId, readingOrder, labelRegionText, resultText, unitText,
                interpretationText, referenceText, sourceIdsByRole, associationStatus, ambiguityReasons, List.of());
    }
    public enum Role { LABEL, RESULT, UNIT, INTERPRETATION, REFERENCE }
    public enum AssociationStatus { RELIABLE, AMBIGUOUS }

    public LogicalLabRow {
        Objects.requireNonNull(rowId);
        Objects.requireNonNull(regionId);
        Objects.requireNonNull(associationStatus);
        if (pageNumber < 1 || readingOrder < 1) {
            throw new IllegalArgumentException("Page number and reading order must be one-based.");
        }
        labelRegionText = labelRegionText == null ? "" : labelRegionText;
        resultText = resultText == null ? "" : resultText;
        unitText = unitText == null ? "" : unitText;
        interpretationText = interpretationText == null ? "" : interpretationText;
        referenceText = referenceText == null ? "" : referenceText;
        EnumMap<Role, List<String>> copied = new EnumMap<>(Role.class);
        sourceIdsByRole.forEach((role, ids) -> copied.put(role, List.copyOf(ids)));
        sourceIdsByRole = Collections.unmodifiableMap(copied);
        ambiguityReasons = List.copyOf(ambiguityReasons);
        measurementGroups = List.copyOf(measurementGroups);
    }
}
