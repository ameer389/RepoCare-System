package com.repocare.backend.sensor.googlehealth;

import com.fasterxml.jackson.databind.JsonNode;
import com.repocare.backend.firebase.document.DataProvenance;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.Set;

/**
 * Parsing helpers for Google Health JSON. int64 values arrive as strings; durations and UTC offsets as {@code "123s"};
 * civil dates as {@code {year, month, day}}.
 */
final class GoogleHealthJson {

    static final String ORIGIN_WEARABLE = "WEARABLE";
    static final String ORIGIN_PHONE = "PHONE";
    static final String ORIGIN_MANUAL = "MANUAL";
    static final String ORIGIN_DERIVED = "DERIVED";
    static final String ORIGIN_OTHER = "OTHER";

    private static final Set<String> WEARABLE_FORM_FACTORS = Set.of("FITNESS_BAND", "WATCH", "RING", "CHEST_STRAP");
    private static final Set<String> PHONE_FORM_FACTORS = Set.of("PHONE", "TABLET");

    private GoogleHealthJson() {
    }

    /** Number from a JSON number or numeric string; null if absent or not numeric. */
    static Double number(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asDouble();
        }
        if (node.isTextual()) {
            try {
                return Double.parseDouble(node.asText().trim());
            } catch (NumberFormatException exception) {
                return null;
            }
        }
        return null;
    }

    static Instant instant(JsonNode node) {
        String text = node == null ? "" : node.asText("");
        if (text.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    /** {@code "123s"} or {@code "1.5s"} → seconds. */
    static Long durationSeconds(JsonNode node) {
        String text = node == null ? "" : node.asText("");
        if (!text.endsWith("s")) {
            return null;
        }
        try {
            return Math.round(Double.parseDouble(text.substring(0, text.length() - 1)));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /** UTC offset duration ({@code "10800s"}) → {@code "+03:00"}; null if absent. */
    static String utcOffset(JsonNode node) {
        Long seconds = durationSeconds(node);
        if (seconds == null || Math.abs(seconds) > 18 * 3600) {
            return null;
        }
        return ZoneOffset.ofTotalSeconds(seconds.intValue()).getId().replace("Z", "+00:00");
    }

    /** {@code google.type.Date} → LocalDate. */
    static LocalDate date(JsonNode node) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        int year = node.path("year").asInt(0);
        int month = node.path("month").asInt(0);
        int day = node.path("day").asInt(0);
        if (year <= 0 || month <= 0 || day <= 0) {
            return null;
        }
        return LocalDate.of(year, month, day);
    }

    static DataProvenance provenance(JsonNode dataPoint) {
        JsonNode source = dataPoint.path("dataSource");
        if (source.isMissingNode()) {
            return null;
        }
        return new DataProvenance(
                text(source.path("platform")),
                text(source.path("device").path("displayName")),
                text(source.path("recordingMethod")));
    }

    /**
     * Classifies where a value came from (design §6.1). Manual entries are never treated as wearable measurements.
     */
    static String origin(JsonNode dataPoint, boolean requestedWearablesOnly) {
        JsonNode source = dataPoint.path("dataSource");
        String recordingMethod = text(source.path("recordingMethod"));
        String formFactor = text(source.path("device").path("formFactor"));
        if ("MANUAL".equals(recordingMethod)) {
            return ORIGIN_MANUAL;
        }
        if (formFactor != null && WEARABLE_FORM_FACTORS.contains(formFactor)) {
            return ORIGIN_WEARABLE;
        }
        if (formFactor != null && PHONE_FORM_FACTORS.contains(formFactor)) {
            return ORIGIN_PHONE;
        }
        if ("DERIVED".equals(recordingMethod)) {
            return requestedWearablesOnly ? ORIGIN_WEARABLE : ORIGIN_DERIVED;
        }
        return requestedWearablesOnly ? ORIGIN_WEARABLE : ORIGIN_OTHER;
    }

    static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asText("");
        return value.isBlank() ? null : value;
    }

    /** Last path segment of a resource name such as {@code users/x/dataTypes/sleep/dataPoints/abc}. */
    static String lastSegment(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        int slash = name.lastIndexOf('/');
        return slash >= 0 ? name.substring(slash + 1) : name;
    }
}
